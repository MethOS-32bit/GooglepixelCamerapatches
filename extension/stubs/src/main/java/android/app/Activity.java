package android.app;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.View;
public class Activity extends Context {
    public static final int RESULT_OK = -1;
    public Activity() {}
    protected void onCreate(Bundle savedInstanceState) { throw new RuntimeException(); }
    protected void onActivityResult(int requestCode, int resultCode, Intent data) { throw new RuntimeException(); }
    public void setContentView(View view) { throw new RuntimeException(); }
    public void setTheme(int resid) { throw new RuntimeException(); }
    public void setTitle(CharSequence title) { throw new RuntimeException(); }
    public void startActivityForResult(Intent intent, int requestCode) { throw new RuntimeException(); }
    public View findViewById(int id) { throw new RuntimeException(); }
    public boolean isFinishing() { throw new RuntimeException(); }
    public void finish() { throw new RuntimeException(); }
    protected void onResume() { throw new RuntimeException(); }
    protected void onPause() { throw new RuntimeException(); }
    protected void onDestroy() { throw new RuntimeException(); }
    public void startActivity(Intent intent) { throw new RuntimeException(); }
    public android.view.Window getWindow() { throw new RuntimeException(); }
    public void runOnUiThread(Runnable action) { throw new RuntimeException(); }
    public SharedPreferences getSharedPreferences(String name, int mode) { throw new RuntimeException(); }
    public android.content.res.Resources getResources() { throw new RuntimeException(); }
    public ContentResolver getContentResolver() { throw new RuntimeException(); }
    public String getPackageName() { throw new RuntimeException(); }
    public Context getApplicationContext() { throw new RuntimeException(); }
    public Object getSystemService(String name) { throw new RuntimeException(); }
    public boolean dispatchKeyEvent(android.view.KeyEvent event) { throw new RuntimeException(); }
    public boolean dispatchTouchEvent(android.view.MotionEvent event) { throw new RuntimeException(); }
    public int checkSelfPermission(String permission) { throw new RuntimeException(); }
    public final void requestPermissions(String[] permissions, int requestCode) { throw new RuntimeException(); }
    protected void onSaveInstanceState(android.os.Bundle outState) { throw new RuntimeException(); }
    public void overridePendingTransition(int enterAnim, int exitAnim) { throw new RuntimeException(); }
}
