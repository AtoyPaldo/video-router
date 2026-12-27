package com.videorouter.local;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.drawable.*;
import android.media.projection.MediaProjectionConfig;
import android.media.projection.MediaProjectionManager;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.net.*;
import java.util.*;

public final class MainActivity extends Activity {
    private static final int INK=0xfff8f8f9,DIM=0xffc1c3c7,GOOD=0xff93ebc7,WARN=0xffffaea7;
    private static final int[] LIMITS={StreamPlan.MOTION,StreamPlan.DETAIL,1280,1920,960,0};
    private static final String[] NAMES={"Max FPS","Max Detail","Balanced","Detail","Saver","Compatibility"};
    private static final String[] NOTES={
        "Auto · Favor the fastest frame rate",
        "Auto · Favor the highest resolution",
        "1280 px · 30 fps target",
        "1920 px · 30 fps target",
        "960 px · 30 fps with lower bandwidth",
        "JPEG · Up to 10 fps without audio"
    };
    private final Handler ui=new Handler(Looper.getMainLooper());
    private ScrollView root;
    private LinearLayout setup,live,top,controls,quality;
    private Titanium.Trigger trigger;
    private Titanium.Reflection reflection;
    private TextView startCaption,qualityValue,qualityRow,stop,info,key,keyLabel,viewer,address,
        error,controlStatus,allow,deny,restriction,message;
    private Switch audio,touchToggle;
    private LinearLayout soundRow,touchRow;
    private TouchChannel.Request displayed;
    private boolean returningFromSettings,requesting,resumed;
    private SharedPreferences prefs;
    private long nextAddress;
    private int mode;
    private Typeface bold,normal;
    private static final int FILL=-1,WRAP=-2;
    private int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private LinearLayout line(boolean vertical){
        LinearLayout l=new LinearLayout(this);
        l.setOrientation(vertical?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);
        l.setGravity(vertical?Gravity.CENTER_HORIZONTAL:Gravity.CENTER_VERTICAL);
        return l;
    }
    private void put(LinearLayout p,View v,int w,int h,float weight,int top){
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(w,h,weight);
        params.topMargin=dp(top);p.addView(v,params);
    }
    private void add(LinearLayout p,View v,int top){put(p,v,FILL,WRAP,0,top);}
    private TextView text(String content,int size,int color,boolean strong){
        TextView t=new TextView(this);
        t.setTypeface(strong?bold:normal);t.setTextSize(size);t.setTextColor(color);
        t.setText(content);t.setIncludeFontPadding(false);t.setGravity(Gravity.CENTER_VERTICAL);
        t.setLetterSpacing(strong?-.025f:0);t.setLineSpacing(dp(1),1f);
        return t;
    }
    private TextView label(LinearLayout parent,String s,int size,int color,int margin,boolean center){
        TextView t=text(s,size,color,false);if(center)t.setGravity(Gravity.CENTER);add(parent,t,margin);return t;
    }
    private void divider(LinearLayout p,int margin){
        View v=new View(this);v.setBackgroundColor(0x3dffffff);put(p,v,FILL,Math.max(1,dp(.7f)),0,margin);
    }
    private Drawable icon(int id,int size){
        Drawable d=getDrawable(id).mutate();d.setBounds(0,0,dp(size),dp(size));return d;
    }
    private void clickable(View v,View.OnClickListener callback){
        v.setFocusable(true);v.setClickable(true);
        v.setMinimumHeight(dp(50));v.setMinimumWidth(dp(48));
        GradientDrawable mask=new GradientDrawable();mask.setCornerRadius(dp(10));mask.setColor(Color.WHITE);
        v.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x33ffffff),null,mask));
        v.setOnClickListener(btn->{Titanium.click(btn);callback.onClick(btn);});
    }
    private TextView button(String title,boolean primary,View.OnClickListener callback){
        Button b=new Button(this);b.setTypeface(bold);b.setText(title);b.setAllCaps(false);
        b.setTextSize(16);b.setGravity(Gravity.CENTER);b.setTextColor(primary?0xff191a1b:INK);
        b.setStateListAnimator(null);b.setMinHeight(dp(52));
        clickable(b,callback);
        GradientDrawable surface=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            primary?new int[]{0xfff4f4f5,0xffc1c2c5,0xffe5e4e5}:new int[]{0xff414245,0xff303134});
        surface.setCornerRadius(dp(13));surface.setStroke(dp(1),primary?0xfff3f4f6:0xff525459);
        b.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x44676767),surface,null));
        b.setPadding(dp(14),dp(11),dp(14),dp(11));return b;
    }
    private TextView rowTitle(LinearLayout row,String title,int picture){
        TextView t=text(title,18,INK,false);
        t.setCompoundDrawables(icon(picture,23),null,null,null);t.setCompoundDrawablePadding(dp(13));
        put(row,t,0,WRAP,1,0);return t;
    }
    private LinearLayout row(LinearLayout parent){
        LinearLayout l=line(false);l.setMinimumHeight(dp(64));l.setPadding(0,dp(8),0,dp(8));
        add(parent,l,0);return l;
    }
    private Switch toggle(LinearLayout row,String name,int picture){
        TextView caption=rowTitle(row,name,picture);
        caption.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        Switch s=new Switch(this);
        s.setContentDescription(name);s.setShowText(false);s.setSplitTrack(false);
        s.setThumbTintList(null);s.setTrackTintList(null);
        s.setThumbDrawable(getDrawable(R.drawable.vr_switch_thumb));
        s.setTrackDrawable(getDrawable(R.drawable.vr_switch_track));
        s.setSwitchMinWidth(dp(52));s.setMinHeight(dp(48));s.setBackground(null);
        s.setGravity(Gravity.CENTER_VERTICAL|Gravity.END);
        put(row,s,WRAP,WRAP,0,0);
        clickable(row,v->s.toggle());
        row.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.setFocusable(false);
        s.setOnClickListener(Titanium::click);
        return s;
    }
    private void showHelp(){
        new AlertDialog.Builder(this).setTitle("Connect your PC")
            .setMessage("1. Turn on a private, password-protected hotspot and connect your PC.\n\n2. Tap Start broadcast and choose Entire screen.\n\n3. Run Open-VideoRouter.cmd on Windows or open the address shown here in your PC browser. Enter the six-digit code.\n\nFor sound, enable Device audio before you start. Android may ask for microphone permission to capture playback. The microphone is never used as a source.\n\nPC touch needs separate approval on your phone. Only use it with a trusted PC. Local traffic is unencrypted.")
            .setPositiveButton("Got it",null).show();
    }
    private void chooseQuality(){
        LinearLayout choices=line(true);
        choices.setPadding(dp(20),dp(10),dp(20),0);
        ScrollView scroll=new ScrollView(this);scroll.addView(choices);
        final AlertDialog d=new AlertDialog.Builder(this).setTitle("Stream quality")
            .setView(scroll).setNegativeButton("Cancel",null).create();
        for(int i=0;i<LIMITS.length;i++){
            final int choice=i;
            LinearLayout option=row(choices);LinearLayout words=line(true);
            put(option,words,0,WRAP,1,0);
            add(words,text(NAMES[i],17,i==mode?GOOD:INK,true),0);
            label(words,NOTES[i],14,DIM,2,false);
            if(i==mode){
                ImageView tick=new ImageView(this);tick.setImageResource(R.drawable.vr_tick);
                tick.setColorFilter(GOOD);put(option,tick,dp(22),dp(22),0,0);option.setSelected(true);
            }
            clickable(option,v->{mode=choice;syncQuality();save();d.dismiss();});
        }
        d.show();
    }
    private void syncQuality(){
        qualityValue.setText(NAMES[mode]);
        qualityValue.setTextColor(INK);
        quality.setContentDescription("Stream quality, "+NAMES[mode]+". "+NOTES[mode]);
        boolean supported=Build.VERSION.SDK_INT>=29&&mode!=5;
        soundRow.setEnabled(supported);audio.setEnabled(supported);
        soundRow.setAlpha(supported?1f:.68f);
        audio.setChecked(supported&&prefs.getBoolean("sound",false));
        restriction.setText(mode==5?"Compatibility mode sends video only.":"Device audio needs Android 10 or later.");
        restriction.setVisibility(supported?View.GONE:View.VISIBLE);
    }
    private void askForTouch(){
        new AlertDialog.Builder(this).setTitle("Enable PC touch?")
            .setMessage("In Accessibility, enable "+getString(R.string.touch_label)+", then return here. A PC you approve can tap and drag across other apps on your unlocked phone. The service cannot read window contents. Only approve a PC you trust.")
            .setNegativeButton("Cancel",null)
            .setPositiveButton("Open settings",(d,w)->{
                try{
                    returningFromSettings=true;
                    startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                }catch(ActivityNotFoundException noSettings){
                    returningFromSettings=false;
                    Toast.makeText(this,"Open Android Settings and find Accessibility",Toast.LENGTH_LONG).show();
                }
            }).show();
    }
    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);
        prefs=getSharedPreferences("settings",MODE_PRIVATE);
        mode=Math.max(0,Math.min(NAMES.length-1,prefs.getInt("v3mode",0)));
        requesting=saved!=null&&saved.getBoolean("asking");
        returningFromSettings=saved!=null&&saved.getBoolean("setupTouch");
        bold=getResources().getFont(R.font.label_bold);normal=getResources().getFont(R.font.label_regular);
        Configuration cfg=getResources().getConfiguration();
        int w=cfg.screenWidthDp,h=cfg.screenHeightDp;
        boolean wide=w>=640 && w>h;
        boolean compact=!wide&&h<710;
        int pad=w<360?19:26;
        root=new ScrollView(this);root.setFillViewport(true);root.setBackground(Titanium.surface(this));
        root.setOnApplyWindowInsetsListener((v,in)->{
            v.setPadding(in.getSystemWindowInsetLeft(),in.getSystemWindowInsetTop(),
                         in.getSystemWindowInsetRight(),in.getSystemWindowInsetBottom());return in;});
        LinearLayout panel=line(true);
        panel.setPadding(dp(pad),dp(wide||compact?10:18),dp(pad),dp(wide||compact?12:24));
        root.addView(panel,new ScrollView.LayoutParams(FILL,WRAP));setContentView(root);
        int cw=Math.min(w-2*pad,wide?910:536);
        top=line(false);put(panel,top,dp(cw),WRAP,0,0);
        Titanium.Glass logo=new Titanium.Glass(this,false);put(top,logo,dp(56),dp(56),0,0);
        TextView brand=text(getString(R.string.vr_app_name),w<360?21:25,INK,true);brand.setPadding(dp(8),0,0,0);
        put(top,brand,0,WRAP,1,0);
        ImageButton help=new ImageButton(this);help.setImageResource(R.drawable.vr_help);
        help.setContentDescription("Connection help");clickable(help,v->showHelp());
        put(top,help,dp(48),dp(50),0,0);
        setup=line(!wide);put(panel,setup,dp(cw),WRAP,1,0);
        trigger=new Titanium.Trigger(this);
        int size=wide?Math.min(245,Math.max(152,h-182)):
            Math.min(342,Math.round(Math.min(cw*.87f,compact?Math.max(150,h-437):h*.372f)));
        if(wide)put(setup,trigger,0,WRAP,1,0);else put(setup,trigger,FILL,WRAP,1,0);
        trigger.setPadding(0,dp(wide||compact?4:16),0,dp(wide||compact?6:24));
        put(trigger,trigger.disc,dp(size),dp(size),0,0);
        startCaption=text("Start broadcast",wide||compact?22:27,INK,true);
        startCaption.setGravity(Gravity.CENTER);add(trigger,startCaption,3);
        startCaption.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        trigger.setContentDescription("Start broadcast");
        trigger.setOnClickListener(v->begin());
        reflection=new Titanium.Reflection(this,logo,trigger.disc);
        controls=line(true);
        if(wide)put(setup,controls,0,WRAP,1.18f,0);else add(setup,controls,0);
        error=label(controls,"",15,WARN,0,true);error.setVisibility(View.GONE);
        error.setPadding(0,dp(7),0,dp(14));
        error.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        divider(controls,0);
        quality=row(controls);
        qualityRow=rowTitle(quality,"Stream quality",R.drawable.vr_screen);
        qualityValue=text("",16,DIM,false);
        qualityValue.setCompoundDrawables(null,null,icon(R.drawable.vr_next,18),null);
        qualityValue.setCompoundDrawablePadding(dp(4));qualityValue.setMaxWidth(dp((int)(cw*.43f)));
        qualityValue.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
        put(quality,qualityValue,WRAP,WRAP,0,0);
        qualityRow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        qualityValue.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        clickable(quality,v->chooseQuality());quality.setMinimumHeight(dp(64));
        divider(controls,0);
        soundRow=row(controls);audio=toggle(soundRow,"Device audio",R.drawable.vr_sound);
        restriction=label(controls,"",14,DIM,0,false);
        restriction.setPadding(0,0,0,dp(10));
        divider(controls,0);
        touchRow=row(controls);touchToggle=toggle(touchRow,"PC touch",R.drawable.vr_hand);
        divider(controls,0);
        syncQuality();
        audio.setOnCheckedChangeListener((b,on)->{if(b.isEnabled())save();});
        touchToggle.setChecked(saved!=null&&saved.getBoolean("touchChoice")&&PcTouchService.ready());
        touchToggle.setOnCheckedChangeListener((b,on)->{
            if(on&&!PcTouchService.ready()){touchToggle.setChecked(false);askForTouch();}
        });
        message=label(controls,"Connect your PC to this phone’s hotspot.",compact?15:17,DIM,0,true);
        message.setMaxWidth(dp(wide||compact?335:275));message.setGravity(Gravity.CENTER);
        message.setLayoutParams(new LinearLayout.LayoutParams(WRAP,WRAP));
        message.setPadding(0,dp(wide||compact?12:26),0,dp(wide||compact?0:9));
        label(controls,"Use a private hotspot. Traffic is unencrypted.",13,DIM,6,true);
        createLive(panel,Math.min(cw,548),wide);
    }
    private void createLive(LinearLayout panel,int width,boolean wide){
        live=line(true);put(panel,live,dp(width),WRAP,1,16);
        stop=button("Stop broadcast",false,v->stopService(new Intent(this,CaptureService.class)));
        stop.setTextColor(WARN);
        if(wide)add(live,stop,0);
        viewer=text("Waiting for your PC",20,GOOD,true);
        viewer.setGravity(Gravity.CENTER);add(live,viewer,6);
        viewer.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        keyLabel=label(live,"Pairing code",16,DIM,22,true);
        key=text("",43,INK,true);key.setGravity(Gravity.CENTER);key.setTypeface(Typeface.MONOSPACE,Typeface.BOLD);
        key.setLetterSpacing(.075f);key.setFontFeatureSettings("tnum");add(live,key,3);
        key.setAutoSizeTextTypeUniformWithConfiguration(20,43,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        key.setMaxLines(1);
        controlStatus=label(live,"",16,INK,12,true);
        controlStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        allow=button("Allow PC touch",true,v->{
            TouchChannel c=CaptureService.touch;
            if(c!=null&&c.approve(displayed))updateControl();
        });
        allow.setFilterTouchesWhenObscured(true);add(live,allow,12);
        deny=button("Deny request",false,v->{
            TouchChannel c=CaptureService.touch;
            if(c!=null)c.revoke();
            updateControl();
        });add(live,deny,8);
        updateControl();
        divider(live,22);
        label(live,"Open on your PC",15,DIM,17,false);
        address=label(live,"",18,INK,5,false);address.setTextIsSelectable(true);
        label(live,"You can also run Open-VideoRouter.cmd on Windows.",14,DIM,7,false);
        divider(live,18);
        info=label(live,"",16,INK,17,false);
        info.setLineSpacing(dp(5),1);info.setFontFeatureSettings("tnum");
        put(live,new Space(this),1,dp(24),1,0);
        if(!wide)add(live,stop,0);
        label(live,"Keep your screen unlocked and your code private.",13,DIM,13,true);
        live.setVisibility(View.GONE);
    }
    private void updateControl(){
        TouchChannel c=CaptureService.touch;
        displayed=c==null?null:c.request();
        boolean enabled=c!=null && c.active();
        boolean pending=displayed!=null&&!enabled;
        allow.setVisibility(pending?View.VISIBLE:View.GONE);
        deny.setVisibility(displayed!=null?View.VISIBLE:View.GONE);
        set(deny,enabled?"Revoke PC touch":"Deny request");
        boolean ready=c!=null&&PcTouchService.ready();
        allow.setEnabled(ready);
        controlStatus.setTextColor(enabled?WARN:INK);
        if(c==null)set(controlStatus,"View only");
        else if(!ready)set(controlStatus,"PC touch unavailable. Check Accessibility.");
        else if(displayed==null)set(controlStatus,"View only · Select Request touch on your PC.");
        else if(enabled)set(controlStatus,"PC touch active · "+displayed.ip);
        else set(controlStatus,"PC touch request from "+displayed.ip+"\nOnly allow if the PC shows "+displayed.number+".");
    }
    private boolean wantsTouch(){return touchToggle.isChecked()&&PcTouchService.ready();}
    private boolean wantsAudio(){return Build.VERSION.SDK_INT>=29&&mode!=5&&audio.isChecked();}
    private void save(){
        SharedPreferences.Editor editor=prefs.edit().putInt("v3mode",mode);
        if(audio.isEnabled())editor.putBoolean("sound",audio.isChecked());
        editor.apply();
    }
    private void begin(){
        if(CaptureService.active||requesting)return;
        Titanium.click(trigger);
        requesting=true;nextAddress=0;save();
        returningFromSettings=false;reflect();
        trigger.setEnabled(false);
        if(wantsAudio()&&checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},10);
        else project();
    }
    private void reflect(){reflection.enable(resumed&&!requesting&&!CaptureService.active);}
    private void project(){
        MediaProjectionManager manager=getSystemService(MediaProjectionManager.class);
        Intent request=Build.VERSION.SDK_INT>=34&&wantsTouch()
            ?manager.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
            :manager.createScreenCaptureIntent();
        startActivityForResult(request,20);
    }
    @Override public void onRequestPermissionsResult(int code,String[] names,int[] results){
        super.onRequestPermissionsResult(code,names,results);
        if(code!=10)return;
        if(results.length==0||results[0]!=PackageManager.PERMISSION_GRANTED){
            audio.setChecked(false);save();Toast.makeText(this,"Continuing with video only",Toast.LENGTH_LONG).show();
        }
        project();
    }
    @Override protected void onActivityResult(int code,int result,Intent data){
        super.onActivityResult(code,result,data);if(code!=20)return;requesting=false;
        if(result!=RESULT_OK||data==null){trigger.setEnabled(true);reflect();return;}
        startForegroundService(new Intent(this,CaptureService.class)
            .putExtra("result",result).putExtra("permission",data).putExtra("limit",LIMITS[mode]).putExtra("audio",wantsAudio()).putExtra("touch",wantsTouch()));
    }
    private String addresses(){
        StringBuilder s=new StringBuilder();
        try{
            Enumeration<NetworkInterface> all=NetworkInterface.getNetworkInterfaces();
            while(all!=null&&all.hasMoreElements()){
                NetworkInterface nic=all.nextElement();
                if(nic.isLoopback()||!nic.isUp()||nic.getName().startsWith("rmnet"))continue;
                for(InetAddress a:Collections.list(nic.getInetAddresses()))
                    if(a instanceof Inet4Address&&a.isSiteLocalAddress())
                        s.append("http://").append(a.getHostAddress()).append(":8080\n");
            }
        }catch(Exception ignored){}
        return s.length()==0?"On your PC, use the Wi-Fi gateway with port 8080.":s.toString().trim();
    }
    private static void set(TextView t,String value){
        if(!value.contentEquals(t.getText()))t.setText(value);
    }
    private final Runnable refresh=new Runnable(){
        @Override public void run(){
            boolean on=CaptureService.active;
            if(on!=(live.getVisibility()==View.VISIBLE)){
                setup.setVisibility(on?View.GONE:View.VISIBLE);
                live.setVisibility(on?View.VISIBLE:View.GONE);
                root.scrollTo(0,0);reflect();
            }
            String status=CaptureService.status;
            error.setVisibility(!on&&status.startsWith("Error:")?View.VISIBLE:View.GONE);
            if(error.getVisibility()==View.VISIBLE)set(error,status);
            trigger.setEnabled(!requesting&&!on);
            set(startCaption,requesting?"Waiting for approval":"Start broadcast");
            if(!startCaption.getText().equals(trigger.getContentDescription()))
                trigger.setContentDescription(startCaption.getText());
            if(returningFromSettings&&PcTouchService.ready()){
                returningFromSettings=false;touchToggle.setChecked(true);
            }
            if(!on&&!returningFromSettings&&touchToggle.isChecked()&&!PcTouchService.ready())touchToggle.setChecked(false);
            if(on){
                touchToggle.setChecked(false);updateControl();
                String ip=CaptureService.viewer;
                boolean paired=!ip.isEmpty();
                set(key,CaptureService.pin.isEmpty()?"…":CaptureService.pin);
                key.setVisibility(paired?View.GONE:View.VISIBLE);
                keyLabel.setVisibility(paired?View.GONE:View.VISIBLE);
                set(info,CaptureService.details);
                set(viewer,paired?"Connected to "+ip:CaptureService.pin.isEmpty()?"Starting broadcast…":"Waiting for your PC");
                if(SystemClock.elapsedRealtime()>=nextAddress){
                    set(address,addresses());nextAddress=SystemClock.elapsedRealtime()+4000;
                }
            }
            ui.postDelayed(this,600);
        }
    };
    @Override protected void onSaveInstanceState(Bundle b){
        b.putBoolean("asking",requesting);b.putBoolean("touchChoice",touchToggle.isChecked());
        b.putBoolean("setupTouch",returningFromSettings);super.onSaveInstanceState(b);
    }
    @Override protected void onResume(){
        super.onResume();resumed=true;ui.removeCallbacks(refresh);refresh.run();reflect();
    }
    @Override protected void onPause(){
        resumed=false;reflect();save();ui.removeCallbacks(refresh);super.onPause();
    }
}
