package android.graphics;

public final class Bitmap {
    public enum Config { ALPHA_8, RGB_565, ARGB_4444, ARGB_8888 }
    public enum CompressFormat { JPEG, PNG, WEBP }
    public boolean compress(CompressFormat format, int quality, java.io.OutputStream stream) { throw new RuntimeException(); }
    public static Bitmap createBitmap(int width, int height, Config config) { throw new RuntimeException(); }
    public int getPixel(int x, int y) { throw new RuntimeException(); }
    public static Bitmap wrapHardwareBuffer(android.hardware.HardwareBuffer buffer, ColorSpace colorSpace) { throw new RuntimeException(); }
    public void setPixels(int[] pixels, int offset, int stride, int x, int y, int width, int height) { throw new RuntimeException(); }
    public int getWidth() { throw new RuntimeException(); }
    public int getHeight() { throw new RuntimeException(); }
    public boolean isRecycled() { throw new RuntimeException(); }
    public void recycle() { throw new RuntimeException(); }
}
