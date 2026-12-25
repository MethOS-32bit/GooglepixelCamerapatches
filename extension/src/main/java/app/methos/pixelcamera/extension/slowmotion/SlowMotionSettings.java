package app.methos.pixelcamera.extension.slowmotion;

import android.content.Context;
import android.content.SharedPreferences;

/** The Slow motion settings, each a choice from a fixed list, stored by index. */
final class SlowMotionSettings {
    private static final String FILE = "morphe_slow_motion";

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

    /** Frames per second the file plays at. 30 is what Pixel Camera uses. */
    static final Option PLAYBACK = new Option("playback_fps", "Playback frame rate",
            new String[]{
                    "30 fps (Pixel Camera default): 120 fps plays 4× slower, 240 fps 8×",
                    "24 fps (cinema): 120 fps plays 5× slower, 240 fps 10×",
                    "25 fps (PAL): 120 fps plays 4.8× slower, 240 fps 9.6×",
                    "60 fps: 240 fps plays 4× slower (120 fps stays at 30 fps)",
            },
            new int[]{30, 24, 25, 60}, 0);
    /** Video bitrate in Mbit/s; 0 = Pixel Camera's own. */
    static final Option BITRATE = new Option("bitrate_mbps", "Bitrate",
            new String[]{"Pixel Camera default", "20 Mbps", "40 Mbps", "60 Mbps", "100 Mbps", "150 Mbps", "200 Mbps"},
            new int[]{0, 20, 40, 60, 100, 150, 200}, 0);
    /** MediaRecorder video encoder: 0 = Pixel Camera's own, 2 = H.264, 5 = HEVC. */
    static final Option CODEC = new Option("codec", "Codec",
            new String[]{"Pixel Camera default", "H.264 (plays everywhere)", "HEVC / H.265 (smaller files at the same quality)"},
            new int[]{0, 2, 5}, 0);
    static final Option AUDIO = new Option("audio", "Sound",
            new String[]{"Slowed down with the video (Pixel Camera default)", "Off"},
            new int[]{1, 0}, 0);
    static final Option LOCK_EXPOSURE = new Option("lock_exposure", "Lock exposure while recording",
            new String[]{"Off", "On: exposure stays as it was when recording started"},
            new int[]{0, 1}, 0);
    static final Option LOCK_WHITE_BALANCE = new Option("lock_white_balance", "Lock white balance while recording",
            new String[]{"Off", "On: colours stay as they were when recording started"},
            new int[]{0, 1}, 0);

    static final Option[] ALL = {PLAYBACK, BITRATE, CODEC, AUDIO, LOCK_EXPOSURE, LOCK_WHITE_BALANCE};

    private SlowMotionSettings() {
    }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences(FILE, 0);
    }

    static int index(Context context, Option option) {
        int index = preferences(context).getInt(option.key, option.defaultIndex);
        return index >= 0 && index < option.values.length ? index : option.defaultIndex;
    }

    /** The chosen value, or the default when there is no context. */
    static int value(Context context, Option option) {
        if (context == null) return option.values[option.defaultIndex];
        try {
            return option.values[index(context, option)];
        } catch (Throwable t) {
            return option.values[option.defaultIndex];
        }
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
}
