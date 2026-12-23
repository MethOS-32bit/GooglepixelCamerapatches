package app.methos.pixelcamera.extension.autosnap;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.ImageFormat;
import android.graphics.Rect;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.CaptureResult;
import android.hardware.camera2.TotalCaptureResult;
import android.hardware.camera2.params.MeteringRectangle;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.Image;
import android.media.ImageReader;
import android.media.MediaActionSound;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.util.Range;
import android.util.Size;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.OrientationEventListener;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import app.methos.pixelcamera.extension.burst.BurstWriter;
import app.methos.pixelcamera.extension.burst.ShutterButton;
import app.methos.pixelcamera.extension.magnifier.MagnifierView;

import java.nio.ByteBuffer;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * The AutoSnap camera: a viewfinder with a focus magnifier that is always on, and a shutter that
 * waits for perfect focus.
 *
 * The magnifier shows the area under it up close; drag it, or tap the viewfinder, to move it. With
 * auto focus the camera focuses where the magnifier is; with manual focus a slider sets the focus.
 * Pressing the shutter with Auto shoot on arms it: the photo is taken by itself the moment the area
 * under the magnifier is at its sharpest ({@link FocusDetector}). Press the shutter again to stop
 * waiting. With Auto shoot off the shutter takes the photo straight away.
 *
 * The camera streams the preview, YUV frames (for the magnifier and the sharpness score, at the
 * preview's resolution) and full-size JPEGs in one session.
 */
public final class AutoSnapActivity extends Activity {
    private static final String TAG = "MorpheAutoSnap";

    private static final int AF_MODE_OFF = 0;
    private static final int AF_MODE_CONTINUOUS_PICTURE = 4;
    private static final int AF_TRIGGER_CANCEL = 2;
    private static final long REQUEST_THROTTLE_MS = 120;
    private static final int COLOR_IN_FOCUS = 0xFF4CD964;
    private static final int COLOR_ARMED = 0xFFFFD54F;
    private static final int COLOR_RING = 0xFFFFFFFF;

    private final Handler main = new Handler(Looper.getMainLooper());
    private HandlerThread cameraThread;
    private Handler camera;
    private HandlerThread analysisThread;
    private Handler analysis;

    // UI, on the main thread.
    private FrameLayout root;
    private SurfaceView preview;
    private MagnifierView loupe;
    private TextView status;
    private TextView autoChip;
    private TextView focusChip;
    private TextView magnificationChip;
    private LinearLayout focusRow;
    private SeekBar focusSlider;
    private TextView focusDistance;
    private ShutterButton shutter;
    private View flash;
    private OrientationEventListener orientationListener;
    private volatile int deviceOrientation;
    private boolean surfaceReady;
    private boolean resumed;
    private int openAttempts;
    private int loupeSize;
    private Bitmap loupeBitmap;

    // Settings, read on resume.
    private volatile boolean autoShoot;
    private volatile boolean manualFocus;
    private volatile int magnification;
    private int sensitivity;
    private int timeoutSeconds;
    private int quality;
    private boolean sound;
    private MediaActionSound shutterSound;

    /** The magnifier's centre as a fraction of the viewfinder (written on main, read elsewhere). */
    private volatile float centerU = 0.5f;
    private volatile float centerV = 0.5f;
    /** Width and height of the magnified area as a fraction of the viewfinder. */
    private volatile float spanU = 0.1f;
    private volatile float spanV = 0.075f;

    // Camera state, on the camera thread (some read elsewhere).
    private CameraDevice device;
    private CameraCaptureSession session;
    private ImageReader jpegReader;
    private ImageReader yuvReader;
    private volatile int sensorOrientation = 90;
    private volatile boolean front;
    private volatile boolean hasAutoFocus;
    private boolean afRegions;
    private Rect activeArray;
    private float minimumFocusDiopters;
    private Range<Integer> fps;
    private volatile int afState;
    private volatile float manualDiopters;
    private long lastRequestUpdate;
    private boolean requestUpdatePending;

    // Auto shoot, on the analysis thread (armed also read on main for the UI).
    private final FocusDetector detector = new FocusDetector();
    private volatile boolean armed;
    private long armedAt;
    private boolean lastInFocus;

    // Magnifier frames handed from the analysis thread to the main thread.
    private int[] loupePixels;
    private volatile int loupePixelSize;
    private volatile boolean loupeFramePending;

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

    private TextView chip(String text) {
        TextView view = label(text, 13);
        view.setPadding(dp(14), 0, dp(14), 0);
        view.setBackgroundColor(0x33FFFFFF);
        view.setSoundEffectsEnabled(false);
        return view;
    }

    private void buildUi() {
        root = new FrameLayout(this);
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
        // Tap the viewfinder to move the magnifier there (and focus there).
        preview.setOnTouchListener(new View.OnTouchListener() {
            private float downX;
            private float downY;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    downX = event.getX();
                    downY = event.getY();
                } else if (event.getActionMasked() == MotionEvent.ACTION_UP
                        && Math.hypot(event.getX() - downX, event.getY() - downY) < dp(12)) {
                    moveLoupeTo(event.getX() / v.getWidth(), event.getY() / v.getHeight());
                    AutoSnapSettings.setCenter(AutoSnapActivity.this, centerU, centerV);
                    refocus();
                }
                return true;
            }
        });

        flash = new View(this);
        flash.setBackgroundColor(0xFFFFFFFF);
        flash.setAlpha(0f);
        flash.setVisibility(View.GONE);
        root.addView(flash, new FrameLayout.LayoutParams(width, width * 4 / 3, Gravity.TOP));
        ((FrameLayout.LayoutParams) flash.getLayoutParams()).topMargin = dp(72);

        loupe = new MagnifierView(this, new MagnifierView.Listener() {
            @Override
            public void onMoved() {
                syncCenterFromLoupe(false);
            }

            @Override
            public void onDragEnded() {
                syncCenterFromLoupe(true);
                AutoSnapSettings.setCenter(AutoSnapActivity.this, centerU, centerV);
                refocus();
            }

            @Override
            public void onTapped() {
                refocus();
                if (manualFocus) {
                    Toast.makeText(AutoSnapActivity.this, "Manual focus: use the focus slider", Toast.LENGTH_SHORT).show();
                }
            }
        });
        loupe.setStatus("Starting…");
        root.addView(loupe, new FrameLayout.LayoutParams(dp(190), dp(190)));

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

        status = label("AUTOSNAP", 16);
        FrameLayout.LayoutParams statusParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(56), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        statusParams.topMargin = dp(8);
        root.addView(status, statusParams);

        TextView settings = label("⚙", 24);
        settings.setContentDescription("AutoSnap settings");
        settings.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                disarm(null);
                startActivity(new Intent(AutoSnapActivity.this, AutoSnapSettingsActivity.class));
            }
        });
        FrameLayout.LayoutParams settingsParams = new FrameLayout.LayoutParams(dp(56), dp(56), Gravity.TOP | Gravity.RIGHT);
        settingsParams.topMargin = dp(8);
        settingsParams.rightMargin = dp(8);
        root.addView(settings, settingsParams);

        // Manual focus slider (only in manual focus).
        focusRow = new LinearLayout(this);
        focusRow.setPadding(dp(20), 0, dp(20), 0);
        TextView far = label("∞", 16);
        focusRow.addView(far, new LinearLayout.LayoutParams(dp(28), ViewGroup.LayoutParams.MATCH_PARENT));
        focusSlider = new SeekBar(this);
        focusSlider.setMax(1000);
        focusSlider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!fromUser) return;
                setManualFocus(progress);
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                AutoSnapSettings.setManualFocus(AutoSnapActivity.this, seekBar.getProgress());
            }
        });
        focusRow.addView(focusSlider, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        focusDistance = label("", 13);
        focusRow.addView(focusDistance, new LinearLayout.LayoutParams(dp(64), ViewGroup.LayoutParams.MATCH_PARENT));
        FrameLayout.LayoutParams focusRowParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(40), Gravity.BOTTOM);
        focusRowParams.bottomMargin = dp(176);
        root.addView(focusRow, focusRowParams);

        // Chips: auto shoot, focus mode, magnification.
        LinearLayout chips = new LinearLayout(this);
        chips.setGravity(Gravity.CENTER);
        autoChip = chip("");
        autoChip.setContentDescription("Auto shoot");
        autoChip.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                AutoSnapSettings.setValue(AutoSnapActivity.this, AutoSnapSettings.AUTO_SHOOT, autoShoot ? 0 : 1);
                autoShoot = !autoShoot;
                if (!autoShoot) disarm(null);
                updateChips();
            }
        });
        chips.addView(autoChip, chipParams());
        focusChip = chip("");
        focusChip.setContentDescription("Focus mode");
        focusChip.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                AutoSnapSettings.setValue(AutoSnapActivity.this, AutoSnapSettings.FOCUS, manualFocus ? 0 : 1);
                manualFocus = !manualFocus;
                if (manualFocus) setManualFocus(focusSlider.getProgress());
                resetDetector();
                updateChips();
                requestRepeatingUpdate();
            }
        });
        chips.addView(focusChip, chipParams());
        magnificationChip = chip("");
        magnificationChip.setContentDescription("Magnification");
        magnificationChip.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                AutoSnapSettings.next(AutoSnapActivity.this, AutoSnapSettings.MAGNIFICATION);
                magnification = AutoSnapSettings.value(AutoSnapActivity.this, AutoSnapSettings.MAGNIFICATION);
                updateSpan();
                resetDetector();
                updateChips();
            }
        });
        chips.addView(magnificationChip, chipParams());
        FrameLayout.LayoutParams chipsParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(36), Gravity.BOTTOM);
        chipsParams.bottomMargin = dp(132);
        root.addView(chips, chipsParams);

        shutter = new ShutterButton(this);
        shutter.setListener(new ShutterButton.Listener() {
            @Override
            public void onShutterDown() {
                onShutter();
            }

            @Override
            public void onShutterUp() {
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
                disarm(null);
                AutoSnapSettings.setFrontCamera(AutoSnapActivity.this, !AutoSnapSettings.frontCamera(AutoSnapActivity.this));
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

    private LinearLayout.LayoutParams chipParams() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT);
        params.leftMargin = dp(6);
        params.rightMargin = dp(6);
        return params;
    }

    private void updateChips() {
        autoChip.setText(autoShoot ? "AUTO SHOOT ON" : "AUTO SHOOT OFF");
        autoChip.setTextColor(autoShoot ? 0xFF000000 : 0xFFFFFFFF);
        autoChip.setBackgroundColor(autoShoot ? COLOR_ARMED : 0x33FFFFFF);
        focusChip.setVisibility(hasAutoFocus || minimumFocusDiopters > 0f ? View.VISIBLE : View.GONE);
        focusChip.setText(manualFocus ? "MANUAL FOCUS" : "AUTO FOCUS");
        magnificationChip.setText(magnification + "×");
        loupe.setLabel(magnification + "×");
        boolean showSlider = manualFocus && minimumFocusDiopters > 0f;
        focusRow.setVisibility(showSlider ? View.VISIBLE : View.GONE);
        if (!armed) status.setText(autoShoot ? "AUTOSNAP · press the shutter" : "AUTOSNAP");
    }

    private void loadSettings() {
        autoShoot = AutoSnapSettings.value(this, AutoSnapSettings.AUTO_SHOOT) == 1;
        manualFocus = AutoSnapSettings.value(this, AutoSnapSettings.FOCUS) == 1;
        magnification = AutoSnapSettings.value(this, AutoSnapSettings.MAGNIFICATION);
        sensitivity = AutoSnapSettings.value(this, AutoSnapSettings.SENSITIVITY);
        timeoutSeconds = AutoSnapSettings.value(this, AutoSnapSettings.TIMEOUT);
        quality = AutoSnapSettings.value(this, AutoSnapSettings.QUALITY);
        sound = AutoSnapSettings.value(this, AutoSnapSettings.SOUND) == 1;
        final int level = sensitivity;
        analysisHandler().post(new Runnable() {
            @Override
            public void run() {
                detector.setSensitivity(level);
            }
        });

        int size = dp(AutoSnapSettings.value(this, AutoSnapSettings.SIZE));
        if (size != loupeSize) {
            loupeSize = size;
            ViewGroup.LayoutParams params = loupe.getLayoutParams();
            params.width = size;
            params.height = size;
            loupe.setLayoutParams(params);
        }
        int position = AutoSnapSettings.manualFocus(this);
        focusSlider.setProgress(position);
        float x = AutoSnapSettings.centerX(this);
        float y = AutoSnapSettings.centerY(this);
        if (x >= 0f && y >= 0f) {
            centerU = x;
            centerV = y;
        }
        placeLoupe();
        updateSpan();
        updateChips();
    }

    // endregion

    // region Magnifier position

    private void moveLoupeTo(float u, float v) {
        centerU = clamp(u, 0f, 1f);
        centerV = clamp(v, 0f, 1f);
        placeLoupe();
        resetDetector();
        requestRepeatingUpdate();
    }

    /** Puts the magnifier view over its centre on the viewfinder. */
    private void placeLoupe() {
        final int width = preview.getLayoutParams().width;
        final int height = preview.getLayoutParams().height;
        final int top = ((FrameLayout.LayoutParams) preview.getLayoutParams()).topMargin;
        loupe.setX(centerU * width - loupeSize / 2f);
        loupe.setY(top + centerV * height - loupeSize / 2f);
    }

    /** After a drag: keeps the magnifier's centre on the viewfinder and records it. */
    private void syncCenterFromLoupe(boolean snapBack) {
        int width = preview.getLayoutParams().width;
        int height = preview.getLayoutParams().height;
        int top = ((FrameLayout.LayoutParams) preview.getLayoutParams()).topMargin;
        float u = (loupe.getX() + loupeSize / 2f) / width;
        float v = (loupe.getY() + loupeSize / 2f - top) / height;
        centerU = clamp(u, 0f, 1f);
        centerV = clamp(v, 0f, 1f);
        if (snapBack && (u != centerU || v != centerV)) placeLoupe();
        resetDetector();
        requestRepeatingUpdate();
    }

    private void updateSpan() {
        int width = preview.getLayoutParams().width;
        int height = preview.getLayoutParams().height;
        float span = (float) loupeSize / Math.max(1, magnification);
        spanU = span / width;
        spanV = span / height;
    }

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
        disarm(null);
        orientationListener.disable();
        closeCamera();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (shutterSound != null) shutterSound.release();
        if (cameraThread != null) cameraThread.quitSafely();
        if (analysisThread != null) analysisThread.quitSafely();
        super.onDestroy();
    }

    private Handler cameraHandler() {
        if (camera == null) {
            cameraThread = new HandlerThread("MorpheAutoSnapCamera");
            cameraThread.start();
            camera = new Handler(cameraThread.getLooper());
        }
        return camera;
    }

    private Handler analysisHandler() {
        if (analysis == null) {
            analysisThread = new HandlerThread("MorpheAutoSnapFocus");
            analysisThread.start();
            analysis = new Handler(analysisThread.getLooper());
        }
        return analysis;
    }

    // endregion

    // region Camera

    private void openCamera() {
        try {
            boolean wantFront = AutoSnapSettings.frontCamera(this);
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
            final String chosen = found;
            final CameraCharacteristics finalCharacteristics = characteristics;
            cameraHandler();
            analysisHandler();
            StreamConfigurationMap map = characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            final Size previewSize = pick(map.getOutputSizes(SurfaceHolder.class), 1440L * 1080L);
            final Size yuvSize = pick(map.getOutputSizes(ImageFormat.YUV_420_888), 1440L * 1080L);
            final Size jpegSize = pick(map.getOutputSizes(ImageFormat.JPEG), Long.MAX_VALUE);
            preview.getHolder().setFixedSize(previewSize.getWidth(), previewSize.getHeight());
            configureLens(finalCharacteristics);
            updateChips();
            camera.post(new Runnable() {
                @Override
                public void run() {
                    if (device != null) return;
                    try {
                        configureStreams(finalCharacteristics, yuvSize, jpegSize);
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

    private void configureLens(CameraCharacteristics characteristics) {
        Integer facing = characteristics.get(CameraCharacteristics.LENS_FACING);
        front = facing != null && facing == 0;
        Integer orientation = characteristics.get(CameraCharacteristics.SENSOR_ORIENTATION);
        sensorOrientation = orientation == null ? 90 : orientation;
        int[] afModes = characteristics.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES);
        boolean continuous = false;
        if (afModes != null) for (int mode : afModes) if (mode == AF_MODE_CONTINUOUS_PICTURE) continuous = true;
        hasAutoFocus = continuous;
        Float minimum = characteristics.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE);
        minimumFocusDiopters = minimum == null ? 0f : minimum;
        Integer regions = characteristics.get(CameraCharacteristics.CONTROL_MAX_REGIONS_AF);
        afRegions = regions != null && regions > 0;
        activeArray = characteristics.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE);
        fps = null;
        Range<Integer>[] ranges = characteristics.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES);
        if (ranges != null) {
            for (Range<Integer> range : ranges) {
                if (range.getUpper() > 30) continue;
                if (fps == null || range.getUpper() > fps.getUpper()
                        || (range.getUpper().equals(fps.getUpper()) && range.getLower() > fps.getLower())) {
                    fps = range;
                }
            }
        }
        if (manualFocus && minimumFocusDiopters <= 0f) manualFocus = false;
        if (manualFocus) setManualFocus(focusSlider.getProgress());
    }

    private void configureStreams(CameraCharacteristics characteristics, Size yuvSize, Size jpegSize) {
        if (jpegReader != null) jpegReader.close();
        if (yuvReader != null) yuvReader.close();
        jpegReader = ImageReader.newInstance(jpegSize.getWidth(), jpegSize.getHeight(), ImageFormat.JPEG, 3);
        jpegReader.setOnImageAvailableListener(jpegListener, camera);
        yuvReader = ImageReader.newInstance(yuvSize.getWidth(), yuvSize.getHeight(), ImageFormat.YUV_420_888, 3);
        yuvReader.setOnImageAvailableListener(yuvListener, analysis);
        Log.i(TAG, "photos " + jpegSize.getWidth() + "x" + jpegSize.getHeight() + ", focus frames "
                + yuvSize.getWidth() + "x" + yuvSize.getHeight() + ", autofocus " + hasAutoFocus
                + ", closest focus " + minimumFocusDiopters + " diopters");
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
            List<Surface> outputs = new ArrayList<>();
            outputs.add(preview.getHolder().getSurface());
            outputs.add(yuvReader.getSurface());
            outputs.add(jpegReader.getSurface());
            device.createCaptureSession(outputs, new CameraCaptureSession.StateCallback() {
                @Override
                public void onConfigured(CameraCaptureSession configured) {
                    session = configured;
                    updateRepeating();
                }

                @Override
                public void onConfigureFailed(CameraCaptureSession failed) {
                    Log.w(TAG, "could not configure the session");
                    retryOpen();
                }
            }, camera);
        } catch (Throwable t) {
            Log.w(TAG, "could not start the session", t);
            retryOpen();
        }
    }

    /** Focus settings shared by the preview and the photo: where to focus, or the manual distance. */
    private void applyFocus(CaptureRequest.Builder builder) {
        if (manualFocus && minimumFocusDiopters > 0f) {
            builder.set(CaptureRequest.CONTROL_AF_MODE, AF_MODE_OFF);
            builder.set(CaptureRequest.LENS_FOCUS_DISTANCE, manualDiopters);
        } else if (hasAutoFocus) {
            builder.set(CaptureRequest.CONTROL_AF_MODE, AF_MODE_CONTINUOUS_PICTURE);
            MeteringRectangle region = focusRegion();
            if (region != null) builder.set(CaptureRequest.CONTROL_AF_REGIONS, new MeteringRectangle[]{region});
        }
        if (fps != null) builder.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, fps);
    }

    /** The focus area: a small square of the sensor under the magnifier's centre. */
    private MeteringRectangle focusRegion() {
        if (!afRegions || activeArray == null) return null;
        float[] st = displayToSensor(centerU, centerV);
        int width = activeArray.width();
        int height = activeArray.height();
        int half = Math.max(16, Math.round(Math.max(width, height) * 0.04f));
        int x = Math.round(st[0] * width);
        int y = Math.round(st[1] * height);
        int left = Math.max(0, Math.min(width - 2 * half, x - half));
        int top = Math.max(0, Math.min(height - 2 * half, y - half));
        return new MeteringRectangle(left, top, 2 * half, 2 * half, MeteringRectangle.METERING_WEIGHT_MAX);
    }

    private void updateRepeating() {
        try {
            if (session == null || device == null) return;
            CaptureRequest.Builder builder = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
            builder.addTarget(preview.getHolder().getSurface());
            builder.addTarget(yuvReader.getSurface());
            applyFocus(builder);
            session.setRepeatingRequest(builder.build(), resultCallback, camera);
            lastRequestUpdate = SystemClock.uptimeMillis();
        } catch (Throwable t) {
            Log.w(TAG, "could not start the preview", t);
        }
    }

    /** Updates the preview request soon (focus area or distance changed), at most every 120 ms. */
    private void requestRepeatingUpdate() {
        final Handler handler = camera;
        if (handler == null) return;
        handler.post(new Runnable() {
            @Override
            public void run() {
                if (requestUpdatePending) return;
                long wait = Math.max(0, lastRequestUpdate + REQUEST_THROTTLE_MS - SystemClock.uptimeMillis());
                requestUpdatePending = true;
                handler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        requestUpdatePending = false;
                        updateRepeating();
                    }
                }, wait);
            }
        });
    }

    /** Restarts autofocus at the magnifier. */
    private void refocus() {
        if (manualFocus || !hasAutoFocus) return;
        final Handler handler = camera;
        if (handler == null) return;
        handler.post(new Runnable() {
            @Override
            public void run() {
                try {
                    if (session == null || device == null) return;
                    CaptureRequest.Builder builder = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
                    builder.addTarget(preview.getHolder().getSurface());
                    applyFocus(builder);
                    builder.set(CaptureRequest.CONTROL_AF_TRIGGER, AF_TRIGGER_CANCEL);
                    session.capture(builder.build(), null, camera);
                    updateRepeating();
                } catch (Throwable t) {
                    Log.w(TAG, "could not refocus", t);
                }
            }
        });
        resetDetector();
    }

    private final CameraCaptureSession.CaptureCallback resultCallback = new CameraCaptureSession.CaptureCallback() {
        @Override
        public void onCaptureCompleted(CameraCaptureSession session, CaptureRequest request, TotalCaptureResult result) {
            Integer state = result.get(CaptureResult.CONTROL_AF_STATE);
            afState = state == null ? 0 : state;
        }
    };

    private void setManualFocus(int position) {
        // Linear in diopters: 0 = infinity, 1000 = the closest the lens focuses.
        manualDiopters = minimumFocusDiopters * position / 1000f;
        float diopters = manualDiopters;
        String text;
        if (diopters <= 0.01f) {
            text = "∞";
        } else {
            float meters = 1f / diopters;
            text = meters >= 1f ? String.format(Locale.US, "%.1f m", meters) : Math.round(meters * 100) + " cm";
        }
        focusDistance.setText(text);
        resetDetector();
        requestRepeatingUpdate();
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
                if (yuvReader != null) {
                    yuvReader.close();
                    yuvReader = null;
                }
            }
        });
    }

    // endregion

    // region Mapping between the viewfinder and the sensor

    /**
     * A point on the viewfinder (fractions of its width and height) to the same point on the sensor
     * and its frames (fractions of their width and height). The viewfinder shows the sensor turned by
     * its orientation, mirrored for the front camera.
     */
    private float[] displayToSensor(float u, float v) {
        if (front) u = 1f - u;
        switch (sensorOrientation) {
            case 90:
                return new float[]{v, 1f - u};
            case 180:
                return new float[]{1f - u, 1f - v};
            case 270:
                return new float[]{1f - v, u};
            default:
                return new float[]{u, v};
        }
    }

    // endregion

    // region Focus frames: the magnifier and auto shoot

    private final ImageReader.OnImageAvailableListener yuvListener = new ImageReader.OnImageAvailableListener() {
        @Override
        public void onImageAvailable(ImageReader reader) {
            Image image;
            try {
                image = reader.acquireLatestImage();
            } catch (Throwable t) {
                return;
            }
            if (image == null) return;
            try {
                analyse(image);
            } catch (Throwable t) {
                Log.w(TAG, "focus frame", t);
            } finally {
                image.close();
            }
        }
    };

    /** On the analysis thread: draws the magnifier, scores the sharpness and shoots when it is time. */
    private void analyse(Image image) {
        int width = image.getWidth();
        int height = image.getHeight();
        Image.Plane[] planes = image.getPlanes();
        ByteBuffer y = planes[0].getBuffer();
        int yRow = planes[0].getRowStride();
        int yPixel = planes[0].getPixelStride();

        float u0 = centerU;
        float v0 = centerV;
        float du = spanU;
        float dv = spanV;

        // The magnified area on the frame: the box around the corners of the area on the viewfinder.
        float minS = 1f;
        float minT = 1f;
        float maxS = 0f;
        float maxT = 0f;
        for (int corner = 0; corner < 4; corner++) {
            float u = u0 + ((corner & 1) == 0 ? -du : du) / 2f;
            float v = v0 + ((corner & 2) == 0 ? -dv : dv) / 2f;
            float[] st = displayToSensor(u, v);
            minS = Math.min(minS, st[0]);
            maxS = Math.max(maxS, st[0]);
            minT = Math.min(minT, st[1]);
            maxT = Math.max(maxT, st[1]);
        }
        float score = FocusDetector.sharpness(y, yRow, yPixel, width, height,
                Math.round(minS * width), Math.round(minT * height), Math.round(maxS * width), Math.round(maxT * height));

        if (!loupeFramePending) renderLoupe(image, planes, u0, v0, du, dv, (maxS - minS) * width);

        boolean autoFocus = !manualFocus && hasAutoFocus;
        boolean shoot = detector.onFrame(score, autoFocus, afState);
        boolean inFocus = detector.inFocus();
        if (shoot && armed) {
            armed = false;
            main.post(new Runnable() {
                @Override
                public void run() {
                    takePhoto(true);
                }
            });
        } else if (armed && timeoutSeconds > 0 && SystemClock.uptimeMillis() - armedAt > timeoutSeconds * 1000L) {
            main.post(new Runnable() {
                @Override
                public void run() {
                    disarm("Stopped waiting for focus");
                }
            });
        }
        if (inFocus != lastInFocus) {
            lastInFocus = inFocus;
            final boolean focused = inFocus;
            main.post(new Runnable() {
                @Override
                public void run() {
                    loupe.setRingColor(focused ? COLOR_IN_FOCUS : armed ? COLOR_ARMED : COLOR_RING);
                }
            });
        }
    }

    /**
     * Copies the magnified area, upright as the viewfinder shows it, into a square of ARGB pixels and
     * hands it to the main thread. One frame pixel per magnifier pixel where the frame has the detail.
     */
    private void renderLoupe(Image image, Image.Plane[] planes, float u0, float v0, float du, float dv,
                             float framePixelsAcross) {
        int width = image.getWidth();
        int height = image.getHeight();
        ByteBuffer yBuffer = planes[0].getBuffer();
        ByteBuffer uBuffer = planes[1].getBuffer();
        ByteBuffer vBuffer = planes[2].getBuffer();
        int yRow = planes[0].getRowStride();
        int yPixel = planes[0].getPixelStride();
        int uvRow = planes[1].getRowStride();
        int uvPixel = planes[1].getPixelStride();
        int yLimit = yBuffer.limit();
        int uLimit = uBuffer.limit();
        int vLimit = vBuffer.limit();

        int n = Math.max(32, Math.min(320, Math.round(framePixelsAcross)));
        if (loupePixels == null || loupePixels.length < n * n) loupePixels = new int[n * n];
        int[] pixels = loupePixels;
        // The mapping is linear: frame position = origin + column * stepColumn + row * stepRow.
        float uStart = u0 - du / 2f + du * 0.5f / n;
        float vStart = v0 - dv / 2f + dv * 0.5f / n;
        float[] origin = displayToSensor(uStart, vStart);
        float[] nextColumn = displayToSensor(uStart + du / n, vStart);
        float[] nextRow = displayToSensor(uStart, vStart + dv / n);
        float xOrigin = origin[0] * width;
        float yOrigin = origin[1] * height;
        float xColumn = (nextColumn[0] - origin[0]) * width;
        float yColumn = (nextColumn[1] - origin[1]) * height;
        float xRow = (nextRow[0] - origin[0]) * width;
        float yRow2 = (nextRow[1] - origin[1]) * height;
        for (int row = 0; row < n; row++) {
            float xLine = xOrigin + row * xRow;
            float yLine = yOrigin + row * yRow2;
            for (int column = 0; column < n; column++) {
                int x = (int) (xLine + column * xColumn);
                int yy = (int) (yLine + column * yColumn);
                if (x < 0 || yy < 0 || x >= width || yy >= height) {
                    pixels[row * n + column] = 0xFF000000;
                    continue;
                }
                int yIndex = yy * yRow + x * yPixel;
                int uvIndex = (yy / 2) * uvRow + (x / 2) * uvPixel;
                if (yIndex >= yLimit || uvIndex >= uLimit || uvIndex >= vLimit) {
                    pixels[row * n + column] = 0xFF000000;
                    continue;
                }
                int luma = yBuffer.get(yIndex) & 0xFF;
                int cb = (uBuffer.get(uvIndex) & 0xFF) - 128;
                int cr = (vBuffer.get(uvIndex) & 0xFF) - 128;
                // Full range BT.601, as camera YUV frames use.
                int r = luma + ((91881 * cr) >> 16);
                int g = luma - ((22554 * cb + 46802 * cr) >> 16);
                int b = luma + ((116130 * cb) >> 16);
                r = r < 0 ? 0 : (r > 255 ? 255 : r);
                g = g < 0 ? 0 : (g > 255 ? 255 : g);
                b = b < 0 ? 0 : (b > 255 ? 255 : b);
                pixels[row * n + column] = 0xFF000000 | (r << 16) | (g << 8) | b;
            }
        }
        loupePixelSize = n;
        loupeFramePending = true;
        main.post(showLoupeFrame);
    }

    private final Runnable showLoupeFrame = new Runnable() {
        @Override
        public void run() {
            try {
                int n = loupePixelSize;
                if (loupeBitmap == null || loupeBitmap.getWidth() != n) {
                    loupeBitmap = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888);
                }
                loupeBitmap.setPixels(loupePixels, 0, n, 0, 0, n, n);
                loupe.setFrame(loupeBitmap);
                loupe.setStatus(null);
            } catch (Throwable t) {
                Log.w(TAG, "magnifier frame", t);
            } finally {
                loupeFramePending = false;
            }
        }
    };

    private void resetDetector() {
        Handler handler = analysis;
        if (handler == null) return;
        handler.post(new Runnable() {
            @Override
            public void run() {
                detector.reset();
            }
        });
    }

    // endregion

    // region Shutter

    private void onShutter() {
        if (!autoShoot) {
            takePhoto(false);
            return;
        }
        if (armed) {
            disarm("Stopped waiting");
            return;
        }
        armed = true;
        shutter.setShooting(true);
        loupe.setRingColor(COLOR_ARMED);
        status.setText("Waiting for perfect focus…");
        analysisHandler().post(new Runnable() {
            @Override
            public void run() {
                armedAt = SystemClock.uptimeMillis();
                detector.arm();
            }
        });
    }

    /** Stops waiting for focus; shows [message] if not null. */
    private void disarm(final String message) {
        final boolean wasArmed = armed;
        armed = false;
        Handler handler = analysis;
        if (handler != null) {
            handler.post(new Runnable() {
                @Override
                public void run() {
                    detector.disarm();
                }
            });
        }
        if (shutter != null) shutter.setShooting(false);
        if (loupe != null) loupe.setRingColor(lastInFocus ? COLOR_IN_FOCUS : COLOR_RING);
        if (status != null) {
            if (message != null && wasArmed) status.setText(message);
            else if (wasArmed || message == null) updateChips();
        }
    }

    private int jpegOrientation() {
        int deviceDegrees = deviceOrientation;
        return front ? (sensorOrientation - deviceDegrees + 360) % 360 : (sensorOrientation + deviceDegrees) % 360;
    }

    /** Takes the photo now. [auto]: taken by auto shoot. */
    private void takePhoto(final boolean auto) {
        armed = false;
        shutter.setShooting(false);
        status.setText(auto ? "Snapped in focus" : "Photo taken");
        loupe.setRingColor(COLOR_RING);
        root.performHapticFeedback(HapticFeedbackConstants.CONFIRM);
        if (sound) {
            try {
                if (shutterSound != null) shutterSound.play(MediaActionSound.SHUTTER_CLICK);
            } catch (Throwable ignored) {
            }
        }
        flash.setVisibility(View.VISIBLE);
        flash.setAlpha(0.7f);
        flash.bringToFront();
        loupe.bringToFront();
        main.postDelayed(new Runnable() {
            @Override
            public void run() {
                flash.setAlpha(0f);
                flash.setVisibility(View.GONE);
            }
        }, 90);
        final int orientation = jpegOrientation();
        final int jpegQuality = quality;
        cameraHandler().post(new Runnable() {
            @Override
            public void run() {
                try {
                    if (session == null || device == null || jpegReader == null) return;
                    CaptureRequest.Builder builder = device.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE);
                    builder.addTarget(preview.getHolder().getSurface());
                    builder.addTarget(jpegReader.getSurface());
                    applyFocus(builder);
                    builder.set(CaptureRequest.JPEG_QUALITY, (byte) jpegQuality);
                    builder.set(CaptureRequest.JPEG_ORIENTATION, orientation);
                    session.capture(builder.build(), null, camera);
                } catch (Throwable t) {
                    Log.w(TAG, "could not take the photo", t);
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            status.setText("Could not take the photo");
                        }
                    });
                }
            }
        });
    }

    private final ImageReader.OnImageAvailableListener jpegListener = new ImageReader.OnImageAvailableListener() {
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
                ByteBuffer buffer = image.getPlanes()[0].getBuffer();
                byte[] jpeg = new byte[buffer.remaining()];
                buffer.get(jpeg);
                String time = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
                final BurstWriter writer = new BurstWriter(getContentResolver(), "DCIM/Camera", "AUTOSNAP_" + time);
                writer.add(jpeg, 1, System.currentTimeMillis());
                writer.finish();
                new Thread(new Runnable() {
                    @Override
                    public void run() {
                        writer.awaitFinished(30_000);
                        final boolean saved = writer.saved() > 0;
                        main.post(new Runnable() {
                            @Override
                            public void run() {
                                if (!saved) {
                                    Toast.makeText(AutoSnapActivity.this, "Could not save the photo", Toast.LENGTH_SHORT).show();
                                } else if (!armed) {
                                    status.setText("Saved · " + (autoShoot ? "press the shutter again" : "AUTOSNAP"));
                                }
                            }
                        });
                    }
                }, "MorpheAutoSnapSave").start();
            } catch (Throwable t) {
                Log.w(TAG, "photo", t);
            } finally {
                image.close();
            }
        }
    };

    // endregion

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    private static int platformStyle(String name) {
        try {
            return Class.forName("android.R$style").getField(name).getInt(null);
        } catch (Throwable t) {
            return 0;
        }
    }
}
