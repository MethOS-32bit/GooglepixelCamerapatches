package android.content;
public class Intent {
    public static final String ACTION_OPEN_DOCUMENT_TREE = "android.intent.action.OPEN_DOCUMENT_TREE";
    public static final int FLAG_GRANT_READ_URI_PERMISSION = 0x00000001;
    public static final int FLAG_GRANT_WRITE_URI_PERMISSION = 0x00000002;
    public static final int FLAG_GRANT_PERSISTABLE_URI_PERMISSION = 0x00000040;
    public static final int FLAG_GRANT_PREFIX_URI_PERMISSION = 0x00000080;
    public Intent(String action) { throw new RuntimeException(); }
    public Intent(Context packageContext, Class<?> cls) { throw new RuntimeException(); }
    public static final int FLAG_ACTIVITY_NEW_TASK = 0x10000000;
    public Intent addFlags(int flags) { throw new RuntimeException(); }
    public android.net.Uri getData() { throw new RuntimeException(); }
    public android.os.Parcelable getParcelableExtra(String name) { throw new RuntimeException(); }
    public void setClipData(ClipData clip) { throw new RuntimeException(); }
    public static final String ACTION_VIEW = "android.intent.action.VIEW";
    public String getAction() { throw new RuntimeException(); }
    public Intent setAction(String action) { throw new RuntimeException(); }
    public String getType() { throw new RuntimeException(); }
    public String getPackage() { throw new RuntimeException(); }
    public Intent setPackage(String packageName) { throw new RuntimeException(); }
    public Intent setComponent(ComponentName component) { throw new RuntimeException(); }
    public Intent setDataAndType(android.net.Uri data, String type) { throw new RuntimeException(); }
    public ComponentName resolveActivity(android.content.pm.PackageManager pm) { throw new RuntimeException(); }
    public Intent putExtra(String name, String value) { throw new RuntimeException(); }
    public Intent putExtra(String name, int value) { throw new RuntimeException(); }
    public Intent putExtra(String name, boolean value) { throw new RuntimeException(); }
    public java.util.ArrayList<String> getStringArrayListExtra(String name) { throw new RuntimeException(); }
}
