package android.widget;
import android.content.Context;
public class TextView extends android.view.View {
    public TextView(Context context) { super(context); }
    public void setText(CharSequence text) { throw new RuntimeException(); }
    public CharSequence getText() { throw new RuntimeException(); }
    public void setHint(CharSequence hint) { throw new RuntimeException(); }
    public void setSingleLine(boolean singleLine) { throw new RuntimeException(); }
    public void setTypeface(android.graphics.Typeface tf) { throw new RuntimeException(); }
    public void setShadowLayer(float radius, float dx, float dy, int color) { throw new RuntimeException(); }
    public void setTextSize(float size) { throw new RuntimeException(); }
    public void setTextColor(int color) { throw new RuntimeException(); }
    public void setGravity(int gravity) { throw new RuntimeException(); }
    public int getCurrentTextColor() { throw new RuntimeException(); }
    public void setTextIsSelectable(boolean selectable) { throw new RuntimeException(); }
}
