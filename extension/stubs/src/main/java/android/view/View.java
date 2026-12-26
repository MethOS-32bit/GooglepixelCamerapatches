package android.view;
import android.content.Context;
public class View {
    public static final int VISIBLE = 0;
    public static final int INVISIBLE = 4;
    public static final int GONE = 8;
    public int getVisibility() { throw new RuntimeException(); }
    public float getX() { throw new RuntimeException(); }
    public float getY() { throw new RuntimeException(); }
    public void setX(float x) { throw new RuntimeException(); }
    public void setY(float y) { throw new RuntimeException(); }
    public boolean isShown() { throw new RuntimeException(); }
    public void setOnTouchListener(OnTouchListener l) { throw new RuntimeException(); }
    public void setOnLongClickListener(OnLongClickListener l) { throw new RuntimeException(); }
    public interface OnLongClickListener { boolean onLongClick(View v); }
    public interface OnTouchListener { boolean onTouch(View v, MotionEvent event); }
    public int getId() { throw new RuntimeException(); }
    public ViewTreeObserver getViewTreeObserver() { throw new RuntimeException(); }
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) { throw new RuntimeException(); }
    protected final void setMeasuredDimension(int measuredWidth, int measuredHeight) { throw new RuntimeException(); }
    public static int resolveSize(int size, int measureSpec) { throw new RuntimeException(); }
    public View(Context context) { throw new RuntimeException(); }
    public Context getContext() { throw new RuntimeException(); }
    public View getRootView() { throw new RuntimeException(); }
    public View findViewById(int id) { throw new RuntimeException(); }
    public ViewParent getParent() { throw new RuntimeException(); }
    public void setVisibility(int visibility) { throw new RuntimeException(); }
    public void setLayoutParams(ViewGroup.LayoutParams params) { throw new RuntimeException(); }
    public ViewGroup.LayoutParams getLayoutParams() { throw new RuntimeException(); }
    public void getLocationInWindow(int[] location) { throw new RuntimeException(); }
    public int getWidth() { throw new RuntimeException(); }
    public int getHeight() { throw new RuntimeException(); }
    public boolean isAttachedToWindow() { throw new RuntimeException(); }
    public void setOnClickListener(OnClickListener l) { throw new RuntimeException(); }
    public void addOnLayoutChangeListener(OnLayoutChangeListener l) { throw new RuntimeException(); }
    public void setBackground(android.graphics.drawable.Drawable background) { throw new RuntimeException(); }
    public void setContentDescription(CharSequence description) { throw new RuntimeException(); }
    public void setElevation(float elevation) { throw new RuntimeException(); }
    public boolean performHapticFeedback(int feedbackConstant) { throw new RuntimeException(); }
    public void requestLayout() { throw new RuntimeException(); }
    public boolean post(Runnable action) { throw new RuntimeException(); }
    public void setPadding(int left, int top, int right, int bottom) { throw new RuntimeException(); }
    public void setEnabled(boolean enabled) { throw new RuntimeException(); }
    protected void onDraw(android.graphics.Canvas canvas) { throw new RuntimeException(); }
    public boolean onTouchEvent(MotionEvent event) { throw new RuntimeException(); }
    public void invalidate() { throw new RuntimeException(); }
    public void setBackgroundColor(int color) { throw new RuntimeException(); }
    public void setAlpha(float alpha) { throw new RuntimeException(); }
    public void setKeepScreenOn(boolean keepScreenOn) { throw new RuntimeException(); }
    public boolean removeCallbacks(Runnable action) { throw new RuntimeException(); }
    public boolean postDelayed(Runnable action, long delayMillis) { throw new RuntimeException(); }
    public void setClickable(boolean clickable) { throw new RuntimeException(); }
    public android.content.res.Resources getResources() { throw new RuntimeException(); }
    public void bringToFront() { throw new RuntimeException(); }
    public void setTag(Object tag) { throw new RuntimeException(); }
    public Object getTag() { throw new RuntimeException(); }
    public void setSoundEffectsEnabled(boolean enabled) { throw new RuntimeException(); }
    public interface OnClickListener { void onClick(View v); }
    public interface OnLayoutChangeListener {
        void onLayoutChange(View v, int left, int top, int right, int bottom,
                            int oldLeft, int oldTop, int oldRight, int oldBottom);
    }
    public CharSequence getContentDescription() { throw new RuntimeException(); }
    public boolean isClickable() { throw new RuntimeException(); }
    public boolean isLongClickable() { throw new RuntimeException(); }
    public boolean performClick() { throw new RuntimeException(); }
    public boolean getGlobalVisibleRect(android.graphics.Rect r) { throw new RuntimeException(); }
    public android.view.accessibility.AccessibilityNodeProvider getAccessibilityNodeProvider() { throw new RuntimeException(); }
}
