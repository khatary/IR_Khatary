package com.irkhatary.gamerecorder;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.graphics.PixelFormat;
import android.hardware.display.*;
import android.media.*;
import android.media.projection.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class RecorderService extends Service {
    public static final String ACTION_START="record.start", ACTION_PAUSE="record.pause", ACTION_RESUME="record.resume", ACTION_STOP="record.stop", ACTION_SHOW_FLOAT="record.float";
    private static final int NOTIFY_ID=731;
    private MediaProjection projection;
    private MediaRecorder recorder;
    private VirtualDisplay virtualDisplay;
    private WindowManager wm;
    private View floatPanel;
    private boolean recording=false, paused=false;
    private String outputPath="";
    private int width,height,density;

    @Override public void onCreate(){
        super.onCreate();
        wm=(WindowManager)getSystemService(WINDOW_SERVICE);
        android.util.DisplayMetrics dm=new android.util.DisplayMetrics();
        wm.getDefaultDisplay().getRealMetrics(dm); width=dm.widthPixels; height=dm.heightPixels; density=dm.densityDpi;
        createChannel();
    }
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        if(intent==null) return START_NOT_STICKY;
        String action=intent.getAction();
        if(ACTION_START.equals(action)) begin(intent);
        else if(ACTION_PAUSE.equals(action)) pause();
        else if(ACTION_RESUME.equals(action)) resume();
        else if(ACTION_STOP.equals(action)) stopRecording();
        else if(ACTION_SHOW_FLOAT.equals(action)) showFloating();
        return START_NOT_STICKY;
    }
    private void createChannel(){
        if(Build.VERSION.SDK_INT>=26){
            NotificationChannel c=new NotificationChannel("game_recorder","Game Recorder",NotificationManager.IMPORTANCE_LOW);
            c.setDescription("وضعیت ضبط صفحه"); ((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(c);
        }
    }
    private Notification notification(String title){
        Notification.Builder b=Build.VERSION.SDK_INT>=26?new Notification.Builder(this,"game_recorder"):new Notification.Builder(this);
        return b.setContentTitle("Game Recorder").setContentText(title).setSmallIcon(android.R.drawable.presence_video_online).setOngoing(recording).build();
    }
    private void begin(Intent intent){
        if(recording) return;
        try{
            boolean micForSession=getSharedPreferences("recorder",MODE_PRIVATE).getBoolean("mic",true);
            int foregroundTypes=ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION|(micForSession?ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE:0);
            if(Build.VERSION.SDK_INT>=29) startForeground(NOTIFY_ID,notification("در حال آماده‌سازی ضبط"),foregroundTypes); else startForeground(NOTIFY_ID,notification("در حال آماده‌سازی ضبط"));
            int result=intent.getIntExtra("resultCode",Activity.RESULT_CANCELED);
            Intent data;
            if(Build.VERSION.SDK_INT>=33) data=intent.getParcelableExtra("data",Intent.class); else data=(Intent)intent.getParcelableExtra("data");
            if(data==null || result!=Activity.RESULT_OK) throw new IllegalStateException("مجوز ضبط معتبر نیست");
            MediaProjectionManager m=(MediaProjectionManager)getSystemService(MEDIA_PROJECTION_SERVICE);
            projection=m.getMediaProjection(result,data);
            projection.registerCallback(new MediaProjection.Callback(){@Override public void onStop(){stopRecording();}},new Handler(Looper.getMainLooper()));
            android.content.SharedPreferences p=getSharedPreferences("recorder",MODE_PRIVATE);
            int fps=Math.max(15,Math.min(60,p.getInt("fps",30)));
            int bitrate=Math.max(2,Math.min(20,p.getInt("quality",8)))*1000000;
            File dir=new File(getExternalFilesDir(android.os.Environment.DIRECTORY_MOVIES),"GameRecorder");
            if(!dir.exists()&&!dir.mkdirs()) throw new IllegalStateException("پوشه ذخیره‌سازی ساخته نشد");
            String stamp=new SimpleDateFormat("yyyyMMdd_HHmmss",Locale.US).format(new Date());
            File out=new File(dir,"Game_"+stamp+".mp4"); outputPath=out.getAbsolutePath();
            recorder=new MediaRecorder();
            if(p.getBoolean("mic",true)){
                recorder.setAudioSource(MediaRecorder.AudioSource.MIC);
            }
            recorder.setVideoSource(MediaRecorder.VideoSource.SURFACE);
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            recorder.setOutputFile(outputPath);
            recorder.setVideoEncoder(MediaRecorder.VideoEncoder.H264);
            recorder.setVideoSize(width-(width%2),height-(height%2));
            recorder.setVideoFrameRate(fps); recorder.setVideoEncodingBitRate(bitrate);
            if(p.getBoolean("mic",true)){recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);recorder.setAudioSamplingRate(44100);recorder.setAudioEncodingBitRate(128000);}
            recorder.prepare();
            virtualDisplay=projection.createVirtualDisplay("GameRecorder",width,height,density,DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,recorder.getSurface(),null,null);
            recorder.start(); recording=true; paused=false; showFloating();
            ((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).notify(NOTIFY_ID,notification("ضبط در حال انجام است"));
            updateFloat();
        }catch(Exception e){cleanup(); stopForeground(true); stopSelf(); android.util.Log.e("GameRecorder","start failed",e);}
    }
    private void pause(){
        if(!recording||paused)return;
        if(Build.VERSION.SDK_INT>=24){try{recorder.pause();paused=true;((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).notify(NOTIFY_ID,notification("ضبط مکث شده است"));updateFloat();}catch(Exception e){android.util.Log.e("GameRecorder","pause",e);}}
    }
    private void resume(){
        if(!recording||!paused)return;
        if(Build.VERSION.SDK_INT>=24){try{recorder.resume();paused=false;((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).notify(NOTIFY_ID,notification("ضبط در حال انجام است"));updateFloat();}catch(Exception e){android.util.Log.e("GameRecorder","resume",e);}}
    }
    private void stopRecording(){
        if(recording){
            try{recorder.stop();}catch(Exception ignored){}
            recording=false;paused=false;
        }
        cleanup();
        ((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).cancel(NOTIFY_ID);
        stopForeground(true); hideFloating(); stopSelf();
    }
    private void cleanup(){
        if(virtualDisplay!=null){virtualDisplay.release();virtualDisplay=null;}
        if(recorder!=null){try{recorder.reset();}catch(Exception ignored){}try{recorder.release();}catch(Exception ignored){}recorder=null;}
        if(projection!=null){try{projection.stop();}catch(Exception ignored){}projection=null;}
    }
    private void showFloating(){
        if(!android.provider.Settings.canDrawOverlays(this) || floatPanel!=null) return;
        LinearLayout root=new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); root.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView bubble=new TextView(this);
        bubble.setText("●"); bubble.setTextColor(0xFFFFFFFF); bubble.setTextSize(25); bubble.setGravity(Gravity.CENTER);
        bubble.setBackground(new android.graphics.drawable.GradientDrawable(){ {setColor(0xFF6657F5);setShape(android.graphics.drawable.GradientDrawable.OVAL);setStroke(3,0xFFFFFFFF);} });
        int d=(int)(56*getResources().getDisplayMetrics().density);
        LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(d,d);
        root.addView(bubble,bp);
        LinearLayout controls=new LinearLayout(this); controls.setOrientation(LinearLayout.VERTICAL); controls.setPadding(10,8,10,8); controls.setBackgroundColor(0xEE151A2B); controls.setVisibility(View.GONE);
        TextView brand=new TextView(this); brand.setText("IR_Khatary • REC"); brand.setTextColor(0xFFFFFFFF); brand.setTextSize(12); controls.addView(brand);
        Button toggle=new Button(this); toggle.setText(recording?(paused?"ادامه ضبط":"مکث ضبط"):"ابتدا از برنامه ضبط را شروع کنید");
        toggle.setOnClickListener(v->{if(recording){if(paused)resume();else pause();}else {Intent launch=getPackageManager().getLaunchIntentForPackage(getPackageName());if(launch!=null){launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);startActivity(launch);}}}); controls.addView(toggle);
        Button stop=new Button(this); stop.setText("توقف ضبط"); stop.setOnClickListener(v->stopRecording()); controls.addView(stop);
        root.addView(controls,new LinearLayout.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT,WindowManager.LayoutParams.WRAP_CONTENT));
        bubble.setOnClickListener(v->{controls.setVisibility(controls.getVisibility()==View.VISIBLE?View.GONE:View.VISIBLE);});
        bubble.setOnTouchListener(new View.OnTouchListener(){
            float downX,downY; int startX,startY;
            public boolean onTouch(View v,android.view.MotionEvent e){
                if(e.getAction()==MotionEvent.ACTION_DOWN){downX=e.getRawX();downY=e.getRawY();WindowManager.LayoutParams q=(WindowManager.LayoutParams)root.getLayoutParams();startX=q.x;startY=q.y;return false;}
                if(e.getAction()==MotionEvent.ACTION_MOVE){float dx=e.getRawX()-downX,dy=e.getRawY()-downY;if(Math.abs(dx)+Math.abs(dy)>12){WindowManager.LayoutParams q=(WindowManager.LayoutParams)root.getLayoutParams();q.x=startX-(int)dx;q.y=startY+(int)dy;wm.updateViewLayout(root,q);return true;}}
                return false;
            }
        });
        WindowManager.LayoutParams lp=new WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT,WindowManager.LayoutParams.WRAP_CONTENT,Build.VERSION.SDK_INT>=26?WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY:WindowManager.LayoutParams.TYPE_PHONE,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,PixelFormat.TRANSLUCENT);
        lp.gravity=Gravity.TOP|Gravity.RIGHT; lp.x=16; lp.y=180;
        try{wm.addView(root,lp);floatPanel=root;}catch(Exception e){android.util.Log.e("GameRecorder","overlay",e);}
    }
    private void updateFloat(){if(floatPanel!=null){hideFloating();showFloating();}}
    private void hideFloating(){if(floatPanel!=null){try{wm.removeView(floatPanel);}catch(Exception ignored){}floatPanel=null;}}
    @Override public void onDestroy(){cleanup();hideFloating();super.onDestroy();}
    @Override public android.os.IBinder onBind(Intent intent){return null;}
}
