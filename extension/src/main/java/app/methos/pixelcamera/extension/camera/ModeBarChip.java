package app.methos.pixelcamera.extension.camera;

import android.content.Context;
import android.content.Intent;
import android.content.res.Resources;
import android.util.Log;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

/**
 * Adds an entry to Pixel Camera's mode bar (with Photo, Night Sight, Panorama...): a chip like the
 * app's own, at the end of the photo modes, that opens one of the extension's camera screens. Swiping
 * the mode bar still stops only on Pixel Camera's own modes.
 */
public final class ModeBarChip {
    private static final String APP_PACKAGE = "com.google.android.GoogleCamera";

    // Pixel Camera 11.1 resource ids, used if a name can't be resolved.
    private static final int LAYOUT_MODE_NAME = 0x7f0d00e9;
    private static final int ID_MODE_CHIP_TEXT = 0x7f0a034f;
    private static final int ID_GUIDANCE_BACKGROUND = 0x7f0a0269;
    private static final int DIMEN_CHIP_HEIGHT = 0x7f07074e;
    private static final int DIMEN_CHIP_PADDING = 0x7f07074f;

    private ModeBarChip() {
    }

    /**
     * Removes this entry's chip and, if [show] and the bar holds the photo modes, adds it again at the
     * end. Called each time Pixel Camera has filled the mode bar, before it is laid out.
     *
     * @param modeSwitcher the mode bar (a HorizontalScrollView holding one row of chips)
     * @param superMode    the group of modes shown (an enum: PHOTO, VIDEO, ...)
     */
    public static void update(View modeSwitcher, Object superMode, String tag, String label, String description,
                              final Class<?> activity, boolean show) {
        try {
            if (!(modeSwitcher instanceof ViewGroup)) return;
            ViewGroup switcher = (ViewGroup) modeSwitcher;
            if (switcher.getChildCount() == 0 || !(switcher.getChildAt(0) instanceof ViewGroup)) return;
            ViewGroup row = (ViewGroup) switcher.getChildAt(0);

            for (int i = row.getChildCount() - 1; i >= 0; i--) {
                if (tag.equals(row.getChildAt(i).getTag())) row.removeViewAt(i);
            }
            if (!show || row.getChildCount() == 0) return;
            if (!(superMode instanceof Enum) || !"PHOTO".equals(((Enum<?>) superMode).name())) return;

            Context context = row.getContext();
            Resources res = context.getResources();
            View chip = LayoutInflater.from(context).inflate(id(context, "mode_name", "layout", LAYOUT_MODE_NAME), null);
            int textId = id(context, "mode_chip_text", "id", ID_MODE_CHIP_TEXT);
            View textView = chip.findViewById(textId);
            if (!(textView instanceof TextView)) return;
            final TextView text = (TextView) textView;

            chip.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    res.getDimensionPixelOffset(id(context, "mode_chip_height", "dimen", DIMEN_CHIP_HEIGHT))));
            View guidance = chip.findViewById(id(context, "guidance_background", "id", ID_GUIDANCE_BACKGROUND));
            if (guidance != null) guidance.setVisibility(View.GONE);
            int padding = res.getDimensionPixelOffset(
                    id(context, "mode_chip_horizontal_padding", "dimen", DIMEN_CHIP_PADDING));
            text.setPadding(padding, 0, padding, 0);
            text.setText(label);
            text.setContentDescription(description);
            text.setSoundEffectsEnabled(false);
            chip.setTag(tag);
            chip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    Context c = view.getContext();
                    c.startActivity(new Intent(c, activity));
                }
            });
            row.addView(chip);

            // Pixel Camera sets the other chips' text color right after this call; match it.
            final View sibling = row.getChildAt(0).findViewById(textId);
            row.post(new Runnable() {
                @Override
                public void run() {
                    if (sibling instanceof TextView) text.setTextColor(((TextView) sibling).getCurrentTextColor());
                }
            });
        } catch (Throwable t) {
            Log.w(CameraRequests.TAG, "could not add the " + label + " mode", t);
        }
    }

    private static int id(Context context, String name, String type, int fallback) {
        Resources res = context.getResources();
        int id = res.getIdentifier(name, type, context.getPackageName());
        if (id == 0) id = res.getIdentifier(name, type, APP_PACKAGE);
        return id != 0 ? id : fallback;
    }
}
