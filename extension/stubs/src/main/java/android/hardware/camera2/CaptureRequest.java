package android.hardware.camera2;
public final class CaptureRequest {
    public static final Key<Integer> CONTROL_AF_MODE = null;
    public static final Key<Float> LENS_FOCUS_DISTANCE = null;
    public <T> T get(Key<T> key) { throw new RuntimeException(); }
    public static final class Key<T> {}
    public static final class Builder {
        public <T> void set(Key<T> key, T value) { throw new RuntimeException(); }
        public <T> T get(Key<T> key) { throw new RuntimeException(); }
        public CaptureRequest build() { throw new RuntimeException(); }
    }
}
