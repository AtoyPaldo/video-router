package com.videorouter.local;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;

/** One viewer, one clock per connection. A slow reader is detached instead of backing up capture. */
final class LiveFeed {
    static final class Session {
        final Mp4.Config config;
        final ArrayBlockingQueue<byte[]> queue = new ArrayBlockingQueue<>(80);
        volatile boolean ended;
        int seq,peakDepth;
        long videoTicks, audioTicks, lastUs, firstUs;
        byte[] prev;
        boolean sync;
        Session(Mp4.Config config) {this.config=config;}
        void end() {ended=true;queue.clear();queue.offer(new byte[0]);}
        byte[] take() throws InterruptedException {return queue.poll(5,TimeUnit.SECONDS);}
        private void emit(byte[] bytes){
            if(!queue.offer(bytes)){peakDepth=80;end();}
            else peakDepth=Math.max(peakDepth,queue.size());
        }
        void video(long us,boolean key,byte[] bytes) {
            if(ended || (prev==null && !key))return;
            if(prev==null)firstUs=us;
            else{
                long delta=us-lastUs;
                if(delta>2_000_000){end();return;}
                // Round absolute timestamps so fractional ticks never accumulate over a long stream.
                int duration=(int)Math.max(1,delta>0?Math.round((us-firstUs)*0.09)-videoTicks:3000);
                emit(Mp4.fragment(++seq,1,videoTicks,duration,sync,prev));
                videoTicks+=duration;
            }
            prev=bytes;sync=key;lastUs=us;
        }
        void audio(byte[] bytes) {
            if(prev==null || ended || !config.sound)return;
            emit(Mp4.fragment(++seq,2,audioTicks,1024,true,bytes));
            audioTicks+=1024;
        }
    }
    private Session current;
    private int previousPeak;
    synchronized int pressure(){
        int peak=previousPeak; previousPeak=0;
        if(current!=null){peak=Math.max(peak,current.peakDepth);current.peakDepth=0;}
        return peak;
    }
    private Mp4.Config config;
    volatile byte[] jpeg;
    volatile boolean legacy;
    volatile Runnable requestKey;
    synchronized void reset(boolean jpg){
        if(current!=null)current.end();
        previousPeak=0; current=null; config=null; jpeg=null; legacy=jpg; requestKey=null;
    }
    synchronized void configure(Mp4.Config c){
        if(current!=null)current.end();
        current=null; config=c;
    }
    synchronized Session subscribe(){
        if(config==null)return null;
        if(current!=null && !current.ended)return null;
        current=new Session(config);
        if(requestKey!=null)requestKey.run();
        return current;
    }
    synchronized void release(Session s){
        s.end();if(current==s){previousPeak=Math.max(previousPeak,s.peakDepth);current=null;}
    }
    synchronized void video(long us,boolean key,byte[] sample){if(current!=null)current.video(us,key,sample);}
    synchronized void audio(byte[] sample){if(current!=null)current.audio(sample);}
}
