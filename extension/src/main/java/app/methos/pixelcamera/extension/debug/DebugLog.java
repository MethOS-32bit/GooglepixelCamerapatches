package app.methos.pixelcamera.extension.debug;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ProviderInfo;
import android.content.pm.ResolveInfo;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.Log;
import android.util.Range;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.lang.reflect.Method;
import java.nio.charset.Charset;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Debug log: with Settings > General > Debug log on, each time the camera starts a text file is
 * written to Download/PixelCameraPatches. It starts with a report (phone, app, which patches are in,
 * their settings, the camera's settings, permissions, speech recognition, the cameras) and then
 * follows the camera app's own log (logcat for this process: every patch's lines, the app's lines,
 * crashes) until the camera closes or the switch is turned off.
 */
public final class DebugLog {
    private static final String TAG = "MorpheDebugLog";
    public static final String KEY = "pref_morphe_debug_log";
    private static final String FOLDER = "PixelCameraPatches";
    private static final long MAX_BYTES = 40L * 1024 * 1024;
    private static final Charset UTF8 = Charset.forName("UTF-8");

    /** Extension features with a static enabled() switch that a patch turns on. */
    private static final String[] FEATURES = {
            "videofocus.VideoFocus", "focuspresets.FocusPresets", "focuspresets.CoachReplacement",
            "focusreadout.FocusReadout", "voice.VoiceControl", "voice.VoiceFocus",
    };

    private static Context context;
    private static OutputStream out;
    private static Process logcat;
    private static Thread reader;
    private static long written;
    private static String fileName;
    /** Kept strongly: SharedPreferences holds listeners weakly. */
    private static final List<SharedPreferences.OnSharedPreferenceChangeListener> listeners =
            new ArrayList<SharedPreferences.OnSharedPreferenceChangeListener>();

    private DebugLog() {
    }

    static synchronized void start(Context ctx) {
        if (context != null) return;
        Context app = ctx.getApplicationContext();
        context = app != null ? app : ctx;
        installCrashHandler();
        String pkg = context.getPackageName();
        for (String file : new String[]{pkg + "_preferences", pkg + "_preferences_camera"}) {
            SharedPreferences prefs = context.getSharedPreferences(file, Context.MODE_PRIVATE);
            SharedPreferences.OnSharedPreferenceChangeListener listener = new SharedPreferences.OnSharedPreferenceChangeListener() {
                @Override
                public void onSharedPreferenceChanged(SharedPreferences sharedPreferences, String key) {
                    if (KEY.equals(key)) update();
                }
            };
            listeners.add(listener);
            prefs.registerOnSharedPreferenceChangeListener(listener);
        }
        update();
    }

    private static boolean switchedOn() {
        String pkg = context.getPackageName();
        for (String file : new String[]{pkg + "_preferences", pkg + "_preferences_camera"}) {
            Object value = context.getSharedPreferences(file, Context.MODE_PRIVATE).getAll().get(KEY);
            if (value != null) return Boolean.TRUE.equals(value) || "true".equals(value);
        }
        return false;
    }

    private static synchronized void update() {
        boolean on = switchedOn();
        if (on && out == null) {
            new Thread(new Runnable() {
                @Override
                public void run() {
                    begin();
                }
            }, "MorpheDebugLog").start();
        } else if (!on && out != null) {
            line("==== Debug log switched off ====");
            stop();
        }
    }

    // region File

