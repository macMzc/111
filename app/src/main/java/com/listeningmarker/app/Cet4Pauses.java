package com.listeningmarker.app;

import java.io.*;
import java.util.*;
/** Detect real answer windows. Numbering is permitted only when all eight CET4 groups match. */
final class Cet4Pauses {
    static final int FRAME_MS=20, FRAME_BYTES=640;
    static class Span {
        final int start,end;
        Span(int s,int e){start=s;end=e;}
        int length(){return end-start;}
    }
    static class Hit {
        final int question,ms; final boolean groupStart;
        Hit(int q,int t,boolean g){question=q;ms=t;groupStart=g;}
    }
    interface Check {void run() throws IOException;}
    static ArrayList<Span> scan(InputStream input, int threshold, Check check)throws IOException {
        ArrayList<Span> spans=new ArrayList<>();
        byte[] frame=new byte[FRAME_BYTES];int time=0,start=-1;
        while(true){
            int used=0;
            while(used<frame.length){int n=input.read(frame,used,frame.length-used);if(n<0)break;used+=n;}
            if(used<frame.length)break;
            if(time%1000==0)check.run();
            int peak=0;
            for(int j=0;j<used;j+=2){int v=(short)((frame[j]&255)|(frame[j+1]<<8));peak=Math.max(peak,Math.abs(v));}
            if(peak<=threshold){if(start<0)start=time;}
            else if(start>=0){if(time-start>=360)spans.add(new Span(start,time));start=-1;}
            time+=FRAME_MS;
        }
        if(start>=0&&time-start>=360)spans.add(new Span(start,time));
        return spans;
    }
    static ArrayList<Hit> identify(List<Span> spans){
        ArrayList<ArrayList<Span>> groups=new ArrayList<>();
        ArrayList<Span> longGaps=new ArrayList<>();
        for(Span s:spans){
            if(s.length()<10000||s.length()>20000)continue;
            longGaps.add(s);
            if(groups.isEmpty()||s.start-groups.get(groups.size()-1).get(groups.get(groups.size()-1).size()-1).end>12000)groups.add(new ArrayList<>());
            groups.get(groups.size()-1).add(s);
        }
        if(longGaps.size()!=25||groups.size()!=8)return new ArrayList<>();
        int news=0, passages=0;
        for(int i=0;i<8;i++){int n=groups.get(i).size();
            if(i<3){if(n<2||n>3)return new ArrayList<>();news+=n;}
            else if(i<5){if(n!=4)return new ArrayList<>();}
            else{if(n<3||n>4)return new ArrayList<>();passages+=n;}
        }
        if(news!=7||passages!=10)return new ArrayList<>();
        ArrayList<Hit> result=new ArrayList<>();
        // A heading is often an isolated short utterance after the general directions.
        // The shape is acoustic evidence only, not confirmation of the words.
        int a=sectionA(spans, longGaps.get(0).start);
        if(a>=0)result.add(new Hit(-1,a,false));
        result.add(new Hit(-2,longGaps.get(6).end,false));
        result.add(new Hit(-3,longGaps.get(14).end,false));
        int q=0;
        for(ArrayList<Span> group:groups){
            for(int j=0;j<group.size();j++){
                q++;Span answer=group.get(j);
                if(j>0){int t=group.get(j-1).end;if(answer.start-t>=1000&&answer.start-t<=12000)result.add(new Hit(q,t,false));}
                else {
                    // Usually the spoken number and the question are separated by a short pause.
                    // Start before the number, not after it. This is an estimate, not a transcript.
                    ArrayList<Span> nearby=new ArrayList<>();
                    for(Span s:spans)if(s.length()>=360&&s.length()<=3500&&answer.start-s.end>=1000&&answer.start-s.end<=12000)nearby.add(s);
                    if(nearby.size()>=2){
                        Span before=nearby.get(nearby.size()-2), after=nearby.get(nearby.size()-1);
                        if(after.start-before.end>=200&&after.start-before.end<=3500)result.add(new Hit(q,before.end,true));
                    }
                }
            }
        }
        result.sort(Comparator.comparingInt(h->h.ms));
        return result;
    }
    static int sectionA(List<Span> spans,int firstAnswer){
        ArrayList<Span> strong=new ArrayList<>();
        for(Span s:spans)if(s.length()>=650 && s.end<firstAnswer)strong.add(s);
        int best=-1;
        for(int i=1;i+1<strong.size();i++){
            Span prev=strong.get(i-1), before=strong.get(i), after=strong.get(i+1);
            int voice=after.start-before.end;
            if(before.end<15000 || before.end>firstAnswer-15000)continue;
            if(before.length()<950||voice<350||voice>2200||before.start-prev.end<10000)continue;
            if(best!=-1)return -1; // ambiguous headings must be marked manually
            best=before.end;
        }
        return best;
    }
}
