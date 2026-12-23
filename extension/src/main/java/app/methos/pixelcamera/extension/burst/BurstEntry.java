package app.methos.pixelcamera.extension.burst;

import android.view.View;

import app.methos.pixelcamera.extension.camera.ModeBarChip;

/**
 * The "Burst" entry in Pixel Camera's mode bar, at the end of the photo modes; tapping it opens the
 * burst camera ({@link BurstActivity}). It can be hidden in the burst settings.
 */
public final class BurstEntry {
    private BurstEntry() {
    }

    /** Called by the patched mode bar controller each time it has filled the mode bar. */
    public static void onModesReady(View modeSwitcher, Object superMode) {
        boolean show = false;
        try {
            show = BurstSettings.value(modeSwitcher.getContext(), BurstSettings.BUTTON) == 1;
        } catch (Throwable ignored) {
        }
        ModeBarChip.update(modeSwitcher, superMode, "morphe_burst_mode", "Burst", "Burst camera",
                BurstActivity.class, show);
    }
}
