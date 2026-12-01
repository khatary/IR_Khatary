package com.irkhatary.gamerecorder;
import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.content.ContentValues;
import android.graphics.PixelFormat;
import android.hardware.display.*;
import android.media.*;
import android.media.projection.*;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.view.*;
import android.widget.*;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
public class RecorderService extends Service {
 public static final String ACTION_START="record.start",ACTION_PAUSE="record.pause",ACTION_RESUME="record.resume",ACTION_STOP="record.stop",ACTION_SHOW_FLOAT="record.float",ACTION_STATUS="com.irkhatary.gamerecorder.STATUS";
 private static final int NOTIFY_ID=731;
 private MediaProjection projection;private MediaRecorder recorder;private VirtualDisplay virtualDisplay;private WindowManager wm;private View floatPanel;
 private boolean recording=false,paused=false;private Uri outputUri;private android.os.ParcelFileDescriptor outputPfd;private String outputPath="";
 private int width,height,density;
 @Override public void onCreate(){super.onCreate();wm=(WindowManager)getSystemService(WINDOW_SERVICE);android.util.DisplayMetrics dm=new android.util.DisplayMetrics();wm.getDefaultDisplay().getRealMetrics(dm);width=dm.widthPixels;height=dm.heightPixels;density=dm.densityDpi;createChannel();}
 @Override public int onStartCommand(Intent intent,int flags,int startId){if(intent==null)return START_NOT_STICKY;String a=intent.getAction();if(ACTION_START.equals(a))begin(intent);else if(ACTION_PAUSE.equals(a))pause();else if(ACTION_RESUME.equals(a))resume();else if(ACTION_STOP.equals(a))stopRecording();else if(ACTION_SHOW_FLOAT.equals(a))showFloating();return START_NOT_STICKY;}
 private void sendStatus(String m){Intent i=new Intent(ACTION_STATUS);i.setPackage(getPackageName());i.putExtra("message",m);sendBroadcast(i);}
 private void createChannel(){if(Build.VERSION.SDK_INT>=26){NotificationChannel c=new NotificationChannel("game_recorder","Game Recorder",NotificationManager.IMPORTANCE_LOW);c.setDescription("وضعیت ضبط صفحه");((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(c);}}
 private PendingIntent actionIntent(String action,int request){Intent i=new Intent(this,RecorderService.class).setAction(action);int f=PendingIntent.FLAG_UPDATE_CURRENT;if(Build.VERSION.SDK_INT>=23)f|=PendingIntent.FLAG_IMMUTABLE;return PendingIntent.getService(this,request,i,f);}
 private Notification notification(String title){
  Notification.Builder b=Build.VERSION.SDK_INT>=26?new Notification.Builder(this,"game_recorder"):new Notification.Builder(this);
  b.setContentTitle("Game Recorder").setContentText(title).setSmallIcon(android.R.drawable.presence_video_online).setOngoing(recording);
  if(recording){if(paused)b.addAction(new Notification.Action.Builder(0,"ادامه",actionIntent(ACTION_RESUME,2)).build());else b.addAction(new Notification.Action.Builder(0,"مکث",actionIntent(ACTION_PAUSE,1)).build());b.addAction(new Notification.Action.Builder(0,"توقف",actionIntent(ACTION_STOP,3)).build());}
  Intent open=getPackageManager().getLaunchIntentForPackage(getPackageName());if(open!=null){int f=PendingIntent.FLAG_UPDATE_CURRENT|(Build.VERSION.SDK_INT>=23?PendingIntent.FLAG_IMMUTABLE:0);b.setContentIntent(PendingIntent.getActivity(this,4,open,f));}return b.build();
 }
 private void begin(Intent intent){
  if(recording||projection!=null)return;
  try{
   android.content.SharedPreferences prefs=getSharedPreferences("recorder",MODE_PRIVATE);boolean mic=prefs.getBoolean("mic",true);
   int types=ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION|(mic?ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE:0);
   if(Build.VERSION.SDK_INT>=29)startForeground(NOTIFY_ID,notification("در حال آماده‌سازی ضبط"),types);else startForeground(NOTIFY_ID,notification("در حال آماده‌سازی ضبط"));
   int result=intent.getIntExtra("resultCode",Activity.RESULT_CANCELED);Intent data;
   if(Build.VERSION.SDK_INT>=33)data=intent.getParcelableExtra("data",Intent.class);else data=(Intent)intent.getParcelableExtra("data");
   if(data==null||result!=Activity.RESULT_OK)throw new IllegalStateException("مجوز ضبط معتبر نیست");
   MediaProjectionManager manager=(MediaProjectionManager)getSystemService(MEDIA_PROJECTION_SERVICE);projection=manager.getMediaProjection(result,data);
   if(projection==null)throw new IllegalStateException("سیستم مجوز ضبط صفحه را نپذیرفت");
   projection.registerCallback(new MediaProjection.Callback(){@Override public void onStop(){if(recording)stopRecording();}},new Handler(Looper.getMainLooper()));
   int fps=Math.max(15,Math.min(60,prefs.getInt("fps",30))),bitrate=Math.max(2,Math.min(20,prefs.getInt("quality",8)))*1000000;
   int scale=Math.max(50,Math.min(100,prefs.getInt("resolution",100))),outW=Math.max(2,((width*scale/100)/2)*2),outH=Math.max(2,((height*scale/100)/2)*2);
   prepareOutput();recorder=new MediaRecorder();if(mic)recorder.setAudioSource(MediaRecorder.AudioSource.MIC);
   recorder.setVideoSource(MediaRecorder.VideoSource.SURFACE);recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
   if(outputPfd!=null)recorder.setOutputFile(outputPfd.getFileDescriptor());else recorder.setOutputFile(outputPath);
   recorder.setVideoEncoder(MediaRecorder.VideoEncoder.H264);recorder.setVideoSize(outW,outH);recorder.setVideoFrameRate(fps);recorder.setVideoEncodingBitRate(bitrate);
   if(mic){recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);recorder.setAudioSamplingRate(44100);recorder.setAudioEncodingBitRate(128000);}
   recorder.prepare();virtualDisplay=projection.createVirtualDisplay("GameRecorder",outW,outH,density,DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,recorder.getSurface(),null,null);
   recorder.start();recording=true;paused=false;showFloating();((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).notify(NOTIFY_ID,notification("ضبط در حال انجام است"));updateFloat();
   sendStatus("ضبط شروع شد. ویدیو در پوشه Movies / Game Recorder ذخیره می‌شود.");
  }catch(Exception e){android.util.Log.e("GameRecorder","start failed",e);finishOutput(false);cleanup();stopForeground(true);stopSelf();sendStatus("ضبط شروع نشد: "+(e.getMessage()==null?e.getClass().getSimpleName():e.getMessage()));}
 }
 private void prepareOutput()throws Exception{
  String stamp=new SimpleDateFormat("yyyyMMdd_HHmmss",Locale.US).format(new Date());
  if(Build.VERSION.SDK_INT>=29){ContentValues v=new ContentValues();v.put(MediaStore.Video.Media.DISPLAY_NAME,"Game_"+stamp+".mp4");v.put(MediaStore.Video.Media.MIME_TYPE,"video/mp4");v.put(MediaStore.Video.Media.RELATIVE_PATH,Environment.DIRECTORY_MOVIES+"/Game Recorder");v.put(MediaStore.Video.Media.IS_PENDING,1);
   outputUri=getContentResolver().insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI,v);if(outputUri==null)throw new IllegalStateException("ساخت فایل ویدیو در گالری ناموفق بود");outputPfd=getContentResolver().openFileDescriptor(outputUri,"w");if(outputPfd==null)throw new IllegalStateException("فایل خروجی باز نشد");
  }else{File dir=new File(getExternalFilesDir(Environment.DIRECTORY_MOVIES),"GameRecorder");if(!dir.exists()&&!dir.mkdirs())throw new IllegalStateException("پوشه ذخیره‌سازی ساخته نشد");outputPath=new File(dir,"Game_"+stamp+".mp4").getAbsolutePath();}
 }
 private void finishOutput(boolean success){
  try{if(outputPfd!=null){outputPfd.close();outputPfd=null;}}catch(Exception ignored){}
  if(outputUri!=null){try{if(success){ContentValues v=new ContentValues();v.put(MediaStore.Video.Media.IS_PENDING,0);getContentResolver().update(outputUri,v,null,null);}else getContentResolver().delete(outputUri,null,null);}catch(Exception e){android.util.Log.e("GameRecorder","finalize output",e);}if(success)sendStatus("ویدیو در گالری، پوشه Movies / Game Recorder ذخیره شد.");outputUri=null;}
  else if(outputPath!=null&&!outputPath.isEmpty()){if(!success)try{new File(outputPath).delete();}catch(Exception ignored){}else sendStatus("ویدیو ذخیره شد: "+outputPath);outputPath="";}
 }
 private void pause(){if(!recording||paused)return;if(Build.VERSION.SDK_INT>=24)try{recorder.pause();paused=true;((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).notify(NOTIFY_ID,notification("ضبط مکث شده است"));updateFloat();sendStatus("ضبط مکث شد.");}catch(Exception e){sendStatus("مکث ضبط انجام نشد: "+e.getMessage());}}
 private void resume(){if(!recording||!paused)return;if(Build.VERSION.SDK_INT>=24)try{recorder.resume();paused=false;((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).notify(NOTIFY_ID,notification("ضبط در حال انجام است"));updateFloat();sendStatus("ضبط ادامه یافت.");}catch(Exception e){sendStatus("ادامه ضبط ناموفق بود: "+e.getMessage());}}
 private void stopRecording(){
  boolean valid=recording;if(recording){try{recorder.stop();}catch(Exception e){valid=false;android.util.Log.e("GameRecorder","stop failed",e);}recording=false;paused=false;}
  cleanup();finishOutput(valid);((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).cancel(NOTIFY_ID);stopForeground(true);hideFloating();stopSelf();
  if(!valid)sendStatus("فایل ضبط نشد یا مدت ضبط برای ساخت ویدیو کافی نبود؛ دوباره امتحان کن.");else sendStatus("ضبط متوقف شد.");
 }
 private void cleanup(){if(virtualDisplay!=null){virtualDisplay.release();virtualDisplay=null;}if(recorder!=null){try{recorder.reset();}catch(Exception ignored){}try{recorder.release();}catch(Exception ignored){}recorder=null;}if(projection!=null){MediaProjection p=projection;projection=null;try{p.stop();}catch(Exception ignored){}}}
 private void showFloating(){
  if(!android.provider.Settings.canDrawOverlays(this)||floatPanel!=null)return;
  LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setGravity(Gravity.CENTER_HORIZONTAL);
  TextView bubble=new TextView(this);bubble.setText("●");bubble.setTextColor(0xFFFFFFFF);bubble.setTextSize(25);bubble.setGravity(Gravity.CENTER);
  bubble.setBackground(new android.graphics.drawable.GradientDrawable(){{setColor(0xFF6657F5);setShape(android.graphics.drawable.GradientDrawable.OVAL);setStroke(3,0xFFFFFFFF);}});
  int d=(int)(56*getResources().getDisplayMetrics().density);root.addView(bubble,new LinearLayout.LayoutParams(d,d));
  LinearLayout controls=new LinearLayout(this);controls.setOrientation(LinearLayout.VERTICAL);controls.setPadding(10,8,10,8);controls.setBackgroundColor(0xEE151A2B);controls.setVisibility(View.GONE);
  TextView brand=new TextView(this);brand.setText("IR_Khatary • REC");brand.setTextColor(0xFFFFFFFF);brand.setTextSize(12);controls.addView(brand);
  Button toggle=new Button(this);toggle.setText(recording?(paused?"ادامه ضبط":"مکث ضبط"):"ضبط از داخل برنامه را شروع کن");toggle.setOnClickListener(v->{if(recording){if(paused)resume();else pause();}else{Intent launch=getPackageManager().getLaunchIntentForPackage(getPackageName());if(launch!=null){launch.putExtra("start_recording",true);launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_CLEAR_TOP);startActivity(launch);}}});controls.addView(toggle);
  Button stop=new Button(this);stop.setText("توقف ضبط");stop.setOnClickListener(v->stopRecording());controls.addView(stop);
  root.addView(controls,new LinearLayout.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT,WindowManager.LayoutParams.WRAP_CONTENT));
  bubble.setOnClickListener(v->controls.setVisibility(controls.getVisibility()==View.VISIBLE?View.GONE:View.VISIBLE));
  bubble.setOnTouchListener(new View.OnTouchListener(){float dx,dy;int sx,sy;public boolean onTouch(View v,MotionEvent e){
   if(e.getAction()==MotionEvent.ACTION_DOWN){dx=e.getRawX();dy=e.getRawY();WindowManager.LayoutParams p=(WindowManager.LayoutParams)root.getLayoutParams();sx=p.x;sy=p.y;return false;}
   if(e.getAction()==MotionEvent.ACTION_MOVE){float x=e.getRawX()-dx,y=e.getRawY()-dy;if(Math.abs(x)+Math.abs(y)>12){WindowManager.LayoutParams p=(WindowManager.LayoutParams)root.getLayoutParams();p.x=sx-(int)x;p.y=sy+(int)y;try{wm.updateViewLayout(root,p);}catch(Exception ignored){}return true;}}return false;
  }});
  WindowManager.LayoutParams lp=new WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT,WindowManager.LayoutParams.WRAP_CONTENT,Build.VERSION.SDK_INT>=26?WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY:WindowManager.LayoutParams.TYPE_PHONE,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,PixelFormat.TRANSLUCENT);
  lp.gravity=Gravity.TOP|Gravity.RIGHT;lp.x=16;lp.y=180;try{wm.addView(root,lp);floatPanel=root;}catch(Exception e){android.util.Log.e("GameRecorder","overlay",e);}
 }
 private void updateFloat(){if(floatPanel!=null){hideFloating();showFloating();}}
 private void hideFloating(){if(floatPanel!=null){try{wm.removeView(floatPanel);}catch(Exception ignored){}floatPanel=null;}}
 @Override public void onDestroy(){if(recording)stopRecording();else{cleanup();hideFloating();}super.onDestroy();}
 @Override public IBinder onBind(Intent intent){return null;}
}