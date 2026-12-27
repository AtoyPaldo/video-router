package com.videorouter.local;
import java.util.*;

public class PlanCheck {
    static final class Codec implements StreamPlan.Limits {
        final int align,high;
        Codec(int align,int high){this.align=align;this.high=high;}
        public String name(){return "test-"+high;}
        public int alignW(){return align;}
        public int alignH(){return align;}
        public int minW(){return 64;}
        public int minH(){return 64;}
        public int maxW(){return 4096;}
        public int maxH(){return 4096;}
        public int lowBits(){return 100000;}
        public int highBits(){return 60000000;}
        public int fpsAt(int w,int h,int ceiling){
            int limit=Math.max(w,h)>1920?high:240;
            return Math.min(ceiling,limit);
        }
    }
    static void verify(boolean ok){if(!ok)throw new AssertionError();}
    static StreamPlan.Choice plan(int w,int h,int rate,int mode,StreamPlan.Limits... codecs){
        List<StreamPlan.Choice> list=StreamPlan.options(w,h,rate,mode,Arrays.asList(codecs));
        verify(list.get(list.size()-1).jpeg);
        for(StreamPlan.Choice c:list)verify(c.width<=w && c.height<=h && c.width>0 && c.height>0);
        return list.get(0);
    }
    public static void main(String[] args){
        Codec standard=new Codec(2,60),fast=new Codec(2,240);
        StreamPlan.Choice c=plan(1080,2400,120,-1,standard);
        verify(c.width==864 && c.height==1920 && c.fps==120);
        c=plan(1080,2400,120,-2,standard);
        verify(c.width==1080 && c.height==2400 && c.fps==60);
        c=plan(1080,2400,120,-1,standard,fast);
        verify(c.width==1080 && c.height==2400 && c.fps==120);
        c=plan(2400,1080,144,-1,fast);
        verify(c.width==2400 && c.height==1080 && c.fps==144);
        c=plan(2400,1080,60,-1,fast);
        verify(c.width==2400 && c.height==1080 && c.fps==60);
        c=plan(3840,2160,240,-2,fast);
        verify(c.width==3840 && c.height==2160 && c.fps==240 && c.bitrate==60000000);
        c=plan(2401,1081,165,-1,new Codec(16,240));
        verify(c.width==2400 && c.height==1072 && c.fps==165);
        verify(plan(2400,1080,144,-1).fps==30);
        verify(plan(2400,1080,144,0,fast).jpeg);
        verify(plan(2400,1080,120,1280,fast).width==1280);
        RateControl r=new RateControl();
        int bits=c.bitrate;
        for(int i=0;i<10;i++)bits=r.update(c,bits,2,true);
        verify(bits==c.bitrate);
        bits=r.update(c,bits,40,true);verify(bits<c.bitrate);
        int reduced=bits;
        for(int i=0;i<8;i++)bits=r.update(c,bits,1,true);
        verify(bits>reduced);
        for(int i=0;i<12;i++)bits=r.update(c,bits,80,true);
        verify(bits==c.minRate && r.overloaded());
        Mp4.Avc parser=new Mp4.Avc();
        byte[] key={0,0,0,1,0x65,1,2,3};
        verify(parser.convert(key)==key && parser.key && key[3]==4);
        byte[] access={0,0,0,1,0x41,10,20,0,0,1,0x41,33,44};
        byte[] converted=parser.convert(access);
        verify(!parser.key && converted.length==14 && converted[3]==3 && converted[10]==3);
        System.out.println("PASS auto selection, rotation, 16-pixel alignment, FPS vs detail, 60/120/144/165/240 Hz, rate control and NAL conversion");
    }
}
