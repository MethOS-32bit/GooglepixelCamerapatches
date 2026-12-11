package android.hardware.camera2;
public abstract class CameraDevice {
    public abstract String getId();
    public abstract CaptureRequest.Builder createCaptureRequest(int templateType) throws CameraAccessException;
}
