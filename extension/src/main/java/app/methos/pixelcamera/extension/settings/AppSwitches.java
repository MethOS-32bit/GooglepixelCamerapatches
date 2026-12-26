package app.methos.pixelcamera.extension.settings;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

/**
 * Switch rows the patches add to Pixel Camera's own Settings > General are saved by the app in its
 * preferences files. This reads them and writes them back (for a second place to turn the same
 * setting on or off, such as a viewfinder button), so both always agree.
 */
public final class AppSwitches {
    private static final String TAG = "MorpheSettings";
    private static Context appContext;

    private AppSwitches() {
    }

    private static String[] files(Context context) {
        String pkg = context.getPackageName();
        return new String[]{pkg + "_preferences", pkg + "_preferences_camera"};
    }

    public static boolean get(String key, boolean defaultValue) {
        Context context = context();
        if (context == null) return defaultValue;
        try {
            for (String file : files(context)) {
                Object value = context.getSharedPreferences(file, Context.MODE_PRIVATE).getAll().get(key);
                if (value == null) continue;
                return Boolean.TRUE.equals(value) || "1".equals(value) || "true".equals(value);
            }
        } catch (Throwable t) {
            Log.w(TAG, "Could not read " + key, t);
        }
        return defaultValue;
    }

    /** The raw stored value of any app setting, or null when it isn't stored. */
    public static Object value(String key) {
        Context context = context();
        if (context == null) return null;
        try {
            for (String file : files(context)) {
                Object value = context.getSharedPreferences(file, Context.MODE_PRIVATE).getAll().get(key);
                if (value != null) return value;
            }
        } catch (Throwable t) {
            Log.w(TAG, "Could not read " + key, t);
        }
        return null;
    }

    /** Writes the switch to every file the app may read it from. */
    public static void set(String key, boolean value) {
        Context context = context();
        if (context == null) return;
        try {
            for (String file : files(context)) {
                SharedPreferences prefs = context.getSharedPreferences(file, Context.MODE_PRIVATE);
                prefs.edit().putBoolean(key, value).apply();
            }
        } catch (Throwable t) {
            Log.w(TAG, "Could not write " + key, t);
        }
    }

    private static Context context() {
        if (appContext == null) {
            try {
                appContext = (Context) Class.forName("android.app.ActivityThread")
                        .getMethod("currentApplication").invoke(null);
            } catch (Throwable t) {
                Log.w(TAG, "No application context", t);
            }
        }
        return appContext;
    }
}
