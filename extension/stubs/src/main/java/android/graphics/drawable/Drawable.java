package android.graphics.drawable;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Rect;
public abstract class Drawable {
    public abstract void draw(Canvas canvas);
    public abstract void setAlpha(int alpha);
    public abstract void setColorFilter(ColorFilter colorFilter);
    public abstract int getOpacity();
    public final Rect getBounds() { throw new RuntimeException(); }
    public void setBounds(int left, int top, int right, int bottom) { throw new RuntimeException(); }
    public Drawable mutate() { throw new RuntimeException(); }
    public void invalidateSelf() { throw new RuntimeException(); }
}
