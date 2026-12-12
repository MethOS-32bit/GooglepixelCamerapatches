package app.methos.pixelcamera.extension.stamp;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;

import app.methos.pixelcamera.extension.settings.AppSwitches;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** The photo stamp's settings: the text, its date format, font, size, colour and corner. */
public final class PhotoStampSettings {
    /** The Settings > General switch row, saved by the app in its own preferences. */
    static final String SWITCH_KEY = "pref_morphe_photo_stamp_enabled";

    private static final String PREFS = "morphe_photo_stamp";
    private static final String KEY_NAME = "name";
    private static final String KEY_DATE = "date_format";
    private static final String KEY_TIME = "time_format";
    private static final String KEY_FONT = "font";
    private static final String KEY_BOLD = "bold";
    private static final String KEY_SIZE = "size";
    private static final String KEY_COLOR = "color";
    private static final String KEY_CORNER = "corner";

    // Date formats, as SimpleDateFormat patterns; "" leaves the date out.
    static final String[] DATE_PATTERNS = {
            "dd/MM/yyyy", "MM/dd/yyyy", "yyyy-MM-dd", "d MMM yyyy", "MMM d, yyyy", "EEE d MMM yyyy",
            "d MMMM yyyy", "dd.MM.yy", "''yy MM dd", "",
    };
    static final String[] TIME_PATTERNS = {"", "HH:mm", "h:mm a", "HH:mm:ss"};
    static final String[] TIME_LABELS = {"No time", "24-hour (14:05)", "12-hour (2:05 PM)", "24-hour with seconds"};

    static final String[] FONT_FAMILIES = {
            "sans-serif", "serif", "monospace", "sans-serif-condensed", "sans-serif-light", "serif-monospace",
            "cursive", "casual", "sans-serif-smallcaps",
    };
    static final String[] FONT_LABELS = {
            "Sans serif", "Serif", "Monospace", "Condensed", "Light", "Typewriter", "Handwriting", "Casual",
            "Small caps",
    };

    static final String[] SIZE_LABELS = {"Small", "Medium", "Large", "Extra large"};
    /** Text height as a share of the photo's short side. */
    private static final float[] SIZE_FRACTIONS = {0.022f, 0.032f, 0.045f, 0.065f};

    static final String[] COLOR_LABELS = {"White", "Yellow", "Orange (film date)", "Red", "Black"};
    static final int[] COLORS = {0xFFFFFFFF, 0xFFFFD54F, 0xFFFF8F1F, 0xFFFF3B30, 0xFF000000};

    static final int TOP_LEFT = 0;
    static final int TOP_RIGHT = 1;
    static final int BOTTOM_LEFT = 2;
    static final int BOTTOM_RIGHT = 3;
    static final String[] CORNER_LABELS = {"Top left", "Top right", "Bottom left", "Bottom right"};

    private static Context context;

    private PhotoStampSettings() {
    }

    static void init(Context ctx) {
        if (context != null || ctx == null) return;
        Context app = ctx.getApplicationContext();
        context = app != null ? app : ctx;
    }

    private static SharedPreferences prefs() {
        return context == null ? null : context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static int getInt(String key, int defaultValue, int count) {
        SharedPreferences prefs = prefs();
        int value = prefs == null ? defaultValue : prefs.getInt(key, defaultValue);
        return value >= 0 && value < count ? value : defaultValue;
    }

    private static void putInt(String key, int value) {
        SharedPreferences prefs = prefs();
        if (prefs != null) prefs.edit().putInt(key, value).apply();
    }

    public static boolean isEnabled() {
        return AppSwitches.get(SWITCH_KEY, false);
    }

    static void setEnabled(boolean enabled) {
        AppSwitches.set(SWITCH_KEY, enabled);
    }

    static String name() {
        SharedPreferences prefs = prefs();
        String name = prefs == null ? "" : prefs.getString(KEY_NAME, "");
        return name == null ? "" : name.trim();
    }

    static void setName(String name) {
        SharedPreferences prefs = prefs();
        if (prefs != null) prefs.edit().putString(KEY_NAME, name == null ? "" : name.trim()).apply();
    }

    static int dateFormat() {
        return getInt(KEY_DATE, 0, DATE_PATTERNS.length);
    }

    static int timeFormat() {
        return getInt(KEY_TIME, 0, TIME_PATTERNS.length);
    }

    static int font() {
        return getInt(KEY_FONT, 0, FONT_FAMILIES.length);
    }

    static boolean bold() {
        SharedPreferences prefs = prefs();
        return prefs != null && prefs.getBoolean(KEY_BOLD, false);
    }

    static int size() {
        return getInt(KEY_SIZE, 1, SIZE_LABELS.length);
    }

    static int color() {
        return getInt(KEY_COLOR, 0, COLORS.length);
    }

    static int corner() {
        return getInt(KEY_CORNER, BOTTOM_RIGHT, CORNER_LABELS.length);
    }

    static String nextDateFormat() {
        int next = (dateFormat() + 1) % DATE_PATTERNS.length;
        putInt(KEY_DATE, next);
        return dateLabel(next);
    }

    static String nextTimeFormat() {
        int next = (timeFormat() + 1) % TIME_PATTERNS.length;
        putInt(KEY_TIME, next);
        return TIME_LABELS[next];
    }

    static String nextFont() {
        int next = (font() + 1) % FONT_FAMILIES.length;
        putInt(KEY_FONT, next);
        return FONT_LABELS[next];
    }

    static void setBold(boolean bold) {
        SharedPreferences prefs = prefs();
        if (prefs != null) prefs.edit().putBoolean(KEY_BOLD, bold).apply();
    }

    static String nextSize() {
        int next = (size() + 1) % SIZE_LABELS.length;
        putInt(KEY_SIZE, next);
        return SIZE_LABELS[next];
    }

    static String nextColor() {
        int next = (color() + 1) % COLORS.length;
        putInt(KEY_COLOR, next);
        return COLOR_LABELS[next];
    }

    static String nextCorner() {
        int next = (corner() + 1) % CORNER_LABELS.length;
        putInt(KEY_CORNER, next);
        return CORNER_LABELS[next];
    }

    /** The date format as shown in the settings: an example of today's date. */
    static String dateLabel(int index) {
        String pattern = DATE_PATTERNS[index];
        if (pattern.isEmpty()) return "No date";
        return new SimpleDateFormat(pattern, Locale.getDefault()).format(new Date()) + "   (" + pattern + ")";
    }

    static Typeface typeface() {
        Typeface typeface = Typeface.create(FONT_FAMILIES[font()], bold() ? Typeface.BOLD : Typeface.NORMAL);
        return typeface != null ? typeface : Typeface.create("sans-serif", Typeface.NORMAL);
    }

    static float sizeFraction() {
        return SIZE_FRACTIONS[size()];
    }

    static int textColor() {
        return COLORS[color()];
    }

    /** The lines to stamp for a photo taken at the given time: the name, then the date and time. */
    static String[] lines(Date taken) {
        String name = name();
        String datePattern = DATE_PATTERNS[dateFormat()];
        String timePattern = TIME_PATTERNS[timeFormat()];
        String pattern = datePattern.isEmpty() ? timePattern
                : timePattern.isEmpty() ? datePattern : datePattern + "  " + timePattern;
        String date = pattern.isEmpty() ? "" : new SimpleDateFormat(pattern, Locale.getDefault()).format(taken);
        if (name.isEmpty() && date.isEmpty()) return new String[0];
        if (name.isEmpty()) return new String[]{date};
        if (date.isEmpty()) return new String[]{name};
        return new String[]{name, date};
    }
}
