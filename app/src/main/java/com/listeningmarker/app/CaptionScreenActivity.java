package com.listeningmarker.app;
import android.app.Activity;
import android.content.*;
import android.os.*;
import android.view.*;
import android.widget.*;
public final class CaptionScreenActivity extends Activity{
 private PlaybackService playback;private boolean bound;private CaptionReaderView reader;private Button play;private TextView info;private int font=22;
 private final Handler h=new Handler(Looper.getMainLooper());
 private final ServiceConnection connection=new ServiceConnection(){public void onServiceConnected(ComponentName n,IBinder b){playback=((PlaybackService.LocalBinder)b).service();refresh();}public void onServiceDisconnected(ComponentName n){playback=null;}};
 private final Runnable tick=new Runnable(){public void run(){refresh();h.postDelayed(this,50);}};
 @Override public void onCreate(Bundle b){super.onCreate(b);if(Build.VERSION.SDK_INT>=27)setShowWhenLocked(true);else getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED);
 LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(0xff182129);
 LinearLayout top=new LinearLayout(this);top.addView(button("返回",this::finish));info=new TextView(this);info.setText("全文跟读");info.setTextColor(-1);info.setGravity(Gravity.CENTER);top.addView(info,new LinearLayout.LayoutParams(0,-1,1));top.addView(button("主题",()->reader.cycleTheme()));root.addView(top);
 reader=new CaptionReaderView(this);reader.setSeek(ms->{if(playback!=null)playback.seek(ms);});root.addView(reader,new LinearLayout.LayoutParams(-1,0,1));
 LinearLayout tools=new LinearLayout(this);tools.addView(button("A−",()->reader.setFont(--font)));tools.addView(button("A＋",()->reader.setFont(++font)));Button follow=button("跟随：开",()->{});follow.setOnClickListener(v->{reader.setFollow(!reader.following());follow.setText(reader.following()?"跟随：开":"跟随：关");});tools.addView(follow,new LinearLayout.LayoutParams(0,-2,1));tools.addView(button("回当前",()->{reader.setFollow(true);follow.setText("跟随：开");}));root.addView(tools);
 LinearLayout bar=new LinearLayout(this);bar.addView(button("上一句",()->{if(playback!=null)playback.jumpCaption(-1);}));play=button("播放",()->{if(playback!=null){if(playback.playing())playback.pause();else playback.requestPlay();}});bar.addView(button("重听本句",()->{if(playback!=null)playback.jumpCaption(0);}));bar.addView(play,new LinearLayout.LayoutParams(0,-2,1));bar.addView(button("下一句",()->{if(playback!=null)playback.jumpCaption(1);}));root.addView(bar);setContentView(root);
 bound=bindService(new Intent(this,PlaybackService.class),connection,Context.BIND_AUTO_CREATE);h.post(tick);}
 private Button button(String s,Runnable r){Button b=new Button(this);b.setAllCaps(false);b.setTextSize(13);b.setTextColor(0xffd8e7df);b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xff26353b));b.setText(s);b.setOnClickListener(v->r.run());return b;}
 private void refresh(){if(playback==null)return;reader.update(playback.timeline(),playback.captionPosition());play.setText(playback.playing()?"暂停":"播放");info.setText("全文跟读 · "+playback.captionCount()+" 句");}
 @Override protected void onDestroy(){h.removeCallbacks(tick);if(bound)unbindService(connection);super.onDestroy();}
}
