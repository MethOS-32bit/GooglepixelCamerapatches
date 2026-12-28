package app.methos.pixelcamera.extension.camera;

import android.util.Log;

import app.methos.pixelcamera.extension.settings.AppSwitches;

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
            enabled = AppSwitches.get(KEY, true);
            Log.i("MorpheSavingFix", "Pixel 10 12 MP saving fix flags " + (enabled ? "on" : "off (Google's values)"));
        }
        return !enabled;
    }
}
