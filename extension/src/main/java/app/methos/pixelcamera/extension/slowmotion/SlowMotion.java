package app.methos.pixelcamera.extension.slowmotion;

import android.content.Context;
import android.hardware.camera2.CaptureRequest;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaRecorder;
import android.util.Log;
import android.util.Range;

import app.methos.pixelcamera.extension.camera.CameraRequests;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

/**
 * Settings for Pixel Camera's Slow motion recordings: playback frame rate, bitrate, codec, sound, and
 * exposure and white balance locks.
 *
 * Pixel Camera records Slow motion with MediaRecorder: it captures at 120 or 240 fps and sets a
 * lower video frame rate (30 fps), and MediaRecorder stretches the timestamps so the file plays
 * slowed down. The patch calls these hooks while Pixel Camera sets up that MediaRecorder:
 *
 *  - {@link #begin} with Pixel Camera's video profile, before anything is set;
 *  - {@link #audio} with its audio profile (null turns sound off);
 *  - {@link #videoEncoder}, {@link #videoBitrate}, {@link #videoFrameRate} and
 *    {@link #audioSampleRate} with each value before it is set, returning the value to use;
 *  - {@link #setProfileLevel} in place of MediaRecorder.setVideoEncodingProfileLevel;
 *  - {@link #recordingStopped} when the recording stops.
 *
 * Only recordings captured above 60 fps are changed. The locks are applied to the camera requests
 * built while a slow motion recording runs, through the shared camera request hooks ({@link #apply}).
 */
public final class SlowMotion {
    private static final String TAG = "MorpheSlowMotion";
    private static final String SLOW_MOTION_MODE = "SLOW_MOTION";
    /** MediaRecorder's audio source runs at sampleRate × capture fps / playback fps, at most this. */
    private static final int MAX_SOURCE_SAMPLE_RATE = 192000;
    private static final int[] AAC_SAMPLE_RATES = {48000, 44100, 32000, 24000, 22050, 16000, 12000, 11025, 8000};

    private static volatile int captureFps;
    private static volatile int playbackFps;
    private static volatile int encoder;
    private static volatile boolean encoderChanged;
    private static volatile int width;
    private static volatile int height;
    private static volatile boolean recording;

    private SlowMotion() {
    }

    /** Switched on by the "Slow motion settings" patch. */
    public static boolean enabled() {
        return false;
    }

    // region MediaRecorder setup hooks

    /** Pixel Camera starts setting up a MediaRecorder recording with this video profile. */
    public static void begin(Object videoProfile) {
        try {
            captureFps = captureFpsOf(videoProfile);
        } catch (Throwable t) {
            captureFps = 0;
            Log.w(TAG, "Could not read the capture frame rate", t);
        }
        playbackFps = 0;
        encoder = 0;
        encoderChanged = false;
        width = 0;
        height = 0;
        recording = active();
        if (active()) Log.i(TAG, "Slow motion recording at " + captureFps + " fps");
    }

    /** The audio profile to use: the same, or null for no sound. */
    public static Object audio(Object audioProfile) {
        if (!active() || audioProfile == null) return audioProfile;
        if (value(SlowMotionSettings.AUDIO) == 0) {
            Log.i(TAG, "Sound off");
            return null;
        }
        return audioProfile;
    }

    public static int videoEncoder(int stock) {
        encoder = stock;
        if (!active()) return stock;
        int chosen = value(SlowMotionSettings.CODEC);
        if (chosen == 0 || chosen == stock) return stock;
        encoder = chosen;
        encoderChanged = true;
        Log.i(TAG, "Video encoder " + stock + " -> " + chosen);
        return chosen;
    }

    /** Replaces MediaRecorder.setVideoEncodingProfileLevel: skipped when the codec was changed. */
    public static void setProfileLevel(MediaRecorder recorder, int profile, int level) {
        if (active() && encoderChanged) {
            Log.i(TAG, "Leaving the profile and level to the new encoder");
            return;
        }
        recorder.setVideoEncodingProfileLevel(profile, level);
    }

    public static void noteSize(int videoWidth, int videoHeight) {
        width = videoWidth;
        height = videoHeight;
    }

