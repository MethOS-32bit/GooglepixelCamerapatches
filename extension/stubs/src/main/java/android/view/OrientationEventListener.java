package android.view;
public abstract class OrientationEventListener {
    public static final int ORIENTATION_UNKNOWN = -1;
    public OrientationEventListener(android.content.Context context) { throw new RuntimeException(); }
    public abstract void onOrientationChanged(int orientation);
    public void enable() { throw new RuntimeException(); }
    public void disable() { throw new RuntimeException(); }
}
