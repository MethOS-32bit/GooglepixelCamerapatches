package app.methos.pixelcamera.extension.quickaccess;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import app.methos.pixelcamera.extension.camera.Activities;
import app.methos.pixelcamera.extension.settings.AppSwitches;

/**
 * Lock quick access controls open: with Settings > General > Keep quick access controls open on, the
 * viewfinder's Quick access panel is opened when the camera starts and opened again whenever it
 * closes (by a tap elsewhere, its timeout, or a mode change), so the sliders stay on screen. Where
 * Pixel Camera keeps the panel closed (some modes, while recording) it stays closed.
 */
public final class QuickAccessLock {
    private static final String TAG = "MorpheQuickAccess";
    public static final String KEY = "pref_morphe_quick_access_lock";
    /** How long each opening lasts; the panel is reopened before or when it closes anyway. */
    private static final int OPEN_MS = 60 * 60 * 1000;
    private static final long CHECK_MS = 700;

    private static Handler main;
    private static boolean running;

    private QuickAccessLock() {
    }

    /** Switched on by the lock patch. */
    public static boolean enabled() {
        return false;
    }

    public static boolean isLocked() {
        return AppSwitches.get(KEY, false);
    }

    public static void setLocked(boolean locked) {
        AppSwitches.set(KEY, locked);
        if (locked && main != null) main.post(CHECK);
    }

    public static void start() {
        main = new Handler(Looper.getMainLooper());
        Activities.addResumeListener(new Runnable() {
            @Override
            public void run() {
                main.removeCallbacks(CHECK);
                main.postDelayed(CHECK, 1200); // after the camera has built its viewfinder
            }
        });
    }

    private static final Runnable CHECK = new Runnable() {
        @Override
        public void run() {
            main.removeCallbacks(this);
            Activity activity = Activities.resumed();
            if (activity == null || !isCameraActivity(activity) || !isLocked()) return;
            try {
                Object host = QuickAccessPresets.controller();
                if (host instanceof QuickAccessPanel && !QuickAccessPresets.isPanelShown(host)) {
                    ((QuickAccessPanel) host).morpheShowPanel(OPEN_MS);
                }
            } catch (Throwable t) {
                Log.w(TAG, "Could not keep the panel open", t);
            }
            main.postDelayed(this, CHECK_MS);
        }
    };

    private static boolean isCameraActivity(Activity activity) {
        String name = activity.getClass().getName();
        return name.startsWith("com.google.android.apps.camera.") && name.endsWith("CameraActivity");
    }
}
