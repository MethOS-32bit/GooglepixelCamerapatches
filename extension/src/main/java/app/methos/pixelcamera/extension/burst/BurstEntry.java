package app.methos.pixelcamera.extension.burst;

import android.content.Context;
import android.content.Intent;
import android.content.res.Resources;
import android.util.Log;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import app.methos.pixelcamera.extension.camera.CameraRequests;

/**
 * The "Burst" entry in Pixel Camera's mode bar (with Photo, Night Sight, Panorama...). It is a
 * chip like the others, added at the end of the photo modes; tapping it opens the burst camera
 * ({@link BurstActivity}). Swiping the mode bar still stops only on Pixel Camera's own modes.
 * It can be hidden in the burst settings.
 */
public final class BurstEntry {
    private static final String TAG_CHIP = "morphe_burst_mode";
    private static final String APP_PACKAGE = "com.google.android.GoogleCamera";

    // Pixel Camera 11.1 resource ids, used if a name can't be resolved.
    private static final int LAYOUT_MODE_NAME = 0x7f0d00e9;
    private static final int ID_MODE_CHIP_TEXT = 0x7f0a034f;
    private static final int ID_GUIDANCE_BACKGROUND = 0x7f0a0269;
    private static final int DIMEN_CHIP_HEIGHT = 0x7f07074e;
    private static final int DIMEN_CHIP_PADDING = 0x7f07074f;

    private BurstEntry() {
    }

    /**
     * Called by the patched mode bar controller each time it has filled the mode bar with a group
     * of modes (photo, video...), before the bar is laid out.
     *
     * @param modeSwitcher the mode bar (a HorizontalScrollView holding one row of chips)
     * @param superMode    the group of modes shown (an enum: PHOTO, VIDEO, ...)
     */
    public static void onModesReady(View modeSwitcher, Object superMode) {
        try {
            if (!(modeSwitcher instanceof ViewGroup)) return;
            ViewGroup switcher = (ViewGroup) modeSwitcher;
            if (switcher.getChildCount() == 0 || !(switcher.getChildAt(0) instanceof ViewGroup)) return;
            ViewGroup row = (ViewGroup) switcher.getChildAt(0);

            for (int i = row.getChildCount() - 1; i >= 0; i--) {
                if (TAG_CHIP.equals(row.getChildAt(i).getTag())) row.removeViewAt(i);
            }
            if (row.getChildCount() == 0) return;
            if (!(superMode instanceof Enum) || !"PHOTO".equals(((Enum<?>) superMode).name())) return;

            Context context = row.getContext();
            if (BurstSettings.value(context, BurstSettings.BUTTON) != 1) return;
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
            text.setText("Burst");
            text.setContentDescription("Burst camera");
            text.setSoundEffectsEnabled(false);
            chip.setTag(TAG_CHIP);
            chip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    Context c = view.getContext();
                    c.startActivity(new Intent(c, BurstActivity.class));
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
            Log.w(CameraRequests.TAG, "could not add the Burst mode", t);
        }
    }

    private static int id(Context context, String name, String type, int fallback) {
        Resources res = context.getResources();
        int id = res.getIdentifier(name, type, context.getPackageName());
        if (id == 0) id = res.getIdentifier(name, type, APP_PACKAGE);
        return id != 0 ? id : fallback;
    }
}
