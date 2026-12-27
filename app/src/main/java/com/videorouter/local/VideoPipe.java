package com.videorouter.local;

import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.media.*;
import android.os.*;
import android.view.Surface;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;

/** All codec callbacks and lifecycle operations run on the capture handler. */
final class VideoPipe implements AutoCloseable {
    final int width,height;
    final boolean legacy;
    private final Handler handler;
    private final LiveFeed feed;
    private final Runnable failure;
    private final Mp4.Avc avc=new Mp4.Avc();
    private MediaCodec codec;
    private ImageReader reader;
    private Bitmap bitmap;
    private ByteBuffer packed;
    private Surface input;
    private boolean closed, configured, sound;
    long lastOutput;
    boolean producedFrame;
    private long lastJpeg;
    private int frameCount;
    private long sampleStart;
    volatile int fps;

    VideoPipe(int w,int h,boolean jpg,boolean audio,Handler handler,LiveFeed feed,Runnable failure){
        width=w;height=h;legacy=jpg;sound=audio;this.handler=handler;this.feed=feed;this.failure=failure;
    }
    private int currentBits;
    int bitrate(){return currentBits;}
    boolean adjustBits(int value){
        if(closed || codec==null || value==currentBits)return false;
        Bundle b=new Bundle();b.putInt(MediaCodec.PARAMETER_KEY_VIDEO_BITRATE,value);
        try{codec.setParameters(b);currentBits=value;return true;}
        catch(RuntimeException e){android.util.Log.w("VideoRouter","Bitrate update unsupported",e);return false;}
    }
    Surface open(StreamPlan.Choice plan)throws IOException{
        currentBits=plan.bitrate;
        sampleStart=lastOutput=SystemClock.elapsedRealtime();
        if(legacy){
            reader=ImageReader.newInstance(width,height,PixelFormat.RGBA_8888,3);
            reader.setOnImageAvailableListener(this::photo,handler);
            return reader.getSurface();
        }
        MediaFormat fmt=MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC,width,height);
        fmt.setInteger(MediaFormat.KEY_COLOR_FORMAT,MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
        fmt.setInteger(MediaFormat.KEY_BIT_RATE,plan.bitrate);
        fmt.setInteger(MediaFormat.KEY_FRAME_RATE,plan.fps);
        fmt.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL,1);
        fmt.setInteger(MediaFormat.KEY_PROFILE,MediaCodecInfo.CodecProfileLevel.AVCProfileBaseline);
        fmt.setLong(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER,100000L);
        if(Build.VERSION.SDK_INT>=29){
            fmt.setFloat(MediaFormat.KEY_MAX_FPS_TO_ENCODER,(float)plan.fps);
            fmt.setInteger(MediaFormat.KEY_MAX_B_FRAMES,0);
        }
        if(plan.codec!=null){
            fmt.setInteger(MediaFormat.KEY_PRIORITY,0);
            fmt.setFloat(MediaFormat.KEY_OPERATING_RATE,(float)plan.fps);
            codec=MediaCodec.createByCodecName(plan.codec);
        }else codec=MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
        codec.setCallback(new MediaCodec.Callback(){
            @Override public void onInputBufferAvailable(MediaCodec c,int i){}
            @Override public void onError(MediaCodec c,MediaCodec.CodecException e){
                if(!closed)fail(e);
            }
            @Override public void onOutputFormatChanged(MediaCodec c,MediaFormat out){
                if(closed)return;
                try{
                    for(String k:new String[]{"csd-0","csd-1"}){
                        ByteBuffer b=out.getByteBuffer(k);
                        if(b!=null){b=b.duplicate();byte[] a=new byte[b.remaining()];b.get(a);avc.convert(a);}
                    }
                    configured=false;configureIfReady();
                }catch(RuntimeException e){fail(e);}
            }
            @Override public void onOutputBufferAvailable(MediaCodec c,int i,MediaCodec.BufferInfo info){
                if(closed)return;
                try{
                    byte[] raw;
                    try{
                        if(info.size<=0)return;
                        ByteBuffer b=c.getOutputBuffer(i);
                        if(b==null)return;
                        b.position(info.offset);b.limit(info.offset+info.size);
                        raw=new byte[info.size];b.get(raw);
                    }finally{c.releaseOutputBuffer(i,false);}
                    byte[] sample=avc.convert(raw);
                    configureIfReady();
                    if(configured && sample!=null){
                        markFrame(); feed.video(info.presentationTimeUs,avc.key,sample);
                    }
                }catch(RuntimeException e){fail(e);}
            }
        },handler);
        codec.configure(fmt,null,null,MediaCodec.CONFIGURE_FLAG_ENCODE);
        input=codec.createInputSurface();
        codec.start();
        feed.requestKey=()->handler.post(this::requestKey);
        return input;
    }
    private void configureIfReady(){
        if(!configured && avc.sps!=null && avc.pps!=null){
            feed.configure(new Mp4.Config(width,height,avc.sps,avc.pps,sound));configured=true;
        }
    }
    void videoOnly(){
        sound=false;configured=false;
        if(!closed&&!legacy){configureIfReady();requestKey();}
    }
    void requestKey(){
        if(closed || codec==null)return;
        Bundle b=new Bundle();b.putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME,0);
        try{codec.setParameters(b);}catch(RuntimeException ignored){}
    }
    private void fail(Exception e){
        android.util.Log.w("VideoRouter","Capture failed",e);
        handler.post(()->{if(!closed)failure.run();});
    }
    private void markFrame(){
        lastOutput=SystemClock.elapsedRealtime();frameCount++;producedFrame=true;
        if(lastOutput-sampleStart>=1000){
            fps=Math.round(frameCount*1000f/(lastOutput-sampleStart));frameCount=0;sampleStart=lastOutput;
        }
    }
    private void photo(ImageReader ir){
        if(closed)return;
        try(Image image=ir.acquireLatestImage()){
            long now=SystemClock.elapsedRealtime();
            if(image==null || now-lastJpeg<100)return;
            lastJpeg=now;
            Image.Plane plane=image.getPlanes()[0];
            if(plane.getPixelStride()!=4)throw new IllegalStateException("Unexpected pixel format");
            if(bitmap==null){
                bitmap=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);
                packed=ByteBuffer.allocateDirect(width*height*4);
            }
            ByteBuffer src=plane.getBuffer();int base=src.position(),end=src.limit();packed.clear();
            for(int y=0;y<height;y++){
                int pos=base+y*plane.getRowStride();
                src.limit(end);src.position(pos);src.limit(pos+width*4);packed.put(src);
            }
            packed.flip();bitmap.copyPixelsFromBuffer(packed);
            ByteArrayOutputStream out=new ByteArrayOutputStream(64*1024);
            if(bitmap.compress(Bitmap.CompressFormat.JPEG,70,out)){feed.jpeg=out.toByteArray();markFrame();}
        }catch(RuntimeException e){fail(e);}
    }
    @Override public void close(){
        closed=true;
        if(reader!=null)reader.close();
        if(bitmap!=null)bitmap.recycle();
        if(codec!=null){
            try{codec.stop();}catch(RuntimeException ignored){}
            try{codec.release();}catch(RuntimeException ignored){}
        }
        if(input!=null)input.release();
    }
}
