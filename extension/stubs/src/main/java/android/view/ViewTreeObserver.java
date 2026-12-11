package android.view;
public final class ViewTreeObserver {
    public boolean isAlive() { throw new RuntimeException(); }
    public void addOnGlobalLayoutListener(OnGlobalLayoutListener listener) { throw new RuntimeException(); }
    public void removeOnGlobalLayoutListener(OnGlobalLayoutListener listener) { throw new RuntimeException(); }
    public interface OnGlobalLayoutListener { void onGlobalLayout(); }
}
