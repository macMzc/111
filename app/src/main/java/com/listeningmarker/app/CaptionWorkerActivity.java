package com.listeningmarker.app;
import android.app.*;
import android.content.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import org.json.*;
public final class CaptionWorkerActivity extends Activity{
 private String track,draft;private int quality;private boolean accurate;private TextView stage;private ProgressBar bar;private Button save;private final Handler h=new Handler(Looper.getMainLooper());
 private final Runnable tick=new Runnable(){public void run(){JSONObject j=CaptionJobService.read(CaptionWorkerActivity.this);if(track.equals(j.optString("track"))){stage.setText(j.optString("phase")+"\n"+j.optInt("progress")+"%"+(j.optString("error").isEmpty()?"":"\n"+j.optString("error")));bar.setProgress(j.optInt("progress"));save.setEnabled(j.optString("state").equals("done"));}h.postDelayed(this,500);}};
 @Override public void onCreate(Bundle b){super.onCreate(b);track=getIntent().getStringExtra("track");draft=getIntent().getStringExtra("draft");quality=getIntent().getIntExtra("quality",1);accurate=getIntent().getBooleanExtra("accurate",false);if(track==null){finish();return;}
 LinearLayout root=new LinearLayout(this);root.setOrientation(1);root.setPadding(30,40,30,40);root.setGravity(Gravity.CENTER_VERTICAL);TextView title=new TextView(this);title.setText("后台字幕识别");title.setTextSize(27);root.addView(title);stage=new TextView(this);stage.setTextSize(18);root.addView(stage);bar=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);bar.setMax(100);root.addView(bar);root.addView(button("返回播放器 · 继续后台识别",()->finish()));root.addView(button("暂停 · 保留识别断点",()->{startService(new Intent(this,CaptionJobService.class).setAction(CaptionJobService.STOP));}));root.addView(button("开始 / 继续识别",this::start));save=button("采用生成的全文字幕",()->{String key=track+".q"+quality+(accurate?".fine":".fast");try{CaptionTimeline t=CaptionTimeline.load(this,key+".result");if(t.size()==0)throw new Exception("没有完整结果");t.save(this,track);CaptionCheckpoint.file(this,key).delete();Toast.makeText(this,"已保存 "+t.size()+" 句",Toast.LENGTH_SHORT).show();setResult(RESULT_OK);finish();}catch(Exception e){Toast.makeText(this,e.toString(),Toast.LENGTH_LONG).show();}});save.setEnabled(false);root.addView(save);setContentView(root);if(!getIntent().getBooleanExtra("monitor",false))start();h.post(tick);}
 private void start(){try{startForegroundService(new Intent(this,CaptionJobService.class).putExtra("track",track).putExtra("quality",quality).putExtra("accurate",accurate));}catch(Exception e){stage.setText(e.toString());}}
 private Button button(String s,Runnable r){Button b=new Button(this);b.setText(s);b.setOnClickListener(v->r.run());return b;}
 @Override protected void onDestroy(){h.removeCallbacks(tick);super.onDestroy();}
}
