package com.listeningmarker.app;
import android.content.*;
import android.graphics.Typeface;
import android.text.*;
import android.text.style.ForegroundColorSpan;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.function.IntConsumer;

final class CaptionReaderView extends LinearLayout {
    private final ScrollView scroll;
    private final TextView passage;
    private CaptionTimeline timeline;
    private ArrayList<CaptionTimeline.Cue> cues=new ArrayList<>();
    private int[] starts=new int[0],ends=new int[0];
    private SpannableString text=new SpannableString("");
    private ForegroundColorSpan emphasis;
    private int active=-2,theme=0,font=22,overlayMode=-1;
    private boolean follow=true;
    private IntConsumer seek;
    private int ink,accent;
    CaptionReaderView(Context c){
        super(c);setOrientation(VERTICAL);
        scroll=new ScrollView(c);scroll.setFillViewport(true);scroll.setVerticalScrollBarEnabled(false);
        passage=new TextView(c);passage.setTextSize(font);passage.setLineSpacing(dp(4),1.18f);passage.setPadding(dp(14),dp(10),dp(14),dp(14));
        passage.setTypeface(Typeface.create("sans-serif",Typeface.NORMAL));
        scroll.addView(passage,new ScrollView.LayoutParams(-1,-2));addView(scroll,new LayoutParams(-1,0,1));
        GestureDetector detector=new GestureDetector(c,new GestureDetector.SimpleOnGestureListener(){
            public boolean onDown(MotionEvent e){return true;}
            public boolean onSingleTapUp(MotionEvent e){int i=cueAt(e);if(i>=0&&seek!=null)seek.accept(cues.get(i).start);return true;}
            public void onLongPress(MotionEvent e){int i=cueAt(e);if(i<0)return;android.content.ClipboardManager cm=(android.content.ClipboardManager)getContext().getSystemService(Context.CLIPBOARD_SERVICE);cm.setPrimaryClip(ClipData.newPlainText("听力原文",cues.get(i).text));Toast.makeText(getContext(),"已复制句子",Toast.LENGTH_SHORT).show();}
        });
        passage.setOnTouchListener((v,e)->detector.onTouchEvent(e));applyTheme();
    }
    private int cueAt(MotionEvent e){if(cues.isEmpty()||passage.getLayout()==null)return -1;int offset=passage.getOffsetForPosition(e.getX(),e.getY());int i=Arrays.binarySearch(starts,offset);if(i<0)i=-i-2;return i>=0&&offset<ends[i]?i:-1;}
    int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    void setSeek(IntConsumer s){seek=s;}
    void setFollow(boolean v){follow=v;if(v)center(active);}
    boolean following(){return follow;}
    void setFont(int n){font=Math.max(13,Math.min(34,n));passage.setTextSize(font);center(active);}
    void cycleTheme(){theme=(theme+1)%3;applyTheme();}
    void setOverlayMode(int mode){overlayMode=mode;applyTheme();}
    private void applyTheme(){
        int bg=theme==1?0xfff5efe4:theme==2?0xfff8faf9:0xff182129;
        ink=theme==1?0xff6e6557:theme==2?0xff66736f:0xffb8c4ce;
        accent=theme==1?0xff285b42:theme==2?0xff17675e:0xffc6f5dc;
        if(overlayMode>=0){bg=0;ink=0xffeeeeee;accent=0xffc6ffcb;}
        setBackgroundColor(bg);passage.setTextColor(ink);
        passage.setShadowLayer(overlayMode>=0?dp(3):0,0,dp(1),0xff000000);
        int old=active;active=-2;highlight(old);
    }
    void update(CaptionTimeline t,int ms){
        if(t!=timeline){timeline=t;cues=t.snapshot();starts=new int[cues.size()];ends=new int[cues.size()];
            StringBuilder b=new StringBuilder();for(int i=0;i<cues.size();i++){if(i>0)b.append(' ');starts[i]=b.length();b.append(cues.get(i).text);ends[i]=b.length();}
            text=new SpannableString(b.length()==0?"请先生成或导入字幕":b.toString());emphasis=null;active=-2;passage.setText(text,TextView.BufferType.SPANNABLE);
        }
        highlight(t.activeIndex(ms));
    }
    private void highlight(int i){
        if(i==active)return;active=i;
        if(passage.getText() instanceof Spannable){Spannable s=(Spannable)passage.getText();if(emphasis!=null)s.removeSpan(emphasis);emphasis=null;if(i>=0&&i<starts.length){emphasis=new ForegroundColorSpan(accent);s.setSpan(emphasis,starts[i],ends[i],Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);}}
        center(i);
    }
    private void center(int i){if(!follow||i<0||i>=starts.length)return;scroll.post(()->{if(!follow||i!=active||i>=starts.length)return;Layout l=passage.getLayout();if(l==null)return;int line=l.getLineForOffset(starts[i]);scroll.scrollTo(0,Math.max(0,l.getLineTop(line)+passage.getTotalPaddingTop()-scroll.getHeight()/3));});}
}
