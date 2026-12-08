package com.listeningmarker.app;
public final class SeekQueueTest {
    private static void eq(int expected,int actual){if(expected!=actual)throw new AssertionError(expected+" != "+actual);}
    public static void main(String[] args){
        SeekQueue q=new SeekQueue();
        eq(1000,q.request(1000));eq(-1,q.request(2000));eq(-1,q.request(3000));eq(3000,q.target());
        eq(3000,q.complete());eq(-1,q.request(3000));eq(-1,q.complete());eq(-1,q.target());
        eq(5000,q.request(5000));eq(-1,q.request(1000));eq(1000,q.complete());eq(-1,q.complete());
        eq(1000,q.request(1000));eq(-1,q.request(1000));eq(-1,q.complete());
        eq(7000,q.request(7000));q.reset();eq(-1,q.complete());eq(0,q.request(0));eq(-1,q.complete());
        System.out.println("SeekQueue tests passed");
    }
}
