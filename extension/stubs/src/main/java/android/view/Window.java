package android.view;
public abstract class Window {
    public void addFlags(int flags) { throw new RuntimeException(); }
    public void setStatusBarColor(int color) { throw new RuntimeException(); }
    public void setNavigationBarColor(int color) { throw new RuntimeException(); }
    public View getDecorView() { throw new RuntimeException(); }
}
