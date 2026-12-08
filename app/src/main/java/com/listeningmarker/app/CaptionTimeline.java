package com.listeningmarker.app;

import android.content.Context;
import android.util.AtomicFile;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;

final class CaptionTimeline {
    static final class Cue {
        final int start,end;final String text;
        Cue(int s,int e,String t){start=s;end=e;text=t.trim();}
    }
    static final class Pair {
        final String current,next;
        Pair(String a,String b){current=a;next=b;}
    }
    private final ArrayList<Cue> cues;
    CaptionTimeline(Collection<Cue> input){
        cues=new ArrayList<>(input);
        cues.removeIf(c->c.start<0||c.end<=c.start||c.text.isEmpty());
        cues.sort(Comparator.comparingInt(c->c.start));
    }
    int size(){return cues.size();}
    ArrayList<Cue> snapshot(){return new ArrayList<>(cues);}
    int activeIndex(int ms){int lo=0,hi=cues.size();while(lo<hi){int mid=(lo+hi)>>>1;if(cues.get(mid).start<=ms)lo=mid+1;else hi=mid;}int i=lo-1;return i>=0&&ms<cues.get(i).end?i:-1;}
    Pair at(int ms){
        int lo=0,hi=cues.size();
        while(lo<hi){int mid=(lo+hi)>>>1;if(cues.get(mid).start<=ms)lo=mid+1;else hi=mid;}
        int i=lo-1;
        String current=i>=0&&ms<cues.get(i).end?cues.get(i).text:"";
        return new Pair(current,lo<cues.size()?cues.get(lo).text:"");
    }
    static File file(Context c,String id){return new File(c.getFilesDir(),id+".captions.json");}
    static CaptionTimeline load(Context c,String id){
        ArrayList<Cue> out=new ArrayList<>();
        if(id==null||id.isEmpty())return new CaptionTimeline(out);
        try{
            AtomicFile af=new AtomicFile(file(c,id));byte[] raw=af.readFully();
            JSONArray a=new JSONArray(new String(raw,StandardCharsets.UTF_8));
            for(int i=0;i<a.length();i++){JSONObject o=a.getJSONObject(i);out.add(new Cue(o.getInt("start"),o.getInt("end"),o.getString("text")));}
        }catch(Exception ignored){}
        return new CaptionTimeline(out);
    }
    void save(Context c,String id)throws Exception{
        JSONArray a=new JSONArray();
        for(Cue cue:cues)a.put(new JSONObject().put("start",cue.start).put("end",cue.end).put("text",cue.text));
        AtomicFile af=new AtomicFile(file(c,id));FileOutputStream stream=null;
        try{stream=af.startWrite();stream.write(a.toString().getBytes(StandardCharsets.UTF_8));af.finishWrite(stream);}
        catch(Exception e){if(stream!=null)af.failWrite(stream);throw e;}
    }
    private static final Pattern TIMESTAMP=Pattern.compile("(\\d{1,3}):(\\d{2}):(\\d{2})[,.](\\d{3})\\s*-->\\s*(\\d{1,3}):(\\d{2}):(\\d{2})[,.](\\d{3}).*");
    private static int stamp(Matcher m,int n){
        long ms=((Long.parseLong(m.group(n))*60+Long.parseLong(m.group(n+1)))*60+Long.parseLong(m.group(n+2)))*1000+Long.parseLong(m.group(n+3));
        return ms>Integer.MAX_VALUE?Integer.MAX_VALUE:(int)ms;
    }
    static CaptionTimeline readSrt(InputStream in,int duration)throws IOException{
        ByteArrayOutputStream raw=new ByteArrayOutputStream();byte[] bytes=new byte[8192];int n;
        while((n=in.read(bytes))!=-1){if(raw.size()+n>8_000_000)throw new IOException("字幕文件太大");raw.write(bytes,0,n);}
        String s=new String(raw.toByteArray(),StandardCharsets.UTF_8).replace("\uFEFF","").replace("\r\n","\n").replace('\r','\n');
        ArrayList<Cue> out=new ArrayList<>();int start=-1,end=0;StringBuilder line=new StringBuilder();
        for(String x:(s+"\n\n").split("\n",-1)){
            Matcher m=TIMESTAMP.matcher(x.trim());
            if(m.matches()){if(start>=0&&line.length()>0)out.add(new Cue(start,Math.min(duration,end),line.toString()));line.setLength(0);start=stamp(m,1);end=stamp(m,5);}
            else if(x.trim().isEmpty()){if(start>=0&&line.length()>0)out.add(new Cue(start,Math.min(duration,end),line.toString()));line.setLength(0);start=-1;}
            else if(start>=0){if(line.length()>0)line.append(' ');line.append(x.trim().replaceAll("<[^>]*>",""));}
        }
        CaptionTimeline t=new CaptionTimeline(out);if(t.size()==0)throw new IOException("没有有效的 SRT 时间字幕，请检查文件");return t;
    }
    // Native emits segment and token times in milliseconds. Prefer actual token boundaries.
    static final class SentenceBuilder {
        private final ArrayList<Cue> out=new ArrayList<>();
        private final StringBuilder sentence=new StringBuilder();
        private int start=-1,end=-1;
        private static final Pattern END=Pattern.compile(".*[.!?][\"')\\]]*$",Pattern.DOTALL);
        private static final Pattern ABBR=Pattern.compile("(?i).*(?:\\b(?:mr|mrs|ms|dr|prof|st|vs|e\\.g|i\\.e|u\\.s)\\.)[\"')\\]]*$",Pattern.DOTALL);
        private boolean terminal(){String s=sentence.toString().trim();return END.matcher(s).matches()&&!ABBR.matcher(s).matches();}
        void token(String text,int t0,int t1){
            if(text==null||text.trim().isEmpty())return;
            if(sentence.length()>0&&t0>=0&&(t0-end>1500||(terminal()&&(Character.isWhitespace(text.charAt(0))||Character.isUpperCase(text.charAt(0))))||(sentence.length()>170&&Character.isWhitespace(text.charAt(0)))))flush();
            if(start<0)start=Math.max(0,t0);
            sentence.append(text);end=Math.max(end,Math.max(t0+20,t1));
        }
        void segmentBoundary(){if(terminal()||sentence.length()>140)flush();}
        void flush(){
            String t=sentence.toString().trim().replaceAll("\\s+"," ");
            if(!t.isEmpty()&&start>=0&&end>start)out.add(new Cue(start,end,t));
            sentence.setLength(0);start=-1;end=-1;
        }
        void restore(Collection<Cue> cues){out.addAll(cues);}
        ArrayList<Cue> snapshot(){return new ArrayList<>(out);}
        CaptionTimeline finish(){flush();return new CaptionTimeline(out);}
        void addRows(String[] rows,int offset,int windowMs){
            for(String r:rows){
                if(r.equals("END")){segmentBoundary();continue;}
                String[] a=r.split("\t",3);if(a.length!=3)continue;
                try{int s=Integer.parseInt(a[0]),e=Integer.parseInt(a[1]);if(s<0||e<=s||s>=windowMs)continue;token(a[2],offset+s,offset+Math.min(e,windowMs));}catch(NumberFormatException ignored){}
            }
        }
    }
}
