package com.videorouter.local;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Platform-independent, testable search for the display/encoder intersection.
 * Negative modes are adaptive, positive modes are long-edge presets, zero is JPEG.
 */
final class StreamPlan {
    static final int MOTION=-1, DETAIL=-2;
    static final class Choice {
        final String codec;
        final int width,height,fps,bitrate,minRate;
        final boolean jpeg;
        Choice(String name,int w,int h,int rate,int bits,int minimum,boolean jpg){
            codec=name;width=w;height=h;fps=rate;bitrate=bits;minRate=minimum;jpeg=jpg;
        }
        long pixels(){return (long)width*height;}
        String label(){
            return String.format(Locale.US,"%d × %d · %d fps%s",width,height,fps,
                jpeg?"":String.format(Locale.US," · %.1f Mbps",bitrate/1e6));
        }
    }
    interface Limits {
        String name();
        int alignW();
        int alignH();
        int minW();
        int minH();
        int maxW();
        int maxH();
        int lowBits();
        int highBits();
        // Returns the highest usable integral rate at or below ceiling, or 0.
        int fpsAt(int w,int h,int ceiling);
    }
    private static int floor(int n,int a){return n/a*a;}
    private static int ceil(int n,int a){return (n+a-1)/a*a;}
    private static int scaled(int src,int longEdge,int nativeEdge,int align){
        return Math.min(floor(src,align),Math.max(align,(int)Math.round(src*(double)longEdge/nativeEdge/align)*align));
    }
    private static Choice at(Limits caps,int w,int h,int edge,int rate){
        int max=Math.max(w,h);
        int x=scaled(w,edge,max,caps.alignW()),y=scaled(h,edge,max,caps.alignH());
        if(x>caps.maxW()||y>caps.maxH()||x<caps.minW()||y<caps.minH()||x<2||y<2)return null;
        int fps=caps.fpsAt(x,y,rate);
        if(fps<=0 || fps>rate)return null;
        long wanted=Math.round((double)x*y*fps*0.115);
        int bits=(int)Math.min(caps.highBits(),Math.max(Math.max(1500000,caps.lowBits()),wanted));
        return new Choice(caps.name(),x,y,fps,bits,Math.min(bits,Math.max(caps.lowBits(),bits/4)),false);
    }
    /** Hardware size/rate limits are normally monotonic. Validate every returned candidate. */
    private static Choice largest(Limits caps,int w,int h,int floorEdge,int ceilingEdge,int rate,int need){
        int unit=w>=h?caps.alignW():caps.alignH();
        int lo=ceil(floorEdge,unit)/unit, hi=ceilingEdge/unit;
        Choice best=null;
        while(lo<=hi){
            int mid=(lo+hi)>>>1;
            Choice c=at(caps,w,h,mid*unit,rate);
            if(c!=null && c.fps>=need){best=c;lo=mid+1;}
            else hi=mid-1;
        }
        return best;
    }
    private static void add(List<Choice> options,Choice c){
        if(c==null)return;
        for(Choice x:options)if(x.width==c.width && x.height==c.height && x.fps==c.fps
            && (x.codec==null?c.codec==null:x.codec.equals(c.codec)))return;
        options.add(c);
    }
    static List<Choice> options(int w,int h,int peak,int mode,List<Limits> encoders){
        ArrayList<Choice> out=new ArrayList<>();
        int nativeEdge=Math.max(w,h);
        if(mode<0){
            for(Limits c:encoders){
                int max=Math.min(nativeEdge,w>=h?c.maxW():c.maxH());
                int low=(int)Math.ceil(nativeEdge*Math.max(c.minW()/(double)w,c.minH()/(double)h));
                // Search the entire supported interval. No arbitrary refresh-rate or size ceiling.
                int first=low;
                int alignment=w>=h?c.alignW():c.alignH();
                int aligned=ceil(first,alignment);
                if(aligned>max)aligned=floor(max,alignment);
                Choice bottom=at(c,w,h,aligned,peak);
                Choice nativeBest=largest(c,w,h,low,max,peak,1);
                if(nativeBest==null)continue;
                if(bottom==null)bottom=nativeBest;
                Choice motionBest=largest(c,w,h,low,max,peak,bottom.fps);
                if(motionBest!=null && motionBest.fps>=nativeBest.fps)add(out,motionBest);
                add(out,nativeBest);
                for(int fps:new int[]{peak,120,90,60,48,30}){
                    if(fps>peak || fps>bottom.fps)continue;
                    Choice fit=largest(c,w,h,low,max,fps,fps);
                    if(fit!=null && Math.max(fit.width,fit.height)>=aligned)add(out,fit);
                }
            }
            out.sort((a,b)->{
                int pixels=Long.compare(b.pixels(),a.pixels()),fps=Integer.compare(b.fps,a.fps);
                return mode==MOTION?(fps!=0?fps:pixels):(pixels!=0?pixels:fps);
            });
            // Retry a supported slower rate at the same size if a fast configuration is rejected.
            ArrayList<Choice> retries=new ArrayList<>();
            for(Choice c:out){
                for(Limits cap:encoders)if(c.codec.equals(cap.name())){
                    for(int r:new int[]{60,30})if(c.fps>r){
                        Choice retry=at(cap,w,h,Math.max(c.width,c.height),r);
                        if(retry!=null)add(retries,retry);
                    }
                }
            }
            for(Choice c:retries)add(out,c);
        }
        if(mode!=0){
            int start=mode<0?1920:mode;
            for(int edge:new int[]{1920,1280,960}){
                if(edge>start)continue;
                int e=Math.min(edge,nativeEdge);
                int x=scaled(w,e,nativeEdge,16),y=scaled(h,e,nativeEdge,16);
                if(x<16 || y<16)continue;
                int rate=edge==1920?7000000:edge==1280?4000000:2200000;
                add(out,new Choice(null,x,y,30,rate,rate,false));
            }
        }
        int j=Math.min(nativeEdge,960);
        add(out,new Choice(null,scaled(w,j,nativeEdge,2),scaled(h,j,nativeEdge,2),10,0,0,true));
        return out;
    }
}
