package app.methos.pixelcamera.extension.settings;

import android.content.Context;
import android.content.res.TypedArray;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.TextView;

/**
 * Text on the settings screens, which are built in code: a TextView made that way uses the theme's
 * small text style, whose colour is the dim secondary text colour, so the screens looked disabled.
 * {@link #brighten} gives every text still in that default colour the theme's primary text colour.
 * Text with a colour set on purpose (such as the photo stamp preview) is left alone.
 */
public final class ScreenText {
    private static final int TEXT_COLOR_PRIMARY = 0x01010036;   // android.R.attr.textColorPrimary
    private static final int TEXT_COLOR_SECONDARY = 0x01010038; // android.R.attr.textColorSecondary

    private ScreenText() {
    }

    /** Call after setContentView with the screen's root view. */
    public static void brighten(View root) {
        if (root == null) return;
        try {
            Context context = root.getContext();
            TypedArray colors = context.getTheme().obtainStyledAttributes(new int[]{TEXT_COLOR_PRIMARY, TEXT_COLOR_SECONDARY});
            int primary = colors.getColor(0, 0);
            int secondary = colors.getColor(1, 0);
            colors.recycle();
            if (primary == 0 || primary == secondary) return;
            brighten(root, primary, secondary);
        } catch (Throwable t) {
            Log.w("MorpheSettings", "Could not brighten the text", t);
        }
    }

    private static void brighten(View view, int primary, int secondary) {
        if (view instanceof TextView) {
            TextView text = (TextView) view;
            boolean plainText = !(view instanceof Button) || view instanceof CompoundButton;
            if (plainText && !(view instanceof EditText) && text.getCurrentTextColor() == secondary) {
                text.setTextColor(primary);
            }
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) brighten(group.getChildAt(i), primary, secondary);
        }
    }
}
