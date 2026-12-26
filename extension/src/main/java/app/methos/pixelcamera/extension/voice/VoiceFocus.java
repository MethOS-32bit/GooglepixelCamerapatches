package app.methos.pixelcamera.extension.voice;

import app.methos.pixelcamera.extension.camera.Lenses;

/**
 * A focus distance chosen by voice ("focus 2 metres", "focus infinity", "focus close"), applied
 * through {@link app.methos.pixelcamera.extension.camera.ManualFocus} until "auto focus".
 */
public final class VoiceFocus {
    private static final int NONE = 0;
    private static final int DISTANCE = 1;
    private static final int NEAREST = 2;

    private static volatile int kind = NONE;
    /** For DISTANCE: metres, or 0 for infinity. */
    private static volatile float metres;

    private VoiceFocus() {
    }

    /** Switched on by the voice control patch. */
    public static boolean enabled() {
        return false;
    }

    public static boolean wanted() {
        return kind != NONE;
    }

    static void setDistance(float distanceMetres) {
        metres = Math.max(0f, distanceMetres);
        kind = DISTANCE;
    }

    static void setInfinity() {
        setDistance(0f);
    }

    static void setNearest() {
        kind = NEAREST;
    }

    static void clear() {
        kind = NONE;
    }

    /** Diopters for a camera, or a negative number for the app's own focus. */
    public static float target(String cameraId) {
        int current = kind;
        if (current == NONE || cameraId == null) return -1f;
        float nearest = Lenses.minimumFocus(cameraId);
        if (nearest <= 0f) return -1f; // fixed-focus camera
        if (current == NEAREST) return nearest;
        float distance = metres;
        float diopters = distance <= 0f ? 0f : 1f / distance;
        return Math.min(diopters, nearest);
    }
}
