package app.methos.pixelcamera.extension.videofocus;

import android.content.Context;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Log;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Manual focus for every video mode, before and during recording.
 *
 * The patch routes the app's camera calls through this class:
 *  - {@link #createCaptureRequest} remembers which camera a request builder belongs to.
 *  - {@link #build} applies manual focus to every request built while a video mode is active.
 *  - {@link #setRepeatingRequest} remembers the current preview/recording request, so a new focus
 *    distance can be applied straight away by re-issuing it (see {@link RepeatingRequest}).
 *  - {@link #onModeChanged} is called by the mode switcher with the new mode.
 *
 * The slider ({@link FocusSlider}) calls {@link #setManual} and {@link #setAuto}.
 */
public final class VideoFocus {
    static final String TAG = "MorpheVideoFocus";

    /** Pixel Camera's video modes, by their enum constant names. */
    private static final String[] VIDEO_MODES = {
            "VIDEO", "VIDEO_INTENT", "AMBER", "ROOSTER", "TIME_LAPSE", "VIDEO_NIGHT_SIGHT", "SLOW_MOTION",
    };

    private static final int AF_MODE_OFF = 0;

    private static volatile boolean videoMode;
    private static volatile boolean manual;
    /** 0 = infinity, 1 = the camera's closest focus distance. */
    private static volatile float position;

    private static volatile String cameraId;
    private static final Map<String, Float> minimumFocus = Collections.synchronizedMap(new HashMap<String, Float>());

    private static final Map<CaptureRequest.Builder, String> builderCameras =
            Collections.synchronizedMap(new WeakHashMap<CaptureRequest.Builder, String>());
    private static final Map<CaptureRequest.Builder, Object[]> originals =
            Collections.synchronizedMap(new WeakHashMap<CaptureRequest.Builder, Object[]>());
    private static final Map<CaptureRequest, CaptureRequest.Builder> requestBuilders =
            Collections.synchronizedMap(new WeakHashMap<CaptureRequest, CaptureRequest.Builder>());

    private static volatile RepeatingRequest repeating;

    private static Handler worker;
    private static final Runnable REISSUE = new Runnable() {
        @Override
        public void run() {
            RepeatingRequest current = repeating;
            if (current != null) current.reissue();
        }
    };

    static Context context;

    private VideoFocus() {
    }

    static synchronized void start(Context ctx) {
        if (worker != null) return;
        Context app = ctx.getApplicationContext();
        context = app != null ? app : ctx;
        HandlerThread thread = new HandlerThread(TAG);
        thread.start();
        worker = new Handler(thread.getLooper());
        FocusSlider.start(context);
    }

    // region Hooks

    /** Replaces {@code device.createCaptureRequest(template)}. */
    public static CaptureRequest.Builder createCaptureRequest(CameraDevice device, int template) throws CameraAccessException {
        CaptureRequest.Builder builder = device.createCaptureRequest(template);
        try {
            String id = device.getId();
            builderCameras.put(builder, id);
        } catch (Throwable t) {
            Log.w(TAG, "createCaptureRequest", t);
        }
        return builder;
    }

    /** Replaces {@code builder.build()}. */
    public static CaptureRequest build(CaptureRequest.Builder builder) {
        try {
            apply(builder);
        } catch (Throwable t) {
            Log.w(TAG, "apply", t);
        }
        CaptureRequest request = builder.build();
        requestBuilders.put(request, builder);
        return request;
    }

    /** Replaces {@code session.setRepeatingRequest(request, callback, handler)}. */
    public static int setRepeatingRequest(CameraCaptureSession session, CaptureRequest request,
                                          CameraCaptureSession.CaptureCallback callback, Handler handler)
            throws CameraAccessException {
        CaptureRequest.Builder builder = requestBuilders.get(request);
        // Only video modes are changed; everything else goes straight to the camera.
        if (!videoMode || builder == null || callback == null) {
            repeating = null;
            return session.setRepeatingRequest(request, callback, handler);
        }
        RepeatingRequest current = new RepeatingRequest(session, builder, request, callback, handler);
        int sequenceId = current.start();
        repeating = current;
        return sequenceId;
    }

    /** Called by the mode switcher with the mode it switches to. */
    public static void onModeChanged(Object mode) {
        boolean video = false;
        if (mode instanceof Enum) {
            String name = ((Enum<?>) mode).name();
            for (String videoName : VIDEO_MODES) {
                if (videoName.equals(name)) {
                    video = true;
                    break;
                }
            }
        }
        if (video != videoMode) {
            videoMode = video;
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

    /** Sets the focus keys on a builder, or restores the app's values when manual focus is off. */
    static void apply(CaptureRequest.Builder builder) {
        String id = builderCameras.get(builder);
        if (id != null && videoMode) cameraId = id;
        float closest = id == null ? 0f : minimumFocus(id);
        boolean active = videoMode && manual && closest > 0f;

        Object[] saved = originals.get(builder);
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

    static void remember(CaptureRequest request, CaptureRequest.Builder builder) {
        requestBuilders.put(request, builder);
    }

    static void forget(RepeatingRequest request) {
        if (repeating == request) repeating = null;
    }

    private static float minimumFocus(String id) {
        Float cached = minimumFocus.get(id);
        if (cached != null) return cached;
        float value = 0f;
        try {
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
