package app.methos.pixelcamera.extension.camera;

import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.util.Log;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/** Cached facts about the cameras. */
public final class Lenses {
    /** CameraCharacteristics.LENS_FACING_FRONT */
    public static final int FACING_FRONT = 0;
    /** CameraCharacteristics.LENS_FACING_BACK */
    public static final int FACING_BACK = 1;

    private static final Map<String, Float> minimumFocus = Collections.synchronizedMap(new HashMap<String, Float>());
    private static final Map<String, Integer> facing = Collections.synchronizedMap(new HashMap<String, Integer>());

    private Lenses() {
    }

    private static CameraCharacteristics characteristics(String id) throws Exception {
        CameraManager manager = (CameraManager) CameraRequests.context().getSystemService("camera");
        return manager.getCameraCharacteristics(id);
    }

    /** The closest focus distance of a camera in diopters, or 0 if it has fixed focus or is unknown. */
    public static float minimumFocus(String id) {
        if (id == null) return 0f;
        Float cached = minimumFocus.get(id);
        if (cached != null) return cached;
        float value = 0f;
        try {
            Float distance = characteristics(id).get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE);
            if (distance != null) value = distance;
        } catch (Throwable t) {
            Log.w(CameraRequests.TAG, "minimum focus distance of camera " + id, t);
        }
        minimumFocus.put(id, value);
        return value;
    }

    /** {@link #FACING_FRONT}, {@link #FACING_BACK}, or another value for external cameras. */
    public static int facing(String id) {
        if (id == null) return FACING_BACK;
        Integer cached = facing.get(id);
        if (cached != null) return cached;
        int value = FACING_BACK;
        try {
            Integer lensFacing = characteristics(id).get(CameraCharacteristics.LENS_FACING);
            if (lensFacing != null) value = lensFacing;
        } catch (Throwable t) {
            Log.w(CameraRequests.TAG, "lens facing of camera " + id, t);
        }
        facing.put(id, value);
        return value;
    }
}
