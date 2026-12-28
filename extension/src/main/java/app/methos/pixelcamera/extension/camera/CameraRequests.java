package app.methos.pixelcamera.extension.camera;

import android.content.Context;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CaptureRequest;
import android.os.Handler;
import android.util.Log;

import app.methos.pixelcamera.extension.focuspresets.FocusPresets;
import app.methos.pixelcamera.extension.focusreadout.FocusReadout;
import app.methos.pixelcamera.extension.voice.VoiceControl;
import app.methos.pixelcamera.extension.quickaccess.QuickAccessLock;
import app.methos.pixelcamera.extension.videofocus.VideoFocus;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * The app's camera calls, redirected here by the camera request hooks:
 *  - {@link #createCaptureRequest} remembers which camera a request builder belongs to,
 *  - {@link #build} lets features change a request before it's built,
 *  - {@link #setRepeatingRequest} sees each preview/recording request,
 *  - {@link #onModeChanged} is called by the mode switcher with each new mode.
 *
 * Each feature is switched on by its own patch (its {@code enabled()} method returns true).
 */
public final class CameraRequests {
    public static final String TAG = "MorpheCamera";

    /** Pixel Camera's video modes, by their enum constant names. */
    private static final String[] VIDEO_MODES = {
            "VIDEO", "VIDEO_INTENT", "AMBER", "ROOSTER", "TIME_LAPSE", "VIDEO_NIGHT_SIGHT", "SLOW_MOTION",
    };

    private static Context context;
    private static volatile boolean videoMode;
    private static volatile String modeName = "";

    private static final Map<CaptureRequest.Builder, String> builderCameras =
            Collections.synchronizedMap(new WeakHashMap<CaptureRequest.Builder, String>());
    private static final Map<CaptureRequest, CaptureRequest.Builder> requestBuilders =
            Collections.synchronizedMap(new WeakHashMap<CaptureRequest, CaptureRequest.Builder>());

    private CameraRequests() {
    }

    static synchronized void start(Context ctx) {
        if (context != null) return;
        Context app = ctx.getApplicationContext();
        context = app != null ? app : ctx;
        Activities.start(context);
        if (ManualFocus.used()) ManualFocus.start();
        if (VideoFocus.enabled()) VideoFocus.start();
        if (FocusPresets.enabled()) FocusPresets.start();
        if (FocusReadout.enabled()) FocusReadout.start();
        if (VoiceControl.enabled()) VoiceControl.start(context);
        if (QuickAccessLock.enabled()) QuickAccessLock.start();
    }

    public static Context context() {
        return context;
    }

    public static boolean isVideoMode() {
        return videoMode;
    }

    /** The current mode's enum constant name, such as "PHOTO" or "NIGHT_SIGHT". */
    public static String modeName() {
        return modeName;
    }

    // region Hooks

    /** Replaces {@code device.createCaptureRequest(template)}. */
    public static CaptureRequest.Builder createCaptureRequest(CameraDevice device, int template) throws CameraAccessException {
        CaptureRequest.Builder builder = device.createCaptureRequest(template);
        try {
            builderCameras.put(builder, device.getId());
        } catch (Throwable t) {
            Log.w(TAG, "createCaptureRequest", t);
        }
        return builder;
    }

    /** Replaces {@code builder.build()}. */
    public static CaptureRequest build(CaptureRequest.Builder builder) {
        if (ManualFocus.used()) {
            try {
                ManualFocus.apply(builder);
            } catch (Throwable t) {
                Log.w(TAG, "manual focus", t);
            }
        }
        CaptureRequest request = builder.build();
        requestBuilders.put(request, builder);
        return request;
    }

    /** Replaces {@code session.setRepeatingRequest(request, callback, handler)}. */
    public static int setRepeatingRequest(CameraCaptureSession session, CaptureRequest request,
                                          CameraCaptureSession.CaptureCallback callback, Handler handler)
            throws CameraAccessException {
        repeatingRequestSet(request);
        if (ManualFocus.used()) {
            return ManualFocus.setRepeatingRequest(session, request, requestBuilders.get(request), callback, handler);
        }
        return session.setRepeatingRequest(request, callback, handler);
    }

    /** Called by the mode switcher with the mode it switches to. */
    public static void onModeChanged(Object mode) {
        boolean video = false;
        String name = mode instanceof Enum ? ((Enum<?>) mode).name() : "";
        modeName = name;
        if (mode instanceof Enum) {
            for (String videoName : VIDEO_MODES) {
                if (videoName.equals(name)) {
                    video = true;
                    break;
                }
            }
        }
        boolean changed = video != videoMode;
        videoMode = video;
        if (changed) Log.i(TAG, "mode " + mode + (video ? " (video)" : ""));
        if (VideoFocus.enabled()) VideoFocus.onModeChanged(video, changed);
        if (FocusPresets.enabled()) FocusPresets.onModeChanged();
    }

    // endregion

    /** Called for every new preview/recording request, also those re-issued by a feature. */
    public static void repeatingRequestSet(CaptureRequest request) {
        if (app.methos.pixelcamera.extension.zoom.AutoResolution.enabled()) {
            app.methos.pixelcamera.extension.zoom.AutoResolution.check();
        }
        if (FocusReadout.enabled()) {
            try {
                FocusReadout.onRepeatingRequest(request);
            } catch (Throwable t) {
                Log.w(TAG, "focus readout", t);
            }
        }
    }

    public static String cameraOf(CaptureRequest.Builder builder) {
        return builderCameras.get(builder);
    }

    public static void remember(CaptureRequest request, CaptureRequest.Builder builder) {
        requestBuilders.put(request, builder);
    }
}
