package app.methos.pixelcamera.extension.bluetooth;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;
import android.view.InputDevice;
import android.view.KeyEvent;

/**
 * Bluetooth remote settings: whether the remote is on, the button bound to each action, how far one
 * press moves a control and how long the panel stays open.
 *
 * A binding is a key code and the descriptor of the device it came from, so the same button on
 * another device (or the phone's own keys) does nothing. The descriptor stays the same when the
 * device reconnects.
 */
public final class RemoteSettings {
    private static final String TAG = "MorpheBluetoothRemote";
    private static final String PREFS_NAME = "morphe_bluetooth_remote";
    private static final String KEY_ENABLED = "enabled";
    private static final String KEY_STEP = "step_percent";
    private static final String KEY_TIMEOUT = "timeout_seconds";
    private static final String BINDING_KEY = "key_";
    private static final String BINDING_DEVICE = "device_";
    private static final String BINDING_DEVICE_NAME = "device_name_";

    /** Actions, in the order the settings screen lists them. */
    public static final int TOGGLE_PANEL = 0;
    public static final int NEXT_CONTROL = 1;
    public static final int PREVIOUS_CONTROL = 2;
    public static final int INCREASE = 3;
    public static final int DECREASE = 4;
    public static final int ACTION_COUNT = 5;

    private static final String[] ACTION_IDS = {"toggle_panel", "next_control", "previous_control", "increase", "decrease"};
    private static final String[] ACTION_TITLES = {
            "Open or close quick access controls",
            "Select next control",
            "Select previous control",
            "Increase selected control",
            "Decrease selected control",
    };

    static final int[] STEPS = {1, 2, 5, 10, 20};
    static final int DEFAULT_STEP = 5;
    static final int[] TIMEOUTS = {10, 30, 60, 300};
    static final int DEFAULT_TIMEOUT = 30;

    private static Context appContext;

    private RemoteSettings() {
    }

    public static String title(int action) {
        return ACTION_TITLES[action];
    }

    // region Settings

    public static boolean isEnabled() {
        SharedPreferences prefs = prefs();
        return prefs != null && prefs.getBoolean(KEY_ENABLED, true);
    }

    public static void setEnabled(boolean enabled) {
        SharedPreferences prefs = prefs();
        if (prefs != null) prefs.edit().putBoolean(KEY_ENABLED, enabled).apply();
    }

    /** How far one press moves a control, in percent of the slider. */
    public static int stepPercent() {
        SharedPreferences prefs = prefs();
        return prefs == null ? DEFAULT_STEP : prefs.getInt(KEY_STEP, DEFAULT_STEP);
    }

    /** How long the panel stays open after the remote opens it, in seconds. */
    public static int timeoutSeconds() {
        SharedPreferences prefs = prefs();
        return prefs == null ? DEFAULT_TIMEOUT : prefs.getInt(KEY_TIMEOUT, DEFAULT_TIMEOUT);
    }

    /** Moves the step to its next choice and returns its label. */
    static String nextStep() {
        int next = next(STEPS, stepPercent());
        SharedPreferences prefs = prefs();
        if (prefs != null) prefs.edit().putInt(KEY_STEP, next).apply();
        return stepLabel();
    }

    /** Moves the timeout to its next choice and returns its label. */
    static String nextTimeout() {
        int next = next(TIMEOUTS, timeoutSeconds());
        SharedPreferences prefs = prefs();
        if (prefs != null) prefs.edit().putInt(KEY_TIMEOUT, next).apply();
        return timeoutLabel();
    }

    static String stepLabel() {
        return stepPercent() + "% of the slider per press";
    }

    static String timeoutLabel() {
        int seconds = timeoutSeconds();
        if (seconds % 60 == 0) {
            int minutes = seconds / 60;
            return minutes + (minutes == 1 ? " minute" : " minutes");
        }
        return seconds + " seconds";
    }

