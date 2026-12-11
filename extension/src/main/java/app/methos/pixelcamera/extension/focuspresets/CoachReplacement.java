package app.methos.pixelcamera.extension.focuspresets;

import android.app.Activity;
import android.content.Context;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;

import app.methos.pixelcamera.extension.camera.Activities;
import app.methos.pixelcamera.extension.camera.CameraRequests;

import java.lang.ref.WeakReference;

/**
 * Replaces the Camera Coach button at the top of the viewfinder with a focus button
 * ({@link FocusButton}) while its setting is on.
 *
 * The Camera Coach button (the view with id "gemini_icon") is a FrameLayout. The focus button is
 * put inside it, over the Coach icon, which is hidden; so the focus button sits exactly where Coach
 * was, and Coach can't be opened. If there is no Coach button, the focus button is put at the top
 * right of the viewfinder instead. Shown in photo modes only.
 */
public final class CoachReplacement {
    /** Settings key of the switch the patch adds to Settings > General. */
    public static final String PREFERENCE_KEY = "pref_morphe_replace_coach";

    private static volatile boolean settingOn;
    private static WeakReference<FocusButton> button = new WeakReference<>(null);
    private static WeakReference<View> watchedCoach = new WeakReference<>(null);

    private static final Runnable REFRESH = new Runnable() {
        @Override
        public void run() {
            refresh();
        }
    };

    /** Keeps the Coach icon hidden: the app shows and animates it again on its own. */
    private static final ViewTreeObserver.OnGlobalLayoutListener KEEP_HIDDEN = new ViewTreeObserver.OnGlobalLayoutListener() {
        @Override
        public void onGlobalLayout() {
            View coach = watchedCoach.get();
            if (coach instanceof ViewGroup && settingOn) hideCoachIcon((ViewGroup) coach);
            FocusButton current = button.get();
            if (current != null) current.update();
        }
    };

    private CoachReplacement() {
    }

    /** Switched on by the "Replace Camera Coach with focus button" patch. */
    public static boolean enabled() {
        return false;
    }

    static void start() {
        Activities.addResumeListener(new Runnable() {
            @Override
            public void run() {
                loadSetting();
                refresh();
            }
        });
    }

    static void refreshLater() {
        if (!enabled()) return;
        Activities.post(REFRESH);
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
            Log.w(CameraRequests.TAG, "replace Camera Coach setting", t);
        }
        settingOn = on;
    }

    /** Main thread. */
    private static void refresh() {
        try {
            Activity activity = Activities.resumedCamera();
            FocusButton current = button.get();
            if (current != null && (activity == null || current.getContext() != activity)) {
                detach(current);
                current = null;
            }
            if (activity == null) return;

            int coachId = activity.getResources().getIdentifier("gemini_icon", "id", activity.getPackageName());
            View coach = coachId == 0 ? null : activity.findViewById(coachId);

            if (!settingOn) {
                if (current != null) detach(current);
                if (coach instanceof ViewGroup) showCoachIcon((ViewGroup) coach);
                return;
            }

            if (current == null) {
                current = new FocusButton(activity);
                if (coach instanceof ViewGroup) {
                    ((ViewGroup) coach).addView(current, new FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER));
                } else {
                    View content = activity.findViewById(Activities.CONTENT_ID);
                    if (!(content instanceof ViewGroup)) return;
                    float density = activity.getResources().getDisplayMetrics().density;
                    int size = Math.round(48 * density);
                    FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(size, size, Gravity.TOP | Gravity.RIGHT);
                    params.topMargin = Math.round(40 * density);
                    params.rightMargin = Math.round(16 * density);
                    ((ViewGroup) content).addView(current, params);
                }
                button = new WeakReference<>(current);
            }

            if (coach instanceof ViewGroup) {
                hideCoachIcon((ViewGroup) coach);
                if (watchedCoach.get() != coach) {
                    View previous = watchedCoach.get();
                    if (previous != null && previous.getViewTreeObserver().isAlive()) {
                        previous.getViewTreeObserver().removeOnGlobalLayoutListener(KEEP_HIDDEN);
                    }
                    coach.getViewTreeObserver().addOnGlobalLayoutListener(KEEP_HIDDEN);
                    watchedCoach = new WeakReference<>(coach);
                }
            }

            boolean photo = FocusPresets.isPhotoMode(CameraRequests.modeName());
            current.setVisibility(photo ? View.VISIBLE : View.GONE);
            current.bringToFront();
            current.update();
        } catch (Throwable t) {
            Log.w(CameraRequests.TAG, "could not replace Camera Coach", t);
        }
    }

    private static void detach(FocusButton current) {
        if (current.getParent() instanceof ViewGroup) ((ViewGroup) current.getParent()).removeView(current);
        button = new WeakReference<>(null);
    }

    /** Hides everything in the Coach button except the focus button. */
    private static void hideCoachIcon(ViewGroup coach) {
        for (int i = 0; i < coach.getChildCount(); i++) {
            View child = coach.getChildAt(i);
            if (!(child instanceof FocusButton) && child.getVisibility() == View.VISIBLE) child.setVisibility(View.INVISIBLE);
        }
    }

    private static void showCoachIcon(ViewGroup coach) {
        for (int i = 0; i < coach.getChildCount(); i++) {
            View child = coach.getChildAt(i);
            if (!(child instanceof FocusButton) && child.getVisibility() == View.INVISIBLE) child.setVisibility(View.VISIBLE);
        }
    }
}
