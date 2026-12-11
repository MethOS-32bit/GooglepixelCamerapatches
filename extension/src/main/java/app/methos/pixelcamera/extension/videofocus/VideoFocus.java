package app.methos.pixelcamera.extension.videofocus;

import app.methos.pixelcamera.extension.camera.CameraRequests;
import app.methos.pixelcamera.extension.camera.Lenses;
import app.methos.pixelcamera.extension.camera.ManualFocus;

/**
 * Manual focus for every video mode, before and during recording.
 *
 * The slider ({@link FocusSlider}) calls {@link #setManual} and {@link #setAuto}; while manual focus
 * is on in a video mode, {@link ManualFocus} applies the slider's distance to the camera.
 * In auto focus nothing is changed.
 */
public final class VideoFocus {
    private static volatile boolean manual;
    /** 0 = infinity, 1 = the camera's closest focus distance. */
    private static volatile float position;

    private VideoFocus() {
    }

    /** Switched on by the "Manual focus in video" patch. */
    public static boolean enabled() {
        return false;
    }

    public static void start() {
        FocusSlider.start();
    }

    public static void onModeChanged(boolean video, boolean changed) {
        if (changed) {
            // A new mode starts in auto focus.
            manual = false;
        }
        FocusSlider.setShown(video);
    }

    /** Whether a fixed distance may be wanted now. */
    public static boolean wanted() {
        return manual && CameraRequests.isVideoMode();
    }

    /** The distance in diopters for a camera, or -1 for auto focus. */
    public static float target(String cameraId) {
        if (!wanted()) return -1f;
        float closest = Lenses.minimumFocus(cameraId);
        if (closest <= 0f) return -1f;
        return position * closest;
    }

    // region Slider

    static boolean isManual() {
        return manual;
    }

    static float position() {
        return position;
    }

    /** Closest focus distance of the current camera in diopters, or 0 if it has fixed focus or is unknown. */
    static float minimumFocusDiopters() {
        return Lenses.minimumFocus(ManualFocus.currentCamera());
    }

    static void setManual(float newPosition) {
        position = Math.max(0f, Math.min(1f, newPosition));
        manual = true;
        ManualFocus.changed();
    }

    static void setAuto() {
        manual = false;
        ManualFocus.changed();
    }

    // endregion
}
