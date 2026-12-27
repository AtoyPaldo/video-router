package com.videorouter.local;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.app.KeyguardManager;
import android.content.Intent;
import android.graphics.Path;
import android.hardware.display.DisplayManager;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.accessibility.AccessibilityEvent;

/** Gesture output only. No accessibility events, window hierarchy, typing or key interception. */
public final class PcTouchService extends AccessibilityService {
    private static volatile PcTouchService connected;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Finger finger=new Finger();
    private GestureDescription.StrokeDescription stroke;
    private int lastX,lastY;
    private boolean busy;
    private final Runnable expired=this::releaseFinger;
    private KeyguardManager keyguard;
    private PowerManager power;
    private DisplayManager displays;
    private TouchChannel owner;
    private TouchChannel.Frame current;
    private long generation;
    static boolean ready(){return connected!=null;}
    static TouchChannel.Target target(){
        return new TouchChannel.Target(){
            @Override public boolean unlocked(){
                PcTouchService service=connected;
                return service!=null && service.usable();
            }
            @Override public void input(TouchChannel c,long grant,TouchChannel.Frame f,char op,int x,int y){
                PcTouchService service=connected;
                if(service!=null)service.main.post(()->service.receive(c,grant,f,op,x,y));
            }
            @Override public void release(){
                PcTouchService service=connected;
                if(service!=null)service.main.post(service::releaseFinger);
            }
        };
    }
    @Override protected void onServiceConnected(){
        super.onServiceConnected();
        keyguard=getSystemService(KeyguardManager.class);
        power=getSystemService(PowerManager.class);
        displays=getSystemService(DisplayManager.class);
        connected=this;
    }
    private boolean usable(){
        return connected==this && power.isInteractive() && !keyguard.isKeyguardLocked();
    }
    private boolean matches(TouchChannel.Frame f){
        if(f==null || !usable())return false;
        Display d=displays.getDisplay(Display.DEFAULT_DISPLAY);
        // Android reports logical axes. Display rotation may update just after the
        // projection callback, so verify dimensions directly instead of caching the angle.
        if(d==null)return false;
        DisplayMetrics dm=new DisplayMetrics();d.getRealMetrics(dm);
        return f.width==dm.widthPixels && f.height==dm.heightPixels;
    }
    private void receive(TouchChannel c,long grant,TouchChannel.Frame f,char op,int x,int y){
        if(c!=CaptureService.touch || !c.permitted(grant,f) || !matches(f))return;
        owner=c;generation=grant;current=f;
        int px=Math.round(x/100000f*(f.width-1)),py=Math.round(y/100000f*(f.height-1));
        finger.input(op,px,py);
        main.removeCallbacks(expired);
        if(finger.pressed())main.postDelayed(expired,1500);
        pump();
    }
    private void releaseFinger(){
        main.removeCallbacks(expired);
        finger.release();pump();
    }
    private void pump(){
        if(busy)return;
        if(owner==null || owner!=CaptureService.touch || !owner.permitted(generation,current) || !matches(current))
            finger.release();
        Finger.Segment s=finger.next();
        if(s==null)return;
        Path p=new Path();
        if(s.start)p.moveTo(s.x,s.y);
        else{
            if(stroke==null){finger.reset();return;}
            p.moveTo(lastX,lastY);
            if(lastX!=s.x || lastY!=s.y)p.lineTo(s.x,s.y);
        }
        try{
            // Keep the Android pointer held between segments, even when the mouse is stationary.
            GestureDescription.StrokeDescription next=s.start?
                new GestureDescription.StrokeDescription(p,0,18,true):
                stroke.continueStroke(p,0,s.end?12:16,!s.end);
            GestureDescription g=new GestureDescription.Builder().addStroke(next).build();
            busy=true;
            if(!dispatchGesture(g,new GestureResultCallback(){
                @Override public void onCompleted(GestureDescription gesture){
                    busy=false;stroke=s.end?null:next;
                    lastX=s.x;lastY=s.y;pump();
                }
                @Override public void onCancelled(GestureDescription gesture){reset();}
            },main))reset();
        }catch(RuntimeException badGesture){reset();}
    }
    private void reset(){
        busy=false;stroke=null;finger.reset();main.removeCallbacks(expired);
    }
    private void disconnect(){
        if(connected!=this)return;
        TouchChannel c=CaptureService.touch;if(c!=null)c.revoke();
        releaseFinger();connected=null;
    }
    @Override public void onAccessibilityEvent(AccessibilityEvent ignored){}
    @Override public void onInterrupt(){
        TouchChannel c=CaptureService.touch;if(c!=null)c.revoke();
        releaseFinger();
    }
    @Override public boolean onUnbind(Intent i){disconnect();return super.onUnbind(i);}
    @Override public void onDestroy(){disconnect();super.onDestroy();}
}
