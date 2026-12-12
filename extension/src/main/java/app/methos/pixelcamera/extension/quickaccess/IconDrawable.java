package app.methos.pixelcamera.extension.quickaccess;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

/** A round translucent button background with a 24x24 Material icon path drawn in white. */
public final class IconDrawable extends Drawable {
    private static final float VIEWPORT = 24f;
    private static final float ICON_FRACTION = 0.55f;

    private final Paint background = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint foreground = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path icon;

    public IconDrawable(String svgPath) {
        background.setColor(0x80000000);
        foreground.setColor(0xFFFFFFFF);
        icon = SvgPath.parse(svgPath);
    }

    /** Changes the round background, for example to show that a toggle is on. */
    public void setBackgroundColor(int color) {
        background.setColor(color);
        invalidateSelf();
    }

    @Override
    public void draw(Canvas canvas) {
        Rect bounds = getBounds();
        float size = Math.min(bounds.width(), bounds.height());
        float cx = bounds.left + bounds.width() / 2f;
        float cy = bounds.top + bounds.height() / 2f;
        canvas.drawCircle(cx, cy, size / 2f, background);

        float iconSize = size * ICON_FRACTION;
        canvas.save();
        canvas.translate(cx - iconSize / 2f, cy - iconSize / 2f);
        canvas.scale(iconSize / VIEWPORT, iconSize / VIEWPORT);
        canvas.drawPath(icon, foreground);
        canvas.restore();
    }

    @Override
    public void setAlpha(int alpha) {
        foreground.setAlpha(alpha);
    }

    @Override
    public void setColorFilter(ColorFilter colorFilter) {
        foreground.setColorFilter(colorFilter);
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
