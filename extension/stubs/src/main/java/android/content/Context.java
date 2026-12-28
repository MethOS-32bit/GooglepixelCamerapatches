package android.content;
public abstract class Context {
    public static final int MODE_PRIVATE = 0;
    public abstract SharedPreferences getSharedPreferences(String name, int mode);
    public abstract android.content.res.Resources getResources();
    public final android.graphics.drawable.Drawable getDrawable(int id) { throw new RuntimeException(); }
    public void startActivity(Intent intent) { throw new RuntimeException(); }
    public abstract ContentResolver getContentResolver();
    public abstract String getPackageName();
    public abstract Context getApplicationContext();
    public abstract Object getSystemService(String name);
    public android.content.pm.PackageManager getPackageManager() { throw new RuntimeException(); }
    public void grantUriPermission(String toPackage, android.net.Uri uri, int modeFlags) { throw new RuntimeException(); }
    public android.content.res.Resources.Theme getTheme() { throw new RuntimeException(); }
    public static final String KEYGUARD_SERVICE = "keyguard";
    public static final String CLIPBOARD_SERVICE = "clipboard";
    public int checkSelfPermission(String permission) { throw new RuntimeException(); }
    public static final String CAMERA_SERVICE = "camera";
    public java.io.File getDataDir() { throw new RuntimeException(); }
    public Context createDeviceProtectedStorageContext() { throw new RuntimeException(); }
}
