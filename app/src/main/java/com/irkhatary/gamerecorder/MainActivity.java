package com.irkhatary.gamerecorder;

import android.app.*;
import android.content.*;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.webkit.*;
import android.view.*;
import android.widget.*;
import java.util.Locale;

public class MainActivity extends Activity {
    private static final int REQ_CAPTURE=4101, REQ_OVERLAY=4102;
    private WebView web;
    private MediaProjectionManager projectionManager;
    private boolean pendingRecord=false;

    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        getWindow().setStatusBarColor(0xFFF4F6FA);
        getWindow().setNavigationBarColor(0xFFF4F6FA);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        projectionManager=(MediaProjectionManager)getSystemService(MEDIA_PROJECTION_SERVICE);
        web=new WebView(this);
        web.setBackgroundColor(0xFFF4F6FA);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.addJavascriptInterface(new Bridge(),"AndroidApp");
        setContentView(web);
        web.loadUrl("file:///android_asset/index.html");
        if(Build.VERSION.SDK_INT>=33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=android.content.pm.PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},4103);
    }

    private void js(String s){ if(web!=null) web.post(()->web.evaluateJavascript(s,null)); }
    private void status(String s){ js("window.onNativeStatus && window.onNativeStatus("+JSONObjectQuote(s)+")"); }
    private String JSONObjectQuote(String s){ return org.json.JSONObject.quote(s); }

    private class Bridge {
        @JavascriptInterface public void startRecording(){
            runOnUiThread(()->{
                boolean micEnabled=getSharedPreferences("recorder",MODE_PRIVATE).getBoolean("mic",true);
                if(micEnabled && Build.VERSION.SDK_INT>=23 && checkSelfPermission("android.permission.RECORD_AUDIO")!=android.content.pm.PackageManager.PERMISSION_GRANTED){
                    requestPermissions(new String[]{"android.permission.RECORD_AUDIO"},4104);
                    pendingRecord=true; status("برای ضبط صدای میکروفون اجازه بدهید؛ یا می‌توانید میکروفون را خاموش کنید."); return;
                }
                try{ startActivityForResult(projectionManager.createScreenCaptureIntent(),REQ_CAPTURE); }
                catch(Exception e){ status("امکان درخواست مجوز ضبط صفحه وجود ندارد: "+e.getMessage()); }
            });
        }
        @JavascriptInterface public void pauseRecording(){ command(RecorderService.ACTION_PAUSE); }
        @JavascriptInterface public void resumeRecording(){ command(RecorderService.ACTION_RESUME); }
        @JavascriptInterface public void stopRecording(){ command(RecorderService.ACTION_STOP); }
        @JavascriptInterface public void requestFloating(){
            runOnUiThread(()->{
                if(!Settings.canDrawOverlays(MainActivity.this)){
                    Intent i=new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:"+getPackageName()));
                    startActivityForResult(i,REQ_OVERLAY);
                } else { startService(new Intent(MainActivity.this,RecorderService.class).setAction(RecorderService.ACTION_SHOW_FLOAT)); status("کنترل شناور فعال شد."); }
            });
        }
        @JavascriptInterface public void setPrefs(String json){
            try{
                org.json.JSONObject o=new org.json.JSONObject(json);
                getSharedPreferences("recorder",MODE_PRIVATE).edit()
                    .putInt("fps",o.optInt("fps",30))
                    .putInt("quality",o.optInt("quality",8))
                    .putBoolean("mic",o.optBoolean("mic",true))
                    .apply();
            }catch(Exception ignored){}
        }
        @JavascriptInterface public void openVideos(){
            runOnUiThread(()->{
                Intent i=new Intent(Intent.ACTION_VIEW);
                i.setDataAndType(android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI,"video/*");
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                try{startActivity(i);}catch(Exception e){status("برنامه‌ای برای پخش ویدیو پیدا نشد.");}
            });
        }
        @JavascriptInterface public String getVersion(){ return "1.0"; }
        private void command(String action){ startService(new Intent(MainActivity.this,RecorderService.class).setAction(action)); }
    }

    @Override protected void onActivityResult(int requestCode,int resultCode,Intent data){
        super.onActivityResult(requestCode,resultCode,data);
        if(requestCode==REQ_CAPTURE){
            if(resultCode==RESULT_OK && data!=null){
                Intent s=new Intent(this,RecorderService.class).setAction(RecorderService.ACTION_START);
                s.putExtra("resultCode",resultCode); s.putExtra("data",data);
                if(Build.VERSION.SDK_INT>=26) startForegroundService(s); else startService(s);
                status("درخواست ضبط ارسال شد.");
            } else status("مجوز ضبط صفحه لغو شد.");
        } else if(requestCode==REQ_OVERLAY){
            if(Settings.canDrawOverlays(this)){ startService(new Intent(this,RecorderService.class).setAction(RecorderService.ACTION_SHOW_FLOAT)); status("توپ شناور فعال شد."); }
            else status("برای نمایش توپ شناور، مجوز نمایش روی برنامه‌های دیگر لازم است.");
        }
    }

    @Override public void onBackPressed(){
        if(web!=null && web.canGoBack()) web.goBack(); else super.onBackPressed();
    }
}
