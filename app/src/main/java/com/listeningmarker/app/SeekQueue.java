package com.listeningmarker.app;

/** Only one MediaPlayer seek may be in flight; newer requests replace the pending target. */
final class SeekQueue {
    private int inFlight=-1, target=-1;
    boolean busy(){return inFlight>=0;}
    int target(){return target;}
    int request(int ms){
        target=ms;
        if(busy())return -1;
        inFlight=ms;
        return ms;
    }
    int complete(){
        if(!busy())return -1;
        if(target!=inFlight){inFlight=target;return inFlight;}
        reset();return -1;
    }
    void reset(){inFlight=target=-1;}
}
