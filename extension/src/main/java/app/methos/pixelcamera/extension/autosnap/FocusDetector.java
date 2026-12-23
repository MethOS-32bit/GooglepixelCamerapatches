package app.methos.pixelcamera.extension.autosnap;

import java.nio.ByteBuffer;

/**
 * Decides when the area under the magnifier is in focus, from a sharpness score per frame.
 *
 * The score ({@link #sharpness}) is the mean squared brightness gradient divided by the brightness
 * variance, so it rises as edges get crisper and depends little on exposure or how much contrast the
 * subject has. Scores are compared only with each other, never with a fixed threshold:
 *
 *  - Auto focus: shoot once the camera reports it is focused, the score has been steady for a few
 *    frames (focus and the phone have settled) and it is close to the best seen since the shutter
 *    was pressed.
 *  - Manual focus, or a camera without autofocus (focus by moving the phone): shoot once the score
 *    has clearly risen (since the shutter was pressed, or in the seconds just before), is close to the
 *    best seen, and has been steady for a moment, that is, once focusing has stopped at the sharpest
 *    point. A subject that stayed equally blurry the whole time is never shot.
 *
 * Not thread safe: use it from one thread.
 */
final class FocusDetector {
    // Camera2 CONTROL_AF_STATE values.
    static final int AF_PASSIVE_FOCUSED = 2;
    static final int AF_FOCUSED_LOCKED = 4;

    private static final float[] NEAR_PEAK = {0.96f, 0.92f, 0.86f};
    private static final float[] STEADY = {0.03f, 0.04f, 0.04f};
    private static final float[] RISE = {1.25f, 1.15f, 1.08f};
    private static final int[] AUTO_STEADY_FRAMES = {4, 3, 2};
    private static final int[] MANUAL_STEADY_FRAMES = {10, 8, 7};
    private static final int MIN_ARMED_FRAMES = 4;

    private float nearPeak = NEAR_PEAK[1];
    private float steady = STEADY[1];
    private float rise = RISE[1];
    private int autoSteadyFrames = AUTO_STEADY_FRAMES[1];
    private int manualSteadyFrames = MANUAL_STEADY_FRAMES[1];

    private boolean hasScore;
    private float smoothed;
    private float previous;
    private int steadyFrames;
    private float recentPeak;
    private float recentLow;

    private boolean armed;
    private int armedFrames;
    private float armedMin;
    private float armedMax;
    private boolean inFocus;

    /** 0 = strict, 1 = normal, 2 = relaxed. */
    void setSensitivity(int level) {
        int i = Math.max(0, Math.min(2, level));
        nearPeak = NEAR_PEAK[i];
        steady = STEADY[i];
        rise = RISE[i];
        autoSteadyFrames = AUTO_STEADY_FRAMES[i];
        manualSteadyFrames = MANUAL_STEADY_FRAMES[i];
    }

    void arm() {
        armed = true;
        armedFrames = 0;
        armedMin = Float.MAX_VALUE;
        // The sharpest of the last seconds counts too, so drifting out of focus after focusing isn't shot.
        armedMax = hasScore ? recentPeak : 0f;
    }

    void disarm() {
        armed = false;
    }

    boolean isArmed() {
        return armed;
    }

    /** Whether the last frame looked in focus (for the magnifier's ring), armed or not. */
    boolean inFocus() {
        return inFocus;
    }

    /** Forget the score history, for example after the magnifier moved to another subject. */
    void reset() {
        hasScore = false;
        steadyFrames = 0;
        recentPeak = 0f;
        recentLow = 0f;
        if (armed) arm();
    }

    /**
     * Feeds one frame's score. Returns true if the photo should be taken now (only while armed; it
     * disarms itself then).
     *
     * @param autoFocus true if the camera is focusing by itself (then afState counts)
     * @param afState   the camera's CONTROL_AF_STATE for about this frame
     */
    boolean onFrame(float score, boolean autoFocus, int afState) {
        if (Float.isNaN(score) || score < 0f) return false;
        if (!hasScore) {
            hasScore = true;
            smoothed = score;
            previous = score;
            steadyFrames = 0;
            recentLow = score;
        } else {
            previous = smoothed;
            smoothed = 0.6f * score + 0.4f * smoothed;
        }
        float change = previous > 0f ? Math.abs(smoothed - previous) / previous : 1f;
        steadyFrames = change <= steady ? steadyFrames + 1 : 0;
        // A peak that slowly fades (about half in two seconds), so the ring follows the scene.
        recentPeak = Math.max(recentPeak * 0.99f, smoothed);
        // And a low that slowly rises: together they show focusing just before the shutter was pressed.
        recentLow = Math.min(recentLow + (smoothed - recentLow) * 0.01f, smoothed);
        boolean focused = !autoFocus || afState == AF_PASSIVE_FOCUSED || afState == AF_FOCUSED_LOCKED;

        if (!armed) {
            inFocus = focused && steadyFrames >= 2 && smoothed >= nearPeak * recentPeak;
            return false;
        }

        armedFrames++;
        armedMin = Math.min(armedMin, smoothed);
        armedMax = Math.max(armedMax, smoothed);
        boolean nearBest = smoothed >= nearPeak * armedMax;
        // Steady since the shutter was pressed, not only before.
        int steadyArmed = Math.min(steadyFrames, armedFrames);
        boolean shoot;
        if (autoFocus) {
            shoot = focused && steadyArmed >= autoSteadyFrames && nearBest;
        } else {
            // Sharper than it was: since the shutter was pressed, or in the last seconds before.
            boolean improved = armedMax >= rise * armedMin || recentPeak >= rise * recentLow;
            shoot = improved && nearBest && steadyArmed >= manualSteadyFrames;
        }
        inFocus = focused && nearBest && steadyFrames >= 2;
        if (armedFrames < MIN_ARMED_FRAMES || !shoot) return false;
        armed = false;
        return true;
    }

    /**
     * The sharpness of an area of a Y (brightness) plane: mean squared gradient over variance. Samples
     * at most about 200 x 200 points of the area.
     */
    static float sharpness(ByteBuffer y, int rowStride, int pixelStride, int width, int height,
                           int left, int top, int right, int bottom) {
        left = Math.max(1, left);
        top = Math.max(1, top);
        right = Math.min(width - 2, right);
        bottom = Math.min(height - 2, bottom);
        if (right - left < 4 || bottom - top < 4) return -1f;
        int step = Math.max(1, Math.max(right - left, bottom - top) / 200);
        double sum = 0;
        double sumSquares = 0;
        double gradient = 0;
        int count = 0;
        for (int row = top; row <= bottom; row += step) {
            int base = row * rowStride;
            for (int column = left; column <= right; column += step) {
                int index = base + column * pixelStride;
                int value = y.get(index) & 0xFF;
                int gx = (y.get(index + pixelStride) & 0xFF) - (y.get(index - pixelStride) & 0xFF);
                int gy = (y.get(index + rowStride) & 0xFF) - (y.get(index - rowStride) & 0xFF);
                sum += value;
                sumSquares += value * value;
                gradient += gx * gx + gy * gy;
                count++;
            }
        }
        double mean = sum / count;
        double variance = sumSquares / count - mean * mean;
        return (float) ((gradient / count) / (variance + 25.0));
    }
}
