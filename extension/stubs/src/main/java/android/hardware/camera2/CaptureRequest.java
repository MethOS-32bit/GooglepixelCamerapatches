package android.hardware.camera2;
public final class CaptureRequest {
    public static final Key<Integer> CONTROL_AF_MODE = null;
    public static final Key<Float> LENS_FOCUS_DISTANCE = null;
    public static final Key<Integer> CONTROL_AF_TRIGGER = null;
    public static final Key<android.hardware.camera2.params.MeteringRectangle[]> CONTROL_AF_REGIONS = null;
    public static final Key<Boolean> CONTROL_AE_LOCK = null;
    public static final Key<Boolean> CONTROL_AWB_LOCK = null;
    public static final Key<Byte> JPEG_QUALITY = null;
    public static final Key<Integer> JPEG_ORIENTATION = null;
    public static final Key<android.util.Range<Integer>> CONTROL_AE_TARGET_FPS_RANGE = null;
    public <T> T get(Key<T> key) { throw new RuntimeException(); }
    public static final class Key<T> {}
    public static final class Builder {
        public <T> void set(Key<T> key, T value) { throw new RuntimeException(); }
        public <T> T get(Key<T> key) { throw new RuntimeException(); }
        public CaptureRequest build() { throw new RuntimeException(); }
        public void addTarget(android.view.Surface outputTarget) { throw new RuntimeException(); }
        public void removeTarget(android.view.Surface outputTarget) { throw new RuntimeException(); }
    }
}
