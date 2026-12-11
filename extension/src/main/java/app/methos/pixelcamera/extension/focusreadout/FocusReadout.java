package app.methos.pixelcamera.extension.focusreadout;

import android.app.Activity;
import android.content.Context;
import android.hardware.camera2.CaptureRequest;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import app.methos.pixelcamera.extension.camera.Activities;
import app.methos.pixelcamera.extension.camera.CameraRequests;

import java.lang.ref.WeakReference;
import java.util.Locale;

/**
 * Shows the distance the lens is focused at, in meters, while focus is being set by hand.
 *
 * Every preview/recording request is checked: when auto focus is off and the focus distance
 * changes, the distance is shown at the top of the viewfinder and fades out after
 * {@link #SHOW_MS} without changes. Works with any manual focus control that sets the
 * distance on the camera's requests, including "Manual focus in video".
 */
public final class FocusReadout {
    /** Settings key of the switch the patch adds to Settings > General. */
    public static final String PREFERENCE_KEY = "pref_morphe_focus_distance_readout";

    private static final int AF_MODE_OFF = 0;
    private static final long SHOW_MS = 1500;

    private static volatile boolean settingOn;
    private static boolean wasManual;
    private static float lastDiopters = -1f;
    private static volatile String text = "";

    private static WeakReference<DistanceLabel> attached = new WeakReference<>(null);

    private static final Runnable SHOW = new Runnable() {
        @Override
        public void run() {
            show();
        }
    };
    private static final Runnable HIDE = new Runnable() {
        @Override
        public void run() {
            DistanceLabel label = attached.get();
            if (label != null) label.setVisibility(View.GONE);
        }
    };

    private FocusReadout() {
    }

    /** Switched on by the "Focus distance readout" patch. */
    public static boolean enabled() {
        return false;
    }

    public static void start() {
        loadSetting();
        // The setting is changed in the settings screen; read it again whenever the camera comes back.
        Activities.addResumeListener(new Runnable() {
            @Override
            public void run() {
                loadSetting();
            }
        });
    }

    private static void loadSetting() {
        boolean on = false;
        try {
            Context context = CameraRequests.context();
            String pkg = context.getPackageName();
            String[] files = {pkg + "_preferences", pkg + "_preferences_camera"};
            for (String file : files) {
                Object value = context.getSharedPreferences(file, 0).getAll().get(PREFERENCE_KEY);
                if (value == null) continue;
                on = Boolean.TRUE.equals(value) || "1".equals(value) || "true".equals(value);
                break;
            }
        } catch (Throwable t) {
            Log.w(CameraRequests.TAG, "focus readout setting", t);
        }
        settingOn = on;
    }

    /** Called with every new preview/recording request. */
    public static void onRepeatingRequest(CaptureRequest request) {
        if (!settingOn) return;
        Integer afMode = request.get(CaptureRequest.CONTROL_AF_MODE);
        Float distance = request.get(CaptureRequest.LENS_FOCUS_DISTANCE);
        boolean manual = afMode != null && afMode == AF_MODE_OFF && distance != null;
        synchronized (FocusReadout.class) {
            if (!manual) {
                wasManual = false;
                return;
            }
            float diopters = distance;
            if (wasManual && Math.abs(diopters - lastDiopters) < 0.0005f) return;
            wasManual = true;
            lastDiopters = diopters;
            text = format(diopters);
        }
        Activities.post(SHOW);
    }

    /** The focus distance in diopters (1 / meters) as text. */
    static String format(float diopters) {
        if (diopters <= 0.01f) return "∞";
        float meters = 1f / diopters;
        if (meters < 10f) return String.format(Locale.US, "%.2f m", meters);
        return String.format(Locale.US, "%.1f m", meters);
    }

    /** Main thread. */
    private static void show() {
        try {
            Activity activity = Activities.resumedCamera();
            if (activity == null) return;
            DistanceLabel label = attached.get();
            if (label != null && label.getContext() != activity) {
                label.setVisibility(View.GONE);
                label = null;
            }
            if (label == null) {
                View content = activity.findViewById(Activities.CONTENT_ID);
                if (!(content instanceof ViewGroup)) return;
                label = new DistanceLabel(activity);
                float density = activity.getResources().getDisplayMetrics().density;
                FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                        Math.round(200 * density), Math.round(48 * density), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
                params.topMargin = Math.round(150 * density);
                ((ViewGroup) content).addView(label, params);
                attached = new WeakReference<>(label);
            }
            label.setText(text);
            label.setVisibility(View.VISIBLE);
            label.bringToFront();
            Activities.cancel(HIDE);
            Activities.postDelayed(HIDE, SHOW_MS);
        } catch (Throwable t) {
            Log.w(CameraRequests.TAG, "could not show the focus distance", t);
        }
    }
}
