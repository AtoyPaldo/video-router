package com.videorouter.local;

import android.annotation.SuppressLint;
import android.annotation.TargetApi;
import android.media.*;
import android.media.projection.MediaProjection;
import android.os.SystemClock;
import java.nio.ByteBuffer;

/** API 29+. Uses playback capture exclusively; never falls back to the microphone. */
@TargetApi(29)
final class PlaybackSound extends Thread {
    private final LiveFeed feed;
    private final MediaProjection projection;
    private final Runnable failed;
    private volatile boolean alive=true;
    PlaybackSound(MediaProjection p,LiveFeed feed,Runnable failed){
        super("VideoRouter-AAC");projection=p;this.feed=feed;this.failed=failed;
    }
    void shutdown(){alive=false;interrupt();}
    @SuppressLint("MissingPermission")
    @Override public void run(){
        AudioRecord record=null;MediaCodec codec=null;
        try{
            AudioPlaybackCaptureConfiguration capture=new AudioPlaybackCaptureConfiguration.Builder(projection)
                .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                .addMatchingUsage(AudioAttributes.USAGE_GAME)
                .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN).build();
            AudioFormat pcm=new AudioFormat.Builder().setSampleRate(48000)
                .setChannelMask(AudioFormat.CHANNEL_IN_STEREO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build();
            int min=AudioRecord.getMinBufferSize(48000,AudioFormat.CHANNEL_IN_STEREO,AudioFormat.ENCODING_PCM_16BIT);
            if(min<=0)throw new IllegalStateException("No stereo recorder");
            record=new AudioRecord.Builder().setAudioFormat(pcm).setBufferSizeInBytes(Math.max(16384,min*2))
                .setAudioPlaybackCaptureConfig(capture).build();
            MediaFormat fmt=MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC,48000,2);
            fmt.setInteger(MediaFormat.KEY_AAC_PROFILE,MediaCodecInfo.CodecProfileLevel.AACObjectLC);
            fmt.setInteger(MediaFormat.KEY_BIT_RATE,128000);fmt.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE,4096);
            codec=MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
            codec.configure(fmt,null,null,MediaCodec.CONFIGURE_FLAG_ENCODE);codec.start();
            if(!alive)return;
            record.startRecording();
            if(record.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)throw new IllegalStateException("Recording unavailable");
            MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
            long samples=0,last=SystemClock.elapsedRealtime();
            byte[] data=new byte[4096];int n=0;
            while(alive){
                if(n<data.length){
                    int got=record.read(data,n,data.length-n,AudioRecord.READ_NON_BLOCKING);
                    if(got<0)throw new IllegalStateException("Audio read "+got);
                    if(got==0)SystemClock.sleep(5);
                    n+=got;
                }
                if(n==data.length){
                    int input=codec.dequeueInputBuffer(5000);
                    if(input>=0){
                        ByteBuffer buf=codec.getInputBuffer(input);buf.clear();buf.put(data);
                        codec.queueInputBuffer(input,0,n,samples*1000000L/48000,0);
                        samples+=1024;n=0;
                    }
                }
                while(alive){
                    int idx=codec.dequeueOutputBuffer(info,0);
                    if(idx==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED)continue;
                    if(idx<0)break;
                    try{
                        if(info.size>0 && (info.flags&MediaCodec.BUFFER_FLAG_CODEC_CONFIG)==0){
                            ByteBuffer b=codec.getOutputBuffer(idx);
                            b.position(info.offset);b.limit(info.offset+info.size);
                            byte[] sample=new byte[info.size];b.get(sample);
                            feed.audio(sample); last=SystemClock.elapsedRealtime();
                        }
                    }finally{codec.releaseOutputBuffer(idx,false);}
                }
                if(SystemClock.elapsedRealtime()-last>3000)throw new IllegalStateException("Audio timeout");
            }
        }catch(Exception e){
            if(alive){android.util.Log.w("VideoRouter","Device audio unavailable",e);failed.run();}
        }finally{
            if(record!=null){try{record.stop();}catch(RuntimeException ignored){}record.release();}
            if(codec!=null){try{codec.stop();}catch(RuntimeException ignored){}codec.release();}
        }
    }
}
