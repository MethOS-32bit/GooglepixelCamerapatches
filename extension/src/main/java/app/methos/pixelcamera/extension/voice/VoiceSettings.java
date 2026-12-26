package app.methos.pixelcamera.extension.voice;

import android.content.Context;
import android.content.SharedPreferences;

import app.methos.pixelcamera.extension.camera.CameraRequests;

/** Voice control settings, in their own preferences file. */
final class VoiceSettings {
    private static final String FILE = "morphe_voice";
    private static final String KEY_SHOW_BUTTON = "show_button";
    private static final String KEY_STEP = "step_percent";
    private static final String KEY_VOICE_INPUT_SCREEN = "voice_input_screen";
    private static final String KEY_KEEP_LISTENING = "keep_listening";
    private static final String KEY_WAKE_WORD = "wake_word";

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

    /**
     * Whether to use Android's voice input screen instead of listening in the viewfinder. Turned on
     * automatically when no recogniser works in the viewfinder.
     */
    static boolean useVoiceInputScreen(Context context) {
        SharedPreferences prefs = prefs(context);
        return prefs != null && prefs.getBoolean(KEY_VOICE_INPUT_SCREEN, false);
    }

    static void setUseVoiceInputScreen(Context context, boolean use) {
        SharedPreferences prefs = prefs(context);
        if (prefs != null) prefs.edit().putBoolean(KEY_VOICE_INPUT_SCREEN, use).apply();
    }

    /** Tapping the mic keeps listening, command after command, until it is tapped again. */
    static boolean keepListening(Context context) {
        SharedPreferences prefs = prefs(context);
        return prefs != null && prefs.getBoolean(KEY_KEEP_LISTENING, false);
    }

    static void setKeepListening(Context context, boolean keep) {
        SharedPreferences prefs = prefs(context);
        if (prefs != null) prefs.edit().putBoolean(KEY_KEEP_LISTENING, keep).apply();
    }

    /** While keeping listening, only act on what starts with "camera" (or "hey camera", "pixel"). */
    static boolean wakeWord(Context context) {
        SharedPreferences prefs = prefs(context);
        return prefs != null && prefs.getBoolean(KEY_WAKE_WORD, false);
    }

    static void setWakeWord(Context context, boolean on) {
        SharedPreferences prefs = prefs(context);
        if (prefs != null) prefs.edit().putBoolean(KEY_WAKE_WORD, on).apply();
    }
}
