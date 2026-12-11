package app.methos.pixelcamera.extension.camera;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;

/** Tracks the resumed activity, for views drawn over the viewfinder. */
public final class Activities {
    /** android.R.id.content */
    public static final int CONTENT_ID = 0x01020002;

    private static Handler main;
    private static WeakReference<Activity> resumed = new WeakReference<>(null);
    private static final List<Runnable> onResume = new ArrayList<>();

    private Activities() {
    }

    static void start(Context context) {
        main = new Handler(Looper.getMainLooper());
        if (!(context instanceof Application)) return;
        ((Application) context).registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override
            public void onActivityResumed(Activity activity) {
                resumed = new WeakReference<>(activity);
                List<Runnable> listeners;
                synchronized (onResume) {
                    listeners = new ArrayList<>(onResume);
                }
                for (Runnable listener : listeners) listener.run();
            }

            @Override
            public void onActivityPaused(Activity activity) {
                if (resumed.get() == activity) resumed = new WeakReference<>(null);
            }

            @Override
            public void onActivityCreated(Activity activity, Bundle savedInstanceState) {
            }

            @Override
            public void onActivityStarted(Activity activity) {
            }

            @Override
            public void onActivityStopped(Activity activity) {
            }

            @Override
            public void onActivitySaveInstanceState(Activity activity, Bundle outState) {
            }

            @Override
            public void onActivityDestroyed(Activity activity) {
            }
        });
    }

    /** The resumed activity, or null. Main thread. */
    public static Activity resumed() {
        return resumed.get();
    }

    /** The resumed activity if it is one of Pixel Camera's own (not one the patches add), or null. */
    public static Activity resumedCamera() {
        Activity activity = resumed.get();
        if (activity == null || activity.getClass().getName().startsWith("app.methos.")) return null;
        return activity;
    }

    /** Runs [listener] on the main thread whenever an activity resumes. */
    public static void addResumeListener(Runnable listener) {
        synchronized (onResume) {
            onResume.add(listener);
        }
    }

    /** Runs [action] on the main thread. */
    public static void post(Runnable action) {
        Handler handler = main;
        if (handler != null) handler.post(action);
    }

    public static void postDelayed(Runnable action, long delayMs) {
        Handler handler = main;
        if (handler != null) handler.postDelayed(action, delayMs);
    }

    public static void cancel(Runnable action) {
        Handler handler = main;
        if (handler != null) handler.removeCallbacks(action);
    }
}
