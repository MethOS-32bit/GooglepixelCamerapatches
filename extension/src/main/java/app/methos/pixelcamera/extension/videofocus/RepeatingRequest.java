package app.methos.pixelcamera.extension.videofocus;

import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CaptureFailure;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.CaptureResult;
import android.hardware.camera2.TotalCaptureResult;
import android.os.Handler;
import android.util.Log;
import android.view.Surface;

import app.methos.pixelcamera.extension.camera.CameraRequests;

import java.util.HashSet;
import java.util.Set;

/**
 * The app's current repeating request (the preview, and the recording while recording).
 *
 * To apply a new focus distance straight away, the request is rebuilt from its builder and set as
 * the repeating request again. The camera reports the new request's frames to the callback the app
 * passed, but the app only knows its own request object and sequence ID. So every report goes
 * through this wrapper:
 *  - each frame is reported with the app's original request,
 *  - the end of a sequence that was replaced here is not reported,
 *  - the end of the last sequence is reported with the app's original sequence ID.
 *
 * When manual focus is switched on while a request is already running, the wrapper takes it over:
 * the camera has then already told the app that its sequence ended, so no end is reported again.
 */
final class RepeatingRequest extends CameraCaptureSession.CaptureCallback {
    private final CameraCaptureSession session;
    private final CaptureRequest.Builder builder;
    private final CaptureRequest original;
    private final CameraCaptureSession.CaptureCallback callback;
    private final Handler handler;

    private int originalSequenceId = -1;
    private int currentSequenceId = -1;
    private final Set<Integer> replacedSequences = new HashSet<>();
    private boolean ended;
    /** False when the app already saw the end of its sequence (the request was taken over). */
    private final boolean reportEnd;

    RepeatingRequest(CameraCaptureSession session, CaptureRequest.Builder builder, CaptureRequest original,
                     CameraCaptureSession.CaptureCallback callback, Handler handler, boolean reportEnd) {
        this.reportEnd = reportEnd;
        this.session = session;
        this.builder = builder;
        this.original = original;
        this.callback = callback;
        this.handler = handler;
    }

    int start() throws CameraAccessException {
        int id = session.setRepeatingRequest(original, this, handler);
        synchronized (this) {
            originalSequenceId = id;
            currentSequenceId = id;
        }
        return id;
    }

    /** Rebuilds the request with the current focus settings and makes it the repeating request. */
    void reissue() {
        synchronized (this) {
            if (ended) return;
        }
        try {
            CaptureRequest request;
            synchronized (builder) {
                VideoFocus.apply(builder);
                request = builder.build();
            }
            CameraRequests.remember(request, builder);
            synchronized (this) {
                if (ended) return;
                replacedSequences.add(currentSequenceId);
                currentSequenceId = session.setRepeatingRequest(request, this, handler);
            }
            CameraRequests.repeatingRequestSet(request);
        } catch (Throwable t) {
            // The session is closed or being replaced; the next session gets the setting when built.
            Log.w(VideoFocus.TAG, "could not update the repeating request", t);
            synchronized (this) {
                ended = true;
            }
            VideoFocus.forget(this);
        }
    }

    /** The app set a new repeating request itself; that one replaces this one. */
    synchronized void replacedByApp() {
        ended = true;
    }

    @Override
    public void onCaptureStarted(CameraCaptureSession s, CaptureRequest request, long timestamp, long frameNumber) {
        callback.onCaptureStarted(s, original, timestamp, frameNumber);
    }

    @Override
    public void onReadoutStarted(CameraCaptureSession s, CaptureRequest request, long timestamp, long frameNumber) {
        callback.onReadoutStarted(s, original, timestamp, frameNumber);
    }

    @Override
    public void onCaptureProgressed(CameraCaptureSession s, CaptureRequest request, CaptureResult partialResult) {
        callback.onCaptureProgressed(s, original, partialResult);
    }

    @Override
    public void onCaptureCompleted(CameraCaptureSession s, CaptureRequest request, TotalCaptureResult result) {
        callback.onCaptureCompleted(s, original, result);
    }

    @Override
    public void onCaptureFailed(CameraCaptureSession s, CaptureRequest request, CaptureFailure failure) {
        callback.onCaptureFailed(s, original, failure);
    }

    @Override
    public void onCaptureBufferLost(CameraCaptureSession s, CaptureRequest request, Surface target, long frameNumber) {
        callback.onCaptureBufferLost(s, original, target, frameNumber);
    }

    @Override
    public void onCaptureSequenceCompleted(CameraCaptureSession s, int sequenceId, long frameNumber) {
        Integer reported = sequenceEnded(sequenceId);
        if (reported != null) callback.onCaptureSequenceCompleted(s, reported, frameNumber);
    }

    @Override
    public void onCaptureSequenceAborted(CameraCaptureSession s, int sequenceId) {
        Integer reported = sequenceEnded(sequenceId);
        if (reported != null) callback.onCaptureSequenceAborted(s, reported);
    }

    /** Returns the sequence ID to report to the app, or null when the end is not reported. */
    private synchronized Integer sequenceEnded(int sequenceId) {
        if (replacedSequences.remove(sequenceId)) return null;
        if (sequenceId != currentSequenceId) return null;
        ended = true;
        VideoFocus.forget(this);
        return reportEnd ? originalSequenceId : null;
    }
}
