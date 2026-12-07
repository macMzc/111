package com.listeningmarker.app;

import android.app.Activity;
import android.content.*;
import android.graphics.Typeface;
import android.os.*;
import android.view.Gravity;
import android.widget.*;

public final class CaptionScreenActivity extends Activity{
    private PlaybackService playback;private boolean bound;
    private final Handler h=new Handler(Looper.getMainLooper());
    private TextView current,next,info;private Button toggle;
    private final ServiceConnection connection=new ServiceConnection(){
        public void onServiceConnected(ComponentName n,IBinder b){playback=((PlaybackService.LocalBinder)b).service();refresh();}
        public void onServiceDisconnected(ComponentName n){playback=null;refresh();}
    };
    private final Runnable tick=new Runnable(){public void run(){refresh();h.postDelayed(this,200);}};
    @Override public void onCreate(Bundle b){
        super.onCreate(b);if(Build.VERSION.SDK_INT>=27)setShowWhenLocked(true);else getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED);
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setGravity(Gravity.CENTER);root.setPadding(28,36,28,36);root.setBackgroundColor(0xff142421);
        info=label("听力题标 · 锁屏字幕",15,0xffa8c5bc);root.addView(info);
        current=label("等待播放",28,0xffffffff);current.setTypeface(Typeface.DEFAULT,Typeface.BOLD);root.addView(current,new LinearLayout.LayoutParams(-1,0,1));
        next=label("",20,0xffa8c5bc);root.addView(next,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout buttons=new LinearLayout(this);buttons.setGravity(Gravity.CENTER);
        Button back=button("−5 秒",()->{if(playback!=null)playback.seek(playback.position()-5000);});buttons.addView(back);
        toggle=button("播放",()->{if(playback!=null){if(playback.playing())playback.pause();else playback.requestPlay();}});buttons.addView(toggle);
        buttons.addView(button("＋5 秒",()->{if(playback!=null)playback.seek(playback.position()+5000);}));root.addView(buttons);
        root.addView(button("返回 / 关闭字幕页",this::finish));setContentView(root);
        bound=bindService(new Intent(this,PlaybackService.class),connection,Context.BIND_AUTO_CREATE);h.post(tick);
    }
    private TextView label(String s,int size,int color){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);t.setGravity(Gravity.CENTER);return t;}
    private Button button(String title,Runnable action){Button b=new Button(this);b.setText(title);b.setOnClickListener(v->action.run());return b;}
    private void refresh(){if(playback==null)return;CaptionTimeline.Pair p=playback.captionPair();current.setText(p.current.isEmpty()?"…":p.current);next.setText(p.next.isEmpty()?"":p.next);toggle.setText(playback.playing()?"暂停":"播放");}
    @Override public void onDestroy(){h.removeCallbacks(tick);if(bound)unbindService(connection);super.onDestroy();}
}
