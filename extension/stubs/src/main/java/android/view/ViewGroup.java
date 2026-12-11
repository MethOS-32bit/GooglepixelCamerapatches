package android.view;
import android.content.Context;
public abstract class ViewGroup extends View implements ViewParent {
    public ViewGroup(Context context) { super(context); }
    public void addView(View child) { throw new RuntimeException(); }
    public void addView(View child, LayoutParams params) { throw new RuntimeException(); }
    public void addView(View child, int index, LayoutParams params) { throw new RuntimeException(); }
    public void removeView(View view) { throw new RuntimeException(); }
    public int getChildCount() { throw new RuntimeException(); }
    public View getChildAt(int index) { throw new RuntimeException(); }
    public int indexOfChild(View child) { throw new RuntimeException(); }
    public void removeViewAt(int index) { throw new RuntimeException(); }
    public static class LayoutParams {
        public static final int MATCH_PARENT = -1;
        public static final int WRAP_CONTENT = -2;
        public int width;
        public int height;
        public LayoutParams(int width, int height) { throw new RuntimeException(); }
    }
    public static class MarginLayoutParams extends LayoutParams {
        public int leftMargin;
        public int topMargin;
        public int rightMargin;
        public int bottomMargin;
        public MarginLayoutParams(int width, int height) { super(width, height); }
    }
}
