package com.videorouter.local;

/** Respond to a growing sender queue before reducing resolution. Low FPS alone may mean a still screen. */
final class RateControl {
    private int clear,pressureAtFloor;
    int update(StreamPlan.Choice choice,int bits,int depth,boolean viewing){
        if(choice.codec==null)return bits;
        // Allow normal keyframe bursts. Persistent backpressure drops the rate quickly.
        if(depth>=Math.max(8,Math.min(35,choice.fps/5))){
            clear=0;
            if(bits<=choice.minRate)pressureAtFloor++;
            else pressureAtFloor=0;
            return Math.max(choice.minRate,(int)(bits*0.72));
        }
        if(viewing && depth<=3){
            if(++clear>=8){
                clear=0;pressureAtFloor=0;
                return (int)Math.min(choice.bitrate,Math.ceil(bits*1.12));
            }
        }else clear=0;
        return bits;
    }
    boolean overloaded(){return pressureAtFloor>=3;}
}
