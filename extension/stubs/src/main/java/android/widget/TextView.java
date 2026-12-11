package android.widget;
import android.content.Context;
public class TextView extends android.view.View {
    public TextView(Context context) { super(context); }
    public void setText(CharSequence text) { throw new RuntimeException(); }
    public void setTextSize(float size) { throw new RuntimeException(); }
    public void setAlpha(float alpha) { throw new RuntimeException(); }
    public void setTextColor(int color) { throw new RuntimeException(); }
    public void setGravity(int gravity) { throw new RuntimeException(); }
    public int getCurrentTextColor() { throw new RuntimeException(); }
}
