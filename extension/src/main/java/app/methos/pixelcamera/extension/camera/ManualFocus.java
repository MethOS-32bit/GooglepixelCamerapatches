package app.methos.pixelcamera.extension.camera;

import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CaptureRequest;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Log;

import app.methos.pixelcamera.extension.focuspresets.FocusPresets;
import app.methos.pixelcamera.extension.videofocus.VideoFocus;
import app.methos.pixelcamera.extension.voice.VoiceFocus;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Applies a fixed focus distance chosen by a feature ("Manual focus in video", the focus presets in
 * photo modes) to the camera's requests.
 *
 * While no feature asks for a distance, nothing is changed: the app's requests go to the camera
 * untouched. While one does, every request the app builds gets CONTROL_AF_MODE = OFF and
 * LENS_FOCUS_DISTANCE, and when the distance changes the current preview/recording request is
 * re-issued (see {@link RepeatingRequest}) so it applies straight away.
 */
public final class ManualFocus {
    private static final String TAG = CameraRequests.TAG;
    private static final int AF_MODE_OFF = 0;

    private static final Map<CaptureRequest.Builder, Object[]> originals =
            Collections.synchronizedMap(new WeakHashMap<CaptureRequest.Builder, Object[]>());

    /** The app's last repeating request, as it set it. */
    private static final Object lock = new Object();
    private static CameraCaptureSession lastSession;
    private static CaptureRequest lastRequest;
    private static CaptureRequest.Builder lastBuilder;
    private static CameraCaptureSession.CaptureCallback lastCallback;
    private static Handler lastHandler;
    /** The wrapper for the current repeating request once a distance has been applied, or null. */
    private static RepeatingRequest repeating;

    private static Handler worker;
    private static final Runnable REISSUE = new Runnable() {
        @Override
        public void run() {
            reissue();
        }
    };

    private ManualFocus() {
    }

    static boolean used() {
        return VideoFocus.enabled() || FocusPresets.enabled() || VoiceFocus.enabled();
    }

    static synchronized void start() {
        if (worker != null) return;
        HandlerThread thread = new HandlerThread("MorpheManualFocus");
        thread.start();
        worker = new Handler(thread.getLooper());
    }

    /** Whether any feature may currently want a fixed distance. Cheap; no camera lookups. */
    private static boolean wanted() {
        return (VoiceFocus.enabled() && VoiceFocus.wanted())
                || (VideoFocus.enabled() && VideoFocus.wanted()) || (FocusPresets.enabled() && FocusPresets.wanted());
    }

    /** The distance in diopters to use for a camera, or a negative number for the app's own focus. */
    private static float target(String cameraId) {
        if (cameraId == null) return -1f;
        // A distance said by voice wins until "auto focus".
        if (VoiceFocus.enabled()) {
            float distance = VoiceFocus.target(cameraId);
            if (distance >= 0f) return distance;
        }
        if (VideoFocus.enabled()) {
            float distance = VideoFocus.target(cameraId);
            if (distance >= 0f) return distance;
        }
        if (FocusPresets.enabled()) {
            float distance = FocusPresets.target(cameraId);
            if (distance >= 0f) return distance;
        }
        return -1f;
    }

    /** The camera of the current preview, or null. */
    public static String currentCamera() {
        synchronized (lock) {
            return lastBuilder == null ? null : CameraRequests.cameraOf(lastBuilder);
        }
    }

    /** Called by a feature when the distance it wants changes. */
    public static void changed() {
        Handler handler = worker;
        if (handler == null) return;
        handler.removeCallbacks(REISSUE);
        // Coalesces slider drags to about 30 updates a second.
        handler.postDelayed(REISSUE, 33);
    }

    // region Called by CameraRequests

    /** Sets the focus keys on a builder, or restores the app's values when no distance is wanted. */
    static void apply(CaptureRequest.Builder builder) {
        Object[] saved = originals.get(builder);
        if (saved == null && !wanted()) return;

        float distance = target(CameraRequests.cameraOf(builder));
        if (distance >= 0f) {
            if (saved == null) {
                originals.put(builder, new Object[]{
                        builder.get(CaptureRequest.CONTROL_AF_MODE),
                        builder.get(CaptureRequest.LENS_FOCUS_DISTANCE),
                });
            }
            builder.set(CaptureRequest.CONTROL_AF_MODE, AF_MODE_OFF);
            builder.set(CaptureRequest.LENS_FOCUS_DISTANCE, distance);
        } else if (saved != null) {
            originals.remove(builder);
            builder.set(CaptureRequest.CONTROL_AF_MODE, (Integer) saved[0]);
            builder.set(CaptureRequest.LENS_FOCUS_DISTANCE, (Float) saved[1]);
        }
    }

    /** The app sets a new repeating request. */
    static int setRepeatingRequest(CameraCaptureSession session, CaptureRequest request,
                                   CaptureRequest.Builder builder,
                                   CameraCaptureSession.CaptureCallback callback, Handler handler)
            throws CameraAccessException {
        synchronized (lock) {
            RepeatingRequest previous = repeating;
            repeating = null;
            if (previous != null) previous.replacedByApp();

            lastSession = session;
            lastRequest = request;
            lastBuilder = builder;
            lastCallback = callback;
            lastHandler = handler;

            // With the app's own focus (the usual case) the request goes straight to the camera.
            if (!wanted() || builder == null || callback == null) {
                return session.setRepeatingRequest(request, callback, handler);
            }
            RepeatingRequest wrapper = new RepeatingRequest(session, builder, request, callback, handler, true);
            int sequenceId = wrapper.start();
            repeating = wrapper;
            Log.i(TAG, "manual focus: wrapped the repeating request, sequence " + sequenceId);
            return sequenceId;
        }
    }

    // endregion

    /** Applies the current focus setting to the camera now. Worker thread. */
    private static void reissue() {
        RepeatingRequest current;
        synchronized (lock) {
            current = repeating;
            if (current == null) {
                // A distance was just chosen: take over the app's current request.
                if (!wanted() || lastSession == null || lastBuilder == null || lastCallback == null) return;
                current = new RepeatingRequest(lastSession, lastBuilder, lastRequest, lastCallback, lastHandler, false);
                repeating = current;
                Log.i(TAG, "manual focus: took over the repeating request");
            }
        }
        current.reissue();
    }

    static void forget(RepeatingRequest request) {
        synchronized (lock) {
            if (repeating == request) {
                repeating = null;
                lastSession = null;
                lastBuilder = null;
                lastRequest = null;
                lastCallback = null;
                lastHandler = null;
            }
        }
    }
}
