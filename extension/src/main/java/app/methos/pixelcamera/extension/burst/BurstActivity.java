package app.methos.pixelcamera.extension.burst;

import android.app.Activity;
import android.content.Intent;
import android.graphics.ImageFormat;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.Image;
import android.media.ImageReader;
import android.media.MediaActionSound;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.util.Log;
import android.util.Range;
import android.util.Size;
import android.view.Gravity;
import android.view.OrientationEventListener;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.nio.ByteBuffer;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * The burst camera: a full screen viewfinder with a burst shutter.
 *
 * The camera streams the preview and full-size JPEGs in one session. While the shutter is held the
 * repeating request also targets the JPEG stream, so photos arrive at the camera's frame rate;
 * they are kept or skipped to match the chosen speed, and saved on background threads
 * ({@link BurstWriter}).
 */
public final class BurstActivity extends Activity {
    private static final String TAG = "MorpheBurst";

    private static final int AF_MODE_AUTO = 1;
    private static final int AF_MODE_CONTINUOUS_PICTURE = 4;

    private HandlerThread cameraThread;
    private Handler camera;
    private final Handler main = new Handler(Looper.getMainLooper());

    private SurfaceView preview;
    private TextView status;
    private TextView summary;
    private ShutterButton shutter;
    private OrientationEventListener orientationListener;
    private volatile int deviceOrientation;

    private boolean surfaceReady;
    private boolean resumed;
    private int openAttempts;

    // Camera state, on the camera thread.
    private String cameraId;
    private CameraDevice device;
    private CameraCaptureSession session;
    private ImageReader jpegReader;
    private Size previewSize;
    private int sensorOrientation;
    private boolean front;
    private boolean continuousAf;
    private Range<Integer> fastestFps;

    // Burst state.
    private volatile boolean shooting;
    private volatile BurstWriter writer;
    private volatile int taken;
    private volatile int dropped;
    private volatile long burstStart;
    private volatile long lastKept;
    private long minIntervalNs;
    private int limit;
    private boolean tapMode;
    private boolean sound;
    private MediaActionSound shutterSound;
    private long lastSound;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        int theme = platformStyle("Theme_DeviceDefault_NoActionBar_Fullscreen");
        if (theme == 0) theme = platformStyle("Theme_Black_NoTitleBar_Fullscreen");
        if (theme != 0) setTheme(theme);
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setStatusBarColor(0xFF000000);
        getWindow().setNavigationBarColor(0xFF000000);
        buildUi();

