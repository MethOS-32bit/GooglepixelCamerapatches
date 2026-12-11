package app.methos.pixelcamera.extension.videofocus;

import android.content.Context;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Log;

import app.methos.pixelcamera.extension.camera.CameraRequests;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Manual focus for every video mode, before and during recording.
 *
 * In auto focus nothing is changed: the app's requests go to the camera untouched. Only while
 * manual focus is on are requests given the focus distance, and the current preview/recording
 * request re-issued when the distance changes (see {@link RepeatingRequest}).
 *
 * The slider ({@link FocusSlider}) calls {@link #setManual} and {@link #setAuto}.
 */
public final class VideoFocus {
    static final String TAG = CameraRequests.TAG;

    private static final int AF_MODE_OFF = 0;

    private static volatile boolean manual;
    /** 0 = infinity, 1 = the camera's closest focus distance. */
    private static volatile float position;

    private static volatile String cameraId;
    private static final Map<String, Float> minimumFocus = Collections.synchronizedMap(new HashMap<String, Float>());
    private static final Map<CaptureRequest.Builder, Object[]> originals =
            Collections.synchronizedMap(new WeakHashMap<CaptureRequest.Builder, Object[]>());

    /** The app's last repeating request, as it set it. */
    private static final Object lock = new Object();
    private static CameraCaptureSession lastSession;
    private static CaptureRequest lastRequest;
    private static CaptureRequest.Builder lastBuilder;
    private static CameraCaptureSession.CaptureCallback lastCallback;
    private static Handler lastHandler;
    /** The wrapper for the current repeating request while manual focus has been used, or null. */
    private static RepeatingRequest repeating;

    private static Handler worker;
    private static final Runnable REISSUE = new Runnable() {
        @Override
        public void run() {
            reissue();
        }
    };

    private VideoFocus() {
    }

    /** Switched on by the "Manual focus in video" patch. */
    public static boolean enabled() {
        return false;
    }

    public static synchronized void start() {
        if (worker != null) return;
        HandlerThread thread = new HandlerThread("MorpheVideoFocus");
        thread.start();
        worker = new Handler(thread.getLooper());
        FocusSlider.start();
    }

    // region Called by CameraRequests

    /** Sets the focus keys on a builder in manual focus, or restores the app's values after. */
    public static void apply(CaptureRequest.Builder builder) {
        Object[] saved = originals.get(builder);
        if (!manual && saved == null) return;

        String id = CameraRequests.cameraOf(builder);
        if (id != null && CameraRequests.isVideoMode()) cameraId = id;
        float closest = id == null ? 0f : minimumFocus(id);
        boolean active = CameraRequests.isVideoMode() && manual && closest > 0f;

        if (active) {
            if (saved == null) {
                originals.put(builder, new Object[]{
                        builder.get(CaptureRequest.CONTROL_AF_MODE),
                        builder.get(CaptureRequest.LENS_FOCUS_DISTANCE),
                });
            }
            builder.set(CaptureRequest.CONTROL_AF_MODE, AF_MODE_OFF);
            builder.set(CaptureRequest.LENS_FOCUS_DISTANCE, position * closest);
        } else if (saved != null) {
            originals.remove(builder);
            builder.set(CaptureRequest.CONTROL_AF_MODE, (Integer) saved[0]);
            builder.set(CaptureRequest.LENS_FOCUS_DISTANCE, (Float) saved[1]);
        }
    }

    /** The app sets a new repeating request. */
    public static int setRepeatingRequest(CameraCaptureSession session, CaptureRequest request,
                                          CaptureRequest.Builder builder,
                                          CameraCaptureSession.CaptureCallback callback, Handler handler)
            throws CameraAccessException {
        synchronized (lock) {
            RepeatingRequest previous = repeating;
            repeating = null;
            if (previous != null) previous.replacedByApp();

            boolean video = CameraRequests.isVideoMode();
            lastSession = video ? session : null;
            lastRequest = video ? request : null;
            lastBuilder = video ? builder : null;
            lastCallback = video ? callback : null;
            lastHandler = video ? handler : null;

            // Auto focus (the usual case) goes straight to the camera.
            if (!video || !manual || builder == null || callback == null) {
                return session.setRepeatingRequest(request, callback, handler);
            }
            RepeatingRequest wrapper = new RepeatingRequest(session, builder, request, callback, handler, true);
            int sequenceId = wrapper.start();
            repeating = wrapper;
            Log.i(TAG, "video focus: wrapped the repeating request, sequence " + sequenceId);
            return sequenceId;
        }
    }

    public static void onModeChanged(boolean video, boolean changed) {
        if (changed) {
            // A new mode starts in auto focus.
            manual = false;
        }
        FocusSlider.setShown(video);
    }

    // endregion

    // region Slider

    static boolean isManual() {
        return manual;
    }

    static float position() {
        return position;
    }

    /** Closest focus distance of the current camera in diopters, or 0 if it has fixed focus or is unknown. */
    static float minimumFocusDiopters() {
        String id = cameraId;
        if (id == null) {
            synchronized (lock) {
                if (lastBuilder != null) id = CameraRequests.cameraOf(lastBuilder);
            }
        }
        return id == null ? 0f : minimumFocus(id);
    }

    static void setManual(float newPosition) {
        position = Math.max(0f, Math.min(1f, newPosition));
        manual = true;
        scheduleReissue();
    }

    static void setAuto() {
        manual = false;
        scheduleReissue();
    }

    private static void scheduleReissue() {
        Handler handler = worker;
        if (handler == null) return;
        handler.removeCallbacks(REISSUE);
        // Coalesces slider drags to about 30 updates a second.
        handler.postDelayed(REISSUE, 33);
    }

    // endregion

    /** Applies the current focus setting to the camera now. Worker thread. */
    private static void reissue() {
        RepeatingRequest current;
        synchronized (lock) {
            current = repeating;
            if (current == null) {
                // Manual focus was just switched on: take over the app's current request.
                if (!manual || lastSession == null || lastBuilder == null || lastCallback == null) return;
                current = new RepeatingRequest(lastSession, lastBuilder, lastRequest, lastCallback, lastHandler, false);
                repeating = current;
                Log.i(TAG, "video focus: took over the repeating request");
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

    private static float minimumFocus(String id) {
        Float cached = minimumFocus.get(id);
        if (cached != null) return cached;
        float value = 0f;
        try {
            Context context = CameraRequests.context();
            CameraManager manager = (CameraManager) context.getSystemService("camera");
            Float distance = manager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE);
            if (distance != null) value = distance;
        } catch (Throwable t) {
            Log.w(TAG, "minimum focus distance of camera " + id, t);
        }
        minimumFocus.put(id, value);
        return value;
    }
}
