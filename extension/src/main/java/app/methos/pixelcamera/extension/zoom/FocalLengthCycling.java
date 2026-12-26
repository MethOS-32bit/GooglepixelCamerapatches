package app.methos.pixelcamera.extension.zoom;

import android.util.Log;

import app.methos.pixelcamera.extension.settings.AppSwitches;

/**
 * Tapping a zoom button again steps through framings around it, like lenses of different focal
 * lengths:
 *
 *   0.5×  →  0.6×  →  0.7×             (12, 14, 17 mm)
 *   1×    →  1.2×  →  1.5×             (24, 28, 35 mm)
 *   2×    →  3×    →  3.5×             (48, 72, 85 mm)
 *   5×    →  6×    →  8×               (120, 144, 192 mm)
 *   10×   →  15×   →  20×              (240, 360, 480 mm)
 *   any other button b: b, 1.25 b, 1.5 b
 *
 * and back to the button's own zoom. Tapping a button while the zoom is not on one of its steps
 * goes to the button's own zoom, as usual.
 *
 * Called by the zoom button tap handler with the current zoom and the tapped button's zoom; returns
 * the zoom to go to. Only with automatic lens selection: with Pixel Camera's "Manual lens selection"
 * on, the buttons pick lenses, and taps are left alone.
 */
public final class FocalLengthCycling {
    private static final String TAG = "MorpheZoom";
    private static final String MANUAL_LENS_KEY = "pref_manual_lens";
    /** A zoom within this fraction of a step counts as being on it. */
    private static final float TOLERANCE = 0.03f;

    private FocalLengthCycling() {
    }

    public static float target(Float current, float tapped) {
        try {
            if (current == null || tapped <= 0f) return tapped;
            // 1.05× to 1.95× is no button: it is already a cycled 1× zoom (from the
            // "10x Viewfinder Quick Zoom" patch's own 1× cycling), so leave it.
            if (tapped > 1.05f && tapped < 1.95f) return tapped;
            if (manualLensSelection()) return tapped;

            float[] steps = steps(tapped);
            float now = current;
            for (int i = 0; i < steps.length; i++) {
                if (Math.abs(now - steps[i]) <= steps[i] * TOLERANCE) {
                    float next = steps[(i + 1) % steps.length];
                    Log.i(TAG, "Zoom button " + tapped + "×: " + now + "× -> " + next + "×");
                    return next;
                }
            }
            return steps[0];
        } catch (Throwable t) {
            Log.w(TAG, "Focal length cycling", t);
            return tapped;
        }
    }

    static float[] steps(float button) {
        if (button < 0.95f) return new float[]{button, button * 1.2f, button * 1.4f};
        if (near(button, 1f)) return new float[]{1f, 1.2f, 1.5f};
        if (near(button, 2f)) return new float[]{2f, 3f, 3.5f};
        if (near(button, 5f)) return new float[]{5f, 6f, 8f};
        if (near(button, 10f)) return new float[]{10f, 15f, 20f};
        return new float[]{button, button * 1.25f, button * 1.5f};
    }

    private static boolean near(float value, float target) {
        return Math.abs(value - target) <= target * 0.01f;
    }

    /** Pixel Camera's "Manual lens selection" setting: 0 (automatic) or 1 (manual). */
    private static boolean manualLensSelection() {
        Object value = AppSwitches.value(MANUAL_LENS_KEY);
        if (value instanceof Number) return ((Number) value).intValue() == 1;
        if (value instanceof Boolean) return (Boolean) value;
        if (value != null) {
            String text = value.toString();
            return "1".equals(text) || "true".equalsIgnoreCase(text) || "MANUAL".equalsIgnoreCase(text);
        }
        return false;
    }
}
