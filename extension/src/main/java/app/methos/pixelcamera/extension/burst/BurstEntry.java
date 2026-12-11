package app.methos.pixelcamera.extension.burst;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.Log;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import app.methos.pixelcamera.extension.camera.Activities;
import app.methos.pixelcamera.extension.camera.CameraRequests;

import java.lang.ref.WeakReference;

/**
 * The "BURST" button on the Pixel Camera viewfinder in photo modes; it opens the burst camera
 * ({@link BurstActivity}). It can be hidden in the burst settings.
 */
public final class BurstEntry extends View implements View.OnClickListener {
    private static final String[] PHOTO_MODES = {
            "PHOTO", "PORTRAIT", "NIGHT_SIGHT", "ACTION_PAN", "LANDSCAPE",
    };

    private static WeakReference<BurstEntry> attached = new WeakReference<>(null);
    private static final Runnable REFRESH = new Runnable() {
        @Override
        public void run() {
            refresh();
        }
    };

    private final float density;
    private final Paint background = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bounds = new RectF(0, 0, 0, 0);

    /** Switched on by the "Burst camera" patch. */
    public static boolean enabled() {
        return false;
    }

    public static void start() {
        Activities.addResumeListener(REFRESH);
    }

    public static void onModeChanged() {
        Activities.post(REFRESH);
    }

    private static boolean isPhotoMode(String name) {
        for (String mode : PHOTO_MODES) if (mode.equals(name)) return true;
        return false;
    }

    /** Main thread. */
    private static void refresh() {
        try {
            Activity activity = Activities.resumedCamera();
            BurstEntry entry = attached.get();
            if (entry != null && (activity == null || entry.getContext() != activity)) {
                entry.setVisibility(GONE);
                entry = null;
            }
            if (activity == null) return;
            boolean show = BurstSettings.value(activity, BurstSettings.BUTTON) == 1
                    && isPhotoMode(CameraRequests.modeName());
            if (!show) {
                if (entry != null) entry.setVisibility(GONE);
                return;
            }
            if (entry == null) {
                View content = activity.findViewById(Activities.CONTENT_ID);
                if (!(content instanceof ViewGroup)) return;
                entry = new BurstEntry(activity);
                float density = activity.getResources().getDisplayMetrics().density;
                FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                        Math.round(72 * density), Math.round(36 * density), Gravity.LEFT | Gravity.CENTER_VERTICAL);
                params.leftMargin = Math.round(12 * density);
                ((ViewGroup) content).addView(entry, params);
                attached = new WeakReference<>(entry);
            }
            entry.setVisibility(VISIBLE);
            entry.bringToFront();
        } catch (Throwable t) {
            Log.w(CameraRequests.TAG, "could not show the burst button", t);
        }
    }

    private BurstEntry(Context context) {
        super(context);
        density = context.getResources().getDisplayMetrics().density;
        background.setColor(0x80000000);
        text.setColor(0xFFFFFFFF);
        text.setTextSize(13 * density);
        text.setTextAlign(Paint.Align.CENTER);
        text.setFakeBoldText(true);
        setClickable(true);
        setOnClickListener(this);
        setContentDescription("Burst camera");
    }

    @Override
    protected void onDraw(Canvas canvas) {
        bounds.set(0, 0, getWidth(), getHeight());
        canvas.drawRoundRect(bounds, getHeight() / 2f, getHeight() / 2f, background);
        canvas.drawText("BURST", getWidth() / 2f, getHeight() / 2f + 5 * density, text);
    }

    @Override
    public void onClick(View view) {
        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        getContext().startActivity(new Intent(getContext(), BurstActivity.class));
    }
}
