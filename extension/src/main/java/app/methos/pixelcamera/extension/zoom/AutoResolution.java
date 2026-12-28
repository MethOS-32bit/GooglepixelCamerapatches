package app.methos.pixelcamera.extension.zoom;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;

import java.lang.reflect.Method;

import app.methos.pixelcamera.extension.settings.AppSwitches;

/**
 * 12 MP when zoomed in: with the camera's resolution set to 50 MP, zooming to {@link #DOWN}× or more
 * (the telephoto camera, where 50 MP shots can fail) switches the resolution to 12 MP; zooming back
 * below {@link #UP}× switches it back to 50 MP. If you pick 50 MP yourself while zoomed in, that is
 * kept until you zoom out. Uses the camera's own setting (as its resolution toggle does), so
 * everything that depends on it follows.
 *
 * The patch hands over the app's zoom value (an observable of Float, read with d()) and its
 * capture-resolution setting (an observable of Integer: 0 = 12 MP, 1 = 50 MP; read with d(), set
 * with a(Object)). The zoom is checked each time the preview request changes, which every zoom
 * change does.
 */
public final class AutoResolution {
    private static final String TAG = "MorpheAutoRes";
    public static final String KEY = "pref_morphe_auto_12mp";
    /** Set while this switched 50 MP to 12 MP, so 50 MP can be restored even after a restart. */
    private static final String RESTORE_KEY = "pref_morphe_auto_12mp_restore";
    private static final float DOWN = 4.9f;
    private static final float UP = 4.5f;
    private static final int RES_12MP = 0;
    private static final int RES_50MP = 1;

    private static Object zoomSource;
    private static Object setting;
    private static Method zoomGet, settingGet, settingSet;
    private static boolean switchedByUs;
    private static boolean userKept50;
    private static Handler main;

    private AutoResolution() {
    }

    public static boolean enabled() {
        return false;
    }

    /** The app's current-zoom observable. */
    public static void onZoomSource(Object source) {
        if (!enabled() || source == null) return;
        try {
            zoomGet = source.getClass().getMethod("d");
            zoomGet.setAccessible(true);
            zoomSource = source;
            Log.i(TAG, "zoom found");
        } catch (Throwable t) {
            Log.w(TAG, "zoom source", t);
        }
    }

    /** The app's capture-resolution setting. */
    public static void onSetting(Object resolution) {
        if (!enabled() || resolution == null) return;
        try {
            Method get = resolution.getClass().getMethod("d");
            Method set = null;
            for (Method m : resolution.getClass().getMethods()) {
                if (m.getName().equals("a") && m.getParameterTypes().length == 1
                        && m.getParameterTypes()[0] == Object.class) {
                    set = m;
                    break;
                }
            }
            if (set == null) return;
            get.setAccessible(true);
            set.setAccessible(true);
            settingGet = get;
            settingSet = set;
            setting = resolution;
            Log.i(TAG, "resolution setting found: " + (resolution() == RES_50MP ? "50 MP" : "12 MP"));
            // The camera closed while we had switched to 12 MP: put 50 MP back.
            if (AppSwitches.get(RESTORE_KEY, false)) {
                AppSwitches.set(RESTORE_KEY, false);
                if (resolution() == RES_12MP) setResolution(RES_50MP);
            }
        } catch (Throwable t) {
            Log.w(TAG, "setting", t);
        }
    }

    /** A new preview request: check the zoom. */
    public static void check() {
        if (!enabled() || zoomSource == null || setting == null) return;
        try {
            Object value = zoomGet.invoke(zoomSource);
            if (!(value instanceof Float)) return;
            float zoom = (Float) value;
            if (zoom >= DOWN) {
                int res = resolution();
                if (switchedByUs) {
                    if (res == RES_50MP) userKept50 = true; // Picked 50 MP again while zoomed in.
                    return;
                }
                if (res == RES_50MP && !userKept50 && AppSwitches.get(KEY, true)) {
                    switchedByUs = true;
                    AppSwitches.set(RESTORE_KEY, true);
                    setResolution(RES_12MP);
                    Log.i(TAG, "zoom " + zoom + "x: 12 MP");
                    toast("12 MP while zoomed in");
                }
            } else if (zoom < UP) {
                userKept50 = false;
                if (switchedByUs) {
                    switchedByUs = false;
                    AppSwitches.set(RESTORE_KEY, false);
                    if (resolution() == RES_12MP) {
                        setResolution(RES_50MP);
                        Log.i(TAG, "zoom " + zoom + "x: back to 50 MP");
                        toast("Back to 50 MP");
                    }
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "check", t);
        }
    }

    private static int resolution() {
        try {
            Object value = settingGet.invoke(setting);
            return value instanceof Integer ? (Integer) value : -1;
        } catch (Throwable t) {
            return -1;
        }
    }

    private static void setResolution(final int value) {
        handler().post(new Runnable() {
            @Override
            public void run() {
                try {
                    settingSet.invoke(setting, Integer.valueOf(value));
                } catch (Throwable t) {
                    Log.w(TAG, "set resolution", t);
                }
            }
        });
    }

    private static Handler handler() {
        if (main == null) main = new Handler(Looper.getMainLooper());
        return main;
    }

    private static void toast(final String text) {
        handler().post(new Runnable() {
            @Override
            public void run() {
                try {
                    Context context = (Context) Class.forName("android.app.ActivityThread")
                            .getMethod("currentApplication").invoke(null);
                    if (context != null) Toast.makeText(context, text, Toast.LENGTH_SHORT).show();
                } catch (Throwable ignored) {
                }
            }
        });
    }
}
