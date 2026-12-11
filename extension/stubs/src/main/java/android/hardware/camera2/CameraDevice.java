package android.hardware.camera2;
import android.os.Handler;
import android.view.Surface;
import java.util.List;
public abstract class CameraDevice {
    public static final int TEMPLATE_PREVIEW = 1;
    public static final int TEMPLATE_STILL_CAPTURE = 2;
    public static final int TEMPLATE_ZERO_SHUTTER_LAG = 5;
    public abstract String getId();
    public abstract CaptureRequest.Builder createCaptureRequest(int templateType) throws CameraAccessException;
    public abstract void createCaptureSession(List<Surface> outputs, CameraCaptureSession.StateCallback callback, Handler handler) throws CameraAccessException;
    public abstract void close();
    public static abstract class StateCallback {
        public StateCallback() {}
        public abstract void onOpened(CameraDevice camera);
        public abstract void onDisconnected(CameraDevice camera);
        public abstract void onError(CameraDevice camera, int error);
        public void onClosed(CameraDevice camera) {}
    }
}
