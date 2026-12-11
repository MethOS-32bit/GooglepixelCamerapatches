package android.hardware.camera2;
import android.os.Handler;
import android.view.Surface;
public abstract class CameraCaptureSession {
    public abstract int capture(CaptureRequest request, CaptureCallback listener, Handler handler) throws CameraAccessException;
    public abstract void stopRepeating() throws CameraAccessException;
    public abstract void close();
    public abstract CameraDevice getDevice();
    public static abstract class StateCallback {
        public StateCallback() {}
        public abstract void onConfigured(CameraCaptureSession session);
        public abstract void onConfigureFailed(CameraCaptureSession session);
        public void onClosed(CameraCaptureSession session) {}
    }
    public abstract int setRepeatingRequest(CaptureRequest request, CaptureCallback listener, Handler handler) throws CameraAccessException;
    public static abstract class CaptureCallback {
        public CaptureCallback() {}
        public void onCaptureStarted(CameraCaptureSession session, CaptureRequest request, long timestamp, long frameNumber) {}
        public void onReadoutStarted(CameraCaptureSession session, CaptureRequest request, long timestamp, long frameNumber) {}
        public void onCaptureProgressed(CameraCaptureSession session, CaptureRequest request, CaptureResult partialResult) {}
        public void onCaptureCompleted(CameraCaptureSession session, CaptureRequest request, TotalCaptureResult result) {}
        public void onCaptureFailed(CameraCaptureSession session, CaptureRequest request, CaptureFailure failure) {}
        public void onCaptureSequenceCompleted(CameraCaptureSession session, int sequenceId, long frameNumber) {}
        public void onCaptureSequenceAborted(CameraCaptureSession session, int sequenceId) {}
        public void onCaptureBufferLost(CameraCaptureSession session, CaptureRequest request, Surface target, long frameNumber) {}
    }
}