    public static int videoBitrate(int stock) {
        if (!active()) return stock;
        int mbps = value(SlowMotionSettings.BITRATE);
        if (mbps <= 0) return stock;
        long bitrate = mbps * 1000000L;
        long max = maxBitrate(encoder);
        if (max > 0 && bitrate > max) bitrate = max;
        Log.i(TAG, "Bitrate " + stock + " -> " + bitrate + " (" + width + "x" + height + ")");
        return (int) Math.min(bitrate, Integer.MAX_VALUE);
    }

    public static int videoFrameRate(int stock) {
        if (!active()) {
            playbackFps = stock;
            return stock;
        }
        int chosen = value(SlowMotionSettings.PLAYBACK);
        // MediaRecorder only slows the video down when it is captured at more than twice the
        // playback frame rate.
        if (chosen <= 0 || captureFps <= 2 * chosen) chosen = stock;
        playbackFps = chosen;
        if (chosen != stock) Log.i(TAG, "Playback " + stock + " -> " + chosen + " fps");
        return chosen;
    }

    /** The audio sample rate, low enough that MediaRecorder's slowed-down audio source can run. */
    public static int audioSampleRate(int stock) {
        if (!active() || playbackFps <= 0) return stock;
        long max = (long) MAX_SOURCE_SAMPLE_RATE * playbackFps / captureFps;
        if (stock <= max) return stock;
        for (int rate : AAC_SAMPLE_RATES) {
            if (rate <= max) {
                Log.i(TAG, "Audio sample rate " + stock + " -> " + rate);
                return rate;
            }
        }
        return stock;
    }

    public static void recordingStopped() {
        recording = false;
    }

    // endregion

    /** Called by the camera request hooks for each request before it is built. */
    public static void apply(CaptureRequest.Builder builder) {
        if (!recording || !SLOW_MOTION_MODE.equals(CameraRequests.modeName())) return;
        if (value(SlowMotionSettings.LOCK_EXPOSURE) == 1) builder.set(CaptureRequest.CONTROL_AE_LOCK, Boolean.TRUE);
        if (value(SlowMotionSettings.LOCK_WHITE_BALANCE) == 1) builder.set(CaptureRequest.CONTROL_AWB_LOCK, Boolean.TRUE);
    }

    private static boolean active() {
        return captureFps > 60;
    }

    private static int value(SlowMotionSettings.Option option) {
        Context context = CameraRequests.context();
        return SlowMotionSettings.value(context, option);
    }

    /**
     * The capture frame rate in Pixel Camera's video profile. The profile holds a frame rate enum
     * (constants named FPS_...) whose constants carry the capture, encoding and sensor frame rates,
     * such as FPS_240_HFR_8X (240, 30, 240); the capture rate is the highest of them.
     */
    static int captureFpsOf(Object profile) throws IllegalAccessException {
        if (profile == null) return 0;
        int best = 0;
        for (Field field : profile.getClass().getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers())) continue;
            field.setAccessible(true);
            Object value = field.get(profile);
            // Only the frame rate enum (FPS_30, FPS_240_HFR_8X, ...); the resolution enum holds sizes.
            if (!(value instanceof Enum) || !((Enum<?>) value).name().startsWith("FPS_")) continue;
            int fps = 0;
            for (Field rate : value.getClass().getDeclaredFields()) {
                if (Modifier.isStatic(rate.getModifiers()) || rate.getType() != int.class) continue;
                rate.setAccessible(true);
                fps = Math.max(fps, rate.getInt(value));
            }
            if (fps >= 4 && fps <= 960) best = Math.max(best, fps);
        }
        return best;
    }

    private static long maxBitrate(int mediaRecorderEncoder) {
        String mime = mediaRecorderEncoder == 2 ? "video/avc" : mediaRecorderEncoder == 5 ? "video/hevc" : null;
        if (mime == null) return 0;
        long max = 0;
        try {
            for (MediaCodecInfo info : new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
                if (!info.isEncoder()) continue;
                for (String type : info.getSupportedTypes()) {
                    if (!type.equalsIgnoreCase(mime)) continue;
                    Range<Integer> range = info.getCapabilitiesForType(type).getVideoCapabilities().getBitrateRange();
                    max = Math.max(max, range.getUpper());
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "Could not read the encoder's bitrate range", t);
        }
        return max;
    }
}
