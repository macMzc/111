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
    if(h.size()!=25||h.get(0).question!=1||h.get(24).question!=25)throw new AssertionError("CET4 group count");
    spans.remove(spans.size()-1);
    if(!Cet4Pauses.identify(spans).isEmpty())throw new AssertionError("Missing pause must not be guessed");
    byte[] frame=new byte[640];byte[] loud=new byte[640];Arrays.fill(loud,(byte)20);
    ByteArrayOutputStream b=new ByteArrayOutputStream();b.write(loud);for(int i=0;i<50;i++)b.write(frame);b.write(loud);
    ArrayList<Cet4Pauses.Span> detected=Cet4Pauses.scan(new ByteArrayInputStream(b.toByteArray()),260,()->{});
    if(detected.size()!=1||detected.get(0).length()!=1000)throw new AssertionError("PCM detection");
    System.out.println("CET4 structure, missing pause and PCM tests passed");
  }
}
