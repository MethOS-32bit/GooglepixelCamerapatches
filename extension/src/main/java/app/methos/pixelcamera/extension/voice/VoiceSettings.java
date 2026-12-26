package app.methos.pixelcamera.extension.voice;

import android.content.Context;
import android.content.SharedPreferences;

import app.methos.pixelcamera.extension.camera.CameraRequests;

/** Voice control settings, in their own preferences file. */
final class VoiceSettings {
    private static final String FILE = "morphe_voice";
    private static final String KEY_SHOW_BUTTON = "show_button";
    private static final String KEY_STEP = "step_percent";

    static final int[] STEPS = {5, 10, 20};

    private VoiceSettings() {
    }

    private static SharedPreferences prefs(Context context) {
        Context c = context != null ? context : CameraRequests.context();
        return c == null ? null : c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    static boolean showButton(Context context) {
        SharedPreferences prefs = prefs(context);
        return prefs == null || prefs.getBoolean(KEY_SHOW_BUTTON, true);
    }

    static void setShowButton(Context context, boolean show) {
        SharedPreferences prefs = prefs(context);
        if (prefs != null) prefs.edit().putBoolean(KEY_SHOW_BUTTON, show).apply();
    }

    /** How far "brightness up" moves a slider, in percent. */
    static int stepPercent(Context context) {
        SharedPreferences prefs = prefs(context);
        return prefs == null ? 10 : prefs.getInt(KEY_STEP, 10);
    }

    static void setStepPercent(Context context, int step) {
        SharedPreferences prefs = prefs(context);
        if (prefs != null) prefs.edit().putInt(KEY_STEP, step).apply();
    }
}
