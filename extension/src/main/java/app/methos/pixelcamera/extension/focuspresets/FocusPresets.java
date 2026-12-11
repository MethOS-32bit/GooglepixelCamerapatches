package app.methos.pixelcamera.extension.focuspresets;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import app.methos.pixelcamera.extension.camera.CameraRequests;
import app.methos.pixelcamera.extension.camera.Lenses;
import app.methos.pixelcamera.extension.camera.ManualFocus;

import java.util.ArrayList;
import java.util.List;

/**
 * Night Sight's Focus setting (Auto, Near, Far) in every photo mode.
 *
 * The app keeps the setting per camera in "pref_af_mode_back" and "pref_af_mode_front" (0 = auto,
 * 2 = near, 3 = far, 4 = infinity) and applies it itself only in Night Sight. The patch shows the
 * setting in every photo mode ({@link #showFocusOption}); in photo modes other than Night Sight
 * this class applies it, through {@link ManualFocus}, with the same distances the app uses.
 */
public final class FocusPresets {
    public static final String KEY_BACK = "pref_af_mode_back";
    public static final String KEY_FRONT = "pref_af_mode_front";

    public static final int AUTO = 0;
    public static final int NEAR = 2;
    public static final int FAR = 3;
    public static final int INFINITY = 4;

    /** Photo modes, by their enum constant names. */
    private static final String[] PHOTO_MODES = {
            "PHOTO", "PORTRAIT", "NIGHT_SIGHT", "IMAGE_INTENT", "ACTION_PAN", "LANDSCAPE",
    };
    /** Where the app applies the setting itself. */
    private static final String NIGHT_SIGHT = "NIGHT_SIGHT";

    private static volatile int back = AUTO;
    private static volatile int front = AUTO;

    private static final List<SharedPreferences> watched = new ArrayList<>();
    /** Kept here: SharedPreferences only holds its listeners weakly. */
    private static final SharedPreferences.OnSharedPreferenceChangeListener LISTENER =
            new SharedPreferences.OnSharedPreferenceChangeListener() {
                @Override
                public void onSharedPreferenceChanged(SharedPreferences preferences, String key) {
                    if (KEY_BACK.equals(key) || KEY_FRONT.equals(key)) {
                        load();
                        ManualFocus.changed();
                        CoachReplacement.refreshLater();
                    }
                }
            };

    private FocusPresets() {
    }

    /** Switched on by the "Focus options in all photo modes" patch. */
    public static boolean enabled() {
        return false;
    }

    public static void start() {
        try {
            Context context = CameraRequests.context();
            String pkg = context.getPackageName();
            String[] files = {pkg + "_preferences", pkg + "_preferences_camera"};
            for (String file : files) {
                SharedPreferences preferences = context.getSharedPreferences(file, 0);
                preferences.registerOnSharedPreferenceChangeListener(LISTENER);
                watched.add(preferences);
            }
        } catch (Throwable t) {
            Log.w(CameraRequests.TAG, "focus presets", t);
        }
        load();
        if (CoachReplacement.enabled()) CoachReplacement.start();
    }

    /** Replaces the app's "is the mode Night Sight" check for the Focus setting. */
    public static boolean showFocusOption(Object nightSight, Object mode) {
        if (mode == null) return false;
        if (mode.equals(nightSight)) return true;
        return mode instanceof Enum && isPhotoMode(((Enum<?>) mode).name());
    }

    static boolean isPhotoMode(String name) {
        for (String photoMode : PHOTO_MODES) {
            if (photoMode.equals(name)) return true;
        }
        return false;
    }

    public static void onModeChanged() {
        ManualFocus.changed();
        CoachReplacement.refreshLater();
    }

    /** Whether a fixed distance may be wanted now. */
    public static boolean wanted() {
        String mode = CameraRequests.modeName();
        return (back != AUTO || front != AUTO) && isPhotoMode(mode) && !NIGHT_SIGHT.equals(mode);
    }

    /** The distance in diopters for a camera, or -1 for the app's own focus. */
    public static float target(String cameraId) {
        if (!wanted()) return -1f;
        boolean frontCamera = Lenses.facing(cameraId) == Lenses.FACING_FRONT;
        int setting = frontCamera ? front : back;
        float distance;
        // The app's own distances for these settings.
        switch (setting) {
            case NEAR:
                distance = frontCamera ? 0.833f : 2f;
                break;
            case FAR:
                distance = frontCamera ? 0f : 1f;
                break;
            case INFINITY:
                distance = 0f;
                break;
            default:
                return -1f;
        }
        float closest = Lenses.minimumFocus(cameraId);
        if (closest <= 0f) return -1f;
        return Math.min(distance, closest);
    }

    // region Setting

    /** The setting for the current camera. */
    static int current() {
        return isFront() ? front : back;
    }

    private static boolean isFront() {
        return Lenses.facing(ManualFocus.currentCamera()) == Lenses.FACING_FRONT;
    }

    /** Stores a new setting for the current camera, where the app keeps it. */
    static void set(int value) {
        String key = isFront() ? KEY_FRONT : KEY_BACK;
        SharedPreferences target = null;
        synchronized (watched) {
            for (SharedPreferences preferences : watched) {
                if (preferences.contains(key)) {
                    target = preferences;
                    break;
                }
            }
            if (target == null && !watched.isEmpty()) target = watched.get(0);
        }
        if (target == null) return;
        // The app stores it as text and reloads it when it changes.
        target.edit().putString(key, Integer.toString(value)).apply();
        if (isFront()) front = value;
        else back = value;
        ManualFocus.changed();
    }

    private static void load() {
        int newBack = AUTO;
        int newFront = AUTO;
        synchronized (watched) {
            for (SharedPreferences preferences : watched) {
                if (preferences.contains(KEY_BACK)) newBack = read(preferences, KEY_BACK);
                if (preferences.contains(KEY_FRONT)) newFront = read(preferences, KEY_FRONT);
            }
        }
        back = newBack;
        front = newFront;
    }

    private static int read(SharedPreferences preferences, String key) {
        try {
            Object value = preferences.getAll().get(key);
            if (value instanceof Integer) return (Integer) value;
            if (value instanceof String) return Integer.parseInt((String) value);
        } catch (Throwable ignored) {
        }
        return AUTO;
    }

    // endregion
}
