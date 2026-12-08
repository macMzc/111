package com.listeningmarker.app;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.media.*;
import android.media.session.*;
import android.os.*;
import java.io.*;

public final class PlaybackService extends Service {
    static final String PLAY="play", PAUSE="pause", BACK="back", FORWARD="forward", STOP="stop";
    private static final String CHANNEL="listening_playback";
    private static final int NOTIFICATION=2301;
    private final IBinder binder=new LocalBinder();
    private final Handler handler=new Handler(Looper.getMainLooper());
    private MediaPlayer player;
    private MediaSession session;
    private AudioManager audioManager;
    private AudioFocusRequest focus;
    private boolean ready, foreground, focusHeld;
    private String trackId="", title="", error="";
    private int duration, storedPosition;
    private final SeekQueue seekQueue=new SeekQueue();
    private boolean resumeAfterSeek;
    private int syncUntil=-1;
    private float speed=1f;
    private CaptionTimeline captions=new CaptionTimeline(java.util.Collections.emptyList());
    private CaptionOverlay overlay;
    private String lastCurrent="",lastNext="";
    private long lastPersist,lastCaptionCheck;
    private final AudioAttributes attributes=new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();
    private final BroadcastReceiver noisy=new BroadcastReceiver(){@Override public void onReceive(Context c,Intent i){if(AudioManager.ACTION_AUDIO_BECOMING_NOISY.equals(i.getAction()))pause();}};
    private final Runnable tick=new Runnable(){public void run(){
        if(playing()&&SystemClock.elapsedRealtime()-lastPersist>=3000){persist();lastPersist=SystemClock.elapsedRealtime();}
        if(SystemClock.elapsedRealtime()-lastCaptionCheck>=2000){lastCaptionCheck=SystemClock.elapsedRealtime();checkCaptionFile();}CaptionTimeline.Pair p=captionPair();
        if(!p.current.equals(lastCurrent)||!p.next.equals(lastNext)){lastCurrent=p.current;lastNext=p.next;if(foreground)publish();}
        updateOverlay(p);handler.postDelayed(this,50);
    }};
    public final class LocalBinder extends Binder {PlaybackService service(){return PlaybackService.this;}}
    @Override public IBinder onBind(Intent i){return binder;}
    @Override public void onCreate(){
        super.onCreate();
        audioManager=(AudioManager)getSystemService(AUDIO_SERVICE);
        focus=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(attributes)
            .setWillPauseWhenDucked(true).setOnAudioFocusChangeListener(change->{if(change==AudioManager.AUDIOFOCUS_LOSS||change==AudioManager.AUDIOFOCUS_LOSS_TRANSIENT||change==AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK)pause();},handler).build();
        session=new MediaSession(this,"ListeningMarker");
        session.setCallback(new MediaSession.Callback(){
            @Override public void onPlay(){play();}
            @Override public void onPause(){pause();}
            @Override public void onStop(){stopPlayback();}
            @Override public void onSeekTo(long p){seek((int)Math.min(Integer.MAX_VALUE,Math.max(0,p)));}
            @Override public void onSkipToPrevious(){seek(position()-5000);}
            @Override public void onSkipToNext(){seek(position()+5000);}
        },handler);
        session.setSessionActivity(openApp());
        NotificationManager nm=getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL,"听力后台播放",NotificationManager.IMPORTANCE_LOW));
        IntentFilter filter=new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY);
        if(Build.VERSION.SDK_INT>=33)registerReceiver(noisy,filter,Context.RECEIVER_NOT_EXPORTED);else registerReceiver(noisy,filter);
        handler.post(tick);
    }
    int captionPosition(){int p=position();return Math.min(duration,p+(!seekQueue.busy()&&playing()&&p>=syncUntil?500:0));}
    CaptionTimeline.Pair captionPair(){return captions.at(captionPosition());}
    CaptionTimeline timeline(){return captions;}
    int captionCount(){return captions.size();}
    private long captionModified=-1;
    void checkCaptionFile(){if(trackId.isEmpty())return;long mod=CaptionTimeline.file(this,trackId).lastModified();if(mod!=captionModified)reloadCaptions();}
    void reloadCaptions(){jumpIndex=-1;captionModified=CaptionTimeline.file(this,trackId).lastModified();captions=CaptionTimeline.load(this,trackId);publish();}
    void setOverlay(boolean enabled){getSharedPreferences("caption_settings",MODE_PRIVATE).edit().putBoolean("overlay",enabled).apply();if(!enabled&&overlay!=null)overlay.hide();else updateOverlay(captionPair());}
    private void updateOverlay(CaptionTimeline.Pair p){
        boolean enabled=getSharedPreferences("caption_settings",MODE_PRIVATE).getBoolean("overlay",false);
        if(!enabled||!foreground||captions.size()==0||!android.provider.Settings.canDrawOverlays(this)){if(overlay!=null)overlay.hide();return;}
        if(overlay==null)overlay=new CaptionOverlay(this);
        if(!overlay.visible())overlay.show(()->setOverlay(false),this::seek,this::jumpCaption);overlay.update(captions,captionPosition());
    }
    private int jumpIndex=-1;
    void jumpCaption(int delta){
        java.util.ArrayList<CaptionTimeline.Cue> cues=captions.snapshot();if(cues.isEmpty()||!ready)return;
        int pos=captionPosition(),i=0;
        while(i+1<cues.size()&&cues.get(i+1).start<=pos)i++;
        if(seekQueue.busy()&&jumpIndex>=0&&jumpIndex<cues.size())i=jumpIndex;
        i=Math.max(0,Math.min(cues.size()-1,i+delta));
        seek(cues.get(i).start);jumpIndex=i;
        if(!playing())requestPlay();
    }
    String id(){return trackId;}
    String error(){return error;}
    boolean ready(){return ready;}
    int duration(){return duration;}
    float speed(){return speed;}
    int position(){if(seekQueue.busy())return seekQueue.target();return actualPosition();}
    private int actualPosition(){try{return ready&&player!=null?player.getCurrentPosition():storedPosition;}catch(Exception e){return storedPosition;}}
    boolean playing(){if(seekQueue.busy())return resumeAfterSeek;return actuallyPlaying();}
    private boolean actuallyPlaying(){try{return ready&&player!=null&&player.isPlaying();}catch(Exception e){return false;}}
    private void persist(){if(trackId.isEmpty())return;storedPosition=position();getSharedPreferences("playback_positions",MODE_PRIVATE).edit().putInt(trackId,storedPosition).apply();}
    private void abandonFocus(){if(focusHeld){focusHeld=false;audioManager.abandonAudioFocusRequest(focus);}}
    private void leaveForeground(){if(foreground){foreground=false;stopForeground(STOP_FOREGROUND_REMOVE);}if(session!=null)session.setActive(false);if(overlay!=null)overlay.hide();stopSelf();}
    void load(String id,String name,int position){
        if(id.equals(trackId)&&player!=null){title=name;publish();return;}
        clear();
        trackId=id;title=name;error="";captions=CaptionTimeline.load(this,id);captionModified=CaptionTimeline.file(this,id).lastModified();
        storedPosition=getSharedPreferences("playback_positions",MODE_PRIVATE).getInt(id,position);
        try {
            MediaPlayer m=new MediaPlayer();player=m;m.setAudioAttributes(attributes);m.setWakeMode(this,PowerManager.PARTIAL_WAKE_LOCK);
            try(FileInputStream in=new FileInputStream(new File(getFilesDir(),id+".audio"))){m.setDataSource(in.getFD());}
            m.setOnPreparedListener(p->{if(player!=p)return;ready=true;duration=p.getDuration();seek(storedPosition);publish();});
            m.setOnCompletionListener(p->{if(player!=p)return;storedPosition=duration;persist();abandonFocus();publish();leaveForeground();});
            m.setOnErrorListener((p,w,e)->{if(player==p){error="无法播放此音频";releasePlayer();leaveForeground();}return true;});
            m.setOnSeekCompleteListener(p->{if(player==p)finishSeek();});
            m.prepareAsync();
        }catch(Exception e){error="无法读取音频";releasePlayer();leaveForeground();}
    }
    void rename(String name){title=name;publish();}
    void clear(){jumpIndex=-1;
        if(!trackId.isEmpty())persist();
        releasePlayer();leaveForeground();trackId="";title="";error="";duration=0;storedPosition=0;captions=new CaptionTimeline(java.util.Collections.emptyList());if(overlay!=null)overlay.hide();
    }
    private void releasePlayer(){seekQueue.reset();resumeAfterSeek=false;syncUntil=-1;ready=false;abandonFocus();MediaPlayer p=player;player=null;if(p!=null)try{p.release();}catch(Exception ignored){}}
    void seek(int ms){
        jumpIndex=-1;if(!ready||player==null)return;
        int t=Math.max(0,Math.min(ms,duration));
        if(!seekQueue.busy()){
            resumeAfterSeek=actuallyPlaying();
            if(resumeAfterSeek)try{player.pause();}catch(Exception ignored){}
        }
        int next=seekQueue.request(t);storedPosition=t;
        if(next>=0)dispatchSeek(next);
        publish();
    }
    private void dispatchSeek(int target){
        try{player.seekTo((long)target,MediaPlayer.SEEK_CLOSEST);}
        catch(Exception e){seekQueue.reset();resumeAfterSeek=false;jumpIndex=-1;error="定位失败，请重试";persist();publish();}
    }
    private void finishSeek(){
        if(!seekQueue.busy())return;
        int target=seekQueue.target(),next=seekQueue.complete();
        if(next>=0){dispatchSeek(next);return;}
        jumpIndex=-1;storedPosition=actualPosition();
        // Do not allow the normal look-ahead to select the next cue immediately after a seek.
        syncUntil=Math.min(duration,Math.max(target,storedPosition)+500);
        boolean resume=resumeAfterSeek;resumeAfterSeek=false;
        if(resume&&focusHeld){
            try{player.start();player.setPlaybackParams(player.getPlaybackParams().setSpeed(speed));}
            catch(Exception e){error="恢复播放失败";abandonFocus();}
        }
        persist();publish();
    }
    void setSpeed(float v){speed=v;if(actuallyPlaying())try{player.setPlaybackParams(player.getPlaybackParams().setSpeed(v));}catch(Exception ignored){}publish();}
    void requestPlay(){
        if(!ready)return;
        Intent i=new Intent(this,PlaybackService.class).setAction(PLAY);
        try{startForegroundService(i);}catch(Exception e){error="系统未允许启动后台播放，请保持 App 在前台后重试";}
    }
    private void enterForeground(){
        session.setActive(true);
        Notification n=notification();
        if(Build.VERSION.SDK_INT>=29)startForeground(NOTIFICATION,n,ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);else startForeground(NOTIFICATION,n);
        foreground=true;
    }
    private void play(){
        if(!ready){leaveForeground();return;}
        try{
            if(!foreground)enterForeground();
            if(!focusHeld){focusHeld=audioManager.requestAudioFocus(focus)==AudioManager.AUDIOFOCUS_REQUEST_GRANTED;}
            if(!focusHeld){error="其他应用正在占用音频";publish();leaveForeground();return;}
            error="";
            if(!seekQueue.busy()&&position()>=duration-100)seek(0);
            if(seekQueue.busy()){resumeAfterSeek=true;publish();return;}
            player.start();
            try{player.setPlaybackParams(player.getPlaybackParams().setSpeed(speed));}catch(Exception ignored){}
            publish();
        }catch(Exception e){error="后台播放启动失败："+e.getClass().getSimpleName();pause();leaveForeground();}
    }
    void pause(){
        resumeAfterSeek=false;
        if(actuallyPlaying())try{player.pause();}catch(Exception ignored){}
        persist();abandonFocus();publish();
    }
    private void stopPlayback(){pause();leaveForeground();}
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        String action=intent==null?null:intent.getAction();
        if(PLAY.equals(action)){if(ready)play();else {try{enterForeground();}catch(Exception ignored){}leaveForeground();}}
        else if(PAUSE.equals(action))pause();
        else if(BACK.equals(action))seek(position()-5000);
        else if(FORWARD.equals(action))seek(position()+5000);
        else if(STOP.equals(action))stopPlayback();
        return START_NOT_STICKY;
    }
    private PendingIntent openApp(){return PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_CLEAR_TOP),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);}
    private PendingIntent openCaptions(){return PendingIntent.getActivity(this,5,new Intent(this,CaptionScreenActivity.class),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);}
    private PendingIntent command(String action,int code){Intent i=new Intent(this,PlaybackService.class).setAction(action);return PendingIntent.getService(this,code,i,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);}
    private Notification notification(){
        boolean running=playing();CaptionTimeline.Pair cp=captionPair();
        return new Notification.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(cp.current.isEmpty()?(title.isEmpty()?"听力题标":title):cp.current).setContentText(cp.next.isEmpty()?(running?"正在播放":"已暂停"):cp.next)
            .setContentIntent(captions.size()>0?openCaptions():openApp()).setOnlyAlertOnce(true).setOngoing(running).setVisibility(Notification.VISIBILITY_PUBLIC)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .addAction(new Notification.Action.Builder(android.R.drawable.ic_media_rew,"后退5秒",command(BACK,1)).build())
            .addAction(new Notification.Action.Builder(running?android.R.drawable.ic_media_pause:android.R.drawable.ic_media_play,running?"暂停":"播放",command(running?PAUSE:PLAY,2)).build())
            .addAction(new Notification.Action.Builder(android.R.drawable.ic_media_ff,"前进5秒",command(FORWARD,3)).build())
            .addAction(new Notification.Action.Builder(android.R.drawable.ic_menu_close_clear_cancel,"停止",command(STOP,4)).build())
            .setDeleteIntent(command(STOP,4))
            .setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken()).setShowActionsInCompactView(0,1,2)).build();
    }
    private void publish(){
        if(session==null)return;
        CaptionTimeline.Pair cp=captionPair();lastCurrent=cp.current;lastNext=cp.next;
        String headline=cp.current.isEmpty()?title:cp.current;
        String sub=cp.next.isEmpty()?"听力题标":cp.next;
        session.setSessionActivity(captions.size()>0?openCaptions():openApp());
        session.setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE,headline).putString(MediaMetadata.METADATA_KEY_ARTIST,sub).putString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE,headline).putString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE,sub).putLong(MediaMetadata.METADATA_KEY_DURATION,duration).build());
        updateOverlay(cp);
        long actions=PlaybackState.ACTION_PLAY|PlaybackState.ACTION_PAUSE|PlaybackState.ACTION_PLAY_PAUSE|PlaybackState.ACTION_SEEK_TO|PlaybackState.ACTION_STOP|PlaybackState.ACTION_SKIP_TO_PREVIOUS|PlaybackState.ACTION_SKIP_TO_NEXT;
        boolean running=playing();
        session.setPlaybackState(new PlaybackState.Builder().setActions(actions).setState(running?PlaybackState.STATE_PLAYING:ready?PlaybackState.STATE_PAUSED:PlaybackState.STATE_NONE,position(),running&&!seekQueue.busy()?speed:0f).build());
        if(foreground)getSystemService(NotificationManager.class).notify(NOTIFICATION,notification());
    }
    @Override public void onDestroy(){handler.removeCallbacks(tick);if(overlay!=null)overlay.hide();persist();releasePlayer();try{unregisterReceiver(noisy);}catch(Exception ignored){}if(session!=null){session.setActive(false);session.release();}stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy();}
}
