package app.methos.pixelcamera.extension.magnifier;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

/**
 * The round magnifier drawn over the viewfinder: the magnified frame, a ring, a small crosshair at
 * the centre (the point it magnifies) and the magnification. Drag it to move it; tap it to focus at
 * its centre.
 */
public final class MagnifierView extends View {
    public interface Listener {
        /** The magnifier was dragged to a new place. */
        void onMoved();

        /** The magnifier was released after a drag. */
        void onDragEnded();

        /** The magnifier was tapped without dragging. */
        void onTapped();
    }

    private static final long TAP_MS = 300;

    private final Paint framePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint crossPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint emptyPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clip = new Path();
    private final Rect source = new Rect();
    private final RectF destination = new RectF(0, 0, 0, 0);
    private final float density;
    private final Listener listener;

    private Bitmap frame;
    /** A frame from the app's viewfinder (a hardware bitmap) and how to draw it, used instead of frame. */
    private Bitmap hardwareFrame;
    private final Matrix hardwareMatrix = new Matrix();
    private String label = "";
    private String status;

    /** While true, touches go to the views below (used to pass a tap through to the viewfinder). */
    public boolean passThrough;
    private float downRawX;
    private float downRawY;
    private float downX;
    private float downY;
    private long downTime;
    private boolean dragging;

    public MagnifierView(Context context, Listener listener) {
        super(context);
        this.listener = listener;
        density = context.getResources().getDisplayMetrics().density;

        framePaint.setFilterBitmap(true);
        ringPaint.setStyle(Paint.Style.STROKE);
        ringPaint.setColor(0xFFFFFFFF);
        ringPaint.setStrokeWidth(2.5f * density);
        shadowPaint.setStyle(Paint.Style.STROKE);
        shadowPaint.setColor(0x66000000);
        shadowPaint.setStrokeWidth(5f * density);
        crossPaint.setColor(0xCCFFFFFF);
        crossPaint.setStrokeWidth(1.5f * density);
        textPaint.setColor(0xFFFFFFFF);
        textPaint.setTextSize(13 * density);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setFakeBoldText(true);
        emptyPaint.setColor(0x99000000);
        setElevation(12f);
        setContentDescription("Focus magnifier");
    }

    void setHardwareFrame(Bitmap bitmap, Matrix matrix) {
        hardwareFrame = bitmap;
        if (matrix != null) hardwareMatrix.set(matrix);
        if (bitmap != null) frame = null;
        invalidate();
    }

    /** The ring's colour, for example green while the area is in focus. */
    public void setRingColor(int color) {
        ringPaint.setColor(color);
        invalidate();
    }

    public void setFrame(Bitmap frame) {
        this.frame = frame;
        hardwareFrame = null;
        invalidate();
    }

    /** A message shown in the magnifier while it has no frame, or null. */
    public void setStatus(String status) {
        if (status == null ? this.status == null : status.equals(this.status)) return;
        this.status = status;
        invalidate();
    }

    public void setLabel(String label) {
        this.label = label;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float size = Math.min(getWidth(), getHeight());
        float radius = size / 2f;
        float inset = 3f * density;

        canvas.save();
        clip.reset();
        clip.addCircle(radius, radius, radius - inset, Path.Direction.CW);
        canvas.clipPath(clip);
        Bitmap current = frame;
        Bitmap hardware = hardwareFrame;
        if (hardware != null) {
            canvas.drawCircle(radius, radius, radius, emptyPaint);
            try {
                canvas.drawBitmap(hardware, hardwareMatrix, framePaint);
            } catch (Throwable t) {
                hardwareFrame = null;
            }
        } else if (current != null && !current.isRecycled()) {
            source.set(0, 0, current.getWidth(), current.getHeight());
            destination.set(0, 0, size, size);
            canvas.drawBitmap(current, source, destination, framePaint);
        } else {
            canvas.drawCircle(radius, radius, radius, emptyPaint);
            if (status != null) canvas.drawText(status, radius, radius - 14f * density, textPaint);
        }
        canvas.restore();

        canvas.drawCircle(radius, radius, radius - inset, shadowPaint);
        canvas.drawCircle(radius, radius, radius - inset, ringPaint);

        float arm = 7f * density;
        canvas.drawLine(radius - arm, radius, radius + arm, radius, crossPaint);
        canvas.drawLine(radius, radius - arm, radius, radius + arm, crossPaint);

        if (!label.isEmpty()) canvas.drawText(label, radius, size - 14f * density, textPaint);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (passThrough) return false;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downRawX = event.getRawX();
                downRawY = event.getRawY();
                downX = getX();
                downY = getY();
                downTime = event.getEventTime();
                dragging = false;
                return true;
            case MotionEvent.ACTION_MOVE: {
                float dx = event.getRawX() - downRawX;
                float dy = event.getRawY() - downRawY;
                if (!dragging && Math.hypot(dx, dy) > 8 * density) dragging = true;
                if (dragging) {
                    setX(downX + dx);
                    setY(downY + dy);
                    listener.onMoved();
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
                if (dragging) {
                    listener.onDragEnded();
                } else if (event.getEventTime() - downTime < TAP_MS) {
                    listener.onTapped();
                }
                dragging = false;
                return true;
            case MotionEvent.ACTION_CANCEL:
                if (dragging) listener.onDragEnded();
                dragging = false;
                return true;
            default:
                return true;
        }
    }
}
