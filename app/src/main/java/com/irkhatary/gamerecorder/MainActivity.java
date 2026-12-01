package com.irkhatary.gamerecorder;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.webkit.*;
import android.view.*;
public class MainActivity extends Activity {
 private static final int REQ_CAPTURE=4101,REQ_OVERLAY=4102,REQ_MIC=4104;
 private WebView web; private MediaProjectionManager projectionManager; private boolean pendingRecord=false; private BroadcastReceiver statusReceiver;
 @Override public void onCreate(Bundle b){
  super.onCreate(b);getWindow().setStatusBarColor(0xFFF4F6FA);getWindow().setNavigationBarColor(0xFFF4F6FA);
  getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
  projectionManager=(MediaProjectionManager)getSystemService(MEDIA_PROJECTION_SERVICE);web=new WebView(this);web.setBackgroundColor(0xFFF4F6FA);
  web.getSettings().setJavaScriptEnabled(true);web.getSettings().setDomStorageEnabled(true);web.addJavascriptInterface(new Bridge(),"AndroidApp");setContentView(web);web.loadUrl("file:///android_asset/index.html");handleStartRecordingIntent();
  statusReceiver=new BroadcastReceiver(){@Override public void onReceive(Context c,Intent i){status(i.getStringExtra("message"));}};
  IntentFilter f=new IntentFilter(RecorderService.ACTION_STATUS);if(Build.VERSION.SDK_INT>=33)registerReceiver(statusReceiver,f,Context.RECEIVER_NOT_EXPORTED);else registerReceiver(statusReceiver,f);
  if(Build.VERSION.SDK_INT>=33&&checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},4103);
 }
 private void js(String s){if(web!=null)web.post(()->web.evaluateJavascript(s,null));}
 private void status(String s){js("window.onNativeStatus && window.onNativeStatus("+org.json.JSONObject.quote(s)+")");}
 private void beginCapturePermission(){try{startActivityForResult(projectionManager.createScreenCaptureIntent(),REQ_CAPTURE);}catch(Exception e){status("خطا در درخواست ضبط صفحه: "+e.getMessage());}}
 private void requestRecording(){
  boolean mic=getSharedPreferences("recorder",MODE_PRIVATE).getBoolean("mic",true);
  if(mic&&Build.VERSION.SDK_INT>=23&&checkSelfPermission("android.permission.RECORD_AUDIO")!=PackageManager.PERMISSION_GRANTED){
   pendingRecord=true;requestPermissions(new String[]{"android.permission.RECORD_AUDIO"},REQ_MIC);status("برای ضبط صدای میکروفون، اجازه میکروفون را فعال کن.");return;
  }beginCapturePermission();
 }
 private void handleStartRecordingIntent(){
  if(getIntent()!=null&&getIntent().getBooleanExtra("start_recording",false)){
   getIntent().removeExtra("start_recording");
   new Handler(Looper.getMainLooper()).postDelayed(()->requestRecording(),500);
  }
 }
 @Override protected void onNewIntent(Intent intent){super.onNewIntent(intent);setIntent(intent);handleStartRecordingIntent();}
 private class Bridge {
  @JavascriptInterface public void startRecording(){runOnUiThread(()->requestRecording());}
  @JavascriptInterface public void pauseRecording(){command(RecorderService.ACTION_PAUSE);}
  @JavascriptInterface public void resumeRecording(){command(RecorderService.ACTION_RESUME);}
  @JavascriptInterface public void stopRecording(){command(RecorderService.ACTION_STOP);}
  @JavascriptInterface public void requestFloating(){runOnUiThread(()->{
   if(!Settings.canDrawOverlays(MainActivity.this)){Intent i=new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+getPackageName()));startActivityForResult(i,REQ_OVERLAY);}
   else{startService(new Intent(MainActivity.this,RecorderService.class).setAction(RecorderService.ACTION_SHOW_FLOAT));status("کنترل شناور فعال شد.");}
  });}
  @JavascriptInterface public void setPrefs(String json){try{org.json.JSONObject o=new org.json.JSONObject(json);getSharedPreferences("recorder",MODE_PRIVATE).edit().putInt("fps",o.optInt("fps",30)).putInt("quality",o.optInt("quality",8)).putInt("resolution",o.optInt("resolution",100)).putBoolean("mic",o.optBoolean("mic",true)).apply();}catch(Exception ignored){}}
  @JavascriptInterface public void openVideos(){runOnUiThread(()->{try{Intent i=new Intent(Intent.ACTION_VIEW);i.setDataAndType(android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI,"video/*");i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);startActivity(Intent.createChooser(i,"ویدیوهای ضبط‌شده"));}catch(Exception e){status("برای دیدن ویدیوها از گالری گوشی استفاده کن.");}});}
  @JavascriptInterface public String getVersion(){return "1.1";}
  private void command(String action){startService(new Intent(MainActivity.this,RecorderService.class).setAction(action));}
 }
 @Override public void onRequestPermissionsResult(int code,String[] p,int[] g){super.onRequestPermissionsResult(code,p,g);if(code==REQ_MIC&&pendingRecord){pendingRecord=false;if(g.length>0&&g[0]==PackageManager.PERMISSION_GRANTED)beginCapturePermission();else status("مجوز میکروفون داده نشد؛ میکروفون را در تنظیمات خاموش کن یا مجوز بده.");}}
 @Override protected void onActivityResult(int code,int result,Intent data){super.onActivityResult(code,result,data);
  if(code==REQ_CAPTURE){if(result==RESULT_OK&&data!=null){Intent s=new Intent(this,RecorderService.class).setAction(RecorderService.ACTION_START);s.putExtra("resultCode",result);s.putExtra("data",data);try{if(Build.VERSION.SDK_INT>=26)startForegroundService(s);else startService(s);status("درخواست ضبط ارسال شد؛ در حال شروع…");}catch(Exception e){status("شروع سرویس ضبط ناموفق بود: "+e.getMessage());}}else status("مجوز ضبط صفحه لغو شد.");}
  else if(code==REQ_OVERLAY){if(Settings.canDrawOverlays(this)){startService(new Intent(this,RecorderService.class).setAction(RecorderService.ACTION_SHOW_FLOAT));status("توپ شناور فعال شد.");}else status("مجوز نمایش روی برنامه‌های دیگر فعال نشد.");}
 }
 @Override public void onDestroy(){if(statusReceiver!=null)try{unregisterReceiver(statusReceiver);}catch(Exception ignored){}if(web!=null)web.destroy();super.onDestroy();}
 @Override public void onBackPressed(){if(web!=null&&web.canGoBack())web.goBack();else super.onBackPressed();}
}