package com.videorouter.local;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Desktop integration test. Input: FFmpeg Annex B files with AUDs plus 48 kHz stereo ADTS. */
public final class StreamCheck {
    static final int PORT=18769;
    static HttpURLConnection request(String path,String pin,String cookie) throws Exception {
        HttpURLConnection c=(HttpURLConnection)new URL("http://127.0.0.1:"+PORT+path).openConnection();
        c.setReadTimeout(5000);
        if(pin!=null){c.setRequestMethod("POST");c.setRequestProperty("X-Pin",pin);}
        if(cookie!=null)c.setRequestProperty("Cookie",cookie);
        return c;
    }
    static void check(boolean ok) {if(!ok)throw new AssertionError();}
    static byte[] read(String p)throws IOException{return Files.readAllBytes(Paths.get(p));}
    static void run(LiveFeed feed,String cookie,int width,int height,boolean audio,int fps,int seconds) throws Exception {
        String name=width+"x"+height;
        List<byte[]> access=new ArrayList<>();
        ByteArrayOutputStream buf=new ByteArrayOutputStream();
        for(byte[] nal:Mp4.units(read(name+".264"))){
            if((nal[0]&31)==9 && buf.size()>0){access.add(buf.toByteArray());buf.reset();}
            buf.write(new byte[]{0,0,0,1});buf.write(nal);
        }
        access.add(buf.toByteArray());check(access.size()==fps*seconds);
        byte[] adts=read("test.aac");
        Mp4.Avc avc=new Mp4.Avc();
        avc.convert(access.get(0));check(avc.key);
        feed.reset(false);feed.configure(new Mp4.Config(width,height,avc.sps,avc.pps,audio));
        HttpURLConnection c=request("/stream",null,cookie);
        check(c.getResponseCode()==200 && c.getContentType().contains("mp4a")==audio);
        check(request("/stream",null,cookie).getResponseCode()==503);
        try(InputStream in=c.getInputStream();OutputStream file=Files.newOutputStream(Paths.get(name+(audio?"-av":"-v")+".mp4"))){
            Throwable[] failure={null};
            Thread producer=new Thread(()->{
                try{
                    int offset=0,index=0;
                    for(int i=0;i<fps*seconds;i++){
                        byte[] frame=avc.convert(access.get(i));check(frame!=null);
                        feed.video(i*1000000L/fps,avc.key,frame);
                        if(audio)while(index*1024L*fps<(i+1)*48000L){
                            int n=(adts[offset+3]&3)*2048+(adts[offset+4]&255)*8+((adts[offset+5]&255)>>>5);
                            feed.audio(Arrays.copyOfRange(adts,offset+7,offset+n));offset+=n;index++;
                        }
                        Thread.sleep(Math.max(1,750/fps));
                    }
                    feed.video(seconds*1000000L,true,avc.convert(access.get(0)));
                    Thread.sleep(170);
                }catch(Throwable e){failure[0]=e;}
                finally{feed.reset(false);}
            });
            producer.start();in.transferTo(file);producer.join();if(failure[0]!=null)throw new AssertionError(failure[0]);
        }
    }
    public static void main(String[] args)throws Exception{
        LiveFeed feed=new LiveFeed();
        byte[] page=read(args[0]);
        String cookie;
        try(LocalServer s=new LocalServer(feed,page,PORT)){
            Thread t=new Thread(()->{try{s.run();}catch(IOException ignored){}}); t.start();
            check(Arrays.equals(page,request("/",null,null).getInputStream().readAllBytes()));
            check(request("/stream",null,null).getResponseCode()==401);
            check(request("/pair","no",null).getResponseCode()==403);
            HttpURLConnection pair=request("/pair",s.pin,null);check(pair.getResponseCode()==200);
            cookie=pair.getHeaderField("Set-Cookie").split(";")[0];
            for(int[] clip:new int[][]{{720,1280,30,3},{1280,720,30,3},{1080,2400,120,1},{1920,1080,144,1},{3840,2160,60,1}}){
                run(feed,cookie,clip[0],clip[1],true,clip[2],clip[3]);
                if(clip[2]==30)run(feed,cookie,clip[0],clip[1],false,clip[2],clip[3]);
            }
            feed.reset(true);feed.jpeg=new byte[]{1,2,3};
            check(Arrays.equals(feed.jpeg,request("/photo",null,cookie).getInputStream().readAllBytes()));
            for(int i=0;i<5;i++)check(request("/pair","x",null).getResponseCode()==403);
            check(request("/pair",s.pin,null).getResponseCode()==429);
        }
        try(LocalServer s=new LocalServer(feed,page,PORT)){
            new Thread(()->{try{s.run();}catch(IOException ignored){}}).start();
            check(request("/stream",null,cookie).getResponseCode()==401);
        }
        System.out.println("PASS: pairing, authorization, session invalidation, rate limit, single video viewer, reconnection, format change, JPEG route");
    }
}
