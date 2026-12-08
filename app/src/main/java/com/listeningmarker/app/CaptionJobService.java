package com.listeningmarker.app;
import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.os.*;
import android.util.AtomicFile;
import java.io.*;
import org.json.*;
final public class CaptionJobService extends Service{
 static final String CHANNEL="caption_jobs",STOP="stop";
 private volatile boolean running;private String track,key;private int quality;private boolean accurate;private PowerManager.WakeLock wake;private long start;
 private final Handler h=new Handler(Looper.getMainLooper());private volatile OfflineWhisper engine;private long lastNotice;
 static AtomicFile status(Context c){return new AtomicFile(new File(c.getFilesDir(),"caption-job.json"));}
 static JSONObject read(Context c){try{return new JSONObject(new String(status(c).readFully(),java.nio.charset.StandardCharsets.UTF_8));}catch(Exception e){return new JSONObject();}}
 private void record(String phase,int p,String state,String error){FileOutputStream out=null;AtomicFile f=status(this);try{out=f.startWrite();out.write(new JSONObject().put("track",track).put("key",key).put("quality",quality).put("accurate",accurate).put("phase",phase).put("progress",p).put("state",state).put("error",error).put("updated",System.currentTimeMillis()).toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));f.finishWrite(out);}catch(Exception e){if(out!=null)f.failWrite(out);}}
 @Override public void onCreate(){super.onCreate();getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel(CHANNEL,"后台字幕识别",NotificationManager.IMPORTANCE_LOW));}
 @Override public IBinder onBind(Intent i){return null;}
 private Notification notice(String phase,int p,boolean ongoing){Intent open=new Intent(this,CaptionWorkerActivity.class).putExtra("track",track).putExtra("quality",quality).putExtra("accurate",accurate).putExtra("monitor",true);PendingIntent pi=PendingIntent.getActivity(this,31,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);Notification.Builder n=new Notification.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.ic_media_play).setContentTitle(ongoing?"正在识别听力字幕":"字幕识别完成").setContentText(phase).setContentIntent(pi).setOnlyAlertOnce(true).setOngoing(ongoing);if(ongoing){n.setProgress(100,p,false).addAction(new Notification.Action.Builder(android.R.drawable.ic_menu_close_clear_cancel,"暂停识别",PendingIntent.getService(this,32,new Intent(this,CaptionJobService.class).setAction(STOP),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE)).build());}return n.build();}
 @Override public int onStartCommand(Intent i,int flags,int id){
 if(i!=null&&STOP.equals(i.getAction())){if(running){record("已暂停，分段进度保留",read(this).optInt("progress"),"paused","");running=false;release();stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();android.os.Process.killProcess(android.os.Process.myPid());}return START_NOT_STICKY;}
 if(running)return START_NOT_STICKY;if(i==null){stopSelf();return START_NOT_STICKY;}
 track=i.getStringExtra("track");quality=i.getIntExtra("quality",1);accurate=i.getBooleanExtra("accurate",false);
 if(track==null||!track.matches("[a-fA-F0-9-]{36}")||quality<0||quality>3){stopSelf();return START_NOT_STICKY;}
 key=track+".q"+quality+(accurate?".fine":".fast");running=true;start=SystemClock.elapsedRealtime();
 record("准备识别",0,"running","");
 if(Build.VERSION.SDK_INT>=34)startForeground(2302,notice("准备识别",0,true),ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);else startForeground(2302,notice("准备识别",0,true));
 wake=((PowerManager)getSystemService(POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"ListeningMarker:caption");wake.acquire(6*60*60*1000L);
 new Thread(()->{try{engine=new OfflineWhisper(this,quality);CaptionTimeline t=engine.transcribe(new File(getFilesDir(),track+".audio"),(phase,p)->{record(phase,p,"running","");long now=SystemClock.elapsedRealtime();if(now-lastNotice>900){lastNotice=now;h.post(()->{if(running)getSystemService(NotificationManager.class).notify(2302,notice(phase,p,true));});}},accurate,key);t.save(this,key+".result");record("字幕已生成，点击查看",100,"done","");h.post(()->finishJob(true));}catch(Throwable e){record("识别未完成",read(this).optInt("progress"),"error",e.toString());h.post(()->finishJob(false));}},"caption-engine").start();return START_NOT_STICKY;
 }
 private void release(){if(wake!=null&&wake.isHeld())wake.release();}
 private void finishJob(boolean ok){running=false;release();stopForeground(STOP_FOREGROUND_REMOVE);if(ok)getSystemService(NotificationManager.class).notify(2303,notice("字幕已生成，点击查看",100,false));stopSelf();}
 @Override public void onDestroy(){release();super.onDestroy();}
}
