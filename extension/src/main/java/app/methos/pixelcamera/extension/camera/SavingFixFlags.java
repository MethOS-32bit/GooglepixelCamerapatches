package app.methos.pixelcamera.extension.camera;

import android.content.Context;
import android.util.Log;

import java.io.File;

/**
 * Settings > General > "Pixel 10 12 MP saving fix". The Pixel 10 Photo Saving Fix (and the other
 * Akshayykadam patches that share its flag list) turn off four camera features so 12 MP photos save
 * on Pixel 10: Flare removal (ceftazidime), Eclipse exposure, decepticon and milk. With them off,
 * 50 MP shots can crash the camera (two images matched to one frame). With the switch off, these four
 * are left as Google set them. Read once per camera start.
 */
public final class SavingFixFlags {
    public static final String KEY = "pref_morphe_pixel10_saving_flags";
    private static final String[] FLAGS = {
            "camera.ceftazidime", "camera.use_eclipse", "camera.decepticon", "camera.milk",
    };
    private static Boolean enabled;

    private SavingFixFlags() {
    }

    /** True when the flag should keep Google's value (the switch is off and it is one of the four). */
    public static boolean keepDefault(String flag) {
        if (flag == null) return false;
        boolean ours = false;
        for (String f : FLAGS) {
            if (flag.startsWith(f)) {
                ours = true;
                break;
            }
        }
        if (!ours) return false;
        if (enabled == null) {
            Boolean stored = read();
            if (stored == null && context() == null) return false; // Too early to know: ask again later.
            enabled = stored == null ? Boolean.TRUE : stored;
            Log.i(TAG, "Pixel 10 12 MP saving fix flags " + (enabled ? "on" : "off (Google's values)"));
        }
        return !enabled;
    }

    private static final String TAG = "MorpheSavingFix";

    private static Context context() {
        try {
            return (Context) Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null);
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * The switch, from whichever settings file holds it: every file in the app's normal and
     * device-protected storage (the settings screen may save to either); the newest file wins.
     */
    private static Boolean read() {
        Context app = context();
        if (app == null) return null;
        Boolean found = null;
        long newest = -1;
        Context[] contexts = {app, null};
        try {
            contexts[1] = app.createDeviceProtectedStorageContext();
        } catch (Throwable ignored) {
        }
        for (Context ctx : contexts) {
            if (ctx == null) continue;
            try {
                File[] files = new File(ctx.getDataDir(), "shared_prefs").listFiles();
                if (files == null) continue;
                for (File file : files) {
                    String name = file.getName();
                    if (!name.endsWith(".xml")) continue;
                    Object value = ctx.getSharedPreferences(name.substring(0, name.length() - 4), Context.MODE_PRIVATE)
                            .getAll().get(KEY);
                    if (value == null) continue;
                    boolean on = Boolean.TRUE.equals(value) || "true".equals(value) || "1".equals(value);
                    Log.i(TAG, "switch " + (on ? "on" : "off") + " in " + file.getPath());
                    if (file.lastModified() > newest) {
                        newest = file.lastModified();
                        found = on;
                    }
                }
            } catch (Throwable t) {
                Log.w(TAG, "could not read settings", t);
            }
        }
        if (found == null) Log.i(TAG, "switch not saved yet: using the default (on)");
        return found;
    }
}
