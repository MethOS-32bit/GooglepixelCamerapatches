package android.media;

public class ExifInterface {
    public static final String TAG_ORIENTATION = "Orientation";
    public static final String TAG_DATETIME_ORIGINAL = "DateTimeOriginal";
    public static final String TAG_DATETIME = "DateTime";
    public static final int ORIENTATION_NORMAL = 1;
    public static final int ORIENTATION_ROTATE_180 = 3;
    public static final int ORIENTATION_ROTATE_90 = 6;
    public static final int ORIENTATION_ROTATE_270 = 8;
    public ExifInterface(java.io.InputStream inputStream) throws java.io.IOException { throw new RuntimeException(); }
    public int getAttributeInt(String tag, int defaultValue) { throw new RuntimeException(); }
    public String getAttribute(String tag) { throw new RuntimeException(); }
}
