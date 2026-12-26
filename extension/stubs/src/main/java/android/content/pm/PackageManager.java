package android.content.pm;
public abstract class PackageManager {
    public static final int MATCH_DEFAULT_ONLY = 0x00010000;
    public static class NameNotFoundException extends Exception {}
    public abstract java.util.List<ResolveInfo> queryIntentActivities(android.content.Intent intent, int flags);
    public abstract PackageInfo getPackageInfo(String packageName, int flags) throws NameNotFoundException;
    public static final int PERMISSION_GRANTED = 0;
    public static final int GET_ACTIVITIES = 1;
    public static final int GET_PROVIDERS = 8;
    public abstract java.util.List<ResolveInfo> queryIntentServices(android.content.Intent intent, int flags);
}
