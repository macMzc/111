package com.listeningmarker.app;

import android.content.Context;
import android.media.*;
import java.io.*;
import java.net.*;
import java.nio.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.regex.*;
import javax.net.ssl.HttpsURLConnection;

final class OfflineWhisper {
    static final String MODEL="ggml-base.en-q5_1.bin";
    private static final String MODEL_URL="https://huggingface.co/ggerganov/whisper.cpp/resolve/main/"+MODEL;
    private static final String SHA="4baf70dd0d7c4247ba2b81fafd9c01005ac77c2f9ef064e00dcf195d0e2fdd2f";
    static final String SMALL_MODEL="ggml-small.en-q5_1.bin";
    private static final String SMALL_SHA="bfdff4894dcb76bbf647d56263ea2a96645423f1669176f4844a1bf8e478ad30";
    static final String MEDIUM_MODEL="ggml-medium.en-q5_0.bin", LARGE_MODEL="ggml-large-v3-q5_0.bin";
    private static final String MEDIUM_SHA="76733e26ad8fe1c7a5bf7531a9d41917b2adc0f20f2e4f5531688a8c6cd88eb0", LARGE_SHA="d75795ecff3f83b5faa89d1900604ad8c780abd5739fae406de19f23ecd98ad1";
    private final int quality;
    static String name(int q){return q==3?LARGE_MODEL:q==2?MEDIUM_MODEL:q==1?SMALL_MODEL:MODEL;}
    static long expected(int q){return q==3?1_080_000_000L:q==2?539_000_000L:q==1?190_000_000L:60_000_000L;}
    private static String modelHash(int q){return q==3?LARGE_SHA:q==2?MEDIUM_SHA:q==1?SMALL_SHA:SHA;}
    private String modelHash(){return modelHash(quality);}
    static String modelLink(int q,boolean mirror){return "https://"+(mirror?"hf-mirror.com":"huggingface.co")+"/ggerganov/whisper.cpp/resolve/main/"+name(q)+"?download=true";}
    static long partial(Context c,int q){return new File(c.getFilesDir(),name(q)+".part").length();}
    private String modelName(){return name(quality);}
    private long modelMax(){return expected(quality)+30_000_000L;}
    private long modelExpected(){return expected(quality);}
    private static final int RATE=16000, WINDOW=30*RATE, STEP=26*RATE;
    private static final String[] WORDS={"one","two","three","four","five","six","seven","eight","nine","ten","eleven","twelve","thirteen","fourteen","fifteen","sixteen","seventeen","eighteen","nineteen","twenty","twenty one","twenty two","twenty three","twenty four","twenty five","twenty six","twenty seven","twenty eight","twenty nine","thirty"};
    private static final String NUM="(?:[1-9][0-9]?|twenty[ -](?:one|two|three|four|five|six|seven|eight|nine)|thirty|twenty|nineteen|eighteen|seventeen|sixteen|fifteen|fourteen|thirteen|twelve|eleven|ten|nine|eight|seven|six|five|four|three|two|one)";
    private static final Pattern QUESTION=Pattern.compile("(?i)\\bquestion\\s+(?:number\\s+)?("+NUM+")\\b");
    private static final Pattern RANGE=Pattern.compile("(?i)^\\s*(?:(?:to|through|and|until)\\s+|[-–]\\s*)"+NUM+"\\b");
    static { System.loadLibrary("listening_whisper"); }
    private static native long open(String path)throws IOException;
    private static native String[] infer(long engine,short[] pcm,int threads)throws IOException;
    private static native String[] inferCaptions(long engine,short[] pcm,int threads,boolean accurate)throws IOException;
    private static native void cancel(long engine);
    private static native int nativeProgress(long engine);
    private static native void close(long engine);
    interface Progress {void update(String phase,int percent);}
    static class Candidate {final int question,ms;final float score;final String evidence;Candidate(int q,int t,float s,String e){question=q;ms=t;score=s;evidence=e;}}
    private final Context context;
    private volatile boolean stopped;
    private long engine=0;
    private final Object engineLock=new Object();
    private volatile HttpsURLConnection activeConnection;
    private volatile InputStream activeInput;
    private volatile Thread worker;
    boolean isCancelled(){return stopped;}
    int inferenceProgress(){synchronized(engineLock){return engine==0?0:nativeProgress(engine);}}
    OfflineWhisper(Context c){this(c,false);}
    OfflineWhisper(Context c,boolean small){this(c,small?1:0);}
    OfflineWhisper(Context c,int quality){context=c.getApplicationContext();this.quality=quality;}
    void requestCancel(){
        stopped=true;
        final Thread t=worker;if(t!=null)t.interrupt();
        new Thread(()->{synchronized(engineLock){if(engine!=0)cancel(engine);}} ,"whisper-cancel").start();
        new Thread(()->{HttpsURLConnection c=activeConnection;if(c!=null)try{c.disconnect();}catch(Exception ignored){}},"network-cancel").start();
        new Thread(()->{InputStream in=activeInput;if(in!=null)try{in.close();}catch(Exception ignored){}},"stream-cancel").start();
    }
    private void loadEngine(File model)throws Exception{
        check();long opened=open(model.getAbsolutePath());
        synchronized(engineLock){engine=opened;if(stopped&&engine!=0)cancel(engine);}
        check();if(opened==0)throw new IOException("模型加载失败");
    }
    private void releaseEngine(){long old;synchronized(engineLock){old=engine;engine=0;}if(old!=0)close(old);}
    private void memoryCheck()throws IOException{
        android.app.ActivityManager manager=(android.app.ActivityManager)context.getSystemService(Context.ACTIVITY_SERVICE);
        android.app.ActivityManager.MemoryInfo m=new android.app.ActivityManager.MemoryInfo();manager.getMemoryInfo(m);
        long need=new long[]{300_000_000L,650_000_000L,1_500_000_000L,2_700_000_000L}[quality];
        if(m.lowMemory||m.availMem<need)throw new IOException("当前可用内存不足（约 "+size(m.availMem)+"）。请关闭其他应用或改用较小模型；已下载模型会保留。");
    }
    private void check()throws IOException{if(stopped)throw new IOException("已取消");}
    static File modelFile(Context c){return new File(c.getFilesDir(),MODEL);}
    static boolean hasModel(Context c){return hasModel(c,false);}
    static boolean hasModel(Context c,boolean small){return hasModel(c,small?1:0);}
    static boolean hasModel(Context c,int q){File f=new File(c.getFilesDir(),name(q));return f.isFile()&&Math.abs(f.length()-expected(q))<25_000_000L;}
    private File chosenModel(){return new File(context.getFilesDir(),modelName());}
    void download(Progress progress)throws Exception{download(progress,false);}
    private static String size(long n){return String.format(Locale.US,"%.1f MB",n/1_000_000.0);}
    private String hashFile(File f,Progress progress)throws Exception{
        MessageDigest digest=MessageDigest.getInstance("SHA-256");byte[] b=new byte[1024*1024];long count=0,last=0;
        try(InputStream in=new BufferedInputStream(new FileInputStream(f))){int n;while((n=in.read(b))!=-1){check();digest.update(b,0,n);count+=n;long now=android.os.SystemClock.elapsedRealtime();if(now-last>=500){last=now;progress.update("验证文件完整性 "+size(count)+" / "+size(f.length()),Math.min(99,(int)(100*count/Math.max(1,f.length()))));}}}
        StringBuilder h=new StringBuilder();for(byte x:digest.digest())h.append(String.format(Locale.US,"%02x",x&255));return h.toString();
    }
    private void spaceFor(long bytes)throws IOException{if(context.getFilesDir().getUsableSpace()<bytes+32_000_000L)throw new IOException("可用存储不足，需要额外 "+size(bytes+32_000_000L));}
    private HttpsURLConnection connect(boolean mirror,long offset)throws Exception{
        URL u=new URL(modelLink(quality,mirror));
        for(int i=0;i<9;i++){
            check();if(!"https".equalsIgnoreCase(u.getProtocol()))throw new IOException("拒绝非 HTTPS 链接");
            HttpsURLConnection c=(HttpsURLConnection)u.openConnection();activeConnection=c;check();c.setConnectTimeout(10000);c.setReadTimeout(10000);c.setInstanceFollowRedirects(false);
            c.setRequestProperty("Accept-Encoding","identity");c.setRequestProperty("User-Agent","ListeningMarker/2.6");
            if(offset>0)c.setRequestProperty("Range","bytes="+offset+"-");
            int status;try{status=c.getResponseCode();}catch(Exception e){c.disconnect();throw e;}
            if(status>=300&&status<400){String next=c.getHeaderField("Location");c.disconnect();if(next==null)throw new IOException("下载链接重定向无效");u=new URL(u,next);continue;}
            return c;
        }throw new IOException("下载重定向过多");
    }
    void download(Progress p,boolean preferMirror)throws Exception{
        worker=Thread.currentThread();check();File dest=chosenModel(),part=new File(context.getFilesDir(),modelName()+".part");
        if(hasModel(context,quality)){p.update("模型已安装",100);return;}
        if(part.length()>modelMax())part.delete();
        if(part.length()>0&&Math.abs(part.length()-modelExpected())<25_000_000L){p.update("检查已下载文件，避免重复下载",0);if(modelHash().equals(hashFile(part,p))){check();if(!part.renameTo(dest))throw new IOException("保存模型失败");p.update("模型准备完成",100);return;}}
        spaceFor(Math.max(0,modelExpected()-part.length()));
        Exception last=null;
        for(int attempt=0;attempt<6;attempt++){
            check();boolean mirror=attempt%2==0?preferMirror:!preferMirror;HttpsURLConnection c=null;
            try{
                long offset=part.length();p.update((mirror?"镜像":"官方")+" · 连接中 · 已保存 "+size(offset),(int)Math.min(99,offset*100/modelExpected()));
                c=connect(mirror,offset);int status=c.getResponseCode();
                if(status==416&&offset>0){
                    if(modelHash().equals(hashFile(part,p))){if(!part.renameTo(dest))throw new IOException("保存模型失败");p.update("模型准备完成",100);return;}
                    part.delete();throw new IOException("已保存的分片不完整，重新获取");
                }
                if(status!=200&&status!=206)throw new IOException("服务器 HTTP "+status);
                long total;boolean append=status==206&&offset>0;
                if(status==206){
                    String range=c.getHeaderField("Content-Range");Matcher m=Pattern.compile("bytes (\\d+)-(\\d+)/(\\d+)").matcher(range==null?"":range);
                    if(!m.matches()||Long.parseLong(m.group(1))!=offset)throw new IOException("服务器断点不匹配");
                    total=Long.parseLong(m.group(3));if(Long.parseLong(m.group(2))>=total)throw new IOException("分片范围异常");
                }else{offset=0;total=c.getContentLengthLong();}
                if(total<=0||Math.abs(total-modelExpected())>25_000_000L)throw new IOException("服务器返回文件大小异常："+size(total));
                spaceFor(total-offset);
                long count=offset,prior=offset,lastTime=android.os.SystemClock.elapsedRealtime();byte[] b=new byte[512*1024];
                try(InputStream in=new BufferedInputStream(c.getInputStream(),b.length);OutputStream out=new BufferedOutputStream(new FileOutputStream(part,append),b.length)){
                    activeInput=in;while(count<total){check();int n=in.read(b,0,(int)Math.min(b.length,total-count));if(n<0)break;check();count+=n;if(count>total)throw new IOException("下载长度异常");out.write(b,0,n);long now=android.os.SystemClock.elapsedRealtime();if(now-lastTime>=600){double rate=(count-prior)*1000.0/Math.max(1,now-lastTime)/1_000_000;p.update((mirror?"镜像":"官方")+" · "+size(count)+" / "+size(total)+String.format(Locale.US," · %.2f MB/s",rate),(int)Math.min(99,count*100/total));lastTime=now;prior=count;}}
                }
                activeInput=null;check();if(part.length()!=total)throw new IOException("连接提前结束，已保存断点");
                c.disconnect();activeConnection=null;c=null;p.update("下载完成 · 正在校验 SHA-256",0);
                String actual=hashFile(part,p);if(!modelHash().equals(actual)){part.delete();throw new IOException("SHA-256 不匹配，已清除错误文件");}
                check();if(!part.renameTo(dest))throw new IOException("模型保存失败");p.update("模型准备完成",100);return;
            }catch(Exception e){last=e;check();p.update("连接中断，保留 "+size(part.length())+"，尝试备用线路",(int)Math.min(99,part.length()*100/modelExpected()));}
            finally{activeInput=null;activeConnection=null;if(c!=null)c.disconnect();}
        }
        throw new IOException("下载未完成；已保存 "+size(part.length())+"，下次可继续。"+(last==null?"":last.getMessage()));
    }
    int importAnyModel(InputStream in,Progress p)throws Exception{
        worker=Thread.currentThread();activeInput=in;check();File tmp=File.createTempFile("model-import-",".tmp",context.getFilesDir());
        try{
            MessageDigest digest=MessageDigest.getInstance("SHA-256");long count=0,last=0;byte[] b=new byte[1024*1024];
            try(OutputStream out=new BufferedOutputStream(new FileOutputStream(tmp),b.length)){
                int n;while((n=in.read(b))!=-1){check();count+=n;if(count>1_120_000_000L)throw new IOException("文件超过支持的模型大小，请选择量化 .bin 模型");if(context.getFilesDir().getUsableSpace()<n+8_000_000L)throw new IOException("存储空间不足");out.write(b,0,n);digest.update(b,0,n);long now=android.os.SystemClock.elapsedRealtime();if(now-last>=500){last=now;p.update("读取并校验 "+size(count),(int)Math.min(99,count*100/Math.max(1,modelExpected())));}}
            }
            StringBuilder h=new StringBuilder();for(byte x:digest.digest())h.append(String.format(Locale.US,"%02x",x&255));
            int matched=-1;for(int q=0;q<4;q++)if(modelHash(q).equals(h.toString())){matched=q;break;}
            if(matched<0)throw new IOException("文件未匹配四种支持模型。\n实际大小："+size(count)+"\nSHA-256："+h+"\n请检查是否下载完成，且不是 ZIP、网页或其他量化格式。");
            check();File dest=new File(context.getFilesDir(),name(matched));if(!tmp.renameTo(dest))throw new IOException("模型保存失败");
            new File(context.getFilesDir(),name(matched)+".part").delete();p.update("已识别 "+name(matched),100);return matched;
        }finally{activeInput=null;tmp.delete();}
    }
    void importModel(InputStream in,Progress p)throws Exception{int q=importAnyModel(in,p);if(q!=quality)throw new IOException("已成功导入 "+name(q)+"，请在字幕模型中选择对应档位。");}
    CaptionTimeline transcribe(File audio,Progress p)throws Exception{return transcribe(audio,p,true);}
    CaptionTimeline transcribe(File audio,Progress p,boolean highAccuracy)throws Exception{return transcribe(audio,p,highAccuracy,null);}
    CaptionTimeline transcribe(File audio,Progress p,boolean highAccuracy,String checkpoint)throws Exception{
        worker=Thread.currentThread();check();if(!hasModel(context,quality))throw new IOException("请先准备所选英语模型");
        File pcm=File.createTempFile("captions-",".pcm",context.getCacheDir());
        CaptionTimeline.SentenceBuilder builder=new CaptionTimeline.SentenceBuilder();
        try{
            p.update("解码音频",0);decode(audio,pcm,(phase,n)->p.update("解码音频",n/10));check();
            p.update("正在加载模型到内存（尚未开始识别，可取消）",10);
            memoryCheck();loadEngine(chosenModel());
            long samples=pcm.length()/2;
            try(RandomAccessFile in=new RandomAccessFile(pcm,"r")){
                long offset=0;
                if(checkpoint!=null){CaptionCheckpoint.State saved=CaptionCheckpoint.load(context,checkpoint);if(saved!=null&&saved.offset<=samples){offset=saved.offset;builder.restore(saved.timeline.snapshot());}}
                while(offset<samples){
                    check();int n=(int)Math.min(WINDOW,samples-offset);
                    if(n<1600)break;
                    in.seek(offset*2);byte[] raw=new byte[n*2];in.readFully(raw);
                    short[] block=new short[n];ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(block);
                    // Prefer a quiet cut in the final 8 seconds; never guess the words.
                    int cut=n;
                    if(offset+n<samples){
                        int best=-1,run=0;long bestEnergy=Long.MAX_VALUE;
                        for(int i=22*RATE;i+RATE/50<=n;i+=RATE/50){
                            long energy=0;for(int j=i;j<i+RATE/50;j++)energy+=Math.abs((int)block[j]);
                            if(energy<(RATE/50)*260L){run++;if(run>=20){int at=i-(run/2)*(RATE/50);if(energy<bestEnergy){best=at;bestEnergy=energy;}}}else run=0;
                        }
                        if(best>=22*RATE)cut=best;
                    }
                    // Skip only sustained near-digital silence. Preserve padding and absolute times.
                    int begin=0,end=cut,frame=RATE/50;
                    while(begin+frame<end&&quiet(block,begin,frame))begin+=frame;
                    while(end-frame>begin&&quiet(block,end-frame,frame))end-=frame;
                    if(begin>RATE)begin=Math.max(0,begin-RATE/4);else begin=0;
                    if(cut-end>RATE)end=Math.min(cut,end+RATE/4);else end=cut;
                    p.update("识别 "+(offset/RATE/60)+":"+String.format(Locale.US,"%02d",offset/RATE%60)+" — "+((offset+cut)/RATE/60)+":"+String.format(Locale.US,"%02d",(offset+cut)/RATE%60)+" / "+(samples/RATE/60)+" 分钟",10+(int)(offset*88/samples));
                    if(end-begin>=RATE/10){String[] rows=inferCaptions(engine,Arrays.copyOfRange(block,begin,end),Math.max(1,Math.min(4,Runtime.getRuntime().availableProcessors()-2)),highAccuracy&&quality>=2);check();builder.addRows(rows,(int)((offset+begin)*1000/RATE),(end-begin)*1000/RATE);}
                    else builder.flush();
                    offset+=cut;
                    if(checkpoint!=null){builder.flush();CaptionCheckpoint.save(context,checkpoint,offset,builder.snapshot());}
                    p.update("已保存识别进度",10+(int)(offset*88/samples));
                }
            }
            CaptionTimeline timeline=builder.finish();if(timeline.size()==0)throw new IOException("未识别到字幕。可改用另一模型或导入 SRT。");
            p.update("字幕生成完成",100);return timeline;
        }finally{releaseEngine();pcm.delete();}
    }
    private static boolean quiet(short[] block,int start,int len){long energy=0;int peak=0;for(int i=start;i<start+len;i++){int x=Math.abs((int)block[i]);energy+=x;peak=Math.max(peak,x);}return peak<400&&energy<len*70L;}
    ArrayList<Candidate> recognizeCet4(File audio,Progress p)throws Exception{
        check();File pcm=File.createTempFile("cet4-",".pcm",context.getCacheDir());
        try{
            p.update("快速分题：解码音频",0);
            decode(audio,pcm,(phase,n)->p.update("快速分题：解码音频",n*70/100));
            check();p.update("检测真实答题停顿",72);
            ArrayList<Cet4Pauses.Hit> best=new ArrayList<>();
            for(int threshold:new int[]{260,180,360}){
                check();ArrayList<Cet4Pauses.Span> spans;
                try(InputStream in=new BufferedInputStream(new FileInputStream(pcm))){spans=Cet4Pauses.scan(in,threshold,this::check);}
                ArrayList<Cet4Pauses.Hit> hits=Cet4Pauses.identify(spans);
                if(hits.size()>best.size())best=hits;
                if(best.size()==28)break;
            }
            ArrayList<Candidate> result=new ArrayList<>();
            for(Cet4Pauses.Hit h:best)result.add(new Candidate(h.question,h.ms,0,h.question<0?"分区开头候选 · 根据音频停顿推定，请试听核对":h.groupStart?"材料首题 · 依据短停顿估计，请试听":"根据上一题答题停顿结束定位，请试听"));
            p.update("停顿检测完成",100);return result;
        }finally{pcm.delete();}
    }
    ArrayList<Candidate> recognize(File audio,Progress p)throws Exception{
        if(!hasModel(context))throw new IOException("请先准备模型");check();
        File pcm=File.createTempFile("whisper-",".pcm",context.getCacheDir());
        TreeMap<Integer,ArrayList<Candidate>> found=new TreeMap<>();
        try{
            p.update("解码音频到 16 kHz 单声道",0);decode(audio,pcm,p);check();
            p.update("加载 Whisper 模型",0);
            memoryCheck();loadEngine(modelFile(context));
            long samples=pcm.length()/2;
            try(RandomAccessFile in=new RandomAccessFile(pcm,"r")){
                for(long offset=0;offset<samples;offset+=STEP){
                    check();int n=(int)Math.min(WINDOW,samples-offset);if(n<RATE/4)break;
                    in.seek(offset*2);byte[] raw=new byte[n*2];in.readFully(raw);short[] block=new short[n];ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(block);
                    p.update("Whisper 正在识别第 "+(offset/STEP+1)+"/"+((samples+STEP-1)/STEP)+" 段（每段约30秒）",Math.max(1,(int)(offset*100/samples)));
                    String[] tokens=infer(engine,block,Math.max(1,Runtime.getRuntime().availableProcessors()-2));check();
                    for(Candidate c:extract(tokens,(int)(offset*1000/RATE),n*1000L/RATE)){
                        if(c.ms<0||c.ms>=samples*1000/RATE)continue;
                        ArrayList<Candidate> group=found.computeIfAbsent(c.question,k->new ArrayList<>());
                        boolean duplicate=false;for(int i=0;i<group.size();i++){Candidate old=group.get(i);if(Math.abs(c.ms-old.ms)<5000){if(c.score>old.score)group.set(i,c);duplicate=true;break;}}
                        if(!duplicate)group.add(c);
                    }
                    if(offset+n>=samples)break;
                }
            }
            ArrayList<Candidate> result=new ArrayList<>();
            // Conflicting occurrences far apart are omitted rather than guessing.
            for(ArrayList<Candidate> g:found.values())if(g.size()==1)result.add(g.get(0));
            result.sort(Comparator.comparingInt(c->c.ms));p.update("识别完成，准备预览",100);return result;
        }finally{releaseEngine();pcm.delete();}
    }
    static ArrayList<Candidate> extract(String[] tokens,int offset,long length){
        StringBuilder all=new StringBuilder();ArrayList<Integer> starts=new ArrayList<>(),ends=new ArrayList<>(),times=new ArrayList<>();ArrayList<Float> conf=new ArrayList<>();
        for(String row:tokens){String[] a=row.split("\t",3);if(a.length<3)continue;try{starts.add(all.length());all.append(a[2]);ends.add(all.length());times.add(Integer.parseInt(a[0]));conf.add(Float.parseFloat(a[1]));}catch(Exception ignored){}}
        String text=all.toString();Matcher m=QUESTION.matcher(text);ArrayList<Candidate> out=new ArrayList<>();
        while(m.find()){
            if(RANGE.matcher(text.substring(m.end())).find())continue;
            String number=m.group(1).toLowerCase(Locale.US).replace('-',' ');int q=0;
            try{q=Integer.parseInt(number);}catch(NumberFormatException ignored){for(int i=0;i<WORDS.length;i++)if(WORDS[i].equals(number)){q=i+1;break;}}
            if(q<1||q>25)continue;
            int t=-1;float score=1;boolean valid=false;for(int i=0;i<starts.size();i++)if(ends.get(i)>m.start()&&starts.get(i)<m.end()){
                if(!valid){t=times.get(i);valid=true;}score=Math.min(score,conf.get(i));
            }
            if(!valid||t<0||t>=length||score<0.45f)continue;
            // Discard phrases truncated by an internal chunk boundary.
            if(m.end()==text.length()&&length>=29000)continue;
            out.add(new Candidate(q,offset+t,score,text.substring(m.start(),Math.min(text.length(),m.end()+60)).trim()));
        }
        Matcher sections=Pattern.compile("(?i)\\bsection\\s+([abc])\\b").matcher(text);
        while(sections.find()){
            // Only standalone heading-like phrases, not references in directions.
            int start=sections.start(),end=sections.end();
            String before=text.substring(0,start).trim();
            if(!before.isEmpty()&&!before.endsWith(".")&&!before.endsWith("!")&&!before.endsWith("?"))continue;
            String after=text.substring(end).trim();
            if(!after.isEmpty()&&!after.startsWith(".")&&!after.startsWith(":")&&!after.startsWith("Directions"))continue;
            int t=-1;float score=1;boolean valid=false;
            for(int i=0;i<starts.size();i++)if(ends.get(i)>start&&starts.get(i)<end){
                if(!valid){t=times.get(i);valid=true;}score=Math.min(score,conf.get(i));
            }
            if(valid&&t>=0&&t<length&&score>=0.45f)out.add(new Candidate(-1-(Character.toLowerCase(sections.group(1).charAt(0))-'a'),offset+t,score,"Whisper 识别："+sections.group()));
        }
        return out;
    }
    private void decode(File source,File target,Progress p)throws Exception{
        MediaExtractor ex=new MediaExtractor();MediaCodec codec=null;
        try(OutputStream out=new BufferedOutputStream(new FileOutputStream(target))){
            ex.setDataSource(source.getAbsolutePath());MediaFormat fmt=null;
            for(int i=0;i<ex.getTrackCount();i++){MediaFormat f=ex.getTrackFormat(i);String type=f.getString(MediaFormat.KEY_MIME);if(type!=null&&type.startsWith("audio/")){fmt=f;ex.selectTrack(i);break;}}
            if(fmt==null)throw new IOException("没有可解码的音轨");
            long dur=fmt.containsKey(MediaFormat.KEY_DURATION)?fmt.getLong(MediaFormat.KEY_DURATION):0;
            int rate=fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE),channels=fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT),encoding=AudioFormat.ENCODING_PCM_16BIT;
            codec=MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME));codec.configure(fmt,null,null,0);codec.start();
            MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();boolean endIn=false,endOut=false;Resampler resample=new Resampler(out,rate);
            long lastProgress=0,lastOutput=android.os.SystemClock.elapsedRealtime();
            while(!endOut){check();if(!endIn){int i=codec.dequeueInputBuffer(10000);if(i>=0){ByteBuffer b=codec.getInputBuffer(i);if(b==null)throw new IOException("音频解码输入缓冲区异常");b.clear();int n=ex.readSampleData(b,0);if(n<0){codec.queueInputBuffer(i,0,0,0,MediaCodec.BUFFER_FLAG_END_OF_STREAM);endIn=true;}else{codec.queueInputBuffer(i,0,n,ex.getSampleTime(),0);ex.advance();}}}
                int o=codec.dequeueOutputBuffer(info,10000);
                if(o==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){MediaFormat f=codec.getOutputFormat();rate=f.getInteger(MediaFormat.KEY_SAMPLE_RATE);channels=f.getInteger(MediaFormat.KEY_CHANNEL_COUNT);encoding=f.containsKey(MediaFormat.KEY_PCM_ENCODING)?f.getInteger(MediaFormat.KEY_PCM_ENCODING):AudioFormat.ENCODING_PCM_16BIT;resample.setRate(rate);lastOutput=android.os.SystemClock.elapsedRealtime();}
                else if(o>=0){lastOutput=android.os.SystemClock.elapsedRealtime();ByteBuffer b=codec.getOutputBuffer(o);
                    if(b!=null&&info.size>0){b.position(info.offset);b.limit(info.offset+info.size);b.order(ByteOrder.LITTLE_ENDIAN);int bytes=encoding==AudioFormat.ENCODING_PCM_FLOAT?4:2;if(encoding!=AudioFormat.ENCODING_PCM_FLOAT&&encoding!=AudioFormat.ENCODING_PCM_16BIT)throw new IOException("不支持的 PCM 编码");
                        while(b.remaining()>=channels*bytes){float sum=0;for(int ch=0;ch<channels;ch++)sum+=bytes==4?b.getFloat():b.getShort()/32768f;resample.add(sum/channels);}
                    }
                    endOut=(info.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0;codec.releaseOutputBuffer(o,false);
                    if(dur>0&&android.os.SystemClock.elapsedRealtime()-lastProgress>250){lastProgress=android.os.SystemClock.elapsedRealtime();p.update("解码音频",(int)Math.min(99,Math.max(0,info.presentationTimeUs*100/dur)));}
                }else if(android.os.SystemClock.elapsedRealtime()-lastOutput>30000)throw new IOException("音频解码超时");
            }
            if(resample.count==0)throw new IOException("音频没有有效数据");
        }finally{if(codec!=null){try{codec.stop();}catch(Exception ignored){}codec.release();}ex.release();}
    }
    private static class Resampler {
        final OutputStream out;int rate;double phase=0,sum=0;int n=0;long count=0;
        Resampler(OutputStream o,int r){out=o;rate=r;}
        void setRate(int r){if(r<=0)throw new IllegalArgumentException("采样率无效");if(r!=rate){phase=0;sum=0;n=0;rate=r;}}
        void add(float sample)throws IOException{
            if(!Float.isFinite(sample))sample=0;sum+=sample;n++;phase+=RATE;
            while(phase>=rate){float avg=n>0?(float)(sum/n):sample;int s=Math.max(-32768,Math.min(32767,Math.round(avg*32768f)));out.write(s&255);out.write((s>>8)&255);count++;phase-=rate;sum=0;n=0;}
        }
    }
}
