package android.graphics;

public class BitmapFactory {
    public static class Options {
        public boolean inMutable;
        public boolean inJustDecodeBounds;
        public Bitmap.Config inPreferredConfig;
        public int outWidth;
        public int outHeight;
        public Options() { throw new RuntimeException(); }
    }
    public static Bitmap decodeByteArray(byte[] data, int offset, int length, Options opts) { throw new RuntimeException(); }
}
