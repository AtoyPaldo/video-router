package com.videorouter.local;

import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaFormat;
import android.os.Build;
import android.util.Log;
import android.view.Display;
import java.util.ArrayList;
import java.util.Locale;
import java.util.List;

/** Enumerate surface-input AVC encoders without creating a device or changing refresh settings. */
final class EncoderProbe implements StreamPlan.Limits {
    private static final String AVC=MediaFormat.MIMETYPE_VIDEO_AVC;
    private final String name;
    private final MediaCodecInfo.VideoCapabilities caps;
    private EncoderProbe(String name,MediaCodecInfo.VideoCapabilities video){this.name=name;caps=video;}

    static int peak(Display display){
        Display.Mode active=display.getMode();
        float hz=Math.max(display.getRefreshRate(),active.getRefreshRate());
        for(Display.Mode m:display.getSupportedModes()){
            if(m.getPhysicalWidth()==active.getPhysicalWidth() && m.getPhysicalHeight()==active.getPhysicalHeight())
                hz=Math.max(hz,m.getRefreshRate());
        }
        return hz>=1 && Float.isFinite(hz)?Math.round(hz):60;
    }
    static List<StreamPlan.Limits> find(){
        List<StreamPlan.Limits> hardware=new ArrayList<>(),software=new ArrayList<>();
        for(MediaCodecInfo info:new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()){
            if(!info.isEncoder() || (Build.VERSION.SDK_INT>=29 && info.isAlias()))continue;
            boolean avc=false;
            for(String type:info.getSupportedTypes())if(AVC.equalsIgnoreCase(type))avc=true;
            if(!avc)continue;
            try{
                MediaCodecInfo.CodecCapabilities c=info.getCapabilitiesForType(AVC);
                boolean surface=false;
                for(int f:c.colorFormats)if(f==MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)surface=true;
                if(!surface || c.getVideoCapabilities()==null)continue;
                String id=info.getName().toLowerCase(Locale.ROOT);
                boolean hw=Build.VERSION.SDK_INT>=29?info.isHardwareAccelerated():
                    !(id.startsWith("omx.google.")||id.startsWith("c2.android.")||id.startsWith("c2.google."));
                (hw?hardware:software).add(new EncoderProbe(info.getName(),c.getVideoCapabilities()));
            }catch(RuntimeException e){Log.w("VideoRouter","Skipping "+info.getName(),e);}
        }
        return hardware.isEmpty()?software:hardware;
    }
    @Override public String name(){return name;}
    @Override public int alignW(){return Math.max(2,caps.getWidthAlignment());}
    @Override public int alignH(){return Math.max(2,caps.getHeightAlignment());}
    @Override public int minW(){return caps.getSupportedWidths().getLower();}
    @Override public int minH(){return caps.getSupportedHeights().getLower();}
    @Override public int maxW(){return caps.getSupportedWidths().getUpper();}
    @Override public int maxH(){return caps.getSupportedHeights().getUpper();}
    @Override public int lowBits(){return caps.getBitrateRange().getLower();}
    @Override public int highBits(){return caps.getBitrateRange().getUpper();}
    @Override public int fpsAt(int w,int h,int ceiling){
        try{
            if(!caps.isSizeSupported(w,h))return 0;
            int rate=Math.min(ceiling,(int)Math.floor(caps.getSupportedFrameRatesFor(w,h).getUpper()));
            return rate>0 && caps.areSizeAndRateSupported(w,h,rate)?rate:0;
        }catch(IllegalArgumentException unsupported){return 0;}
    }
}
