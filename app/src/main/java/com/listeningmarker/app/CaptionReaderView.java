package com.listeningmarker.app;
import android.content.*;
import android.graphics.Typeface;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.function.IntConsumer;

final class CaptionReaderView extends LinearLayout{
    private final ScrollView scroll;private final LinearLayout lines;
    private final ArrayList<TextView> views=new ArrayList<>();
    private CaptionTimeline timeline;private int active=-2,theme=0,font=22;private boolean follow=true;
    private IntConsumer seek;
    private int transparency=0;
    void setTransparency(int mode){transparency=mode;applyTheme();}
    private int ink,muted,highlight,bg,accent;private int overlayMode=-1;
    void setOverlayMode(int mode){overlayMode=mode;applyTheme();}
    CaptionReaderView(Context c){
        super(c);setOrientation(VERTICAL);
        scroll=new ScrollView(c);scroll.setFillViewport(true);
        lines=new LinearLayout(c);lines.setOrientation(VERTICAL);lines.setPadding(dp(18),dp(12),dp(18),dp(32));scroll.addView(lines);
        addView(scroll,new LayoutParams(-1,0,1));applyTheme();
    }
    int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    void setSeek(IntConsumer s){seek=s;}
    void setFollow(boolean v){follow=v;if(v){int i=active;active=-2;highlight(i);}}
    boolean following(){return follow;}
    void setFont(int n){font=Math.max(13,Math.min(34,n));for(TextView v:views)v.setTextSize(font);}
    void cycleTheme(){theme=(theme+1)%3;applyTheme();}
    private void applyTheme(){
        bg=theme==0?0xff092f80:theme==1?0xfff3ecd9:0xff17191c;
        ink=theme==1?0xff514b3e:0xffe0e8f7;muted=theme==1?0xff807967:0xff9fb4d4;
        highlight=theme==1?0xffd9e4bf:theme==0?0xff2455a2:0xff303d34;accent=theme==1?0xff295b29:0xffc9ffb8;
        setBackgroundColor(transparency==0?bg:transparency==1?(bg & 0x00ffffff)|0x66000000:0);for(int i=0;i<views.size();i++)paint(i,i==active);
    }
    void update(CaptionTimeline t,int ms){
        if(t!=timeline){timeline=t;lines.removeAllViews();views.clear();active=-2;
            for(CaptionTimeline.Cue cue:t.snapshot()){
                TextView v=new TextView(getContext());v.setText(cue.text);v.setTextSize(font);v.setLineSpacing(dp(5),1.12f);v.setPadding(dp(10),dp(9),dp(10),dp(9));v.setTextIsSelectable(false);
                v.setOnClickListener(w->{if(seek!=null)seek.accept(cue.start);});
                v.setOnLongClickListener(w->{android.content.ClipboardManager cm=(android.content.ClipboardManager)getContext().getSystemService(Context.CLIPBOARD_SERVICE);cm.setPrimaryClip(ClipData.newPlainText("听力原文",cue.text));Toast.makeText(getContext(),"已复制句子",Toast.LENGTH_SHORT).show();return true;});
                views.add(v);lines.addView(v);paint(views.size()-1,false);
            }
            if(views.isEmpty()){TextView v=new TextView(getContext());v.setText("请先生成或导入字幕");v.setTextColor(ink);v.setTextSize(18);lines.addView(v);}
        }
        highlight(t.activeIndex(ms));
    }
    private void paint(int i,boolean on){if(i<0||i>=views.size())return;TextView v=views.get(i);v.setTextColor(on?accent:ink);v.setShadowLayer(transparency==0?0:3,0,1,0xff000000);v.setBackgroundColor(on&&transparency==0?highlight:android.graphics.Color.TRANSPARENT);v.setTypeface(Typeface.DEFAULT,Typeface.NORMAL);if(overlayMode>=0)v.setShadowLayer(dp(2),0,dp(1),0xff000000);}
    private void highlight(int i){if(i==active)return;paint(active,false);active=i;paint(i,true);if(follow&&i>=0&&i<views.size()){TextView v=views.get(i);scroll.post(()->{if(follow&&active==i)scroll.scrollTo(0,Math.max(0,v.getTop()-(scroll.getHeight()-v.getHeight())/2));});}}
}
