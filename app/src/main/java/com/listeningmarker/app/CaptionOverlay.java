package com.listeningmarker.app;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.provider.Settings;
import android.view.*;
import android.widget.*;

final class CaptionOverlay {
    private final Context context;private final WindowManager wm;
    private int mode;private LinearLayout panel;private CaptionReaderView reader;private WindowManager.LayoutParams params;
    CaptionOverlay(Context c){context=c;wm=(WindowManager)c.getSystemService(Context.WINDOW_SERVICE);}
    private int dp(int v){return (int)(context.getResources().getDisplayMetrics().density*v+.5f);}
    private TextView label(String s,int size,int color){TextView v=new TextView(context);v.setText(s);v.setTextSize(size);v.setTextColor(color);v.setGravity(Gravity.CENTER);return v;}
    boolean visible(){return panel!=null;}
    void show(Runnable close,java.util.function.IntConsumer seek,java.util.function.IntConsumer jump){
        if(panel!=null||!Settings.canDrawOverlays(context))return;
        LinearLayout root=new LinearLayout(context);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(12),dp(6),dp(12),dp(10));
        GradientDrawable bg=new GradientDrawable();mode=context.getSharedPreferences("caption_settings",0).getInt("background_mode",2);bg.setColor(mode==0?0:mode==1?0x8822302e:0xe622302e);bg.setCornerRadius(dp(14));root.setBackground(bg);
        LinearLayout bar=new LinearLayout(context);bar.setGravity(Gravity.CENTER_VERTICAL);
        TextView grip=label("≡  桌面字幕 · 拖动",12,0xffc7ded7);bar.addView(grip,new LinearLayout.LayoutParams(0,dp(32),1));
        TextView x=label("×",22,0xffffffff);bar.addView(x,new LinearLayout.LayoutParams(dp(40),dp(32)));x.setOnClickListener(v->close.run());root.addView(bar);
        TextView resize=label("↕",22,0xffffffff);bar.addView(resize,new LinearLayout.LayoutParams(dp(40),dp(32)));resize.setOnClickListener(v->{params.height=params.height>dp(320)?dp(260):Math.min(dp(460),context.getResources().getDisplayMetrics().heightPixels-dp(100));try{wm.updateViewLayout(root,params);}catch(Exception ignored){}});
        reader=new CaptionReaderView(context);reader.setFont(16);reader.setOverlayMode(mode);reader.setSeek(seek);root.addView(reader,new LinearLayout.LayoutParams(-1,0,1));
        android.content.SharedPreferences prefs=context.getSharedPreferences("caption_settings",0);
        int[] mode={prefs.getInt("background_mode",0)};
        Runnable apply=()->{bg.setColor(mode[0]==0?0xe622302e:mode[0]==1?0x6622302e:0);reader.setTransparency(mode[0]);};
        TextView style=label("背景",12,-1);bar.addView(style,new LinearLayout.LayoutParams(dp(48),dp(32)));style.setOnClickListener(v->{mode[0]=(mode[0]+1)%3;prefs.edit().putInt("background_mode",mode[0]).apply();apply.run();});apply.run();
        LinearLayout nav=new LinearLayout(context);String[] labels={"上一句","重听本句","下一句"};for(int i=0;i<3;i++){final int step=i-1;TextView b=label(labels[i],14,-1);b.setShadowLayer(3,0,1,0xff000000);nav.addView(b,new LinearLayout.LayoutParams(0,dp(40),1));b.setOnClickListener(v->jump.accept(step));}root.addView(nav);
        TextView toggle=label("背景",12,-1);bar.addView(toggle,new LinearLayout.LayoutParams(dp(48),dp(32)));toggle.setOnClickListener(v->{mode=(mode+1)%3;bg.setColor(mode==0?0:mode==1?0x8822302e:0xe622302e);reader.setOverlayMode(mode);context.getSharedPreferences("caption_settings",0).edit().putInt("background_mode",mode).apply();});
        LinearLayout controls=new LinearLayout(context);
        String[] names={"上一句","重听本句","下一句"};
        for(int i=0;i<3;i++){final int delta=i-1;TextView b=label(names[i],14,-1);b.setShadowLayer(dp(2),0,dp(1),0xff000000);controls.addView(b,new LinearLayout.LayoutParams(0,dp(40),1));b.setOnClickListener(v->jump.accept(delta));}root.addView(controls);
        int width=Math.min(dp(480),context.getResources().getDisplayMetrics().widthPixels-dp(24));
        params=new WindowManager.LayoutParams(width,dp(300),WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,PixelFormat.TRANSLUCENT);
        params.gravity=Gravity.TOP|Gravity.START;params.x=dp(12);params.y=dp(150);
        grip.setOnTouchListener(new View.OnTouchListener(){float sx,sy;int ox,oy;public boolean onTouch(View v,MotionEvent e){if(e.getAction()==MotionEvent.ACTION_DOWN){sx=e.getRawX();sy=e.getRawY();ox=params.x;oy=params.y;return true;}if(e.getAction()==MotionEvent.ACTION_MOVE){params.x=Math.max(0,Math.min(context.getResources().getDisplayMetrics().widthPixels-dp(80),ox+(int)(e.getRawX()-sx)));params.y=Math.max(0,Math.min(context.getResources().getDisplayMetrics().heightPixels-dp(90),oy+(int)(e.getRawY()-sy)));try{wm.updateViewLayout(root,params);}catch(Exception ignored){}return true;}return true;}});
        try{wm.addView(root,params);panel=root;}catch(Exception ignored){panel=null;}
    }
    void update(CaptionTimeline t,int ms){if(panel!=null)reader.update(t,ms);}
    void hide(){if(panel!=null){try{wm.removeView(panel);}catch(Exception ignored){}panel=null;}}
}
