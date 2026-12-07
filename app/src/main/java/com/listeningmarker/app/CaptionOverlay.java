package com.listeningmarker.app;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.provider.Settings;
import android.view.*;
import android.widget.*;

final class CaptionOverlay {
    private final Context context;private final WindowManager wm;
    private LinearLayout panel;private TextView current,next;private WindowManager.LayoutParams params;
    CaptionOverlay(Context c){context=c;wm=(WindowManager)c.getSystemService(Context.WINDOW_SERVICE);}
    private int dp(int v){return (int)(context.getResources().getDisplayMetrics().density*v+.5f);}
    private TextView label(String s,int size,int color){TextView v=new TextView(context);v.setText(s);v.setTextSize(size);v.setTextColor(color);v.setGravity(Gravity.CENTER);return v;}
    boolean visible(){return panel!=null;}
    void show(Runnable close){
        if(panel!=null||!Settings.canDrawOverlays(context))return;
        LinearLayout root=new LinearLayout(context);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(12),dp(6),dp(12),dp(10));
        GradientDrawable bg=new GradientDrawable();bg.setColor(0xe622302e);bg.setCornerRadius(dp(14));root.setBackground(bg);
        LinearLayout bar=new LinearLayout(context);bar.setGravity(Gravity.CENTER_VERTICAL);
        TextView grip=label("≡  桌面字幕 · 拖动",12,0xffc7ded7);bar.addView(grip,new LinearLayout.LayoutParams(0,dp(32),1));
        TextView x=label("×",22,0xffffffff);bar.addView(x,new LinearLayout.LayoutParams(dp(40),dp(32)));x.setOnClickListener(v->close.run());root.addView(bar);
        current=label("",18,0xffffffff);current.setTypeface(Typeface.DEFAULT,Typeface.BOLD);next=label("",14,0xffa8c5bc);
        root.addView(current);root.addView(next);
        int width=Math.min(dp(480),context.getResources().getDisplayMetrics().widthPixels-dp(24));
        params=new WindowManager.LayoutParams(width,WindowManager.LayoutParams.WRAP_CONTENT,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,PixelFormat.TRANSLUCENT);
        params.gravity=Gravity.TOP|Gravity.START;params.x=dp(12);params.y=dp(150);
        grip.setOnTouchListener(new View.OnTouchListener(){float sx,sy;int ox,oy;public boolean onTouch(View v,MotionEvent e){if(e.getAction()==MotionEvent.ACTION_DOWN){sx=e.getRawX();sy=e.getRawY();ox=params.x;oy=params.y;return true;}if(e.getAction()==MotionEvent.ACTION_MOVE){params.x=Math.max(0,Math.min(context.getResources().getDisplayMetrics().widthPixels-dp(80),ox+(int)(e.getRawX()-sx)));params.y=Math.max(0,Math.min(context.getResources().getDisplayMetrics().heightPixels-dp(90),oy+(int)(e.getRawY()-sy)));try{wm.updateViewLayout(root,params);}catch(Exception ignored){}return true;}return true;}});
        try{wm.addView(root,params);panel=root;}catch(Exception ignored){panel=null;}
    }
    void update(CaptionTimeline.Pair p){if(panel==null)return;current.setText(p.current.isEmpty()?"…":p.current);next.setText(p.next.isEmpty()?"":p.next);}
    void hide(){if(panel!=null){try{wm.removeView(panel);}catch(Exception ignored){}panel=null;}}
}
