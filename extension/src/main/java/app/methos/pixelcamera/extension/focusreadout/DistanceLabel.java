package app.methos.pixelcamera.extension.focusreadout;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** A rounded label with the focus distance, drawn over the viewfinder. Not touchable. */
final class DistanceLabel extends View {
    private final float density;
    private final Paint background = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bounds = new RectF(0, 0, 0, 0);
    private String text = "";

    DistanceLabel(Context context) {
        super(context);
        density = context.getResources().getDisplayMetrics().density;
        background.setColor(0x99000000);
        paint.setColor(0xFFFFD54F);
        paint.setTextSize(22 * density);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setFakeBoldText(true);
        setClickable(false);
        setEnabled(false);
    }

    void setText(String value) {
        text = value;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float width = getWidth();
        float height = getHeight();
        float pill = Math.min(width, paint.measureText(text) + 40 * density);
        float left = (width - pill) / 2f;
        bounds.set(left, 0, left + pill, height);
        canvas.drawRoundRect(bounds, height / 2f, height / 2f, background);
        canvas.drawText(text, width / 2f, height / 2f + 8 * density, paint);
    }
}
