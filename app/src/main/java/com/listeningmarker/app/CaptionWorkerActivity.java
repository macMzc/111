package com.listeningmarker.app;

import android.app.*;
import android.content.*;
import android.graphics.Typeface;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.Locale;

/** Dedicated process: hard cancellation never kills the player or library. */
public final class CaptionWorkerActivity extends Activity {
    private final Handler ui=new Handler(Looper.getMainLooper());
    private volatile OfflineWhisper job;
    private volatile boolean running=true;
    private volatile int nativePercent=0;
    private boolean terminal=false;
    private String track,draft;
    private int quality;
    private boolean accurate;
    private TextView stage,detail,clock;
    private ProgressBar progress,segment;
    private long started,stageStarted;
    private int globalPercent;
    private String phase="正在准备";
    private final Runnable heartbeat=new Runnable(){public void run(){
        if(terminal)return;
        long now=SystemClock.elapsedRealtime(),elapsed=(now-started)/1000,part=(now-stageStarted)/1000;
        clock.setText("总耗时 "+format(elapsed)+"  ·  当前阶段 "+format(part));
        boolean infer=phase.startsWith("识别 ");
        segment.setVisibility(infer?View.VISIBLE:View.GONE);
        if(infer){segment.setIndeterminate(false);segment.setProgress(Math.max(0,Math.min(100,nativePercent)));
            detail.setText("整段音频已完成 "+globalPercent+"%（含准备阶段）\n当前片段引擎报告 "+nativePercent+"%\n"+(part>=120?"此片段耗时较长，可立即停止，改用较小模型。":"编码阶段可能暂时没有引擎进度，耗时仍会实时更新。"));}
        else detail.setText("整段进度 "+globalPercent+"%\n模型和音频始终在本机处理。");
        ui.postDelayed(this,400);
    }};
    private static String format(long s){return String.format(Locale.US,"%02d:%02d",s/60,s%60);}
    private int dp(int v){return (int)(v*getResources().getDisplayMetrics().density+.5f);}
    private TextView label(String value,int size,int color){TextView t=new TextView(this);t.setText(value);t.setTextSize(size);t.setTextColor(color);t.setPadding(0,dp(8),0,dp(8));return t;}
    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        track=getIntent().getStringExtra("track");draft=getIntent().getStringExtra("draft");
        quality=getIntent().getIntExtra("quality",1);accurate=getIntent().getBooleanExtra("accurate",false);
        if(track==null||draft==null||!track.matches("[a-fA-F0-9-]{36}")||!draft.matches("[a-fA-F0-9-]{36}\\.draft\\.[a-fA-F0-9-]{36}")||quality<0||quality>3){setResult(RESULT_CANCELED);finish();return;}
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(24),dp(24),dp(24),dp(24));root.setBackgroundColor(0xfff2f5f5);root.setGravity(Gravity.CENTER_VERTICAL);
        TextView title=label("离线字幕识别",28,0xff172e2c);title.setTypeface(Typeface.DEFAULT,Typeface.BOLD);root.addView(title);
        root.addView(label(OfflineWhisper.name(quality)+"\n"+(accurate?"精细识别":"稳定识别"),15,0xff647873));
        stage=label(phase,20,0xff17675e);root.addView(stage);
        progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);progress.setMax(100);root.addView(progress,new LinearLayout.LayoutParams(-1,dp(12)));
        segment=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);segment.setMax(100);root.addView(segment,new LinearLayout.LayoutParams(-1,dp(8)));segment.setVisibility(View.GONE);
        detail=label("",15,0xff172e2c);root.addView(detail);clock=label("",14,0xff647873);root.addView(clock);
        Button stop=new Button(this);stop.setText("立即停止识别");stop.setOnClickListener(v->stopNow("已停止字幕识别，原字幕保留"));root.addView(stop);
        root.addView(label("停止只终止独立识别进程，不关闭播放器、不删除已下载模型。",13,0xff647873));
        setContentView(root);started=stageStarted=SystemClock.elapsedRealtime();ui.post(heartbeat);
        new Thread(()->{
            while(running){OfflineWhisper j=job;if(j!=null)try{nativePercent=j.inferenceProgress();}catch(Throwable ignored){}
                try{Thread.sleep(300);}catch(InterruptedException e){return;}}
        },"caption-progress").start();
        new Thread(()->{
            try{
                android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_DEFAULT);
                OfflineWhisper j=new OfflineWhisper(this,quality);job=j;
                CaptionTimeline t=j.transcribe(new File(getFilesDir(),track+".audio"),(message,n)->ui.post(()->{
                    if(terminal)return;
                    if(!phase.equals(message)&&message.startsWith("识别 ")){stageStarted=SystemClock.elapsedRealtime();nativePercent=0;}
                    else if(!phase.equals(message)&&!phase.startsWith("解码音频"))stageStarted=SystemClock.elapsedRealtime();
                    phase=message;globalPercent=n;stage.setText(message);progress.setProgress(n);
                }),accurate);
                t.save(this,draft);
                ui.post(()->complete(null));
            }catch(Throwable e){String msg=e.getMessage()==null?e.toString():e.getMessage();ui.post(()->complete(msg));}
            finally{running=false;}
        },"caption-engine").start();
    }
    private void complete(String error){
        if(terminal)return;terminal=true;running=false;ui.removeCallbacks(heartbeat);
        Intent data=new Intent().putExtra("draft",draft).putExtra("track",track);
        if(error==null)setResult(RESULT_OK,data);else{data.putExtra("error",error);setResult(RESULT_CANCELED,data);}
        finish();
    }
    private void stopNow(String reason){
        if(terminal)return;terminal=true;running=false;ui.removeCallbacks(heartbeat);
        setResult(RESULT_CANCELED,new Intent().putExtra("draft",draft).putExtra("track",track).putExtra("error",reason));
        finish();
        // The native backend may be in a long uninterruptible kernel. Never wait on it.
        android.os.Process.killProcess(android.os.Process.myPid());
    }
    @Override public void onBackPressed(){stopNow("已停止字幕识别，原字幕保留");}
    @Override protected void onDestroy(){ui.removeCallbacks(heartbeat);if(!terminal&&running){running=false;android.os.Process.killProcess(android.os.Process.myPid());}super.onDestroy();}
}
