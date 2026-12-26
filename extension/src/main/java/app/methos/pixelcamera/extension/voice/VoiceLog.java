package app.methos.pixelcamera.extension.voice;

import android.util.Log;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * The voice control log: what was tried and what went wrong. Written to logcat (MorpheVoice) and
 * kept in memory, so the Voice control screen can show it and copy it, without adb.
 */
final class VoiceLog {
    private static final String TAG = "MorpheVoice";
    private static final int MAX = 80;
    private static final List<String> lines = new ArrayList<String>();

    private VoiceLog() {
    }

    static void add(String text) {
        Log.i(TAG, text);
        store(text);
    }

    static void add(String text, Throwable t) {
        Log.w(TAG, text, t);
        store(text + ": " + t);
    }

    private static synchronized void store(String text) {
        String time = new SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(new Date());
        lines.add(time + "  " + text);
        while (lines.size() > MAX) lines.remove(0);
    }

    static synchronized String text() {
        if (lines.isEmpty()) return "(nothing yet: tap the mic on the viewfinder, or Test below)";
        StringBuilder builder = new StringBuilder();
        for (String line : lines) builder.append(line).append('\n');
        return builder.toString().trim();
    }

    static synchronized void clear() {
        lines.clear();
    }
}
