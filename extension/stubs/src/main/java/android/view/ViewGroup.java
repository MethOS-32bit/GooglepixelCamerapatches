package android.view;
import android.content.Context;
public abstract class ViewGroup extends View implements ViewParent {
    public ViewGroup(Context context) { super(context); }
    public void addView(View child) { throw new RuntimeException(); }
    public void addView(View child, LayoutParams params) { throw new RuntimeException(); }
    public static class LayoutParams {
        public int width;
        public int height;
        public LayoutParams(int width, int height) { throw new RuntimeException(); }
    }
    public static class MarginLayoutParams extends LayoutParams {
        public int leftMargin;
        public int topMargin;
        public int rightMargin;
        public MarginLayoutParams(int width, int height) { super(width, height); }
    }
}
