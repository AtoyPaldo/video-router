package com.videorouter.local;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Small ISO BMFF writer for one AVC track (no B frames) and optional AAC-LC 48 kHz stereo.
 * All fragments are movie-fragment relative. No recording or temporary file is required. */
final class Mp4 {
    private static byte[] u16(int n) { return new byte[]{(byte)(n>>>8),(byte)n}; }
    private static byte[] ints(int... nums) {
        byte[] out = new byte[nums.length * 4];
        int i=0;
        for (int n : nums) {
            out[i++]=(byte)(n>>>24); out[i++]=(byte)(n>>>16);
            out[i++]=(byte)(n>>>8); out[i++]=(byte)n;
        }
        return out;
    }
    private static byte[] raw(int... values) {
        byte[] r = new byte[values.length];
        for(int i=0;i<r.length;i++) r[i]=(byte)values[i];
        return r;
    }
    private static byte[] ascii(String s) { return s.getBytes(StandardCharsets.US_ASCII); }
    static byte[] join(byte[]... parts) {
        int size=0; for(byte[] p:parts) size+=p.length;
        byte[] b=new byte[size]; int off=0;
        for(byte[] p:parts) { System.arraycopy(p,0,b,off,p.length); off+=p.length; }
        return b;
    }
    private static byte[] box(String type,byte[]... parts) {
        byte[] data=join(parts);
        return join(ints(data.length+8),ascii(type),data);
    }
    private static final byte[] MATRIX=ints(65536,0,0,0,65536,0,0,0,0x40000000);
    static final class Config {
        final String mime;
        final byte[] init;
        final boolean sound;
        Config(int w,int h,byte[] sps,byte[] pps,boolean audio) {
            if(sps.length<4 || pps.length<2) throw new IllegalArgumentException("Missing AVC headers");
            sound=audio;
            String profile=String.format(Locale.US,"%02X%02X%02X",sps[1]&255,sps[2]&255,sps[3]&255);
            mime="video/mp4; codecs=\"avc1."+profile+(audio?",mp4a.40.2":"")+"\"";
            byte[] avcc=box("avcC",raw(1,sps[1],sps[2],sps[3],255,225),u16(sps.length),sps,raw(1),u16(pps.length),pps);
            byte[] avc=box("avc1",new byte[6],u16(1),new byte[16],u16(w),u16(h),
                ints(0x480000,0x480000,0),u16(1),new byte[32],u16(24),u16(65535),avcc);
            byte[] none=new byte[0];
            byte[] mvhd=box("mvhd",ints(0,0,0,1000,0,65536,0x01000000,0,0),MATRIX,new byte[24],ints(3));
            init=join(box("ftyp",ascii("iso6"),ints(1),ascii("iso6isommp41avc1")),
                box("moov",mvhd,track(1,w,h,avc),audio?track(2,0,0,aac()):none,
                box("mvex",trex(1),audio?trex(2):none)));
        }
    }
    private static byte[] trex(int id){return box("trex",ints(0,id,1,0,0,0));}
    private static byte[] aac(){
        // AudioSpecificConfig 0x1190: AAC-LC, sampling index 3, 2 channels.
        byte[] esds=box("esds",ints(0),raw(3,25,0,2,0,4,17,0x40,0x15,0,6,0),
                       ints(128000,128000),raw(5,2,0x11,0x90,6,1,2));
        return box("mp4a",new byte[6],u16(1),new byte[8],u16(2),u16(16),ints(0,48000<<16),esds);
    }
    private static byte[] track(int id,int w,int h,byte[] entry) {
        boolean v=id==1;
        byte[] tk=box("tkhd",ints(7,0,0,id,0,0,0,0,0,v?0:0x01000000),MATRIX,ints(w<<16,h<<16));
        byte[] md=box("mdhd",ints(0,0,0,v?90000:48000,0,0x55c40000));
        byte[] handler=box("hdlr",ints(0,0),ascii(v?"vide":"soun"),new byte[12],ascii(v?"Video\0":"Audio\0"));
        byte[] minf=box("minf",v?box("vmhd",ints(1,0,0)):box("smhd",ints(0,0)),
                box("dinf",box("dref",ints(0,1),box("url ",ints(1)))),
                box("stbl",box("stsd",ints(0,1),entry),box("stts",ints(0,0)),box("stsc",ints(0,0)),
                    box("stsz",ints(0,0,0)),box("stco",ints(0,0))));
        return box("trak",tk,box("mdia",md,handler,minf));
    }
    // The fragment layout never changes. Build the template once, then patch a single
    // allocation instead of creating dozens of arrays for every video and audio sample.
    private static final byte[] FRAGMENT=join(box("moof",box("mfhd",ints(0,0)),box("traf",
            box("tfhd",ints(0x020000,0)),box("tfdt",ints(0x01000000,0,0)),
            box("trun",ints(0x701,1,0,0,0,0)))),ints(0),ascii("mdat"));
    private static void put(byte[] dst,int at,int value){
        dst[at]=(byte)(value>>>24);dst[at+1]=(byte)(value>>>16);
        dst[at+2]=(byte)(value>>>8);dst[at+3]=(byte)value;
    }
    static byte[] fragment(int seq,int track,long time,int duration,boolean sync,byte[] data) {
        int n=FRAGMENT.length;
        byte[] dst=Arrays.copyOf(FRAGMENT,n+data.length);
        put(dst,20,seq);put(dst,44,track);put(dst,60,(int)(time>>>32));put(dst,64,(int)time);
        put(dst,n-24,n);put(dst,n-20,duration);put(dst,n-16,data.length);
        put(dst,n-12,sync?0x02000000:0x01010000);put(dst,n-8,data.length+8);
        System.arraycopy(data,0,dst,n,data.length);
        return dst;
    }
    // MediaCodec normally produces Annex B. Also accept AVCC lengths or a single raw NAL.
    static List<byte[]> units(byte[] b) {
        List<byte[]> list=new ArrayList<>();
        if(b.length==0) return list;
        int k=0;
        while(k+4<=b.length){
            int n=((b[k]&255)<<24)|((b[k+1]&255)<<16)|((b[k+2]&255)<<8)|(b[k+3]&255);
            if(n<=0 || n>b.length-k-4) break;
            list.add(Arrays.copyOfRange(b,k+4,k+4+n)); k+=4+n;
        }
        if(k==b.length) return list;
        list.clear();
        int from=-1,zeros=0;
        for(int i=0;i<b.length;i++){
            if(b[i]==0){zeros++;continue;}
            if(b[i]==1 && zeros>=2){
                if(from>=0 && i-zeros>from) list.add(Arrays.copyOfRange(b,from,i-zeros));
                from=i+1;
            }
            zeros=0;
        }
        if(from<0) list.add(b);
        else if(from<b.length)list.add(Arrays.copyOfRange(b,from,b.length));
        return list;
    }
    static final class Avc {
        byte[] sps,pps;
        boolean key;
        byte[] convert(byte[] buffer) {
            // The caller transfers ownership. Common single-slice pages can be converted in place.
            if(buffer.length>4){
                int first=(buffer[0]<<24)|((buffer[1]&255)<<16)|((buffer[2]&255)<<8)|(buffer[3]&255);
                int t=buffer[4]&31;
                if((t==1 || t==5) && (first==1 || first==buffer.length-4)){
                    boolean single=true;
                    if(first==1){
                        for(int i=7;i<buffer.length;i++){
                            if(buffer[i]==1 && buffer[i-1]==0 && buffer[i-2]==0){single=false;break;}
                        }
                    }
                    if(single){
                        put(buffer,0,buffer.length-4);
                        key=t==5;return buffer;
                    }
                }
            }
            ByteArrayOutputStream out=new ByteArrayOutputStream(buffer.length+16);
            key=false; boolean slice=false;
            for(byte[] nal:units(buffer)){
                int type=nal[0]&31;
                if(type==7){sps=nal;continue;}
                if(type==8){pps=nal;continue;}
                if(type==9) continue;
                if(type==5) key=true;
                if(type==1 || type==5) slice=true;
                out.write(ints(nal.length),0,4);out.write(nal,0,nal.length);
            }
            return slice?out.toByteArray():null;
        }
    }
}
