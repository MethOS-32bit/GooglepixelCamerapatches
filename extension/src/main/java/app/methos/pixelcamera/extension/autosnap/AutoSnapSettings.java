package app.methos.pixelcamera.extension.autosnap;

import android.content.Context;
import android.content.SharedPreferences;

/** The AutoSnap camera's settings, each a choice from a fixed list, stored by index. */
final class AutoSnapSettings {
    private static final String FILE = "morphe_autosnap";

    static final class Option {
        final String key;
        final String title;
        final String[] labels;
        final int[] values;
        final int defaultIndex;

        Option(String key, String title, String[] labels, int[] values, int defaultIndex) {
            this.key = key;
            this.title = title;
            this.labels = labels;
            this.values = values;
            this.defaultIndex = defaultIndex;
        }
    }

    /** 1 = the shutter waits for perfect focus and then shoots; 0 = it shoots straight away. */
    static final Option AUTO_SHOOT = new Option("auto_shoot", "Auto shoot",
            new String[]{"On: the shutter waits for perfect focus, then shoots", "Off: the shutter shoots straight away"},
            new int[]{1, 0}, 0);
    /** 0 = the camera focuses at the magnifier, 1 = focus by hand with a slider. */
    static final Option FOCUS = new Option("focus", "Focus",
            new String[]{"Auto (focuses where the magnifier is)", "Manual (focus slider)"},
            new int[]{0, 1}, 0);
    static final Option SENSITIVITY = new Option("sensitivity", "Auto shoot",
            new String[]{"Strict: only the sharpest moment", "Normal", "Relaxed: shoots sooner"},
            new int[]{0, 1, 2}, 1);
    static final Option MAGNIFICATION = new Option("magnification", "Magnification",
            new String[]{"2×", "3×", "5×", "8×", "10×"},
            new int[]{2, 3, 5, 8, 10}, 2);
    /** Magnifier diameter in dp. */
    static final Option SIZE = new Option("size", "Magnifier size",
            new String[]{"Small", "Medium", "Large"},
            new int[]{150, 190, 240}, 1);
    /** Seconds to wait for focus after the shutter is pressed; 0 = no limit. */
    static final Option TIMEOUT = new Option("timeout", "Stop waiting after",
            new String[]{"15 seconds", "30 seconds", "1 minute", "Never"},
            new int[]{15, 30, 60, 0}, 2);
    static final Option QUALITY = new Option("quality", "JPEG quality",
            new String[]{"100", "95", "90"},
            new int[]{100, 95, 90}, 1);
    static final Option SOUND = new Option("sound", "Shutter sound",
            new String[]{"On", "Off"},
            new int[]{1, 0}, 0);
    static final Option BUTTON = new Option("button", "AutoSnap in the mode bar",
            new String[]{"Show with the photo modes", "Hide"},
            new int[]{1, 0}, 0);

    static final Option[] ALL = {AUTO_SHOOT, FOCUS, SENSITIVITY, MAGNIFICATION, SIZE, TIMEOUT, QUALITY, SOUND, BUTTON};

    private AutoSnapSettings() {
    }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences(FILE, 0);
    }

    static int index(Context context, Option option) {
        int index = preferences(context).getInt(option.key, option.defaultIndex);
        return index >= 0 && index < option.values.length ? index : option.defaultIndex;
    }

    static int value(Context context, Option option) {
        return option.values[index(context, option)];
    }

    static String label(Context context, Option option) {
        return option.labels[index(context, option)];
    }

    /** Moves to the next choice and returns its label. */
    static String next(Context context, Option option) {
        int index = (index(context, option) + 1) % option.values.length;
        preferences(context).edit().putInt(option.key, index).apply();
        return option.labels[index];
    }

    static void setValue(Context context, Option option, int value) {
        for (int i = 0; i < option.values.length; i++) {
            if (option.values[i] == value) {
                preferences(context).edit().putInt(option.key, i).apply();
                return;
            }
        }
    }

    static boolean frontCamera(Context context) {
        return preferences(context).getBoolean("front", false);
    }

    static void setFrontCamera(Context context, boolean front) {
        preferences(context).edit().putBoolean("front", front).apply();
    }

    /** The magnifier's centre as a fraction of the viewfinder, or negative if never moved. */
    static float centerX(Context context) {
        return preferences(context).getFloat("center_x", -1f);
    }

    static float centerY(Context context) {
        return preferences(context).getFloat("center_y", -1f);
    }

    static void setCenter(Context context, float x, float y) {
        preferences(context).edit().putFloat("center_x", x).putFloat("center_y", y).apply();
    }

    /** Manual focus slider position, 0 (far) to 1000 (closest). */
    static int manualFocus(Context context) {
        return preferences(context).getInt("manual_focus", 0);
    }

    static void setManualFocus(Context context, int position) {
        preferences(context).edit().putInt("manual_focus", position).apply();
    }
}