        orientationListener = new OrientationEventListener(this) {
            @Override
            public void onOrientationChanged(int orientation) {
                if (orientation == ORIENTATION_UNKNOWN) return;
                deviceOrientation = ((orientation + 45) / 90 * 90) % 360;
            }
        };
    }

    // region UI

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private TextView label(String text, float size) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(0xFFFFFFFF);
        view.setGravity(Gravity.CENTER);
        return view;
    }

    private void buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);

        int width = getResources().getDisplayMetrics().widthPixels;
        preview = new SurfaceView(this);
        FrameLayout.LayoutParams previewParams = new FrameLayout.LayoutParams(width, width * 4 / 3, Gravity.TOP);
        previewParams.topMargin = dp(72);
        root.addView(preview, previewParams);
        preview.getHolder().addCallback(new SurfaceHolder.Callback() {
            @Override
            public void surfaceCreated(SurfaceHolder holder) {
                surfaceReady = true;
                if (resumed) openCamera();
            }

            @Override
            public void surfaceChanged(SurfaceHolder holder, int format, int w, int h) {
            }

            @Override
            public void surfaceDestroyed(SurfaceHolder holder) {
                surfaceReady = false;
                closeCamera();
            }
        });

        TextView close = label("✕", 22);
        close.setContentDescription("Close");
        close.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        FrameLayout.LayoutParams closeParams = new FrameLayout.LayoutParams(dp(56), dp(56), Gravity.TOP | Gravity.LEFT);
        closeParams.topMargin = dp(8);
        closeParams.leftMargin = dp(8);
        root.addView(close, closeParams);

        status = label("BURST", 18);
        FrameLayout.LayoutParams statusParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(56), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        statusParams.topMargin = dp(8);
        root.addView(status, statusParams);

        TextView settings = label("⚙", 24);
        settings.setContentDescription("Burst settings");
        settings.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!shooting) startActivity(new Intent(BurstActivity.this, BurstSettingsActivity.class));
            }
        });
        FrameLayout.LayoutParams settingsParams = new FrameLayout.LayoutParams(dp(56), dp(56), Gravity.TOP | Gravity.RIGHT);
        settingsParams.topMargin = dp(8);
        settingsParams.rightMargin = dp(8);
        root.addView(settings, settingsParams);

        summary = label("", 13);
        summary.setTextColor(0xCCFFFFFF);
        FrameLayout.LayoutParams summaryParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(24), Gravity.BOTTOM);
        summaryParams.bottomMargin = dp(136);
        root.addView(summary, summaryParams);

        shutter = new ShutterButton(this);
        shutter.setListener(new ShutterButton.Listener() {
            @Override
            public void onShutterDown() {
                if (tapMode) {
                    if (shooting) stopBurst();
                    else startBurst();
                } else {
                    startBurst();
                }
            }

            @Override
            public void onShutterUp() {
                if (!tapMode) stopBurst();
            }
        });
        FrameLayout.LayoutParams shutterParams = new FrameLayout.LayoutParams(dp(84), dp(84), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        shutterParams.bottomMargin = dp(36);
        root.addView(shutter, shutterParams);

        TextView flip = label("⟲", 28);
        flip.setContentDescription("Switch camera");
        flip.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (shooting) return;
                BurstSettings.setFrontCamera(BurstActivity.this, !BurstSettings.frontCamera(BurstActivity.this));
                closeCamera();
                openCamera();
            }
        });
        FrameLayout.LayoutParams flipParams = new FrameLayout.LayoutParams(dp(64), dp(64), Gravity.BOTTOM | Gravity.RIGHT);
        flipParams.bottomMargin = dp(46);
        flipParams.rightMargin = dp(40);
        root.addView(flip, flipParams);

        setContentView(root);
    }

    private void loadSettings() {
        int fps = BurstSettings.value(this, BurstSettings.SPEED);
        minIntervalNs = fps <= 0 ? 0 : 1_000_000_000L / fps;
        limit = BurstSettings.value(this, BurstSettings.LIMIT);
        tapMode = BurstSettings.value(this, BurstSettings.SHUTTER) == 1;
        sound = BurstSettings.value(this, BurstSettings.SOUND) == 1;
        summary.setText(BurstSettings.label(this, BurstSettings.SPEED) + "  ·  "
                + (limit == 0 ? "no limit" : limit + " photos") + "  ·  "
                + BurstSettings.label(this, BurstSettings.RESOLUTION)
                + (tapMode ? "  ·  tap to start/stop" : "  ·  hold to shoot"));
    }

    private void showStatus() {
        if (!shooting) return;
        float seconds = (System.nanoTime() - burstStart) / 1e9f;
        float rate = seconds > 0.2f ? taken / seconds : 0f;
        String text = taken + "  ·  " + String.format(Locale.US, "%.1f", rate) + "/s";
        BurstWriter current = writer;
        if (current != null && current.bufferUse() > 0.5f) text += "  ·  saving…";
        if (dropped > 0) text += "  ·  " + dropped + " skipped";
        status.setText(text);
        shutter.setProgress(limit > 0 ? (float) taken / limit : -1f);
    }

    private final Runnable STATUS = new Runnable() {
        @Override
        public void run() {
            if (!shooting) return;
            showStatus();
            main.postDelayed(this, 100);
        }
    };

    // endregion

    // region Lifecycle

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        loadSettings();
        orientationListener.enable();
        if (shutterSound == null) {
            try {
                shutterSound = new MediaActionSound();
                shutterSound.load(MediaActionSound.SHUTTER_CLICK);
            } catch (Throwable ignored) {
            }
        }
        openAttempts = 0;
        if (surfaceReady) openCamera();
    }

    @Override
    protected void onPause() {
        resumed = false;
        stopBurst();
        orientationListener.disable();
        closeCamera();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (shutterSound != null) shutterSound.release();
        if (cameraThread != null) cameraThread.quitSafely();
        super.onDestroy();
    }

    private Handler cameraHandler() {
        if (camera == null) {
            cameraThread = new HandlerThread("MorpheBurstCamera");
            cameraThread.start();
            camera = new Handler(cameraThread.getLooper());
        }
        return camera;
    }

    // endregion

    // region Camera

    private void openCamera() {
        final String chosen;
        try {
            boolean wantFront = BurstSettings.frontCamera(this);
            CameraManager manager = (CameraManager) getSystemService("camera");
            String found = null;
            CameraCharacteristics characteristics = null;
            for (String id : manager.getCameraIdList()) {
                CameraCharacteristics c = manager.getCameraCharacteristics(id);
                Integer facing = c.get(CameraCharacteristics.LENS_FACING);
                boolean isFront = facing != null && facing == 0;
                if (facing != null && facing <= 1 && isFront == wantFront) {
                    found = id;
                    characteristics = c;
                    break;
                }
            }
            if (found == null) {
                found = manager.getCameraIdList()[0];
                characteristics = manager.getCameraCharacteristics(found);
            }
            chosen = found;
            final CameraCharacteristics finalCharacteristics = characteristics;
            final int resolution = BurstSettings.value(this, BurstSettings.RESOLUTION);
            cameraHandler();
            // Sizes first, on the main thread: the preview's buffer size is set here.
            final Size[] sizes = sizesFor(finalCharacteristics, resolution);
            preview.getHolder().setFixedSize(sizes[1].getWidth(), sizes[1].getHeight());
            camera.post(new Runnable() {
                @Override
                public void run() {
                    if (device != null) return;
                    try {
                        configure(chosen, finalCharacteristics, sizes[0], sizes[1]);
                        ((CameraManager) getSystemService("camera")).openCamera(chosen, stateCallback, camera);
                    } catch (Throwable t) {
                        Log.w(TAG, "could not open the camera", t);
                        retryOpen();
                    }
                }
            });
        } catch (Throwable t) {
            Log.w(TAG, "could not find a camera", t);
            retryOpen();
        }
    }

    /** [photo size, preview size]. */
    private static Size[] sizesFor(CameraCharacteristics characteristics, int megapixels) {
        StreamConfigurationMap map = characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
        return new Size[]{
                pick(map.getOutputSizes(ImageFormat.JPEG), megapixels <= 0 ? Long.MAX_VALUE : megapixels * 1_050_000L),
                pick(map.getOutputSizes(SurfaceHolder.class), 1920L * 1440L),
        };
    }

    private void configure(String id, CameraCharacteristics characteristics, Size jpegSize, Size previewSize) {
        cameraId = id;
        Integer facing = characteristics.get(CameraCharacteristics.LENS_FACING);
        front = facing != null && facing == 0;
        Integer orientation = characteristics.get(CameraCharacteristics.SENSOR_ORIENTATION);
        sensorOrientation = orientation == null ? 90 : orientation;
        int[] afModes = characteristics.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES);
        continuousAf = false;
        if (afModes != null) for (int mode : afModes) if (mode == AF_MODE_CONTINUOUS_PICTURE) continuousAf = true;
        fastestFps = null;
        Range<Integer>[] ranges = characteristics.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES);
        if (ranges != null) {
            for (Range<Integer> range : ranges) {
                // The fastest steady rate the camera offers for photos (up to 30).
                if (range.getUpper() > 30) continue;
                if (fastestFps == null || range.getUpper() > fastestFps.getUpper()
                        || (range.getUpper().equals(fastestFps.getUpper()) && range.getLower() > fastestFps.getLower())) {
                    fastestFps = range;
                }
            }
        }

        this.previewSize = previewSize;
        if (jpegReader != null) jpegReader.close();
        jpegReader = ImageReader.newInstance(jpegSize.getWidth(), jpegSize.getHeight(), ImageFormat.JPEG, 12);
        jpegReader.setOnImageAvailableListener(imageListener, camera);
        Log.i(TAG, "camera " + id + ", photos " + jpegSize.getWidth() + "x" + jpegSize.getHeight()
                + ", preview " + previewSize.getWidth() + "x" + previewSize.getHeight() + ", fps " + fastestFps);
    }

    /** The largest 4:3 size within [maxPixels], or the largest of any shape if there is no 4:3 one. */
    private static Size pick(Size[] sizes, long maxPixels) {
        List<Size> list = new ArrayList<>(Arrays.asList(sizes));
        Size best = null;
        for (int pass = 0; pass < 2 && best == null; pass++) {
            for (Size size : list) {
                long pixels = (long) size.getWidth() * size.getHeight();
                boolean fourThree = Math.abs(size.getWidth() * 3 - size.getHeight() * 4) <= size.getHeight() / 50;
                if (pass == 0 && !fourThree) continue;
                if (pixels > maxPixels) continue;
                if (best == null || pixels > (long) best.getWidth() * best.getHeight()) best = size;
            }
        }
        if (best == null) {
            for (Size size : list) {
                if (best == null || (long) size.getWidth() * size.getHeight() < (long) best.getWidth() * best.getHeight()) best = size;
            }
        }
        return best;
    }

    private void retryOpen() {
        if (!resumed || openAttempts++ >= 8) {
            main.post(new Runnable() {
                @Override
                public void run() {
                    status.setText("Camera unavailable");
                }
            });
            return;
        }
        // Pixel Camera may still be releasing the camera.
        main.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (resumed && surfaceReady) openCamera();
            }
        }, 400);
    }

    private final CameraDevice.StateCallback stateCallback = new CameraDevice.StateCallback() {
        @Override
        public void onOpened(CameraDevice opened) {
            device = opened;
            startSession();
        }

        @Override
        public void onDisconnected(CameraDevice disconnected) {
            disconnected.close();
            if (device == disconnected) device = null;
            retryOpen();
        }

        @Override
        public void onError(CameraDevice failed, int error) {
            Log.w(TAG, "camera error " + error);
            failed.close();
            if (device == failed) device = null;
            retryOpen();
        }
    };

    private void startSession() {
        try {
            final Surface previewSurface = preview.getHolder().getSurface();
            List<Surface> outputs = new ArrayList<>();
            outputs.add(previewSurface);
            outputs.add(jpegReader.getSurface());
            device.createCaptureSession(outputs, new CameraCaptureSession.StateCallback() {
                @Override
                public void onConfigured(CameraCaptureSession configured) {
                    session = configured;
                    showPreview();
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            if (!shooting) status.setText("BURST");
                        }
                    });
                }

                @Override
                public void onConfigureFailed(CameraCaptureSession failed) {
                    Log.w(TAG, "could not configure the burst session");
                    retryOpen();
                }
            }, camera);
        } catch (Throwable t) {
            Log.w(TAG, "could not start the session", t);
            retryOpen();
        }
    }

    private CaptureRequest.Builder baseRequest(int template) throws CameraAccessException {
        CaptureRequest.Builder builder = device.createCaptureRequest(template);
        builder.addTarget(preview.getHolder().getSurface());
        if (continuousAf) builder.set(CaptureRequest.CONTROL_AF_MODE, AF_MODE_CONTINUOUS_PICTURE);
        if (fastestFps != null) builder.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, fastestFps);
        return builder;
    }

    private void showPreview() {
        try {
            if (session == null) return;
            session.setRepeatingRequest(baseRequest(CameraDevice.TEMPLATE_PREVIEW).build(), null, camera);
        } catch (Throwable t) {
            Log.w(TAG, "could not start the preview", t);
        }
    }

    private void closeCamera() {
        Handler handler = camera;
        if (handler == null) return;
        handler.post(new Runnable() {
            @Override
            public void run() {
                if (session != null) {
                    try {
                        session.close();
                    } catch (Throwable ignored) {
                    }
                    session = null;
                }
                if (device != null) {
                    device.close();
                    device = null;
                }
                if (jpegReader != null) {
                    jpegReader.close();
                    jpegReader = null;
                }
            }
        });
    }

    // endregion

    // region Burst

    private int jpegOrientation() {
        int device = deviceOrientation;
        return front ? (sensorOrientation - device + 360) % 360 : (sensorOrientation + device) % 360;
    }

    private void startBurst() {
        if (shooting) return;
        loadSettings();
        final int quality = BurstSettings.value(this, BurstSettings.QUALITY);
        final boolean highQuality = BurstSettings.value(this, BurstSettings.PROCESSING) == 1;
        final boolean lockFocus = BurstSettings.value(this, BurstSettings.FOCUS) == 1;
        final boolean lockExposure = BurstSettings.value(this, BurstSettings.EXPOSURE) == 1;
        boolean ownFolder = BurstSettings.value(this, BurstSettings.FOLDER) == 0;

        String time = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
        String prefix = "BURST_" + time;
        writer = new BurstWriter(getContentResolver(), ownFolder ? "DCIM/Burst/" + prefix : "DCIM/Camera", prefix);
        taken = 0;
        dropped = 0;
        lastKept = 0;
        burstStart = System.nanoTime();
        shooting = true;
        shutter.setShooting(true);
        status.setText("0");
        main.post(STATUS);
        if (sound) playSound();

        cameraHandler().post(new Runnable() {
            @Override
            public void run() {
                try {
                    if (session == null || jpegReader == null) {
                        main.post(new Runnable() {
                            @Override
                            public void run() {
                                stopBurst();
                            }
                        });
                        return;
                    }
                    CaptureRequest.Builder builder = baseRequest(
                            highQuality ? CameraDevice.TEMPLATE_STILL_CAPTURE : CameraDevice.TEMPLATE_PREVIEW);
                    builder.addTarget(jpegReader.getSurface());
                    builder.set(CaptureRequest.JPEG_QUALITY, (byte) quality);
                    builder.set(CaptureRequest.JPEG_ORIENTATION, jpegOrientation());
                    if (lockFocus) builder.set(CaptureRequest.CONTROL_AF_MODE, AF_MODE_AUTO);
                    if (lockExposure) {
                        builder.set(CaptureRequest.CONTROL_AE_LOCK, true);
                        builder.set(CaptureRequest.CONTROL_AWB_LOCK, true);
                    }
                    session.setRepeatingRequest(builder.build(), null, camera);
                } catch (Throwable t) {
                    Log.w(TAG, "could not start the burst", t);
                }
            }
        });
    }

    private void stopBurst() {
        if (!shooting) return;
        shooting = false;
        shutter.setShooting(false);
        main.removeCallbacks(STATUS);
        final BurstWriter finished = writer;
        writer = null;
        Handler handler = camera;
        if (handler != null) {
            handler.post(new Runnable() {
                @Override
                public void run() {
                    showPreview();
                }
            });
        }
        if (finished == null) return;
        final int count = taken;
        final int skipped = dropped;
        finished.finish();
        status.setText(count + " photos · saving…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                finished.awaitFinished(120_000);
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        String text = finished.saved() + " photos saved";
                        if (finished.failed() > 0) text += ", " + finished.failed() + " failed";
                        if (skipped > 0) text += ", " + skipped + " skipped (saving fell behind)";
                        if (!shooting) status.setText(finished.saved() + " saved");
                        Toast.makeText(BurstActivity.this, text, Toast.LENGTH_SHORT).show();
                    }
                });
            }
        }, "MorpheBurstFinish").start();
        Log.i(TAG, "burst: " + count + " photos, " + skipped + " skipped");
    }

    private void playSound() {
        long now = System.nanoTime();
        if (now - lastSound < 90_000_000L) return;
        lastSound = now;
        try {
            if (shutterSound != null) shutterSound.play(MediaActionSound.SHUTTER_CLICK);
        } catch (Throwable ignored) {
        }
    }

    private final ImageReader.OnImageAvailableListener imageListener = new ImageReader.OnImageAvailableListener() {
        @Override
        public void onImageAvailable(ImageReader reader) {
            Image image;
            try {
                image = reader.acquireNextImage();
            } catch (Throwable t) {
                return;
            }
            if (image == null) return;
            try {
                BurstWriter current = writer;
                if (!shooting || current == null) return;
                long timestamp = image.getTimestamp();
                if (minIntervalNs > 0 && lastKept != 0 && timestamp - lastKept < minIntervalNs * 9 / 10) return;
                if (limit > 0 && taken >= limit) return;
                ByteBuffer buffer = image.getPlanes()[0].getBuffer();
                byte[] jpeg = new byte[buffer.remaining()];
                buffer.get(jpeg);
                lastKept = timestamp;
                int number = taken + 1;
                if (current.add(jpeg, number, System.currentTimeMillis())) {
                    taken = number;
                    if (sound) playSound();
                } else {
                    dropped++;
                }
                if (limit > 0 && taken >= limit) {
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            stopBurst();
                        }
                    });
                }
            } catch (Throwable t) {
                Log.w(TAG, "burst frame", t);
            } finally {
                image.close();
            }
        }
    };

    // endregion

    private static int platformStyle(String name) {
        try {
            return Class.forName("android.R$style").getField(name).getInt(null);
        } catch (Throwable t) {
            return 0;
        }
    }
}
