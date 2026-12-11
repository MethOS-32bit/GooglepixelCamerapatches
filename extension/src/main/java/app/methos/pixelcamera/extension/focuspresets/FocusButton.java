package app.methos.pixelcamera.extension.focuspresets;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.view.HapticFeedbackConstants;
import android.view.View;

/**
 * A round button for the focus setting: tap it to go Auto → Near → Far → Auto. Shows the same icons
 * as the Focus setting (auto focus, people, landscape).
 */
final class FocusButton extends View implements View.OnClickListener {
    private final float density;
    private final Drawable[] icons = new Drawable[3];
    private int shown = -1;

    FocusButton(Context context) {
        super(context);
        density = context.getResources().getDisplayMetrics().density;
        String pkg = context.getPackageName();
        String[] names = {
                "quantum_gm_ic_center_focus_strong_white_24",
                "quantum_gm_ic_people_white_24",
                "quantum_gm_ic_landscape_white_24",
        };
        for (int i = 0; i < names.length; i++) {
            try {
                int id = context.getResources().getIdentifier(names[i], "drawable", pkg);
                if (id != 0) icons[i] = context.getDrawable(id).mutate();
            } catch (Throwable ignored) {
            }
        }
        setClickable(true);
        setOnClickListener(this);
        update();
    }

    private static int index(int setting) {
        if (setting == FocusPresets.NEAR) return 1;
        if (setting == FocusPresets.FAR || setting == FocusPresets.INFINITY) return 2;
        return 0;
    }

    /** Redraws if the setting changed. Main thread. */
    void update() {
        int index = index(FocusPresets.current());
        if (index == shown) return;
        shown = index;
        String[] names = {"Focus: auto", "Focus: near", "Focus: far"};
        setContentDescription(names[index]);
        invalidate();
    }

    @Override
    public void onClick(View view) {
        int next;
        switch (FocusPresets.current()) {
            case FocusPresets.NEAR:
                next = FocusPresets.FAR;
                break;
            case FocusPresets.FAR:
            case FocusPresets.INFINITY:
                next = FocusPresets.AUTO;
                break;
            default:
                next = FocusPresets.NEAR;
                break;
        }
        FocusPresets.set(next);
        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        update();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int size = Math.round(48 * density);
        setMeasuredDimension(resolveSize(size, widthMeasureSpec), resolveSize(size, heightMeasureSpec));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        Drawable icon = shown >= 0 ? icons[shown] : null;
        if (icon == null) return;
        int size = Math.round(24 * density);
        int left = (getWidth() - size) / 2;
        int top = (getHeight() - size) / 2;
        icon.setBounds(left, top, left + size, top + size);
        icon.draw(canvas);
    }
}
