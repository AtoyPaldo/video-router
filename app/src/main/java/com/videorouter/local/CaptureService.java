package com.videorouter.local;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.hardware.display.*;
import android.media.projection.*;
import android.os.*;
import android.util.DisplayMetrics;
import android.view.*;
import java.io.*;
import java.util.List;
import java.util.Collections;
import java.util.Locale;

public final class CaptureService extends Service {
    static volatile boolean active;
    static volatile TouchChannel touch;
    private TouchChannel channel;
    private boolean watchingLock;
    private final BroadcastReceiver screenOff=new BroadcastReceiver(){
        @Override public void onReceive(Context c,Intent i){
            if(channel!=null)channel.revoke();
        }
    };
    static volatile String status="Ready",pin="",viewer="",details="";
    private final LiveFeed feed=new LiveFeed();
    private final Handler ui=new Handler(Looper.getMainLooper());
    private HandlerThread thread;
    private Handler work;
    private volatile boolean closing;
    private volatile LocalServer server;
    private MediaProjection projection;
    private DisplayManager dm;
    private VirtualDisplay display;
    private VideoPipe pipe;
    private PlaybackSound sound;
    private boolean audio,compat,hadFrame;
    private int limit,dpi,sourceW,sourceH;
    private String note="";
    private List<StreamPlan.Limits> encoders=Collections.emptyList();
    private List<StreamPlan.Choice> options;
    private StreamPlan.Choice target;
    private RateControl control;
    private int next,peak;
    private boolean stoppedByError;
    private final MediaProjection.Callback callback=new MediaProjection.Callback(){
        @Override public void onStop(){ui.post(()->{if(!closing)stopSelf();});}
        @Override public void onCapturedContentResize(int width,int height){
            if(width>0 && height>0 && !closing && (width!=sourceW || height!=sourceH))resize(width,height);
        }
    };
    private final DisplayManager.DisplayListener changes=new DisplayManager.DisplayListener(){
        @Override public void onDisplayAdded(int i){}
        @Override public void onDisplayRemoved(int i){}
        @Override public void onDisplayChanged(int i){
            if(i==Display.DEFAULT_DISPLAY && !closing){
                if(Build.VERSION.SDK_INT<34)readDisplay();
                syncOrientation();
            }
        }
    };
    @Override public IBinder onBind(Intent i){return null;}
    @Override public int onStartCommand(Intent i,int flags,int id){
        if(i==null || "STOP".equals(i.getAction())){stopSelf();return START_NOT_STICKY;}
        if("VIEW_ONLY".equals(i.getAction())){
            if(channel!=null)channel.revoke();
            if(!active)stopSelf();
            return START_NOT_STICKY;
        }
        if(active)return START_NOT_STICKY;
        active=true;status="Starting…";pin="";details="";viewer="";
        try{
            NotificationManager nm=getSystemService(NotificationManager.class);
            nm.createNotificationChannel(new NotificationChannel("broadcast","Screen broadcast",NotificationManager.IMPORTANCE_LOW));
            PendingIntent open=PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE);
            PendingIntent stop=PendingIntent.getService(this,1,new Intent(this,CaptureService.class).setAction("STOP"),PendingIntent.FLAG_IMMUTABLE);
            boolean enableTouch=i.getBooleanExtra("touch",false) && PcTouchService.ready();
            Notification.Builder notice=new Notification.Builder(this,"broadcast").setSmallIcon(R.drawable.vr_broadcast)
                .setContentTitle(getString(R.string.vr_app_name)+" is sharing your screen").setContentText("Tap to manage your broadcast")
                .setContentIntent(open).setOngoing(true);
            if(enableTouch){
                PendingIntent disable=PendingIntent.getService(this,2,
                    new Intent(this,CaptureService.class).setAction("VIEW_ONLY"),PendingIntent.FLAG_IMMUTABLE);
                notice.addAction(android.R.drawable.ic_menu_close_clear_cancel,"Revoke touch",disable);
            }
            startForeground(1,notice.addAction(android.R.drawable.ic_menu_close_clear_cancel,"Stop",stop).build());
            Intent grant=i.getParcelableExtra("permission");
            projection=getSystemService(MediaProjectionManager.class).getMediaProjection(i.getIntExtra("result",0),grant);
            if(projection==null)throw new IllegalStateException("Screen capture not approved");
            thread=new HandlerThread("VideoRouter-Capture");thread.start();work=new Handler(thread.getLooper());
            limit=i.getIntExtra("limit",StreamPlan.MOTION);compat=limit==0;
            audio=!compat && Build.VERSION.SDK_INT>=29 && i.getBooleanExtra("audio",false)
                && checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED;
            dm=getSystemService(DisplayManager.class);
            if(enableTouch){
                channel=new TouchChannel(PcTouchService.target());
                touch=channel;
                IntentFilter filter=new IntentFilter(Intent.ACTION_SCREEN_OFF);
                if(Build.VERSION.SDK_INT>=33)registerReceiver(screenOff,filter,Context.RECEIVER_NOT_EXPORTED);
                else registerReceiver(screenOff,filter);
                watchingLock=true;
            }
            work.post(this::begin);
        }catch(Exception e){error(e);}
        return START_NOT_STICKY;
    }
    private void begin(){
        if(closing)return;
        try{
            projection.registerCallback(callback,work);
            if(Build.VERSION.SDK_INT<34 || channel!=null)dm.registerDisplayListener(changes,work);
            if(limit<0){
                try{encoders=EncoderProbe.find();}
                catch(RuntimeException e){android.util.Log.w("VideoRouter","Using standard codec settings",e);}
            }
            readDisplay();
            if(pipe==null || closing)return;
            if(audio){
                sound=new PlaybackSound(projection,feed,()->work.post(this::audioUnavailable));
                sound.start();
            }
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();
            try(InputStream in=getAssets().open("receiver.html")){
                byte[] buf=new byte[8192];int n;
                while((n=in.read(buf))!=-1)bytes.write(buf,0,n);
            }
            LocalServer srv=new LocalServer(feed,bytes.toByteArray(),8080,channel);
            server=srv;
            if(closing){srv.close();return;}
            ui.post(()->{if(!closing){pin=srv.pin;status="Broadcasting";}});
            new Thread(()->{try{srv.run();}catch(IOException e){if(!closing)error(e);}},"VideoRouter-HTTP").start();
            work.post(report);
        }catch(Exception e){error(e);}
    }
    private void syncOrientation(){
        if(channel==null || sourceW<1 || sourceH<1)return;
        TouchChannel.Frame f=channel.geometry();
        if(f==null || f.width!=sourceW || f.height!=sourceH)channel.layout(sourceW,sourceH);
    }
    private void readDisplay(){
        DisplayMetrics m=new DisplayMetrics();
        dm.getDisplay(Display.DEFAULT_DISPLAY).getRealMetrics(m);
        dpi=m.densityDpi;
        if(sourceW!=m.widthPixels || sourceH!=m.heightPixels)resize(m.widthPixels,m.heightPixels);
    }
    private void resize(int w,int h){
        if(closing || stoppedByError || w<=1 || h<=1)return;
        if(sourceW==w && sourceH==h && pipe!=null)return;
        sourceW=w;sourceH=h;
        try{
            peak=limit<0?EncoderProbe.peak(dm.getDisplay(Display.DEFAULT_DISPLAY)):30;
            options=StreamPlan.options(w,h,peak,limit,encoders);
        }catch(RuntimeException e){
            android.util.Log.w("VideoRouter","Capabilities unavailable",e);
            peak=30;options=StreamPlan.options(w,h,30,limit,Collections.emptyList());
        }
        next=0;
        tryNext();
    }
    private void releasePipe(){
        if(display!=null)display.setSurface(null);
        if(pipe!=null){pipe.close();pipe=null;}
    }
    // Only codec configuration failures may retry. Never reuse the consent token
    // for a second createVirtualDisplay call, even when the first call failed.
    private void tryNext(){
        if(closing || stoppedByError)return;
        try{
            releasePipe();
            syncOrientation();
            while(next<options.size() && !closing){
                target=options.get(next++);compat=target.jpeg;
                feed.reset(compat);
                int w=target.width,h=target.height;
                pipe=new VideoPipe(w,h,compat,audio,work,feed,this::fallback);
                hadFrame=false;control=new RateControl();
                Surface surface;
                try{surface=pipe.open(target);}
                catch(IOException|RuntimeException e){
                    android.util.Log.w("VideoRouter","Rejected "+target.label()+" on "+target.codec,e);
                    pipe.close();pipe=null;continue;
                }
                if(closing){pipe.close();pipe=null;return;}
                if(display==null){
                    display=projection.createVirtualDisplay(getString(R.string.vr_app_name),w,h,dpi,
                        DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,surface,null,work);
                    if(display==null)throw new IllegalStateException("No virtual display");
                }else{
                    display.resize(w,h,dpi);
                    display.setSurface(surface);
                }
                if(compat){
                    audio=false;
                    if(sound!=null)sound.shutdown();
                }
                if(limit<0 && target.codec==null)note=compat?"JPEG fallback":"Using standard H.264 settings";
                else if(next>1)note="Fallback active";
                else if(!note.startsWith("Playback"))note="";
                android.util.Log.i("VideoRouter","Selected "+target.label()+" ("+target.codec+")");
                return;
            }
            if(!closing)throw new IllegalStateException("No compatible capture format");
        }catch(RuntimeException e){
            stoppedByError=true;
            if(pipe!=null){pipe.close();pipe=null;}
            error(e);
        }
    }
    private void fallback(){
        if(closing || stoppedByError)return;
        tryNext();
    }
    private void tune(){
        if(compat || target.codec==null)return;
        int rate=control.update(target,pipe.bitrate(),feed.pressure(),!viewer.isEmpty());
        if(rate!=pipe.bitrate())pipe.adjustBits(rate);
        if(control.overloaded()){
            // Skip modes that need at least as much bandwidth. Keep the existing projection.
            while(next<options.size() && !options.get(next).jpeg &&
                  options.get(next).bitrate>=target.bitrate)next++;
            if(next<options.size() && !options.get(next).jpeg)tryNext();
        }
    }
    private void audioUnavailable(){
        if(closing||!audio)return;
        audio=false;note="Playback capture unavailable";
        if(pipe!=null)pipe.videoOnly();
    }
    private final Runnable report=new Runnable(){
        @Override public void run(){
            if(closing || pipe==null)return;
            viewer=server.viewer();
            if(pipe.producedFrame)hadFrame=true;
            long idle=SystemClock.elapsedRealtime()-pipe.lastOutput;
            if(!hadFrame && !compat && idle>5000){fallback();}
            else if(!compat && idle>1500)pipe.requestKey();
            if(pipe==null)return;
            tune();
            if(pipe==null)return;
            details=String.format(Locale.US,"%s · %d × %d\n%d fps encoded · %d target%s\n%s",
                compat?"JPEG":"H.264",pipe.width,pipe.height,idle>1500?0:pipe.fps,target.fps,
                compat?"":String.format(Locale.US," · %.1f Mbps",pipe.bitrate()/1e6),
                audio?"Device audio · AAC":"Video only")+
                 (note.isEmpty()?"":"\n"+note);
            work.postDelayed(this,750);
        }
    };
    private void error(Exception e){
        android.util.Log.e("VideoRouter","Service error",e);
        ui.post(()->{if(!closing){status="Error: "+e.getMessage();stopSelf();}});
    }
    @Override public void onDestroy(){
        closing=true;
        if(channel!=null){channel.close();if(touch==channel)touch=null;}
        if(watchingLock)unregisterReceiver(screenOff);
        LocalServer srv=server;if(srv!=null)srv.close();
        if(work!=null)work.post(()->{
            if(server!=null)server.close();
            if(dm!=null && (Build.VERSION.SDK_INT<34 || channel!=null))dm.unregisterDisplayListener(changes);
            if(sound!=null)sound.shutdown();
            feed.reset(false);
            if(display!=null)display.release();
            if(pipe!=null)pipe.close();
            if(projection!=null){projection.unregisterCallback(callback);projection.stop();}
            thread.quitSafely();
        });
        else if(projection!=null)projection.stop();
        stopForeground(STOP_FOREGROUND_REMOVE);
        active=false;viewer="";details="";pin="";
        if(!status.startsWith("Error:"))status="Stopped";
        super.onDestroy();
    }
}
