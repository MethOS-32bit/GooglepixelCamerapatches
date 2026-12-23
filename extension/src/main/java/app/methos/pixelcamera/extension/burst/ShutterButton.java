package app.methos.pixelcamera.extension.burst;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

/**
 * The burst shutter: white circle, red while shooting, with a ring showing progress towards the
 * burst's photo limit. Hold it (or tap it, in tap mode) to shoot.
 */
public final class ShutterButton extends View {
    public interface Listener {
        void onShutterDown();

        void onShutterUp();
    }

    private final float density;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint progressPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF oval = new RectF(0, 0, 0, 0);
    private Listener listener;
    private boolean shooting;
    private float progress;

    public ShutterButton(Context context) {
        super(context);
        density = context.getResources().getDisplayMetrics().density;
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(4 * density);
        ring.setColor(0xFFFFFFFF);
        progressPaint.setStyle(Paint.Style.STROKE);
        progressPaint.setStrokeWidth(4 * density);
        progressPaint.setStrokeCap(Paint.Cap.ROUND);
        progressPaint.setColor(0xFFFFD54F);
        setClickable(true);
        setContentDescription("Shutter");
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    public void setShooting(boolean shooting) {
        this.shooting = shooting;
        if (!shooting) progress = 0f;
        invalidate();
    }

    /** 0 to 1; negative for no limit. */
    public void setProgress(float progress) {
        this.progress = progress;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float size = Math.min(getWidth(), getHeight());
        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        float outer = size / 2f - 4 * density;
        canvas.drawCircle(cx, cy, outer, ring);
        fill.setColor(shooting ? 0xFFE53935 : 0xFFFFFFFF);
        canvas.drawCircle(cx, cy, shooting ? outer * 0.55f : outer - 8 * density, fill);
        if (shooting && progress > 0f) {
            oval.set(cx - outer, cy - outer, cx + outer, cy + outer);
            canvas.drawArc(oval, -90f, 360f * Math.min(1f, progress), false, progressPaint);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        Listener current = listener;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                if (current != null) current.onShutterDown();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (current != null) current.onShutterUp();
                return true;
            default:
                return true;
        }
    }
}
