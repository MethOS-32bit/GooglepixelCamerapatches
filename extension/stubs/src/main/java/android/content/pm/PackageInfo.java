package android.content.pm;
public class PackageInfo {
    public String packageName;
    public String versionName;
    public ActivityInfo[] activities;
    public ProviderInfo[] providers;
    public long getLongVersionCode() { throw new RuntimeException(); }
}
