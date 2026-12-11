package app.methos.pixelcamera.extension.videofocus;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import java.lang.ref.WeakReference;

/**
 * The focus control shown on the right edge of the viewfinder in video modes:
 *  - the label at the top shows "AF", or the focus distance in manual focus; tap it to switch,
 *  - drag along the track to focus: top is the closest distance, bottom is infinity.
 */
final class FocusSlider extends View {
    private static final int CONTENT_ID = 0x01020002; // android.R.id.content

    private static Handler main;
    private static WeakReference<Activity> resumed = new WeakReference<>(null);
    private static WeakReference<FocusSlider> attached = new WeakReference<>(null);
    private static volatile boolean shown;

    private final float density;
    private final Paint background = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumb = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bounds = new RectF(0, 0, 0, 0);
    private boolean dragging;

    static void start(Context context) {
        main = new Handler(Looper.getMainLooper());
        if (!(context instanceof Application)) return;
        ((Application) context).registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override
            public void onActivityResumed(Activity activity) {
                resumed = new WeakReference<>(activity);
                refresh();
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

    static void setShown(boolean show) {
        shown = show;
        Handler handler = main;
        if (handler == null) return;
        handler.post(new Runnable() {
            @Override
            public void run() {
                refresh();
            }
        });
    }

    /** Adds, shows or hides the slider in the resumed activity. Main thread only. */
    private static void refresh() {
        try {
            FocusSlider slider = attached.get();
            Activity activity = resumed.get();
            if (slider != null && (activity == null || slider.getContext() != activity)) {
                slider.setVisibility(GONE);
                slider = null;
            }
            if (!shown || activity == null) {
                if (slider != null) slider.setVisibility(GONE);
                return;
            }
            if (slider == null) {
                View content = activity.findViewById(CONTENT_ID);
                if (!(content instanceof ViewGroup)) return;
                slider = new FocusSlider(activity);
                float density = activity.getResources().getDisplayMetrics().density;
                FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                        Math.round(56 * density), Math.round(300 * density), Gravity.RIGHT | Gravity.CENTER_VERTICAL);
                params.rightMargin = Math.round(8 * density);
                ((ViewGroup) content).addView(slider, params);
                attached = new WeakReference<>(slider);
            }
            slider.setVisibility(VISIBLE);
            slider.bringToFront();
            slider.invalidate();
        } catch (Throwable t) {
            Log.w(VideoFocus.TAG, "could not show the focus slider", t);
        }
    }

    private FocusSlider(Context context) {
        super(context);
        density = context.getResources().getDisplayMetrics().density;
        background.setColor(0x66000000);
        track.setColor(0x99FFFFFF);
        track.setStrokeWidth(3 * density);
        track.setStrokeCap(Paint.Cap.ROUND);
        thumb.setColor(0xFFFFFFFF);
        text.setColor(0xFFFFFFFF);
        text.setTextSize(13 * density);
        text.setTextAlign(Paint.Align.CENTER);
        text.setFakeBoldText(true);
        setClickable(true);
        setContentDescription("Manual focus");
    }

    private float labelHeight() {
        return 44 * density;
    }

    private float trackTop() {
        return labelHeight() + 14 * density;
    }

    private float trackBottom() {
        return getHeight() - 18 * density;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float width = getWidth();
        float radius = width / 2f;
        bounds.set(0, 0, width, getHeight());
        canvas.drawRoundRect(bounds, radius, radius, background);

        boolean manual = VideoFocus.isManual();
        if (manual) thumb.setColor(0xFFFFD54F);
        else thumb.setColor(0xFFFFFFFF);
        text.setColor(manual ? 0xFFFFD54F : 0xFFFFFFFF);
        canvas.drawText(label(manual), width / 2f, labelHeight() * 0.62f, text);

        float x = width / 2f;
        float top = trackTop();
        float bottom = trackBottom();
        canvas.drawLine(x, top, x, bottom, track);
        float y = bottom - VideoFocus.position() * (bottom - top);
        canvas.drawCircle(x, y, (manual ? 9 : 7) * density, thumb);
    }

    private static String label(boolean manual) {
        if (!manual) return "AF";
        float closest = VideoFocus.minimumFocusDiopters();
        if (closest <= 0f) return "MF";
        float diopters = VideoFocus.position() * closest;
        if (diopters < 0.05f) return "∞";
        float meters = 1f / diopters;
        if (meters < 1f) return Math.round(meters * 100) + "cm";
        if (meters < 10f) return (Math.round(meters * 10) / 10f) + "m";
        return Math.round(meters) + "m";
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                dragging = event.getY() > labelHeight();
                if (dragging) {
                    move(event.getY());
                }
                return true;
            case MotionEvent.ACTION_MOVE:
                if (dragging) move(event.getY());
                return true;
            case MotionEvent.ACTION_UP:
                if (!dragging && event.getY() <= labelHeight()) {
                    if (VideoFocus.isManual()) VideoFocus.setAuto();
                    else VideoFocus.setManual(VideoFocus.position());
                    performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    invalidate();
                }
                dragging = false;
                return true;
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                return true;
            default:
                return true;
        }
    }

    private void move(float y) {
        float top = trackTop();
        float bottom = trackBottom();
        float value = (bottom - y) / (bottom - top);
        VideoFocus.setManual(value);
        invalidate();
    }
}
