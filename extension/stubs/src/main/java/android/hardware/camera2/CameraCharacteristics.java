package android.hardware.camera2;
public final class CameraCharacteristics {
    public static final Key<Float> LENS_INFO_MINIMUM_FOCUS_DISTANCE = null;
    public static final Key<Integer> LENS_FACING = null;
    public static final Key<Integer> SENSOR_ORIENTATION = null;
    public static final Key<android.hardware.camera2.params.StreamConfigurationMap> SCALER_STREAM_CONFIGURATION_MAP = null;
    public static final Key<android.util.Range<Integer>[]> CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES = null;
    public static final Key<int[]> CONTROL_AF_AVAILABLE_MODES = null;
    public static final class Key<T> {}
    public <T> T get(Key<T> key) { throw new RuntimeException(); }
}
