package android.graphics;
public class Path {
    public enum Direction { CW, CCW }
    public void addCircle(float x, float y, float radius, Direction dir) { throw new RuntimeException(); }
    public void reset() { throw new RuntimeException(); }
    public void moveTo(float x, float y) { throw new RuntimeException(); }
    public void lineTo(float x, float y) { throw new RuntimeException(); }
    public void cubicTo(float x1, float y1, float x2, float y2, float x3, float y3) { throw new RuntimeException(); }
    public void close() { throw new RuntimeException(); }
}
