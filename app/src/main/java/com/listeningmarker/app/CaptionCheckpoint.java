package com.listeningmarker.app;
import android.content.Context;
import android.util.AtomicFile;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
final class CaptionCheckpoint{
 static final class State{final long offset;final CaptionTimeline timeline;State(long o,CaptionTimeline t){offset=o;timeline=t;}}
 static AtomicFile file(Context c,String key){return new AtomicFile(new File(c.getFilesDir(),key+".checkpoint"));}
 static State load(Context c,String key){try{JSONObject j=new JSONObject(new String(file(c,key).readFully(),StandardCharsets.UTF_8));JSONArray a=j.getJSONArray("cues");ArrayList<CaptionTimeline.Cue> out=new ArrayList<>();for(int i=0;i<a.length();i++){JSONObject x=a.getJSONObject(i);out.add(new CaptionTimeline.Cue(x.getInt("s"),x.getInt("e"),x.getString("t")));}return new State(j.getLong("offset"),new CaptionTimeline(out));}catch(Exception e){return null;}}
 static void save(Context c,String key,long offset,Collection<CaptionTimeline.Cue> cues)throws Exception{JSONArray a=new JSONArray();for(CaptionTimeline.Cue x:cues)a.put(new JSONObject().put("s",x.start).put("e",x.end).put("t",x.text));AtomicFile f=file(c,key);FileOutputStream o=null;try{o=f.startWrite();o.write(new JSONObject().put("offset",offset).put("cues",a).toString().getBytes(StandardCharsets.UTF_8));f.finishWrite(o);}catch(Exception e){if(o!=null)f.failWrite(o);throw e;}}
}
