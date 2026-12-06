package com.listeningmarker.app;
import java.util.*;
import java.io.*;
public class Cet4PausesTest {
  public static void main(String[] args)throws Exception{
    int[] groups={2,2,3,4,4,3,3,4};
    List<Cet4Pauses.Span> spans=new ArrayList<>();int t=60000;
    for(int n:groups){
      spans.add(new Cet4Pauses.Span(t-7000,t-6000));
      spans.add(new Cet4Pauses.Span(t-5000,t-4000));
      for(int j=0;j<n;j++){spans.add(new Cet4Pauses.Span(t,t+15000));t+=20000;}
      t+=60000;
    }
    ArrayList<Cet4Pauses.Hit> h=Cet4Pauses.identify(spans);
    long questions=h.stream().filter(x->x.question>0).count();
    if(questions!=25||h.stream().noneMatch(x->x.question==-2)||h.stream().noneMatch(x->x.question==-3))throw new AssertionError("CET4 group count or sections");
    List<Cet4Pauses.Span> intro=Arrays.asList(new Cet4Pauses.Span(10000,11000),new Cet4Pauses.Span(40540,41860),new Cet4Pauses.Span(42980,43840));
    if(Cet4Pauses.sectionA(intro,126720)!=41860)throw new AssertionError("Section A isolated heading candidate");
    spans.remove(spans.size()-1);
    if(!Cet4Pauses.identify(spans).isEmpty())throw new AssertionError("Missing pause must not be guessed");
    byte[] frame=new byte[640];byte[] loud=new byte[640];Arrays.fill(loud,(byte)20);
    ByteArrayOutputStream b=new ByteArrayOutputStream();b.write(loud);for(int i=0;i<50;i++)b.write(frame);b.write(loud);
    ArrayList<Cet4Pauses.Span> detected=Cet4Pauses.scan(new ByteArrayInputStream(b.toByteArray()),260,()->{});
    if(detected.size()!=1||detected.get(0).length()!=1000)throw new AssertionError("PCM detection");
    System.out.println("CET4 structure, missing pause and PCM tests passed");
  }
}