    private static int next(int[] choices, int current) {
        for (int i = 0; i < choices.length; i++) {
            if (choices[i] == current) return choices[(i + 1) % choices.length];
        }
        return choices[0];
    }

    // endregion

    // region Bindings

    /** Binds the key of [event] to [action], taking it from any other action it was bound to. */
    static void bind(int action, KeyEvent event) {
        SharedPreferences prefs = prefs();
        if (prefs == null) return;
        String device = descriptor(event);
        SharedPreferences.Editor editor = prefs.edit();
        for (int other = 0; other < ACTION_COUNT; other++) {
            if (other != action && matches(prefs, other, event.getKeyCode(), device)) clear(editor, other);
        }
        InputDevice inputDevice = event.getDevice();
        editor.putInt(BINDING_KEY + ACTION_IDS[action], event.getKeyCode())
                .putString(BINDING_DEVICE + ACTION_IDS[action], device)
                .putString(BINDING_DEVICE_NAME + ACTION_IDS[action], inputDevice == null ? "" : inputDevice.getName())
                .apply();
    }

    static void clear(int action) {
        SharedPreferences prefs = prefs();
        if (prefs == null) return;
        SharedPreferences.Editor editor = prefs.edit();
        clear(editor, action);
        editor.apply();
    }

    private static void clear(SharedPreferences.Editor editor, int action) {
        editor.remove(BINDING_KEY + ACTION_IDS[action])
                .remove(BINDING_DEVICE + ACTION_IDS[action])
                .remove(BINDING_DEVICE_NAME + ACTION_IDS[action]);
    }

    static boolean hasAnyBinding() {
        SharedPreferences prefs = prefs();
        if (prefs == null) return false;
        for (int action = 0; action < ACTION_COUNT; action++) {
            if (prefs.contains(BINDING_KEY + ACTION_IDS[action])) return true;
        }
        return false;
    }

    /** The action bound to the key of [event], or -1. */
    static int actionFor(KeyEvent event) {
        SharedPreferences prefs = prefs();
        if (prefs == null) return -1;
        String device = descriptor(event);
        for (int action = 0; action < ACTION_COUNT; action++) {
            if (matches(prefs, action, event.getKeyCode(), device)) return action;
        }
        return -1;
    }

    private static boolean matches(SharedPreferences prefs, int action, int keyCode, String device) {
        String id = ACTION_IDS[action];
        if (prefs.getInt(BINDING_KEY + id, KeyEvent.KEYCODE_UNKNOWN) != keyCode) return false;
        return device.equals(prefs.getString(BINDING_DEVICE + id, ""));
    }

    /** "Volume up on Shutter Remote", or "Not set". */
    static String bindingLabel(int action) {
        SharedPreferences prefs = prefs();
        String id = ACTION_IDS[action];
        if (prefs == null || !prefs.contains(BINDING_KEY + id)) return "Not set";
        String key = keyName(prefs.getInt(BINDING_KEY + id, KeyEvent.KEYCODE_UNKNOWN));
        String device = prefs.getString(BINDING_DEVICE_NAME + id, "");
        return device == null || device.isEmpty() ? key : key + " on " + device;
    }

    /** "KEYCODE_VOLUME_UP" as "Volume up". */
    static String keyName(int keyCode) {
        String name;
        try {
            name = KeyEvent.keyCodeToString(keyCode);
        } catch (Throwable t) {
            name = null;
        }
        if (name == null) return "Key " + keyCode;
        if (name.startsWith("KEYCODE_")) name = name.substring("KEYCODE_".length());
        if (name.isEmpty() || Character.isDigit(name.charAt(0)) && name.length() > 2) return "Key " + keyCode;
        name = name.replace('_', ' ').toLowerCase(java.util.Locale.ROOT);
        return Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }

    private static String descriptor(KeyEvent event) {
        InputDevice device = event.getDevice();
        String descriptor = device == null ? null : device.getDescriptor();
        return descriptor == null ? "" : descriptor;
    }

    // endregion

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
