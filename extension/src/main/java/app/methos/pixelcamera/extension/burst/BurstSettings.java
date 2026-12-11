package app.methos.pixelcamera.extension.burst;

import android.content.Context;
import android.content.SharedPreferences;

/** The burst camera's settings, each a choice from a fixed list, stored by index. */
final class BurstSettings {
    private static final String FILE = "morphe_burst";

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

    /** Photos per second; 0 = as fast as the camera can. */
    static final Option SPEED = new Option("speed", "Burst speed",
            new String[]{"Max", "30 per second", "20 per second", "15 per second", "10 per second",
                    "5 per second", "2 per second", "1 per second"},
            new int[]{0, 30, 20, 15, 10, 5, 2, 1}, 0);
    /** Photos per burst; 0 = until you let go. */
    static final Option LIMIT = new Option("limit", "Photos per burst",
            new String[]{"50", "100", "200", "500", "1000", "No limit"},
            new int[]{50, 100, 200, 500, 1000, 0}, 2);
    /** Megapixels; 0 = the largest the camera offers. */
    static final Option RESOLUTION = new Option("resolution", "Resolution",
            new String[]{"Highest", "12 MP", "8 MP", "5 MP", "2 MP"},
            new int[]{0, 12, 8, 5, 2}, 1);
    static final Option QUALITY = new Option("quality", "JPEG quality",
            new String[]{"100", "95", "90", "85", "75"},
            new int[]{100, 95, 90, 85, 75}, 1);
    /** 0 = fast (preview-grade processing, keeps the frame rate), 1 = high quality. */
    static final Option PROCESSING = new Option("processing", "Processing",
            new String[]{"Fast (keeps up the speed)", "High quality"},
            new int[]{0, 1}, 0);
    /** 0 = keep focusing, 1 = lock when the burst starts. */
    static final Option FOCUS = new Option("focus", "Focus",
            new String[]{"Continuous", "Lock at start"},
            new int[]{0, 1}, 0);
    /** 0 = auto, 1 = lock exposure and white balance when the burst starts. */
    static final Option EXPOSURE = new Option("exposure", "Exposure",
            new String[]{"Auto", "Lock at start"},
            new int[]{0, 1}, 0);
    /** 0 = hold the shutter, 1 = tap to start and tap to stop. */
    static final Option SHUTTER = new Option("shutter", "Shutter",
            new String[]{"Hold to shoot", "Tap to start and stop"},
            new int[]{0, 1}, 0);
    static final Option SOUND = new Option("sound", "Shutter sound",
            new String[]{"Off", "On"},
            new int[]{0, 1}, 0);
    /** 0 = a folder per burst in DCIM/Burst, 1 = DCIM/Camera. */
    static final Option FOLDER = new Option("folder", "Save to",
            new String[]{"A folder per burst (DCIM/Burst)", "Camera folder (DCIM/Camera)"},
            new int[]{0, 1}, 0);
    static final Option BUTTON = new Option("button", "Burst button on the viewfinder",
            new String[]{"Show in photo modes", "Hide"},
            new int[]{1, 0}, 0);

    static final Option[] ALL = {SPEED, LIMIT, RESOLUTION, QUALITY, PROCESSING, FOCUS, EXPOSURE, SHUTTER, SOUND, FOLDER, BUTTON};

    private BurstSettings() {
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

    static boolean frontCamera(Context context) {
        return preferences(context).getBoolean("front", false);
    }

    static void setFrontCamera(Context context, boolean front) {
        preferences(context).edit().putBoolean("front", front).apply();
    }
}
