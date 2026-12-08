package com.listeningmarker.app;

import android.app.*;
import android.os.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.media.*;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.util.*;

public class MainActivity extends Activity {
    private final int BG=0xfff2f5f5, WHITE=0xffffffff, INK=0xff172e2c, MUTED=0xff647873, GREEN=0xff17675e, PALE=0xffe4f1ed, GOLD=0xffb87822;
    private TextView currentCaption,nextCaption;private int captionQuality=1;private int exportQuality=0;private boolean preferMirror=true,generateAfterModel=true;private String pendingCaptionTrack="";
    private OfflineWhisper offlineJob; private boolean offlineBusy=false; private android.net.Uri modelImportUri;
    private final ArrayList<Track> tracks=new ArrayList<>();
    private final Handler handler=new Handler(Looper.getMainLooper());
    private Track current; private PlaybackService playback; private boolean bound;
    private final ServiceConnection connection=new ServiceConnection(){
        public void onServiceConnected(ComponentName name,IBinder binder){
            playback=((PlaybackService.LocalBinder)binder).service();
            if(current!=null){playback.load(current.id,current.name,current.pos);speed=playback.speed();speedButton.setText(speed+"×");}
            refreshPosition();
        }
        public void onServiceDisconnected(ComponentName name){playback=null;ready=false;refreshPosition();}
    }; private boolean ready=false, dragging=false, importing=false; private float speed=1f;
    private TextView filename, question, elapsed, total, count, play, speedButton, libraryButton, addButton, hint;
    private SeekBar seek; private MarkRail rail; private LinearLayout markRows; private String selected=""; private int duration=0; private long lastSave=0;
    private final Runnable tick=new Runnable(){public void run(){refreshPosition(); handler.postDelayed(this,180);}};
    private static class Mark {int ms; String label; Mark(int ms,String label){this.ms=ms;this.label=label;}}
    private static class Track {String id,name; int pos; ArrayList<Mark> marks=new ArrayList<>(); Track(String i,String n){id=i;name=n;}}
    @Override public void onCreate(Bundle state){super.onCreate(state);load();build(); Track t=null;for(Track x:tracks)if(x.id.equals(selected))t=x;if(t==null&&!tracks.isEmpty())t=tracks.get(0);if(t!=null)openTrack(t);bound=bindService(new Intent(this,PlaybackService.class),connection,Context.BIND_AUTO_CREATE);handler.post(tick);}
    private int dp(float n){return (int)(n*getResources().getDisplayMetrics().density+.5f);}
    private GradientDrawable bg(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    private LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private LinearLayout row(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    private TextView text(String s,int size,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return t;}
    private TextView button(String s,int color,int fill,Runnable action){TextView t=text(s,14,color,true);t.setGravity(Gravity.CENTER);t.setPadding(dp(7),dp(10),dp(7),dp(10));t.setMinHeight(dp(46));t.setBackground(bg(fill,12));t.setOnClickListener(v->action.run());t.setClickable(true);return t;}
    private void space(LinearLayout parent,int h){View v=new View(this);parent.addView(v,new LinearLayout.LayoutParams(1,dp(h)));}
    private void fill(LinearLayout parent,View v,int weight){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,weight);p.setMargins(dp(3),0,dp(3),0);parent.addView(v,p);}
    private LinearLayout panel(){LinearLayout p=column();p.setPadding(dp(16),dp(15),dp(16),dp(15));p.setBackground(bg(WHITE,18));return p;}
    private void build(){
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setBackgroundColor(BG);LinearLayout root=column();root.setPadding(dp(16),dp(20),dp(16),dp(24));scroll.addView(root);setContentView(scroll);
        LinearLayout header=row();TextView brand=text("听力题标",28,INK,true);header.addView(brand,new LinearLayout.LayoutParams(0,-2,1));header.addView(button("模型管理",GREEN,PALE,this::modelManager));root.addView(header);root.addView(text("LISTENING STUDIO  /  V2.8",11,MUTED,true));space(root,16);
        LinearLayout top=row();libraryButton=button("音频库 ("+tracks.size()+")",GREEN,PALE,this::showLibrary);fill(top,libraryButton,1);fill(top,button("＋ 导入音频",WHITE,GREEN,this::importAudio),1);root.addView(top);space(root,14);
        LinearLayout card=panel();card.addView(text("正在播放",11,MUTED,true));space(card,6);filename=text("尚未导入音频",18,INK,true);card.addView(filename);space(card,12);
        question=text("等待播放",26,GREEN,true);card.addView(question);hint=text("播放时点击下方按钮，在当前时间添加题号",12,MUTED,false);card.addView(hint);space(card,10);LinearLayout captionPanel=column();captionPanel.setBackground(bg(0xff173d37,16));captionPanel.setPadding(dp(12),dp(12),dp(12),dp(12));captionPanel.addView(text("CURRENT  ·  当前句",11,0xffa7d4c6,true));currentCaption=text("尚未生成字幕",22,WHITE,true);currentCaption.setLineSpacing(dp(3),1.08f);captionPanel.addView(currentCaption);space(captionPanel,8);captionPanel.addView(text("NEXT  ·  下一句",11,0xffa7d4c6,true));nextCaption=text("",16,0xffc6ded6,false);nextCaption.setLineSpacing(dp(2),1.05f);captionPanel.addView(nextCaption);space(captionPanel,10);LinearLayout captionButtons=row();fill(captionButtons,button("生成/校对",WHITE,GREEN,this::captionMenu),1);fill(captionButtons,button("桌面字幕",GREEN,WHITE,this::overlayMenu),1);fill(captionButtons,button("全文/锁屏",GREEN,WHITE,this::openCaptionScreen),1);captionPanel.addView(captionButtons);card.addView(captionPanel);space(card,10);
        rail=new MarkRail();card.addView(rail,new LinearLayout.LayoutParams(-1,dp(34)));
        seek=new SeekBar(this);seek.setMax(1000);seek.setProgressTintList(ColorStateList.valueOf(GREEN));seek.setThumbTintList(ColorStateList.valueOf(GREEN));card.addView(seek);seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onStartTrackingTouch(SeekBar s){dragging=true;}public void onStopTrackingTouch(SeekBar s){dragging=false;if(ready)jump((int)((long)s.getProgress()*duration/1000));}public void onProgressChanged(SeekBar s,int p,boolean user){if(user&&ready)elapsed.setText(time((int)((long)p*duration/1000)));}});
        LinearLayout times=row();elapsed=text("00:00",13,MUTED,false);total=text("00:00",13,MUTED,false);times.addView(elapsed,new LinearLayout.LayoutParams(0,-2,1));times.addView(total);card.addView(times);space(card,12);
        LinearLayout controls=row();fill(controls,button("上一题",GREEN,PALE,()->step(-1)),1);play=button("▶ 播放",WHITE,GREEN,this::toggle);fill(controls,play,2);fill(controls,button("下一题",GREEN,PALE,()->step(1)),1);card.addView(controls);space(card,8);
        LinearLayout extras=row();fill(extras,button("−5 秒",GREEN,PALE,()->jump(pos()-5000)),1);speedButton=button("1.0×",GREEN,PALE,this::chooseSpeed);fill(extras,speedButton,1);fill(extras,button("＋5 秒",GREEN,PALE,()->jump(pos()+5000)),1);card.addView(extras);space(card,12);
        root.addView(card);space(root,12);LinearLayout tools=panel();tools.addView(text("智能分题",19,INK,true));tools.addView(text("定位 Section A / B / C 与 25 道题",12,MUTED,false));space(tools,10);addButton=button("＋ 标记当前为第 1 题",WHITE,GREEN,this::addMark);tools.addView(addButton,new LinearLayout.LayoutParams(-1,dp(55)));space(tools,8);LinearLayout sectionControls=row();for(int i=0;i<3;i++){final int index=i;fill(sectionControls,button("Section "+(char)('A'+i),GREEN,PALE,()->sectionAction(index)),1);}tools.addView(sectionControls);space(tools,8);tools.addView(button("⚡ 四级极速分题（无需模型）",WHITE,GREEN,()->{if(!ready||current==null){toast("请先导入音频");return;}new AlertDialog.Builder(this).setTitle("四级极速分题").setMessage("检测真实答题停顿，校验 25 题与 8 组材料结构，并尝试定位 Section A/B/C 开头。不需要下载模型。时间为停顿推定，导入前请试听核对。").setPositiveButton("开始",(d,w)->startOffline(true)).setNegativeButton("取消",null).show();}));space(tools,8);tools.addView(button("Whisper 语音识别（较慢）",GREEN,PALE,this::offlineMenu));space(tools,8);tools.addView(button("手动导入 AI 识别结果",GREEN,PALE,this::aiMarkers));root.addView(tools);space(root,16);
        LinearLayout markers=panel();LinearLayout heading=row();heading.addView(text("分区与题号目录",19,INK,true),new LinearLayout.LayoutParams(0,-2,1));count=text("0 个标记",12,MUTED,false);heading.addView(count);markers.addView(heading);space(markers,8);markRows=column();markers.addView(markRows);root.addView(markers);space(root,12);root.addView(text("点击题号直接跳转，长按或点击 ⋯ 修改标记。所有音频和题号保存在本机。",12,MUTED,false));renderMarks();}
    private void captionMenu(){
        if(offlineBusy){toast("已有离线任务运行");return;}
        if(!ready||current==null){toast("请先导入音频");return;}
        new AlertDialog.Builder(this).setTitle("英文字幕").setItems(new String[]{"高精度生成/重新扫描 · Medium English（539 MB）","最高精度生成/重新扫描 · Large V3（1.08 GB，较慢）","快速生成 · Small English（约190 MB）","快速生成 · Base English（约60 MB）","扫描听力原文照片校对字幕","粘贴听力原文校对字幕","导入已有 SRT 字幕","清除当前音频字幕"},(d,w)->{
            if(w<4){captionQuality=new int[]{2,3,1,0}[w];captionPrepare();}
            else if(w==4){if(playback==null||playback.captionCount()==0){toast("请先生成或导入带时间戳字幕");return;}pendingCaptionTrack=current.id;Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType("image/*");i.addCategory(Intent.CATEGORY_OPENABLE);i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);startActivityForResult(i,46);}
            else if(w==5){if(playback==null||playback.captionCount()==0){toast("请先生成或导入带时间戳字幕");return;}referenceEditor(current.id,"");}
            else if(w==6){pendingCaptionTrack=current.id;Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType("*/*");i.addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(i,44);}
            else new AlertDialog.Builder(this).setTitle("清除字幕？").setMessage("只清除字幕，音频和题号不受影响。").setPositiveButton("清除",(a,b)->{new android.util.AtomicFile(CaptionTimeline.file(this,current.id)).delete();if(playback!=null)playback.reloadCaptions();refreshPosition();}).setNegativeButton("取消",null).show();
        }).show();
    }
    private String modelStatus(int q){
        if(OfflineWhisper.hasModel(this,q))return "已安装";
        long n=OfflineWhisper.partial(this,q);
        return n>0?String.format(Locale.US,"已下载 %.1f MB，可继续",n/1_000_000.0):"未安装";
    }
    private void modelManager(){
        if(offlineBusy){toast("上一个任务仍在运行或清理，请稍后再试");return;}
        String[] labels=new String[4];String[] names={"Base English · 60 MB","Small English · 190 MB","Medium English · 539 MB","Large V3 · 1.08 GB"};
        for(int i=0;i<4;i++)labels[i]=names[i]+"\n"+modelStatus(i);
        new AlertDialog.Builder(this).setTitle("离线模型管理").setItems(labels,(d,w)->{captionQuality=w;generateAfterModel=false;modelOptions();}).setNeutralButton("导入已有模型",(d,w)->{generateAfterModel=false;pickModel();}).setNegativeButton("关闭",null).show();
    }
    private void pickModel(){Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType("*/*");i.addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(i,45);}
    private void captionPrepare(){
        generateAfterModel=true;
        if(OfflineWhisper.hasModel(this,captionQuality)){startCaptionTranscription();return;}
        modelOptions();
    }
    private void openModelBrowser(boolean mirror){try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(OfflineWhisper.modelLink(captionQuality,mirror))));}catch(Exception e){toast("无法打开浏览器");}}
    private void modelOptions(){
        int q=captionQuality;
        new AlertDialog.Builder(this).setTitle(OfflineWhisper.name(q)+"\n"+modelStatus(q))
            .setItems(new String[]{"镜像优先 · 下载/继续","官方优先 · 下载/继续","浏览器下载（镜像）","浏览器下载（官方）","从本地导入（自动判断型号）","备份已安装模型到公共文件夹"},(d,w)->{if(w==0||w==1){preferMirror=w==0;prepareCaptionModel(null);}else if(w==2||w==3)openModelBrowser(w==2);else if(w==4)pickModel();else{if(!OfflineWhisper.hasModel(this,q)){toast("该模型尚未安装");return;}exportQuality=q;Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("application/octet-stream");i.putExtra(Intent.EXTRA_TITLE,OfflineWhisper.name(q));startActivityForResult(i,47);}}).setNegativeButton("关闭",null).show();
    }
    private void exportModel(Uri uri){
        if(offlineBusy)return;final File src=new File(getFilesDir(),OfflineWhisper.name(exportQuality));
        final java.util.concurrent.atomic.AtomicBoolean stop=new java.util.concurrent.atomic.AtomicBoolean(false);
        ProgressDialog d=new ProgressDialog(this);d.setTitle("备份模型");d.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);d.setMax(100);d.setCancelable(true);d.setCanceledOnTouchOutside(false);d.setOnCancelListener(x->stop.set(true));d.setButton(DialogInterface.BUTTON_NEGATIVE,"取消",(a,b)->stop.set(true));d.show();
        offlineBusy=true;
        new Thread(()->{String err=null;try(InputStream in=new FileInputStream(src);OutputStream out=getContentResolver().openOutputStream(uri,"wt")){if(out==null)throw new IOException("无法写入目标文件");byte[] buffer=new byte[512*1024];long total=0,last=0;while(!stop.get()){int n=in.read(buffer);if(n<0)break;out.write(buffer,0,n);total+=n;long now=SystemClock.elapsedRealtime();if(now-last>=500){last=now;final int progress=(int)(total*100/Math.max(1,src.length()));runOnUiThread(()->{if(d.isShowing())d.setProgress(progress);});}}if(stop.get())throw new IOException("备份已取消，目标文件可能不完整");}catch(Exception e){err=e.getMessage();}
            final String msg=err;runOnUiThread(()->{offlineBusy=false;if(isDestroyed()||isFinishing())return;d.dismiss();toast(msg==null?"备份完成，以后可以直接导入":msg);});}).start();
    }
    private void prepareCaptionModel(Uri uri){
        if(offlineBusy)return;final int quality=captionQuality;final boolean autoStart=generateAfterModel,mirror=preferMirror;
        try{
            OfflineWhisper job=new OfflineWhisper(this,quality);offlineJob=job;offlineBusy=true;ProgressDialog d=offlineProgress(uri==null?"下载离线模型":"导入离线模型",job);
            if(uri==null)d.getButton(DialogInterface.BUTTON_NEGATIVE).setText("暂停");
            new Thread(()->{String error=null;int actual=quality;try{OfflineWhisper.Progress p=(phase,n)->runOnUiThread(()->{if(d.isShowing()&&!job.isCancelled()){d.setMessage(phase);d.setProgress(n);}});if(uri==null)job.download(p,mirror);else try(InputStream in=getContentResolver().openInputStream(uri)){if(in==null)throw new IOException("无法读取模型");actual=job.importAnyModel(in,p);}}catch(Throwable e){error=e.getMessage()==null?e.toString():e.getMessage();}
                final String msg=error;final int imported=actual;runOnUiThread(()->{offlineBusy=false;offlineJob=null;if(isFinishing()||isDestroyed())return;d.dismiss();if(job.isCancelled()){toast("后台任务已停止");return;}if(msg==null){captionQuality=imported;toast("已准备 "+OfflineWhisper.name(imported));new AlertDialog.Builder(this).setTitle("模型安装成功").setMessage(OfflineWhisper.name(imported)+"\n文件校验已通过。模型尚未加载到内存；识别与下载分开执行，避免下载完成后突然进入重计算。").setPositiveButton(autoStart&&ready&&current!=null?"生成字幕":"完成",(a,b)->{if(autoStart&&ready&&current!=null)startCaptionTranscription();}).setNeutralButton("模型管理",(a,b)->modelManager()).show();}else new AlertDialog.Builder(this).setTitle("模型准备未完成").setMessage(msg+(uri==null?"\n已下载分片将保留（如果文件校验失败则清除）。":"\n请确认文件为支持的 GGML 量化模型。")).setPositiveButton("继续/重试",(a,b)->modelOptions()).setNeutralButton("导入已有文件",(a,b)->pickModel()).setNegativeButton("关闭",null).show();});}).start();
        }catch(Throwable e){offlineBusy=false;offlineJob=null;toast("无法启动模型准备："+e.getMessage());}
    }
    private void scanReference(Intent data){
        final String target=pendingCaptionTrack;ArrayList<Uri> images=new ArrayList<>();
        if(data.getClipData()!=null){for(int i=0;i<data.getClipData().getItemCount()&&i<20;i++)images.add(data.getClipData().getItemAt(i).getUri());}
        else if(data.getData()!=null)images.add(data.getData());if(images.isEmpty())return;
        ProgressDialog dialog=new ProgressDialog(this);dialog.setMessage("正在离线扫描英文原文照片…");dialog.setCancelable(false);dialog.show();offlineBusy=true;
        new Thread(()->{StringBuilder result=new StringBuilder();String error=null;com.google.mlkit.vision.text.TextRecognizer recognizer=null;
            try{recognizer=com.google.mlkit.vision.text.TextRecognition.getClient(com.google.mlkit.vision.text.latin.TextRecognizerOptions.DEFAULT_OPTIONS);
                for(Uri uri:images){com.google.mlkit.vision.common.InputImage img=com.google.mlkit.vision.common.InputImage.fromFilePath(this,uri);
                    com.google.mlkit.vision.text.Text text=com.google.android.gms.tasks.Tasks.await(recognizer.process(img),60,java.util.concurrent.TimeUnit.SECONDS);result.append(text.getText()).append("\n\n");}
            }catch(Exception e){error=e.toString();}finally{if(recognizer!=null)recognizer.close();}
            final String msg=error,ocr=result.toString();runOnUiThread(()->{offlineBusy=false;if(isFinishing()||isDestroyed())return;dialog.dismiss();if(msg!=null)toast("扫描失败："+msg);else referenceEditor(target,ocr);});
        }).start();
    }
    private void referenceEditor(String target,String value){
        if(current==null||!current.id.equals(target))return;
        EditText input=new EditText(this);input.setText(value);input.setHint("粘贴英文听力原文，不要包含题目选项");input.setMinLines(5);input.setMaxLines(14);input.setGravity(Gravity.TOP);input.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        new AlertDialog.Builder(this).setTitle("核对扫描原文").setMessage("请先检查 OCR 拼写、页序和原文是否对应此音频。只用有充分匹配依据的文字提出修正，不改变字幕时间戳。")
            .setView(input).setPositiveButton("扫描比对",(d,w)->compareReference(target,input.getText().toString())).setNegativeButton("取消",null).show();
    }
    private void compareReference(String target,String reference){
        if(offlineBusy||current==null||!current.id.equals(target))return;
        CaptionTimeline old=CaptionTimeline.load(this,target);ArrayList<CaptionTimeline.Cue> cues=old.snapshot();
        ArrayList<String> lines=new ArrayList<>();for(CaptionTimeline.Cue cue:cues)lines.add(cue.text);
        if(reference.trim().isEmpty()||lines.isEmpty()){toast("需要原文及已有字幕");return;}
        offlineBusy=true;ProgressDialog dialog=new ProgressDialog(this);dialog.setMessage("按原文顺序扫描字幕差异…");dialog.setCancelable(false);dialog.show();
        new Thread(()->{ArrayList<ReferenceMatch.Proposal> result=null;String error=null;try{result=ReferenceMatch.compare(lines,reference);}catch(Exception e){error=e.toString();}
            final ArrayList<ReferenceMatch.Proposal> proposals=result;final String msg=error;
            runOnUiThread(()->{offlineBusy=false;if(isFinishing()||isDestroyed())return;dialog.dismiss();if(msg!=null){toast(msg);return;}if(current==null||!current.id.equals(target))return;
                if(proposals.isEmpty()){new AlertDialog.Builder(this).setTitle("没有可靠的修正候选").setMessage("可能字幕已匹配，也可能原文不完整或无法唯一定位。未修改任何字幕。").setPositiveButton("关闭",null).show();return;}
                String[] labels=new String[proposals.size()];boolean[] selected=new boolean[labels.length];
                for(int i=0;i<labels.length;i++){ReferenceMatch.Proposal p=proposals.get(i);labels[i]=time(cues.get(p.index).start)+"\n原："+cues.get(p.index).text+"\n建议："+p.text;}
                new AlertDialog.Builder(this).setTitle("发现 "+labels.length+" 处候选修正（请勾选确认）").setMultiChoiceItems(labels,selected,(d,i,checked)->selected[i]=checked)
                    .setPositiveButton("保存勾选项",(d,w)->{if(current==null||!current.id.equals(target))return;int n=0;for(int i=0;i<selected.length;i++)if(selected[i]){ReferenceMatch.Proposal p=proposals.get(i);CaptionTimeline.Cue oldCue=cues.get(p.index);cues.set(p.index,new CaptionTimeline.Cue(oldCue.start,oldCue.end,p.text));n++;}if(n==0)return;try{new CaptionTimeline(cues).save(this,target);if(playback!=null)playback.reloadCaptions();toast("已修正 "+n+" 条字幕");}catch(Exception e){toast("保存失败："+e.getMessage());}}).setNegativeButton("取消",null).show();
            });}).start();
    }
    private String pendingDraft="",pendingDraftTrack="";
    private void startCaptionTranscription(){
        if(offlineBusy||!ready||current==null)return;
        new AlertDialog.Builder(this).setTitle("字幕识别 · 选择运行模式").setMessage("稳定模式减少重复推理和内存负担，建议优先使用 Small 或 Medium。精细模式增加搜索计算，Large 仍可能很慢。识别在独立进程运行，可立即停止，保留旧字幕。")
            .setPositiveButton("稳定模式（推荐）",(d,w)->launchCaptionWorker(false))
            .setNeutralButton("精细模式",(d,w)->launchCaptionWorker(true)).setNegativeButton("取消",null).show();
    }
    private void launchCaptionWorker(boolean accurate){
        if(offlineBusy||current==null||!ready)return;
        if(!OfflineWhisper.hasModel(this,captionQuality)){captionPrepare();return;}
        if(playing()&&playback!=null)playback.pause();
        pendingDraftTrack=current.id;pendingDraft=current.id+".draft."+UUID.randomUUID().toString();
        offlineBusy=true;
        try{startActivityForResult(new Intent(this,CaptionWorkerActivity.class).putExtra("track",pendingDraftTrack).putExtra("draft",pendingDraft).putExtra("quality",captionQuality).putExtra("accurate",accurate),48);}
        catch(Exception e){offlineBusy=false;toast("无法启动识别："+e.getMessage());}
    }
    private void receiveCaptionWorker(int result,Intent data){
        offlineBusy=false;
        String draft=pendingDraft,track=pendingDraftTrack;pendingDraft="";pendingDraftTrack="";
        if(data!=null&&draft.isEmpty()){draft=data.getStringExtra("draft");track=data.getStringExtra("track");}
        if(draft==null||!draft.matches("[a-fA-F0-9-]{36}\\.draft\\.[a-fA-F0-9-]{36}"))return;
        try{
            if(result==RESULT_OK&&current!=null&&current.id.equals(track)){
                CaptionTimeline t=CaptionTimeline.load(this,draft);
                if(t.size()>0){reviewRescan(current,t);return;}
            }
            String msg=data==null?null:data.getStringExtra("error");
            new AlertDialog.Builder(this).setTitle("字幕识别未完成").setMessage((msg==null?"识别进程已退出，可能是内存不足或系统终止。":msg)+"\n已下载模型、音频及原字幕保留。可选择 Small 或 Medium 稳定模式再试。").setPositiveButton("关闭",null).show();
        }finally{new android.util.AtomicFile(CaptionTimeline.file(this,draft)).delete();}
    }
    private void reviewRescan(Track target,CaptionTimeline fresh){
        CaptionTimeline old=CaptionTimeline.load(this,target.id);
        StringBuilder report=new StringBuilder("新识别 "+fresh.size()+" 条字幕。");
        if(old.size()>0){
            report.append("\n旧字幕 "+old.size()+" 条。按时间段对照，下列差异可能来自文字或断句变化，不等于确定的错误。\n");
            int different=0,shown=0;
            for(CaptionTimeline.Cue cue:fresh.snapshot()){
                String prior=old.at(cue.start+(cue.end-cue.start)/2).current;
                ArrayList<ReferenceMatch.Word> a=ReferenceMatch.words(prior),b=ReferenceMatch.words(cue.text);
                int denom=Math.max(a.size(),b.size());
                if(denom>0&&ReferenceMatch.distance(a,b)>denom*0.2){different++;if(shown++<20)report.append("\n").append(time(cue.start)).append("\n旧：").append(prior.isEmpty()?"（无对应字幕）":prior).append("\n新：").append(cue.text).append("\n");}
            }
            report.append("\n发现 ").append(different).append(" 条差异候选。最多展示前20条，保存前请核对。");
        }else report.append("\n请确认生成结果，时间和文字均可能存在误差。");
        new AlertDialog.Builder(this).setTitle("字幕扫描结果").setMessage(report.toString()).setPositiveButton(old.size()>0?"使用新字幕":"保存字幕",(d,w)->{if(current!=target)return;try{fresh.save(this,target.id);if(playback!=null)playback.reloadCaptions();refreshPosition();toast("已保存 "+fresh.size()+" 条字幕");}catch(Exception e){toast("保存失败："+e.getMessage());}}).setNegativeButton(old.size()>0?"保留旧字幕":"取消",null).show();
    }
    private void importCaptions(Uri uri){
        if(current==null||!current.id.equals(pendingCaptionTrack)){toast("音频已切换，请重新导入字幕");return;}
        try(InputStream in=getContentResolver().openInputStream(uri)){if(in==null)throw new IOException("无法读取文件");CaptionTimeline t=CaptionTimeline.readSrt(in,duration);t.save(this,current.id);if(playback!=null)playback.reloadCaptions();refreshPosition();toast("已导入 "+t.size()+" 条字幕");}
        catch(Exception e){toast("导入字幕失败："+e.getMessage());}
    }
    private void overlayMenu(){
        if(playback==null||playback.captionCount()==0){toast("请先生成或导入字幕");return;}
        if(!android.provider.Settings.canDrawOverlays(this)){new AlertDialog.Builder(this).setTitle("允许桌面悬浮字幕").setMessage("需要允许听力题标显示在其他应用上层。授权后返回并再次点击桌面字幕。").setPositiveButton("去授权",(d,w)->{try{startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+getPackageName())));}catch(Exception e){toast("请在系统设置中手动允许悬浮窗");}}).setNegativeButton("取消",null).show();return;}
        boolean on=getSharedPreferences("caption_settings",MODE_PRIVATE).getBoolean("overlay",false);
        playback.setOverlay(!on);toast(on?"桌面字幕已关闭":"桌面字幕已开启，播放时显示；可拖动或关闭");
    }
    private void openCaptionScreen(){if(playback==null||playback.captionCount()==0){toast("请先生成或导入字幕");return;}startActivity(new Intent(this,CaptionScreenActivity.class));}
    private void updateCaptionViews(){
        if(currentCaption==null)return;
        if(playback==null||playback.captionCount()==0){currentCaption.setText("尚未生成字幕");nextCaption.setText("");return;}
        CaptionTimeline.Pair p=playback.captionPair();currentCaption.setText(p.current.isEmpty()?"…":p.current);nextCaption.setText(p.next.isEmpty()?"":p.next);
    }
    private void offlineMenu(){
        if(offlineBusy){toast("已有离线任务正在运行");return;}
        try{
            if(!OfflineWhisper.hasModel(this)){
                new AlertDialog.Builder(this).setTitle("首次准备英语识别模型")
                    .setMessage("Whisper Base English 量化模型约 60 MB。只下载模型，音频始终留在本机。下载一次后可完全离线使用。\n若下载失败，可手动下载 ggml-base.en-q5_1.bin 后选择导入。")
                    .setPositiveButton("下载模型",(d,w)->{captionQuality=0;generateAfterModel=false;modelOptions();})
                    .setNeutralButton("导入模型文件",(d,w)->{captionQuality=0;generateAfterModel=false;pickModel();})
                    .setNegativeButton("取消",null).show();return;
            }
            if(!ready||current==null){toast("请先导入音频");return;}
            new AlertDialog.Builder(this).setTitle("离线识别题号")
                .setMessage("使用手机 CPU 识别当前音频，长音频可能耗时并发热。请保持 App 在前台。\n仅提取明确的 Question + 题号，范围提示不算独立题。结果可能漏题或有时间偏差，需要试听核对。")
                .setPositiveButton("开始识别",(d,w)->startOffline(false)).setNegativeButton("取消",null).show();
        }catch(Throwable e){toast("离线识别组件无法加载："+e.getClass().getSimpleName());}
    }
    private ProgressDialog offlineProgress(String title,OfflineWhisper job){
        ProgressDialog d=new ProgressDialog(this);d.setTitle(title);d.setMessage("正在准备");d.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);d.setMax(100);d.setCancelable(true);d.setCanceledOnTouchOutside(false);
        Runnable stop=()->{if(job.isCancelled())return;job.requestCancel();d.dismiss();getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);toast("已请求停止，界面可继续使用。后台清理结束后可开始新识别。");};
        d.setOnCancelListener(x->stop.run());d.setButton(DialogInterface.BUTTON_NEGATIVE,"取消",(a,b)->stop.run());d.show();
        d.getButton(DialogInterface.BUTTON_NEGATIVE).setOnClickListener(v->stop.run());
        final long began=SystemClock.elapsedRealtime();
        Runnable timer=new Runnable(){public void run(){if(!d.isShowing()||job.isCancelled()||isDestroyed())return;long sec=(SystemClock.elapsedRealtime()-began)/1000;d.setTitle(title+" · "+(sec/60)+":"+String.format(Locale.US,"%02d",sec%60));handler.postDelayed(this,1000);}};
        handler.postDelayed(timer,1000);return d;
    }
    private void prepareModel(Uri uri){
        if(offlineBusy)return;
        try{
            OfflineWhisper job=new OfflineWhisper(this);offlineJob=job;offlineBusy=true;ProgressDialog d=offlineProgress("准备 Whisper 模型",job);
            new Thread(()->{String error=null;try{OfflineWhisper.Progress p=(phase,n)->runOnUiThread(()->{if(d.isShowing()&&!job.isCancelled()){d.setMessage(phase);d.setProgress(n);}});if(uri==null)job.download(p);else try(InputStream in=getContentResolver().openInputStream(uri)){if(in==null)throw new IOException("无法读取模型");job.importModel(in,p);}}catch(Throwable e){error=e.getMessage()==null?e.toString():e.getMessage();}
                final String msg=error;runOnUiThread(()->{offlineBusy=false;offlineJob=null;if(isFinishing()||isDestroyed())return;d.dismiss();if(job.isCancelled()){toast("后台任务已停止");return;}if(msg==null){new AlertDialog.Builder(this).setTitle("模型已准备好").setMessage("以后无需联网。现在可以自动识别音频题号。").setPositiveButton("继续",(a,b)->offlineMenu()).setNegativeButton("关闭",null).show();}else new AlertDialog.Builder(this).setTitle("模型准备未完成").setMessage(msg+"\n可重试或手动下载指定模型：\nhttps://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-base.en-q5_1.bin").setPositiveButton("关闭",null).show();});}).start();
        }catch(Throwable e){offlineBusy=false;offlineJob=null;toast("无法启动模型准备");}
    }
    private String sectionLabel(int i){return "Section "+(char)('A'+i);}
    private String candidateLabel(int q){return q<0?sectionLabel(-q-1):"第 "+q+" 题";}
    private void sectionAction(int i){
        if(!ready||current==null){toast("请先导入音频");return;}
        String label=sectionLabel(i);Mark found=null;
        for(Mark mark:current.marks)if(label.equals(mark.label)){found=mark;break;}
        if(found!=null){final Mark existing=found;
            new AlertDialog.Builder(this).setTitle(label+" · "+time(found.ms)).setItems(new String[]{"跳到分区开头","将分区开头改为当前播放时间","编辑时间"},(d,w)->{if(w==0)jump(existing.ms);else if(w==1){existing.ms=pos();sort();save();renderMarks();refreshPosition();}else editMark(existing);}).show();
        }else new AlertDialog.Builder(this).setTitle("标记 "+label).setMessage("还没有该分区的起点。在听到 Section "+(char)('A'+i)+" 时，可将当前播放位置设为分区开头。").setPositiveButton("标记当前时间",(d,w)->{current.marks.add(new Mark(pos(),label));sort();save();renderMarks();refreshPosition();}).setNegativeButton("取消",null).show();
    }
    private void startOffline(boolean fast){
        if(offlineBusy||current==null||!ready)return;
        final Track target=current;final int max=duration;
        if(playing()&&playback!=null)playback.pause();
        OfflineWhisper job=new OfflineWhisper(this);offlineJob=job;offlineBusy=true;getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);ProgressDialog d=offlineProgress(fast?"四级极速分题":"Whisper 语音识别",job);
        new Thread(()->{ArrayList<OfflineWhisper.Candidate> results=null;String error=null;
            try{File audio=new File(getFilesDir(),target.id+".audio");OfflineWhisper.Progress progress=(phase,n)->runOnUiThread(()->{if(d.isShowing()&&!job.isCancelled()){d.setMessage(phase);d.setProgress(n);}});results=fast?job.recognizeCet4(audio,progress):job.recognize(audio,progress);}catch(Throwable e){error=e.getMessage()==null?e.toString():e.getMessage();}
            final ArrayList<OfflineWhisper.Candidate> list=results;final String msg=error;
            runOnUiThread(()->{offlineBusy=false;offlineJob=null;if(isFinishing()||isDestroyed())return;getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);d.dismiss();if(job.isCancelled()){toast("后台任务已停止");return;}
                if(msg!=null){new AlertDialog.Builder(this).setTitle("识别未完成").setMessage(msg).setPositiveButton("关闭",null).show();return;}
                if(current!=target||!ready)return;ArrayList<Mark> incoming=new ArrayList<>();StringBuilder preview=new StringBuilder();HashSet<Integer> usedTimes=new HashSet<>();
                if(list!=null)for(OfflineWhisper.Candidate c:list){if(c.ms<0||c.ms>=max)continue;String label=candidateLabel(c.question);if(c.question>0&&!usedTimes.add(c.ms))continue;incoming.add(new Mark(c.ms,label));preview.append(label).append("  ").append(time(c.ms)).append("\n").append(c.evidence).append("\n\n");}for(int i=0;i<3;i++){String label=sectionLabel(i);boolean found=false;for(Mark mark:incoming)if(label.equals(mark.label))found=true;if(!found)preview.append(label).append("：未确定，请手动定位\n");}
                if(incoming.isEmpty()){new AlertDialog.Builder(this).setTitle("未找到可靠题号").setMessage(fast?"未发现完整且符合四级结构的 25 段答题停顿，或首题位置无法可靠推定。没有生成猜测标记。可使用 Whisper 或手动标记。":"模型未识别到足够可靠的 Question + 题号。建议尝试四级极速分题。").setPositiveButton("关闭",null).show();return;}
                new AlertDialog.Builder(this).setTitle("识别到 "+incoming.size()+" 个候选标记").setMessage(preview+(fast?"\n时间由真实停顿推定，不是语音转录结果。组首题尤其需要核对。":"\n时间为模型估计值，可能漏题。")+"合并会保留已有标记。").setPositiveButton("合并标记",(a,b)->applyAI(target,incoming,false)).setNegativeButton("取消",null).show();
            });}).start();
    }
    private String aiPrompt(){return "请分析我上传的英语听力音频（文件名："+current.name+"，时长："+time(duration)+"）。只根据实际可读取的音频或带时间戳的转录识别题号。记录每个明确读出的题号及其播报起始时间；若多题共用材料，单独记录各题问题的起始时间，不要把 Questions 8 to 11 等范围提示误当成四个独立题号。不要凭常见考试结构编造时间；无法确定的题省略。若无法读取音频，请明确告诉我，不要猜测。请只返回 JSON 数组，格式为 [{\"question\":1,\"time_ms\":35000},{\"question\":2,\"time_ms\":108000}]。示例数字仅示范格式，不是真实识别结果。";}
    private void aiMarkers(){
        if(!ready||current==null){toast("请先导入音频");return;}
        new AlertDialog.Builder(this).setTitle("AI 分题").setMessage("1. 复制识别指令。\n2. 在支持音频识别的 AI 中上传原音频并发送指令。\n3. 复制返回的 JSON，在此导入。\n\n此入口用于外部 AI；本机离线识别请使用单独的自动识别按钮。识别结果需核对。")
            .setPositiveButton("粘贴识别结果",(d,w)->pasteMarkers())
            .setNeutralButton("复制识别指令",(d,w)->{android.content.ClipboardManager c=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);c.setPrimaryClip(ClipData.newPlainText("AI 分题指令",aiPrompt()));toast("指令已复制，请上传原音频");})
            .setNegativeButton("取消",null).show();
    }
    private void pasteMarkers(){
        final Track target=current;final int maxDuration=duration;
        LinearLayout form=column();form.setPadding(dp(20),dp(8),dp(20),0);
        form.addView(text("粘贴 AI 返回的 JSON。导入前会检查题号、时间和冲突。",13,MUTED,false));
        EditText input=new EditText(this);input.setMinLines(4);input.setMaxLines(9);input.setGravity(Gravity.TOP);input.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);input.setHint("[{\"question\":1,\"time_ms\":35000}]");form.addView(input);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("导入 AI 题号").setView(form).setNegativeButton("取消",null).setPositiveButton("预览",null).create();
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{try{
            if(current!=target||!ready)throw new IllegalArgumentException("音频已切换，请重新导入");
            ArrayList<Mark> incoming=parseAI(input.getText().toString(),maxDuration);
            StringBuilder preview=new StringBuilder();for(Mark m:incoming)preview.append(m.label).append("  ·  ").append(time(m.ms)).append("\n");
            dialog.dismiss();new AlertDialog.Builder(this).setTitle("预览 "+incoming.size()+" 个题号").setMessage(preview.toString()+"\n合并会保留现有同名标记；替换会清除当前音频原有标记。")
                .setPositiveButton("合并",(a,b)->applyAI(target,incoming,false))
                .setNeutralButton("替换全部",(a,b)->new AlertDialog.Builder(this).setTitle("替换现有标记？").setMessage("仅替换当前音频的题号，不删除音频。原有标记将被清除。").setPositiveButton("确认替换",(x,y)->applyAI(target,incoming,true)).setNegativeButton("取消",null).show())
                .setNegativeButton("取消",null).show();
        }catch(Exception e){input.setError(e.getMessage()==null?"JSON 格式有误":e.getMessage());}}));dialog.show();
    }
    private ArrayList<Mark> parseAI(String raw,int maxDuration)throws JSONException{
        String s=raw.trim();if(s.startsWith("\u0060\u0060\u0060")){int nl=s.indexOf('\n'),end=s.lastIndexOf("\u0060\u0060\u0060");if(nl<0||end<=nl)throw new IllegalArgumentException("代码块格式不完整");s=s.substring(nl+1,end).trim();}
        JSONArray arr=new JSONArray(s);if(arr.length()==0||arr.length()>500)throw new IllegalArgumentException("需要 1–500 个标记");
        ArrayList<Mark> out=new ArrayList<>();HashSet<Integer> numbers=new HashSet<>();HashSet<Integer> times=new HashSet<>();
        for(int i=0;i<arr.length();i++){JSONObject o=arr.getJSONObject(i);double q=o.getDouble("question"),t=o.getDouble("time_ms");if(!Double.isFinite(q)||q!=Math.rint(q)||q<1||q>9999)throw new IllegalArgumentException("第 "+(i+1)+" 项题号无效");if(!Double.isFinite(t)||t!=Math.rint(t)||t<0||t>=maxDuration)throw new IllegalArgumentException("第 "+(i+1)+" 项时间无效或超出音频长度");int num=(int)q,ms=(int)t;if(!numbers.add(num))throw new IllegalArgumentException("题号重复："+num);if(!times.add(ms))throw new IllegalArgumentException("多个题号处在相同时间，请核对识别结果");out.add(new Mark(ms,"第 "+num+" 题"));}
        out.sort(Comparator.comparingInt(m->m.ms));return out;
    }
    private void applyAI(Track target,ArrayList<Mark> incoming,boolean replace){
        if(target!=current||!ready){toast("音频已切换，未导入");return;}if(replace)target.marks.clear();int added=0;for(Mark m:incoming){boolean exists=false;for(Mark old:target.marks)if(old.label.equals(m.label)||(old.ms==m.ms&&!old.label.startsWith("Section ")&&!m.label.startsWith("Section "))){exists=true;break;}if(!exists){target.marks.add(m);added++;}}sort();save();renderMarks();refreshPosition();toast("已导入 "+added+" 个标记"+(added<incoming.size()?"，已跳过冲突":""));
    }
    private void importAudio(){if(offlineBusy){toast("请先结束离线识别");return;}if(importing){toast("正在导入音频");return;}Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("audio/*");try{startActivityForResult(i,42);}catch(Exception e){toast("无法打开文件选择器");}}
    @Override protected void onActivityResult(int req,int result,Intent data){super.onActivityResult(req,result,data);if(req==48){receiveCaptionWorker(result,data);return;}if(req==47){if(result==RESULT_OK&&data!=null&&data.getData()!=null)exportModel(data.getData());return;}if(req==46){if(result==RESULT_OK&&data!=null)scanReference(data);return;}if(req==44){if(result==RESULT_OK&&data!=null&&data.getData()!=null)importCaptions(data.getData());return;}if(req==45){if(result==RESULT_OK&&data!=null&&data.getData()!=null)prepareCaptionModel(data.getData());return;}if(req==43){if(result==RESULT_OK&&data!=null&&data.getData()!=null)prepareModel(data.getData());return;}if(req!=42||result!=RESULT_OK||data==null||data.getData()==null)return;Uri uri=data.getData();String name="未命名音频";try(Cursor c=getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){if(c!=null&&c.moveToFirst()&&c.getString(0)!=null)name=c.getString(0);}catch(Exception ignored){}final String n=name,id=UUID.randomUUID().toString();importing=true;toast("正在复制音频到本机…");new Thread(()->{File out=new File(getFilesDir(),id+".audio");try(InputStream in=getContentResolver().openInputStream(uri);OutputStream o=new FileOutputStream(out)){if(in==null)throw new IOException();byte[] buf=new byte[65536];int k;while((k=in.read(buf))!=-1)o.write(buf,0,k);if(out.length()==0)throw new IOException();runOnUiThread(()->{importing=false;if(isFinishing()||isDestroyed())return;Track t=new Track(id,n);tracks.add(t);openTrack(t);save();toast("导入成功");});}catch(Exception e){out.delete();runOnUiThread(()->{importing=false;toast("导入失败：请检查文件和存储空间");});}}).start();}
    private void showLibrary(){if(offlineBusy){toast("请先结束离线识别");return;}if(tracks.isEmpty()){new AlertDialog.Builder(this).setTitle("音频库").setMessage("还没有音频。导入 MP3、M4A、WAV 等本地文件后即可标记题号。").setPositiveButton("导入",(d,w)->importAudio()).setNegativeButton("取消",null).show();return;}String[] names=new String[tracks.size()];for(int i=0;i<names.length;i++){Track t=tracks.get(i);names[i]=(t==current?"● ":"")+t.name+"  ·  "+t.marks.size()+" 题";}new AlertDialog.Builder(this).setTitle("音频库").setItems(names,(d,w)->openTrack(tracks.get(w))).setNeutralButton("管理音频",(d,w)->manageLibrary()).setPositiveButton("导入",(d,w)->importAudio()).show();}
    private void manageLibrary(){String[] names=new String[tracks.size()];for(int i=0;i<names.length;i++)names[i]=tracks.get(i).name;new AlertDialog.Builder(this).setTitle("选择要管理的音频").setItems(names,(d,w)->{Track t=tracks.get(w);new AlertDialog.Builder(this).setTitle(t.name).setItems(new String[]{"重命名","删除音频及其标记"},(a,b)->{if(b==0){EditText e=new EditText(this);e.setText(t.name);new AlertDialog.Builder(this).setTitle("重命名").setView(e).setPositiveButton("保存",(x,y)->{String s=e.getText().toString().trim();if(!s.isEmpty()){t.name=s;save();if(t==current){filename.setText(s);if(playback!=null)playback.rename(s);}}}).setNegativeButton("取消",null).show();}else new AlertDialog.Builder(this).setTitle("确认删除？").setMessage("将删除本机副本与题号标记，原始音频文件不受影响。").setPositiveButton("删除",(x,y)->deleteTrack(t)).setNegativeButton("取消",null).show();}).show();}).setNegativeButton("取消",null).show();}
    private void deleteTrack(Track t){if(t==current){release();current=null;selected="";duration=0;filename.setText("尚未导入音频");}tracks.remove(t);new File(getFilesDir(),t.id+".audio").delete();new android.util.AtomicFile(CaptionTimeline.file(this,t.id)).delete();if(current==null&&!tracks.isEmpty())openTrack(tracks.get(0));save();renderMarks();refreshPosition();}
    private void openTrack(Track t){
        if(current!=null){current.pos=pos();save();}
        current=t;selected=t.id;duration=0;ready=false;filename.setText(t.name);question.setText("正在加载…");renderMarks();save();
        if(playback!=null){playback.load(t.id,t.name,t.pos);speed=playback.speed();speedButton.setText(speed+"×");}
        refreshPosition();
    }
    private void release(){ready=false;if(playback!=null)playback.clear();}
    private int pos(){return playback!=null&&current!=null&&current.id.equals(playback.id())?playback.position():current==null?0:current.pos;}
    private boolean playing(){return playback!=null&&current!=null&&current.id.equals(playback.id())&&playback.playing();}
    private void jump(int ms){if(!ready||playback==null)return;int target=Math.max(0,Math.min(ms,duration));playback.seek(target);current.pos=target;save();refreshPosition();}
    private void toggle(){if(!ready||playback==null){toast("请先导入可播放的音频");return;}if(playing()){playback.pause();current.pos=pos();save();}else playback.requestPlay();refreshPosition();}
    private void chooseSpeed(){String[] labels={"0.75×","1.0×","1.25×","1.5×","2.0×"};float[] values={.75f,1,1.25f,1.5f,2};new AlertDialog.Builder(this).setTitle("播放速度").setItems(labels,(d,w)->{speed=values[w];speedButton.setText(labels[w]);if(playback!=null)playback.setSpeed(speed);}).show();}
    private int nextNumber(){if(current==null)return 1;int max=0;for(Mark m:current.marks){try{if(m.label.startsWith("第 ")&&m.label.endsWith(" 题"))max=Math.max(max,Integer.parseInt(m.label.substring(2,m.label.length()-2)));}catch(Exception ignored){}}return max+1;}
    private void addMark(){if(!ready){toast("请先导入音频");return;}int ms=pos();for(Mark m:current.marks)if(Math.abs(m.ms-ms)<200){editMark(m);return;}Mark m=new Mark(ms,"第 "+nextNumber()+" 题");current.marks.add(m);sort();save();renderMarks();refreshPosition();toast("已标记 "+m.label+" · "+time(ms));}
    private void sort(){if(current!=null)current.marks.sort(Comparator.comparingInt(m->m.ms));}
    private void step(int dir){if(!ready)return;int p=pos();Mark found=null;for(Mark m:current.marks){if(m.label.matches("Section [ABC]"))continue;if(dir>0&&m.ms>p+250){found=m;break;}if(dir<0&&m.ms<p-1000)found=m;}if(found!=null)jump(found.ms);else if(dir<0)jump(0);else toast("已经没有下一题标记");}
    private Mark active(int p){Mark found=null;if(current!=null)for(Mark m:current.marks){if(m.ms<=p)found=m;else break;}return found;}
    private void renderMarks(){if(markRows==null)return;markRows.removeAllViews();libraryButton.setText("音频库 ("+tracks.size()+")");int n=current==null?0:current.marks.size();count.setText(n+" 个标记");addButton.setText("＋ 标记当前为第 "+nextNumber()+" 题");if(n==0){TextView empty=text("暂无题号。播放到一道题的开头，点击上方标记按钮。",14,MUTED,false);empty.setPadding(0,dp(12),0,dp(12));markRows.addView(empty);}else for(Mark m:current.marks){LinearLayout r=row();r.setPadding(0,dp(3),0,dp(3));boolean section=m.label.matches("Section [ABC]");if(section)r.setBackground(bg(PALE,8));TextView item=text(m.label+"   ·   "+time(m.ms),section?17:15,section?GREEN:INK,true);item.setPadding(dp(8),dp(15),dp(6),dp(15));r.addView(item,new LinearLayout.LayoutParams(0,-2,1));item.setOnClickListener(v->jump(m.ms));item.setOnLongClickListener(v->{editMark(m);return true;});TextView menu=button("⋯",GREEN,PALE,()->editMark(m));r.addView(menu,new LinearLayout.LayoutParams(dp(42),dp(42)));markRows.addView(r);View line=new View(this);line.setBackgroundColor(BG);markRows.addView(line,new LinearLayout.LayoutParams(-1,dp(1)));}rail.invalidate();}
    private void editMark(Mark m){LinearLayout form=column();form.setPadding(dp(22),dp(8),dp(22),dp(4));form.addView(text("题号或备注",13,MUTED,false));EditText label=new EditText(this);label.setSingleLine();label.setText(m.label);form.addView(label);form.addView(text("时间（分:秒，可带小数，如 03:15.5）",13,MUTED,false));EditText stamp=new EditText(this);stamp.setSingleLine();stamp.setText(time(m.ms)+(m.ms%1000==0?"":String.format(Locale.US,".%03d",m.ms%1000)));form.addView(stamp);AlertDialog dialog=new AlertDialog.Builder(this).setTitle("编辑标记").setView(form).setNegativeButton("取消",null).setNeutralButton("删除",(d,w)->{current.marks.remove(m);save();renderMarks();refreshPosition();}).setPositiveButton("保存",null).create();dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{try{String s=label.getText().toString().trim();int ms=parse(stamp.getText().toString());if(s.isEmpty()||ms<0||ms>duration)throw new Exception();m.label=s;m.ms=ms;sort();save();renderMarks();refreshPosition();dialog.dismiss();}catch(Exception e){stamp.setError("请输入有效时间，且不得超过音频长度");}}));dialog.show();}
    private int parse(String s){String[] a=s.trim().split(":");if(a.length>3)throw new IllegalArgumentException();double secs=0;for(String x:a){double v=Double.parseDouble(x);if(v<0||!Double.isFinite(v))throw new IllegalArgumentException();secs=secs*60+v;}if(secs*1000>Integer.MAX_VALUE)throw new IllegalArgumentException();return (int)Math.round(secs*1000);}
    private String time(int ms){int s=Math.max(0,ms)/1000;return String.format(Locale.US,"%02d:%02d",s/60,s%60);}
    private void refreshPosition(){if(seek==null)return;updateCaptionViews();ready=playback!=null&&current!=null&&current.id.equals(playback.id())&&playback.ready();if(ready)duration=playback.duration();seek.setEnabled(ready);play.setText(playing()?"Ⅱ 暂停":"▶ 播放");if(!ready){if(current==null){question.setText("等待播放");elapsed.setText("00:00");total.setText("00:00");seek.setProgress(0);}else if(playback!=null&&!playback.error().isEmpty())question.setText(playback.error());return;}int p=pos();if(playing()&&SystemClock.elapsedRealtime()-lastSave>5000){lastSave=SystemClock.elapsedRealtime();current.pos=p;save();}if(!dragging){seek.setProgress(duration>0?(int)((long)p*1000/duration):0);elapsed.setText(time(p));}total.setText(time(duration));Mark a=active(p);question.setText(a==null?"尚未进入已标记题目":a.label);hint.setText(playback!=null&&!playback.error().isEmpty()?playback.error():a==null?"点击标记按钮记录题目开头":"题目起点 "+time(a.ms)+"  ·  已播放 "+time(p-a.ms));rail.invalidate();}
    private class MarkRail extends View{Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);MarkRail(){super(MainActivity.this);setContentDescription("题号时间轴，点击标记跳转");}protected void onDraw(Canvas c){super.onDraw(c);float l=dp(10),r=getWidth()-dp(10),y=dp(20);paint.setColor(PALE);paint.setStrokeWidth(dp(3));c.drawLine(l,y,r,y,paint);if(duration<=0||current==null)return;for(Mark m:current.marks){float x=l+(r-l)*Math.min(1f,(float)m.ms/duration);paint.setColor(GOLD);c.drawCircle(x,y,dp(4),paint);if(current.marks.size()<=15){paint.setTextSize(dp(10));paint.setTextAlign(Paint.Align.CENTER);c.drawText(m.label.replace("第 ","").replace(" 题",""),x,dp(10),paint);}}paint.setColor(GREEN);c.drawCircle(l+(r-l)*pos()/duration,y,dp(5),paint);}public boolean onTouchEvent(android.view.MotionEvent e){if(e.getAction()==MotionEvent.ACTION_UP&&ready){float frac=(e.getX()-dp(10))/Math.max(1,getWidth()-dp(20));int target=(int)(Math.max(0,Math.min(1,frac))*duration);Mark near=null;int dist=Integer.MAX_VALUE;for(Mark m:current.marks){int d=Math.abs(m.ms-target);if(d<dist){dist=d;near=m;}}jump(near!=null&&dist<duration*0.04?near.ms:target);performClick();return true;}return e.getAction()==MotionEvent.ACTION_DOWN||super.onTouchEvent(e);}public boolean performClick(){super.performClick();return true;}}
    private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
    private void save(){try{JSONArray a=new JSONArray();for(Track t:tracks){JSONObject o=new JSONObject();o.put("id",t.id);o.put("name",t.name);o.put("pos",t.pos);JSONArray ms=new JSONArray();for(Mark m:t.marks){JSONObject j=new JSONObject();j.put("ms",m.ms);j.put("label",m.label);ms.put(j);}o.put("marks",ms);a.put(o);}getSharedPreferences("library",MODE_PRIVATE).edit().putString("tracks",a.toString()).putString("selected",selected).apply();}catch(Exception ignored){}}
    private void load(){try{android.content.SharedPreferences p=getSharedPreferences("library",MODE_PRIVATE);selected=p.getString("selected","");JSONArray a=new JSONArray(p.getString("tracks","[]"));for(int i=0;i<a.length();i++){JSONObject o=a.getJSONObject(i);Track t=new Track(o.getString("id"),o.getString("name"));if(!new File(getFilesDir(),t.id+".audio").isFile())continue;t.pos=o.optInt("pos",0);JSONArray ms=o.optJSONArray("marks");if(ms!=null)for(int j=0;j<ms.length();j++){JSONObject m=ms.getJSONObject(j);t.marks.add(new Mark(m.getInt("ms"),m.getString("label")));}t.marks.sort(Comparator.comparingInt(m->m.ms));tracks.add(t);}}catch(Exception ignored){}}
    @Override protected void onPause(){super.onPause();if(current!=null&&ready){current.pos=pos();save();}}
    @Override protected void onDestroy(){if(offlineJob!=null&&!offlineJob.isCancelled())offlineJob.requestCancel();handler.removeCallbacks(tick);if(current!=null&&ready){current.pos=pos();save();}if(bound){unbindService(connection);bound=false;}playback=null;super.onDestroy();}
}
