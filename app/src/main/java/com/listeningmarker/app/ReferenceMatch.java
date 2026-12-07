package com.listeningmarker.app;
import java.util.*;
import java.util.regex.*;
final class ReferenceMatch {
    static final Pattern WORD=Pattern.compile("[A-Za-z0-9]+(?:['’][A-Za-z]+)?");
    static final class Word {final String normalized;final int start,end;Word(String s,int a,int b){normalized=s.toLowerCase(Locale.US).replace('’','\'');start=a;end=b;}}
    static ArrayList<Word> words(String s){ArrayList<Word> w=new ArrayList<>();Matcher m=WORD.matcher(s);while(m.find())w.add(new Word(m.group(),m.start(),m.end()));return w;}
    static int distance(List<Word>a,List<Word>b){int[] row=new int[b.size()+1];for(int j=0;j<row.length;j++)row[j]=j;for(int i=1;i<=a.size();i++){int prev=row[0];row[0]=i;for(int j=1;j<row.length;j++){int old=row[j];row[j]=Math.min(Math.min(row[j]+1,row[j-1]+1),prev+(a.get(i-1).normalized.equals(b.get(j-1).normalized)?0:1));prev=old;}}return row[b.size()];}
    static final class Proposal{final int index;final String text;final double score;Proposal(int i,String t,double s){index=i;text=t;score=s;}}
    static ArrayList<Proposal> compare(List<String> cues,String reference){
        ArrayList<Word> ref=words(reference);ArrayList<Proposal> out=new ArrayList<>();int cursor=0;
        if(ref.size()>12000)throw new IllegalArgumentException("原文过长，请分批扫描");
        for(int i=0;i<cues.size();i++){
            ArrayList<Word> query=words(cues.get(i));int n=query.size();if(n<5||n>90)continue;
            int bestAt=-1,bestLen=0;double best=-1,second=-1;
            for(int at=cursor;at<ref.size();at++){
                boolean anchor=false;for(int k=0;k<Math.min(3,n);k++)for(int j=0;j<3&&at+j<ref.size();j++)if(query.get(k).normalized.equals(ref.get(at+j).normalized))anchor=true;
                if(!anchor)continue;
                double local=-1;int localLen=0;
                for(int len=Math.max(4,n-2);len<=n+2&&at+len<=ref.size();len++){
                    double score=1.0-(double)distance(query,ref.subList(at,at+len))/Math.max(n,len);
                    if(score>local){local=score;localLen=len;}
                }
                if(local>best){second=best;best=local;bestAt=at;bestLen=localLen;}else if(local>second)second=local;
            }
            if(bestAt<0||best<0.84||best-second<0.06)continue;
            int a=ref.get(bestAt).start,b=ref.get(bestAt+bestLen-1).end;
            while(b<reference.length()&&".,!?;:'\"".indexOf(reference.charAt(b))>=0)b++;
            String replacement=reference.substring(a,b).replaceAll("\\s+"," ").trim();
            cursor=bestAt+bestLen;
            if(!replacement.equals(cues.get(i).trim()))out.add(new Proposal(i,replacement,best));
        }
        return out;
    }
}