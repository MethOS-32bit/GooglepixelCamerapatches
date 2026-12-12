package android.graphics;
public class Canvas {
    public Canvas() { throw new RuntimeException(); }
    public Canvas(Bitmap bitmap) { throw new RuntimeException(); }
    public void rotate(float degrees) { throw new RuntimeException(); }
    public void drawBitmap(Bitmap bitmap, Rect src, RectF dst, Paint paint) { throw new RuntimeException(); }
    public void drawBitmap(Bitmap bitmap, Matrix matrix, Paint paint) { throw new RuntimeException(); }
    public boolean clipPath(Path path) { throw new RuntimeException(); }
    public void drawCircle(float cx, float cy, float radius, Paint paint) { throw new RuntimeException(); }
    public void drawPath(Path path, Paint paint) { throw new RuntimeException(); }
    public void drawRoundRect(RectF rect, float rx, float ry, Paint paint) { throw new RuntimeException(); }
    public void drawLine(float startX, float startY, float stopX, float stopY, Paint paint) { throw new RuntimeException(); }
    public void drawText(String text, float x, float y, Paint paint) { throw new RuntimeException(); }
    public int save() { throw new RuntimeException(); }
    public void drawColor(int color) { throw new RuntimeException(); }
    public void drawArc(RectF oval, float startAngle, float sweepAngle, boolean useCenter, Paint paint) { throw new RuntimeException(); }
    public void restore() { throw new RuntimeException(); }
    public void translate(float dx, float dy) { throw new RuntimeException(); }
    public void scale(float sx, float sy) { throw new RuntimeException(); }
}
