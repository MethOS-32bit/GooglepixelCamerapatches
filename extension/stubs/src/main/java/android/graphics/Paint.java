package android.graphics;
public class Paint {
    public Typeface setTypeface(Typeface typeface) { throw new RuntimeException(); }
    public void setShadowLayer(float radius, float dx, float dy, int shadowColor) { throw new RuntimeException(); }
    public void setFilterBitmap(boolean filter) { throw new RuntimeException(); }
    public static final int ANTI_ALIAS_FLAG = 1;
    public Paint(int flags) { throw new RuntimeException(); }
    public void setColor(int color) { throw new RuntimeException(); }
    public void setAlpha(int alpha) { throw new RuntimeException(); }
    public void setColorFilter(ColorFilter filter) { throw new RuntimeException(); }
    public void setTextSize(float textSize) { throw new RuntimeException(); }
    public void setTextAlign(Align align) { throw new RuntimeException(); }
    public void setStrokeWidth(float width) { throw new RuntimeException(); }
    public void setStrokeCap(Cap cap) { throw new RuntimeException(); }
    public void setFakeBoldText(boolean fakeBoldText) { throw new RuntimeException(); }
    public enum Align { LEFT, CENTER, RIGHT }
    public enum Cap { BUTT, ROUND, SQUARE }
    public float measureText(String text) { throw new RuntimeException(); }
    public void setStyle(Style style) { throw new RuntimeException(); }
    public enum Style { FILL, STROKE, FILL_AND_STROKE }
}
