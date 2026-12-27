package com.videorouter.local;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.*;
import android.hardware.*;
import android.view.*;
import android.view.animation.DecelerateInterpolator;
import android.widget.*;

/** Brushed surfaces are baked once. Only the reflection moves. */
final class Titanium {
    static Drawable surface(Context context){
        GradientDrawable base=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            new int[]{0xff202123,0xff292a2c,0xff18191b,0xff151618});
        BitmapDrawable grain=(BitmapDrawable)context.getDrawable(R.drawable.satin);
        grain.setTileModeXY(Shader.TileMode.REPEAT,Shader.TileMode.REPEAT);
        return new LayerDrawable(new Drawable[]{base,grain});
    }
    static void click(View view) {
        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
    }
    static final class Glass extends View {
        private final Bitmap artwork;
        private final boolean isDial;
        private final Paint paint=new Paint(Paint.FILTER_BITMAP_FLAG|Paint.ANTI_ALIAS_FLAG);
        private final Paint light=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint shade=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF box=new RectF();
        private final Path mask=new Path();
        private final Matrix position=new Matrix();
        private LinearGradient shine;
        private float pitch,roll;

        Glass(Context ctx,boolean dial){
            super(ctx);isDial=dial;
            artwork=BitmapFactory.decodeResource(getResources(),dial?R.drawable.dial:R.drawable.vr_glass);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
        @Override protected void onSizeChanged(int w,int h,int oldW,int oldH){
            float m=Math.min(w,h),r=m*.455f;
            box.set(w*.5f-r,h*.5f-r,w*.5f+r,h*.5f+r);
            if(!isDial){
                mask.rewind();mask.addRoundRect(box,r*.49f,r*.49f,Path.Direction.CW);
            }
            shine=new LinearGradient(0,0,w*.88f,h*.68f,
                new int[]{0x00ffffff,0x1bffffff,0x4dffffff,0x08ffffff,0x00ffffff},
                new float[]{0,.24f,.4f,.48f,.76f},Shader.TileMode.CLAMP);
            light.setShader(shine);
            shade.setShader(new RadialGradient(w*.5f,h*.54f,m*.46f,
                new int[]{0xff000000,0xb8000000,0x00000000},new float[]{0,.82f,1},Shader.TileMode.CLAMP));
        }
        void tilt(float x,float y){
            if(Math.abs(roll-x)+Math.abs(pitch-y)<.009f)return;
            roll=x;pitch=y;invalidate();
        }
        @Override protected void onDraw(Canvas g){
            if(isDial)g.drawRect(0,0,getWidth(),getHeight(),shade);
            if(!isDial){g.save();g.clipPath(mask);}
            g.drawBitmap(artwork,null,box,paint);
            if(!isDial)g.restore();
            if(shine==null)return;
            float cx=box.centerX(),cy=box.centerY();
            position.setRotate(roll*24,cx,cy);
            position.postTranslate(box.width()*(.44f*roll-.12f),box.height()*(.29f*pitch-.06f));
            shine.setLocalMatrix(position);
            if(isDial)g.drawCircle(cx,cy,.446f*box.width(),light);
            else {
                float p=box.width()*.056f,r=box.width()*.22f;
                g.drawRoundRect(box.left+p,box.top+p,box.right-p,box.bottom-p,r,r,light);
            }
        }
    }
    static final class Trigger extends LinearLayout{
        final Glass disc;
        Trigger(Context ctx){
            super(ctx);setOrientation(VERTICAL);setGravity(Gravity.CENTER);
            disc=new Glass(ctx,true);
            setClickable(true);setFocusable(true);
            setDefaultFocusHighlightEnabled(true);
        }
        @Override public CharSequence getAccessibilityClassName(){return Button.class.getName();}
        @Override protected void dispatchSetPressed(boolean down){
            super.dispatchSetPressed(down);
            if(disc==null||!ValueAnimator.areAnimatorsEnabled())return;
            float v=down?.948f:1;
            disc.animate().scaleX(v).scaleY(v).translationY(down?getResources().getDisplayMetrics().density*3:0)
                .setDuration(down?72:155).setInterpolator(new DecelerateInterpolator()).start();
        }
    }
    static final class Reflection implements SensorEventListener {
        private final SensorManager manager;
        private final Sensor sensor;
        private final Glass logo,disc;
        private boolean active;
        private float x,y;
        Reflection(Context context,Glass logo,Glass disc){
            this.logo=logo;this.disc=disc;
            manager=context.getSystemService(SensorManager.class);
            Sensor g=manager==null?null:manager.getDefaultSensor(Sensor.TYPE_GRAVITY);
            sensor=g==null&&manager!=null?manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER):g;
        }
        void enable(boolean enable){
            enable=enable&&sensor!=null&&ValueAnimator.areAnimatorsEnabled();
            if(active==enable)return;
            if(enable)active=manager.registerListener(this,sensor,40000);
            else {
                manager.unregisterListener(this);active=false;
                x=y=0;disc.tilt(0,0);logo.tilt(0,0);
            }
        }
        @Override public void onAccuracyChanged(Sensor s,int accuracy){}
        @Override public void onSensorChanged(SensorEvent event){
            if(!active||disc.getDisplay()==null)return;
            float a=event.values[0]/9.81f,b=event.values[1]/9.81f;
            float dx=a,dy=b;
            switch(disc.getDisplay().getRotation()){
                case Surface.ROTATION_90:dx=-b;dy=a;break;
                case Surface.ROTATION_180:dx=-a;dy=-b;break;
                case Surface.ROTATION_270:dx=b;dy=-a;break;
            }
            x+=.20f*(Math.max(-1,Math.min(1,-dx*1.8f))-x);
            y+=.20f*(Math.max(-1,Math.min(1,dy*1.65f-.75f))-y);
            logo.tilt(x,y);disc.tilt(x,y);
        }
    }
}