    private static synchronized void begin() {
        if (out != null) return;
        try {
            String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(new Date());
            fileName = "pixel-camera-debug-" + stamp + ".txt";
            ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME, fileName);
            values.put(MediaStore.MediaColumns.MIME_TYPE, "text/plain");
            values.put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/" + FOLDER);
            ContentResolver resolver = context.getContentResolver();
            Uri uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
            if (uri == null) throw new IllegalStateException("MediaStore refused the file");
            out = resolver.openOutputStream(uri, "w");
            written = 0;
            toast("Debug log: Download/" + FOLDER + "/" + fileName);
        } catch (Throwable t) {
            Log.w(TAG, "Could not create the debug log file", t);
            toast("Debug log: couldn't create the file (" + t.getMessage() + ")");
            out = null;
            return;
        }
        try {
            write(report());
        } catch (Throwable t) {
            line("Report failed: " + stack(t));
        }
        followLogcat();
    }

    private static synchronized void stop() {
        if (logcat != null) {
            try {
                logcat.destroy();
            } catch (Throwable ignored) {
            }
            logcat = null;
        }
        if (out != null) {
            try {
                out.flush();
                out.close();
            } catch (Throwable ignored) {
            }
            out = null;
        }
    }

    private static synchronized void write(String text) {
        if (out == null) return;
        try {
            byte[] bytes = text.getBytes(UTF8);
            if (written + bytes.length > MAX_BYTES) {
                out.write(("\n==== Size limit reached (" + (MAX_BYTES >> 20) + " MB); turn Debug log off and on "
                        + "for a new file ====\n").getBytes(UTF8));
                stop();
                return;
            }
            out.write(bytes);
            out.flush();
            written += bytes.length;
        } catch (Throwable t) {
            Log.w(TAG, "Write failed", t);
            stop();
        }
    }

    private static void line(String text) {
        write(text + "\n");
    }

    // endregion

    // region Live log

    private static void followLogcat() {
        try {
            logcat = Runtime.getRuntime().exec(new String[]{
                    "logcat", "-v", "threadtime", "--pid=" + android.os.Process.myPid(),
            });
        } catch (Throwable t) {
            line("Could not read the log: " + stack(t));
            return;
        }
        final Process process = logcat;
        reader = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    BufferedReader lines = new BufferedReader(new InputStreamReader(process.getInputStream(), UTF8));
                    StringBuilder batch = new StringBuilder();
                    String text;
                    while ((text = lines.readLine()) != null) {
                        batch.append(text).append('\n');
                        if (!lines.ready() || batch.length() > 64 * 1024) {
                            installCrashHandler();
                            write(batch.toString());
                            batch.setLength(0);
                            if (out == null) break;
                        }
                    }
                    if (batch.length() > 0) write(batch.toString());
                } catch (Throwable t) {
                    line("Log reader stopped: " + t);
                }
            }
        }, "MorpheDebugLogReader");
        reader.setDaemon(true);
        reader.start();
        line("\n==== Live log (logcat for this process) ====");
    }

    /** Ours; the camera app installs its own handler later, so ours is put back on top when replaced. */
    private static Thread.UncaughtExceptionHandler crashHandler;

    private static synchronized void installCrashHandler() {
        final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        if (previous != null && previous == crashHandler) return;
        crashHandler = new Thread.UncaughtExceptionHandler() {
            @Override
            public void uncaughtException(Thread thread, Throwable error) {
                try {
                    line("\n==== CRASH in thread " + thread.getName() + " ====\n" + stack(error));
                } catch (Throwable ignored) {
                }
                if (previous != null) previous.uncaughtException(thread, error);
            }
        };
        Thread.setDefaultUncaughtExceptionHandler(crashHandler);
    }

    // endregion

    // region Report

    private static String report() {
        StringBuilder r = new StringBuilder();
        r.append("Pixel Camera patches debug log\n");
        r.append("Started ").append(new Date()).append("\n");

        section(r, "Phone");
        r.append("Model: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
                .append(" (").append(Build.DEVICE).append(")\n");
        r.append("Android: ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT)
                .append("), security patch ").append(Build.VERSION.SECURITY_PATCH).append('\n');
        r.append("Build: ").append(Build.FINGERPRINT).append('\n');
        r.append("Language: ").append(Locale.getDefault().toLanguageTag()).append('\n');

        section(r, "App");
        PackageManager pm = context.getPackageManager();
        String pkg = context.getPackageName();
        r.append("Package: ").append(pkg).append('\n');
        try {
            PackageInfo info = pm.getPackageInfo(pkg, PackageManager.GET_ACTIVITIES | PackageManager.GET_PROVIDERS);
            r.append("Version: ").append(info.versionName).append(" (").append(info.getLongVersionCode()).append(")\n");
            List<String> added = new ArrayList<String>();
            if (info.activities != null) for (ActivityInfo a : info.activities) if (a.name.startsWith("app.methos.")) added.add(a.name);
            if (info.providers != null) for (ProviderInfo p : info.providers) if (p.name.startsWith("app.methos.")) added.add(p.name);
            Collections.sort(added);
            r.append("Screens and services added by patches:\n");
            for (String name : added) r.append("  ").append(name.replace("app.methos.pixelcamera.extension.", "")).append('\n');
        } catch (Throwable t) {
            r.append("Package info failed: ").append(t).append('\n');
        }
        r.append("Process: ").append(android.os.Process.myPid()).append('\n');

        section(r, "Patch features switched on in code");
        for (String feature : FEATURES) {
            r.append("  ").append(feature).append(": ").append(featureEnabled(feature)).append('\n');
        }

        section(r, "Permissions");
        for (String permission : new String[]{"android.permission.CAMERA", "android.permission.RECORD_AUDIO",
                "android.permission.ACCESS_FINE_LOCATION", "android.permission.READ_MEDIA_IMAGES",
                "android.permission.POST_NOTIFICATIONS", "android.permission.BLUETOOTH_CONNECT"}) {
            r.append("  ").append(permission.substring(permission.lastIndexOf('.') + 1)).append(": ")
                    .append(context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED ? "granted" : "not granted")
                    .append('\n');
        }

        section(r, "Settings");
        File prefsDir = new File(context.getDataDir(), "shared_prefs");
        String[] files = prefsDir.list();
        if (files != null) {
            Arrays.sort(files);
            for (String file : files) {
                if (!file.endsWith(".xml")) continue;
                String name = file.substring(0, file.length() - 4);
                if (!name.startsWith("morphe") && !name.startsWith(pkg)) continue;
                r.append("[").append(name).append("]\n");
                try {
                    Map<String, ?> all = context.getSharedPreferences(name, Context.MODE_PRIVATE).getAll();
                    for (Map.Entry<String, ?> entry : new TreeMap<String, Object>(all).entrySet()) {
                        String value = String.valueOf(entry.getValue());
                        if (value.length() > 300) value = value.substring(0, 300) + "…";
                        r.append("  ").append(entry.getKey()).append(" = ").append(value).append('\n');
                    }
                } catch (Throwable t) {
                    r.append("  (couldn't read: ").append(t).append(")\n");
                }
            }
        }

        section(r, "Speech recognition");
        try {
            r.append(callStatic("app.methos.pixelcamera.extension.voice.VoiceControl", "environment", context)).append('\n');
        } catch (Throwable t) {
            r.append("Environment failed: ").append(t).append('\n');
        }
        try {
            List<ResolveInfo> screens = pm.queryIntentActivities(new Intent("android.speech.action.RECOGNIZE_SPEECH"), 0);
            r.append("Voice input screens: ").append(names(screens)).append('\n');
            List<ResolveInfo> services = pm.queryIntentServices(new Intent("android.speech.RecognitionService"), 0);
            r.append("Recognition services: ").append(names(services)).append('\n');
        } catch (Throwable t) {
            r.append("Lookup failed: ").append(t).append('\n');
        }
        try {
            r.append("Voice control log so far:\n")
                    .append(callStatic("app.methos.pixelcamera.extension.voice.VoiceLog", "text", null)).append('\n');
        } catch (Throwable ignored) {
        }

        section(r, "Cameras");
        try {
            CameraManager manager = (CameraManager) context.getSystemService(Context.CAMERA_SERVICE);
            for (String id : manager.getCameraIdList()) {
                describeCamera(r, manager, id, "");
            }
        } catch (Throwable t) {
            r.append("Camera list failed: ").append(t).append('\n');
        }
        r.append('\n');
        return r.toString();
    }

    private static void describeCamera(StringBuilder r, CameraManager manager, String id, String indent) {
        try {
            CameraCharacteristics c = manager.getCameraCharacteristics(id);
            Integer facing = c.get(CameraCharacteristics.LENS_FACING);
            Float minFocus = c.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE);
            float[] focal = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS);
            Range<Float> zoom = Build.VERSION.SDK_INT >= 30 ? c.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE) : null;
            Integer level = c.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL);
            r.append(indent).append("Camera ").append(id).append(": ")
                    .append(facing == null ? "?" : facing == 0 ? "front" : facing == 1 ? "back" : "external")
                    .append(", min focus ").append(minFocus).append(" dpt")
                    .append(", focal ").append(Arrays.toString(focal))
                    .append(", zoom ").append(zoom)
                    .append(", level ").append(level).append('\n');
            if (Build.VERSION.SDK_INT >= 28) {
                for (String physical : c.getPhysicalCameraIds()) describeCamera(r, manager, physical, indent + "  ");
            }
        } catch (Throwable t) {
            r.append(indent).append("Camera ").append(id).append(": ").append(t).append('\n');
        }
    }

    private static String featureEnabled(String feature) {
        try {
            Method method = Class.forName("app.methos.pixelcamera.extension." + feature).getMethod("enabled");
            return String.valueOf(method.invoke(null));
        } catch (Throwable t) {
            return "not present";
        }
    }

    private static Object callStatic(String className, String method, Context argument) throws Exception {
        Class<?> type = Class.forName(className);
        if (argument == null) {
            Method m = type.getDeclaredMethod(method);
            m.setAccessible(true);
            return m.invoke(null);
        }
        Method m = type.getDeclaredMethod(method, Context.class);
        m.setAccessible(true);
        return m.invoke(null, argument);
    }

    private static String names(List<ResolveInfo> infos) {
        if (infos == null || infos.isEmpty()) return "none";
        StringBuilder text = new StringBuilder();
        for (ResolveInfo info : infos) {
            if (text.length() > 0) text.append(", ");
            if (info.activityInfo != null) text.append(info.activityInfo.packageName).append('/').append(info.activityInfo.name);
            else if (info.serviceInfo != null) text.append(info.serviceInfo.packageName).append('/').append(info.serviceInfo.name);
            else text.append(info);
        }
        return text.toString();
    }

    private static void section(StringBuilder r, String title) {
        r.append("\n== ").append(title).append(" ==\n");
    }

    private static String stack(Throwable t) {
        StringWriter text = new StringWriter();
        t.printStackTrace(new PrintWriter(text));
        return text.toString();
    }

    private static void toast(final String text) {
        new Handler(Looper.getMainLooper()).post(new Runnable() {
            @Override
            public void run() {
                try {
                    Toast.makeText(context, text, Toast.LENGTH_LONG).show();
                } catch (Throwable ignored) {
                }
            }
        });
    }

    // endregion
}
