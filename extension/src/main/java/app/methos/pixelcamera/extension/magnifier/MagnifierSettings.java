package app.methos.pixelcamera.extension.magnifier;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import app.methos.pixelcamera.extension.settings.AppSwitches;

/** Focus magnifier settings: on or off, magnification, size, and where it was last left. */
public final class MagnifierSettings {
    private static final String TAG = "MorpheMagnifier";
    private static final String PREFS_NAME = "morphe_focus_magnifier";
    /** The Settings > General switch (saved by the app; the viewfinder button changes it too). */
    public static final String SWITCH_KEY = "pref_morphe_focus_magnifier_enabled";
    private static final String KEY_BUTTON = "show_button";
    private static final String KEY_MAGNIFICATION = "magnification";
    private static final String KEY_SIZE = "size_dp";
    private static final String KEY_CENTER_X = "center_x";
    private static final String KEY_CENTER_Y = "center_y";

    static final int[] MAGNIFICATIONS = {2, 3, 5, 8, 10};
    static final int DEFAULT_MAGNIFICATION = 5;
    static final int[] SIZES_DP = {140, 180, 240};
    static final String[] SIZE_NAMES = {"Small", "Medium", "Large"};
    static final int DEFAULT_SIZE_DP = 180;

    private static Context appContext;

    private MagnifierSettings() {
    }

    public static boolean isEnabled() {
        return AppSwitches.get(SWITCH_KEY, false);
    }

    static void setEnabled(boolean enabled) {
        AppSwitches.set(SWITCH_KEY, enabled);
    }

    /** Whether the viewfinder shows the button that turns the magnifier on and off. */
    static boolean showButton() {
        SharedPreferences prefs = prefs();
        return prefs == null || prefs.getBoolean(KEY_BUTTON, true);
    }

    static void setShowButton(boolean show) {
        SharedPreferences prefs = prefs();
        if (prefs != null) prefs.edit().putBoolean(KEY_BUTTON, show).apply();
    }

    static int magnification() {
        SharedPreferences prefs = prefs();
        return prefs == null ? DEFAULT_MAGNIFICATION : prefs.getInt(KEY_MAGNIFICATION, DEFAULT_MAGNIFICATION);
    }

    static String nextMagnification() {
        put(KEY_MAGNIFICATION, next(MAGNIFICATIONS, magnification()));
        return magnificationLabel();
    }

    static String magnificationLabel() {
        return magnification() + "×";
    }

    static int sizeDp() {
        SharedPreferences prefs = prefs();
        return prefs == null ? DEFAULT_SIZE_DP : prefs.getInt(KEY_SIZE, DEFAULT_SIZE_DP);
    }

    static String nextSize() {
        put(KEY_SIZE, next(SIZES_DP, sizeDp()));
        return sizeLabel();
    }

    static String sizeLabel() {
        int size = sizeDp();
        for (int i = 0; i < SIZES_DP.length; i++) {
            if (SIZES_DP[i] == size) return SIZE_NAMES[i];
        }
        return size + " dp";
    }

    /** Where the magnifier's centre was left, as a fraction of the screen, or -1 for the centre. */
    static float centerX() {
        SharedPreferences prefs = prefs();
        return prefs == null ? -1f : prefs.getFloat(KEY_CENTER_X, -1f);
    }

    static float centerY() {
        SharedPreferences prefs = prefs();
        return prefs == null ? -1f : prefs.getFloat(KEY_CENTER_Y, -1f);
    }

    static void setCenter(float x, float y) {
        SharedPreferences prefs = prefs();
        if (prefs != null) prefs.edit().putFloat(KEY_CENTER_X, x).putFloat(KEY_CENTER_Y, y).apply();
    }

    static void resetCenter() {
        SharedPreferences prefs = prefs();
        if (prefs != null) prefs.edit().remove(KEY_CENTER_X).remove(KEY_CENTER_Y).apply();
    }

    private static int next(int[] choices, int current) {
        for (int i = 0; i < choices.length; i++) {
            if (choices[i] == current) return choices[(i + 1) % choices.length];
        }
        return choices[0];
    }

    private static void put(String key, int value) {
        SharedPreferences prefs = prefs();
        if (prefs != null) prefs.edit().putInt(key, value).apply();
    }

    private static SharedPreferences prefs() {
        if (appContext == null) {
            try {
                appContext = (Context) Class.forName("android.app.ActivityThread")
                        .getMethod("currentApplication").invoke(null);
            } catch (Throwable t) {
                Log.w(TAG, "No application context", t);
            }
        }
        return appContext == null ? null : appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }
}
