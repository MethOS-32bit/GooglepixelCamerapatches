package app.methos.pixelcamera.extension.autosnap;

import android.view.View;

import app.methos.pixelcamera.extension.camera.ModeBarChip;

/**
 * The "AutoSnap" entry in Pixel Camera's mode bar, at the end of the photo modes; tapping it opens
 * the AutoSnap camera ({@link AutoSnapActivity}). It can be hidden in the AutoSnap settings.
 */
public final class AutoSnapEntry {
    private AutoSnapEntry() {
    }

    /** Called by the patched mode bar controller each time it has filled the mode bar. */
    public static void onModesReady(View modeSwitcher, Object superMode) {
        boolean show = false;
        try {
            show = AutoSnapSettings.value(modeSwitcher.getContext(), AutoSnapSettings.BUTTON) == 1;
        } catch (Throwable ignored) {
        }
        ModeBarChip.update(modeSwitcher, superMode, "morphe_autosnap_mode", "AutoSnap", "AutoSnap camera",
                AutoSnapActivity.class, show);
    }
}
