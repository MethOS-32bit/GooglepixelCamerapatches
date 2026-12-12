package app.methos.pixelcamera.extension.magnifier;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.ColorSpace;
import android.graphics.Matrix;
import android.hardware.HardwareBuffer;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.MotionEvent;
import android.view.PixelCopy;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.content.Intent;
import android.widget.FrameLayout;

import app.methos.pixelcamera.extension.quickaccess.IconDrawable;

/**
 * Focus magnifier: a round loupe over the viewfinder that shows the area under its centre
 * magnified 2× to 10×, to check focus. It is turned on and off in Settings > General and with a
 * button at the top right of the viewfinder (long-press the button for the magnifier settings). It starts in the middle of the viewfinder; drag it anywhere,
 * and it stays there. Tapping it focuses the camera at its centre (the tap goes to the viewfinder,
 * as if the loupe were not there).
 *
 * The magnified image is copied from the viewfinder's SurfaceView with PixelCopy, which reads the
 * preview frame itself (not the screen), only the small area under the loupe, about 30 times a
 * second. It magnifies the live preview, so at high magnification it shows the preview's own
 * pixels: enough to see whether the subject is sharp, not the full photo resolution.
 */
public final class FocusMagnifier {
    private static final String TAG = "MorpheMagnifier";
    private static final int ANDROID_CONTENT_ID = 0x01020002; // android.R.id.content
    private static final long FRAME_INTERVAL_MS = 33;
    private static final long FIND_RETRY_MS = 500;
    /** Viewfinder frames from the app's buffer flinger newer than this are used instead of PixelCopy. */
    private static final long FRAME_FRESH_MS = 600;
    private static final long FRAME_MIN_INTERVAL_MS = 20;
    private static final int BUTTON_SIZE_DP = 40;
    private static final int BUTTON_MARGIN_DP = 14;
    private static final int BUTTON_ON_COLOR = 0xE61A73E8;
    private static final int BUTTON_OFF_COLOR = 0x80000000;
    // Material Symbols "search" (a magnifying glass), 24x24 viewport.
    private static final String ICON_MAGNIFIER =
            "M15.5 14h-.79l-.28-.27C15.41 12.59 16 11.11 16 9.5 16 5.91 13.09 3 9.5 3S3 5.91 3 9.5 5.91 16 9.5 16" +
                    "c1.61 0 3.09-.59 4.23-1.57l.27.28v.79l5 4.99L20.49 19l-4.99-5zm-6 0C7.01 14 5 11.99 5 9.5" +
                    "S7.01 5 9.5 5 14 7.01 14 9.5 11.99 14 9.5 14z";

    private static Handler main;
    private static Session session;

    private FocusMagnifier() {
    }

    /** Called once when the app starts (from MagnifierStartup). */
    static void start(Context context) {
        main = new Handler(Looper.getMainLooper());
        if (!(context instanceof Application)) return;
        ((Application) context).registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override
            public void onActivityResumed(Activity activity) {
                try {
                    if (isCameraActivity(activity)) {
                        if (session != null && session.activity != activity) stop();
                        if (session == null) session = new Session(activity);
                        session.resume();
                    } else if (session != null && session.activity == activity) {
                        stop();
                    }
                } catch (Throwable t) {
                    Log.w(TAG, "Could not start the magnifier", t);
                }
            }

            @Override
            public void onActivityPaused(Activity activity) {
                if (session != null && session.activity == activity) session.pause();
            }

            @Override
            public void onActivityDestroyed(Activity activity) {
                if (session != null && session.activity == activity) stop();
            }

            @Override
            public void onActivityCreated(Activity activity, Bundle savedInstanceState) {
            }

            @Override
            public void onActivityStarted(Activity activity) {
            }

            @Override
            public void onActivityStopped(Activity activity) {
            }

            @Override
            public void onActivitySaveInstanceState(Activity activity, Bundle outState) {
            }
        });
    }

    // region Viewfinder frames from the app

    /** One preview frame as Pixel Camera showed it: the buffer, the part of it shown, and where. */
    static final class ViewfinderFrame {
        final Bitmap bitmap;
        final int bufferWidth;
        final int bufferHeight;
        final Rect crop;
        final Rect destination;
        final int transform;
        final long time;

        ViewfinderFrame(Bitmap bitmap, int bufferWidth, int bufferHeight, Rect crop, Rect destination, int transform,
                        long time) {
            this.bitmap = bitmap;
            this.bufferWidth = bufferWidth;
            this.bufferHeight = bufferHeight;
            this.crop = crop;
            this.destination = destination;
            this.transform = transform;
            this.time = time;
        }
    }

    /** True while a magnifier is showing, so frames are only kept then. */
    private static volatile boolean wantFrames;
    private static volatile ViewfinderFrame latestFrame;
    private static volatile String frameError;
    private static boolean loggedFrame;

    /**
     * Called by the patched app for each viewfinder frame, on its viewfinder thread, before it shows the
     * frame (SurfaceControlBufferFlinger). Wraps the buffer as a hardware bitmap: no copy, the bitmap
     * shares the buffer.
     */
    public static void onViewfinderBuffer(HardwareBuffer buffer, Rect crop, Rect destination, int transform,
                                          int dataspace) {
        if (!wantFrames || buffer == null) return;
        try {
            long now = SystemClock.uptimeMillis();
            ViewfinderFrame last = latestFrame;
            if (last != null && now - last.time < FRAME_MIN_INTERVAL_MS) return;
            if (buffer.isClosed()) return;
            Bitmap bitmap = null;
            if (dataspace != 0) {
                try {
                    ColorSpace colorSpace = ColorSpace.getFromDataSpace(dataspace);
                    if (colorSpace != null) bitmap = Bitmap.wrapHardwareBuffer(buffer, colorSpace);
                } catch (Throwable ignored) {
                    // Not a colour space Bitmap supports: use sRGB below.
                }
            }
            if (bitmap == null) bitmap = Bitmap.wrapHardwareBuffer(buffer, null);
            if (bitmap == null) {
                frameError = "format " + buffer.getFormat();
                return;
            }
            int width = buffer.getWidth();
            int height = buffer.getHeight();
            Rect cropCopy = crop == null || crop.isEmpty() ? new Rect(0, 0, width, height)
                    : new Rect(crop.left, crop.top, crop.right, crop.bottom);
            Rect destinationCopy = destination == null || destination.isEmpty() ? null
                    : new Rect(destination.left, destination.top, destination.right, destination.bottom);
            if (!loggedFrame) {
                loggedFrame = true;
                Log.i(TAG, "Viewfinder frame " + width + "x" + height + " format " + buffer.getFormat()
                        + " crop " + cropCopy.left + "," + cropCopy.top + "," + cropCopy.right + "," + cropCopy.bottom
                        + " destination " + (destinationCopy == null ? "none" : destinationCopy.left + "," + destinationCopy.top
                        + "," + destinationCopy.right + "," + destinationCopy.bottom)
                        + " transform " + transform + " dataspace " + dataspace);
            }
            latestFrame = new ViewfinderFrame(bitmap, width, height, cropCopy, destinationCopy, transform & 7, now);
            frameError = null;
        } catch (Throwable t) {
            frameError = t.getClass().getSimpleName();
        }
    }

    // endregion

    private static void stop() {
        if (session != null) session.remove();
        session = null;
    }

    /** Pixel Camera's own camera screens (CameraActivity, SecureCameraActivity). */
    private static boolean isCameraActivity(Activity activity) {
        String name = activity.getClass().getName();
        return name.startsWith("com.google.android.apps.camera.") && name.endsWith("CameraActivity");
    }

    /** The magnifier on one camera activity. */
    private static final class Session implements MagnifierView.Listener {
        final Activity activity;
        private MagnifierView view;
        private View button;
        private IconDrawable buttonIcon;
        private int buttonX = Integer.MIN_VALUE;
        private int buttonY = Integer.MIN_VALUE;
        private SurfaceView viewfinder;
        private boolean running;
        private boolean copying;
        /** Two frames: one is drawn while PixelCopy fills the other. */
        private Bitmap front;
        private Bitmap back;
        private final Rect sourceRect = new Rect();
        private final int[] location = new int[2];
        /** Surfaces that gave only empty (fully transparent) frames: overlays, not the viewfinder. */
        private final Matrix frameMatrix = new Matrix();
        private final float[] matrixSource = new float[6];
        private final float[] matrixTarget = new float[6];
        private final java.util.WeakHashMap<SurfaceView, Boolean> rejected = new java.util.WeakHashMap<>();
        private int emptyFrames;
        private int failedCopies;

        private final Runnable tick = new Runnable() {
            @Override
            public void run() {
                copyNextFrame();
            }
        };

        Session(Activity activity) {
            this.activity = activity;
        }

        void resume() {
            rejected.clear();
            emptyFrames = 0;
            failedCopies = 0;
            attachButton();
            if (MagnifierSettings.isEnabled()) {
                if (attach()) view.setLabel(MagnifierSettings.magnificationLabel());
            } else {
                removeLoupe();
            }
            running = true;
            main.removeCallbacks(tick);
            main.post(tick);
        }

        /** The viewfinder button: turns the magnifier on and off. */
        private void toggle() {
            boolean on = !MagnifierSettings.isEnabled();
            MagnifierSettings.setEnabled(on);
            if (on) {
                if (attach()) view.setLabel(MagnifierSettings.magnificationLabel());
            } else {
                removeLoupe();
            }
            updateButton();
            main.removeCallbacks(tick);
            main.post(tick);
        }

        private void removeLoupe() {
            wantFrames = false;
            latestFrame = null;
            if (view != null && view.getParent() instanceof ViewGroup) {
                ((ViewGroup) view.getParent()).removeView(view);
            }
            view = null;
        }

        private void attachButton() {
            View content = activity.findViewById(ANDROID_CONTENT_ID);
            if (!(content instanceof FrameLayout)) return;
            if (!MagnifierSettings.showButton()) {
                if (button != null && button.getParent() instanceof ViewGroup) {
                    ((ViewGroup) button.getParent()).removeView(button);
                }
                button = null;
                return;
            }
            if (button != null && button.getParent() == content) {
                updateButton();
                return;
            }
            int size = Math.round(BUTTON_SIZE_DP * activity.getResources().getDisplayMetrics().density);
            buttonIcon = new IconDrawable(ICON_MAGNIFIER);
            button = new View(activity);
            button.setBackground(buttonIcon);
            button.setElevation(10f);
            button.setVisibility(View.INVISIBLE);
            button.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    toggle();
                    v.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM);
                }
            });
            button.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    try {
                        activity.startActivity(new Intent(activity, MagnifierSettingsActivity.class));
                    } catch (Throwable t) {
                        Log.w(TAG, "Could not open the magnifier settings", t);
                    }
                    return true;
                }
            });
            buttonX = Integer.MIN_VALUE;
            buttonY = Integer.MIN_VALUE;
            ((FrameLayout) content).addView(button, new FrameLayout.LayoutParams(size, size));
            updateButton();
        }

        private void updateButton() {
            if (button == null) return;
            boolean on = MagnifierSettings.isEnabled();
            buttonIcon.setBackgroundColor(on ? BUTTON_ON_COLOR : BUTTON_OFF_COLOR);
            button.setContentDescription(on ? "Turn off focus magnifier" : "Turn on focus magnifier");
        }

        /** Keeps the button at the top right corner of the viewfinder, shown only with the viewfinder. */
        private void placeButton(SurfaceView finder) {
            if (button == null) return;
            if (finder == null || !finder.isShown() || finder.getWidth() == 0) {
                button.setVisibility(View.INVISIBLE);
                return;
            }
            View content = activity.findViewById(ANDROID_CONTENT_ID);
            if (content == null) return;
            float density = activity.getResources().getDisplayMetrics().density;
            int size = Math.round(BUTTON_SIZE_DP * density);
            int margin = Math.round(BUTTON_MARGIN_DP * density);
            int[] finderLocation = new int[2];
            int[] contentLocation = new int[2];
            finder.getLocationInWindow(finderLocation);
            content.getLocationInWindow(contentLocation);
            int x = finderLocation[0] - contentLocation[0] + finder.getWidth() - margin - size;
            int y = finderLocation[1] - contentLocation[1] + margin;
            if (x != buttonX || y != buttonY) {
                buttonX = x;
                buttonY = y;
                button.setX(x);
                button.setY(y);
            }
            if (button.getVisibility() != View.VISIBLE) {
                button.setVisibility(View.VISIBLE);
                button.bringToFront();
            }
        }

        void pause() {
            wantFrames = false;
            latestFrame = null;
            running = false;
            main.removeCallbacks(tick);
        }

        void remove() {
            pause();
            removeLoupe();
            if (button != null && button.getParent() instanceof ViewGroup) {
                ((ViewGroup) button.getParent()).removeView(button);
            }
            button = null;
            viewfinder = null;
        }

        /** Adds the magnifier above the viewfinder. Returns false if there is no place for it. */
        private boolean attach() {
            View content = activity.findViewById(ANDROID_CONTENT_ID);
            if (!(content instanceof FrameLayout)) return false;
            int size = Math.round(MagnifierSettings.sizeDp() * activity.getResources().getDisplayMetrics().density);

            if (view != null && view.getParent() == content && view.getLayoutParams().width == size) {
                view.bringToFront();
                return true;
            }
            if (view != null && view.getParent() instanceof ViewGroup) {
                ((ViewGroup) view.getParent()).removeView(view);
            }
            view = new MagnifierView(activity, this);
            ((FrameLayout) content).addView(view, new FrameLayout.LayoutParams(size, size));
            view.setVisibility(View.INVISIBLE);
            placeAtSavedCenter();
            return true;
        }

        /** Puts the magnifier where it was left, or in the middle of the viewfinder, once laid out. */
        private void placeAtSavedCenter() {
            final View content = activity.findViewById(ANDROID_CONTENT_ID);
            if (view == null || content == null) return;
            if (content.getWidth() == 0) {
                main.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        placeAtSavedCenter();
                    }
                }, 50);
                return;
            }
            int size = view.getLayoutParams().width;
            float fx = MagnifierSettings.centerX();
            float fy = MagnifierSettings.centerY();
            float cx;
            float cy;
            if (fx >= 0 && fy >= 0) {
                cx = fx * content.getWidth();
                cy = fy * content.getHeight();
            } else {
                // The middle of the viewfinder if it is known, else the middle of the screen.
                SurfaceView finder = findViewfinder();
                if (finder != null && finder.getWidth() > 0) {
                    int[] finderLocation = new int[2];
                    int[] contentLocation = new int[2];
                    finder.getLocationInWindow(finderLocation);
                    content.getLocationInWindow(contentLocation);
                    cx = finderLocation[0] - contentLocation[0] + finder.getWidth() / 2f;
                    cy = finderLocation[1] - contentLocation[1] + finder.getHeight() / 2f;
                } else {
                    cx = content.getWidth() / 2f;
                    cy = content.getHeight() / 2f;
                }
            }
            view.setX(clamp(cx - size / 2f, -size / 2f, content.getWidth() - size / 2f));
            view.setY(clamp(cy - size / 2f, -size / 2f, content.getHeight() - size / 2f));
        }

        // region Frames

        private void copyNextFrame() {
            if (!running || copying) return;
            try {
                if (viewfinder == null || !viewfinder.isAttachedToWindow()) viewfinder = findViewfinder();
                placeButton(viewfinder);
                boolean finderShown = viewfinder != null && viewfinder.isShown() && viewfinder.getWidth() > 0;
                if (view == null) {
                    // Magnifier off: only keep the button in place.
                    main.postDelayed(tick, FIND_RETRY_MS);
                    return;
                }
                if (!finderShown) {
                    view.setVisibility(View.INVISIBLE);
                    main.postDelayed(tick, FIND_RETRY_MS);
                    return;
                }
                if (view.getVisibility() != View.VISIBLE) {
                    view.setVisibility(View.VISIBLE);
                    view.bringToFront();
                }
                wantFrames = true;
                ViewfinderFrame appFrame = latestFrame;
                if (appFrame != null && SystemClock.uptimeMillis() - appFrame.time < FRAME_FRESH_MS) {
                    if (computeFrameMatrix(appFrame, frameMatrix)) {
                        view.setHardwareFrame(appFrame.bitmap, frameMatrix);
                        view.setStatus(null);
                    } else {
                        view.setHardwareFrame(null, null);
                    }
                    main.postDelayed(tick, FRAME_INTERVAL_MS);
                    return;
                }
                if (!computeSourceRect()) {
                    view.setFrame(null);
                    main.postDelayed(tick, FRAME_INTERVAL_MS);
                    return;
                }

                int width = sourceRect.width();
                int height = sourceRect.height();
                if (back == null || back.getWidth() != width || back.getHeight() != height) {
                    back = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
                }
                final Bitmap target = back;
                copying = true;
                PixelCopy.request(viewfinder, new Rect(sourceRect.left, sourceRect.top, sourceRect.right, sourceRect.bottom),
                        target, new PixelCopy.OnPixelCopyFinishedListener() {
                            @Override
                            public void onPixelCopyFinished(int copyResult) {
                                copying = false;
                                if (view == null) return;
                                if (latestFrame != null
                                        && SystemClock.uptimeMillis() - latestFrame.time < FRAME_FRESH_MS) {
                                    // The app's own frames took over while this copy ran.
                                    if (running) main.postDelayed(tick, FRAME_INTERVAL_MS);
                                    return;
                                }
                                if (copyResult == PixelCopy.SUCCESS && isEmpty(target)) {
                                    // A transparent overlay surface, not the camera preview: try another.
                                    if (++emptyFrames >= 3) rejectViewfinder();
                                } else if (copyResult == PixelCopy.SUCCESS) {
                                    emptyFrames = 0;
                                    failedCopies = 0;
                                    back = front;
                                    front = target;
                                    view.setFrame(front);
                                    view.setStatus(null);
                                } else {
                                    Log.w(TAG, "PixelCopy failed: " + copyResult);
                                    if (++failedCopies >= 10) {
                                        view.setFrame(null);
                                        String error = frameError;
                                        view.setStatus("Can't read the preview (" + copyResult
                                                + (error != null ? ", " + error : "") + ")");
                                    }
                                }
                                if (running) main.postDelayed(tick, copyResult == PixelCopy.SUCCESS ? FRAME_INTERVAL_MS : FIND_RETRY_MS);
                            }
                        }, main);
            } catch (Throwable t) {
                copying = false;
                Log.w(TAG, "Could not copy the viewfinder", t);
                if (running) main.postDelayed(tick, FIND_RETRY_MS);
            }
        }

        /**
         * The area of the viewfinder frame under the magnifier: a square [magnifier size / magnification]
         * wide on screen, centred on the magnifier, in the frame's own pixels. Returns false when the
         * magnifier's centre is off the viewfinder.
         */
        private boolean computeSourceRect() {
            int size = view.getWidth();
            if (size == 0) return false;
            view.getLocationInWindow(location);
            float centerX = location[0] + size / 2f;
            float centerY = location[1] + size / 2f;
            viewfinder.getLocationInWindow(location);
            float x = centerX - location[0];
            float y = centerY - location[1];
            int viewWidth = viewfinder.getWidth();
            int viewHeight = viewfinder.getHeight();
            if (x < 0 || y < 0 || x > viewWidth || y > viewHeight) return false;

            // The frame's size, turned to match the view (the camera's buffer may be landscape).
            Rect frame = viewfinder.getHolder().getSurfaceFrame();
            float frameWidth = frame == null ? 0 : frame.width();
            float frameHeight = frame == null ? 0 : frame.height();
            if (frameWidth <= 0 || frameHeight <= 0) {
                frameWidth = viewWidth;
                frameHeight = viewHeight;
            }
            if ((frameWidth > frameHeight) != (viewWidth > viewHeight)) {
                float swap = frameWidth;
                frameWidth = frameHeight;
                frameHeight = swap;
            }
            float scaleX = frameWidth / viewWidth;
            float scaleY = frameHeight / viewHeight;

            float span = (float) size / MagnifierSettings.magnification();
            int width = Math.max(2, Math.round(span * scaleX));
            int height = Math.max(2, Math.round(span * scaleY));
            width = Math.min(width, (int) frameWidth);
            height = Math.min(height, (int) frameHeight);
            int left = Math.round(x * scaleX - width / 2f);
            int top = Math.round(y * scaleY - height / 2f);
            left = (int) clamp(left, 0, frameWidth - width);
            top = (int) clamp(top, 0, frameHeight - height);
            sourceRect.set(left, top, left + width, top + height);
            return true;
        }

        /**
         * The matrix that draws the app's viewfinder frame into the magnifier: buffer pixels -> the
         * part shown (crop) -> its rotation/flip -> where it is shown on the viewfinder surface ->
         * viewfinder view pixels -> magnified around the magnifier's centre. Returns false when the
         * magnifier's centre is off the viewfinder.
         */
        private boolean computeFrameMatrix(ViewfinderFrame frame, Matrix out) {
            int size = view.getWidth();
            if (size == 0) return false;
            view.getLocationInWindow(location);
            float centerX = location[0] + size / 2f;
            float centerY = location[1] + size / 2f;
            viewfinder.getLocationInWindow(location);
            centerX -= location[0];
            centerY -= location[1];
            int viewWidth = viewfinder.getWidth();
            int viewHeight = viewfinder.getHeight();
            if (centerX < 0 || centerY < 0 || centerX > viewWidth || centerY > viewHeight) return false;

            // The viewfinder surface's own coordinates (its fixed size), stretched over the view.
            Rect surface = viewfinder.getHolder().getSurfaceFrame();
            float surfaceWidth = surface == null || surface.width() <= 0 ? viewWidth : surface.width();
            float surfaceHeight = surface == null || surface.height() <= 0 ? viewHeight : surface.height();
            Rect destination = frame.destination;
            float destinationLeft = 0;
            float destinationTop = 0;
            float destinationWidth = surfaceWidth;
            float destinationHeight = surfaceHeight;
            if (destination != null) {
                destinationLeft = destination.left;
                destinationTop = destination.top;
                destinationWidth = destination.width();
                destinationHeight = destination.height();
                // A destination beyond the surface's size but within the view's is in view pixels.
                if ((destination.right > surfaceWidth * 1.05f || destination.bottom > surfaceHeight * 1.05f)
                        && destination.right <= viewWidth * 1.05f && destination.bottom <= viewHeight * 1.05f) {
                    surfaceWidth = viewWidth;
                    surfaceHeight = viewHeight;
                }
            }
            float toViewX = viewWidth / surfaceWidth;
            float toViewY = viewHeight / surfaceHeight;

            float magnification = MagnifierSettings.magnification();
            float radius = size / 2f;
            Rect crop = frame.crop;
            float[] corners = {crop.left, crop.top, crop.right, crop.top, crop.left, crop.bottom};
            for (int i = 0; i < 3; i++) {
                float x = (corners[2 * i] - crop.left) / crop.width();
                float y = (corners[2 * i + 1] - crop.top) / crop.height();
                // Buffer transform: flips first, then a quarter turn clockwise.
                if ((frame.transform & 1) != 0) x = 1 - x;
                if ((frame.transform & 2) != 0) y = 1 - y;
                if ((frame.transform & 4) != 0) {
                    float turned = 1 - y;
                    y = x;
                    x = turned;
                }
                float viewX = (destinationLeft + x * destinationWidth) * toViewX;
                float viewY = (destinationTop + y * destinationHeight) * toViewY;
                matrixSource[2 * i] = corners[2 * i];
                matrixSource[2 * i + 1] = corners[2 * i + 1];
                matrixTarget[2 * i] = (viewX - centerX) * magnification + radius;
                matrixTarget[2 * i + 1] = (viewY - centerY) * magnification + radius;
            }
            return out.setPolyToPoly(matrixSource, 0, matrixTarget, 0, 3);
        }

        /** True if the frame is fully transparent at its centre and four other points. */
        private boolean isEmpty(Bitmap frame) {
            int w = frame.getWidth();
            int h = frame.getHeight();
            int[][] points = {{w / 2, h / 2}, {w / 4, h / 4}, {3 * w / 4, h / 4}, {w / 4, 3 * h / 4}, {3 * w / 4, 3 * h / 4}};
            for (int[] point : points) {
                if ((frame.getPixel(point[0], point[1]) >>> 24) != 0) return false;
            }
            return true;
        }

        /** The current surface isn't the camera preview: never use it again here and look for another. */
        private void rejectViewfinder() {
            if (viewfinder != null) {
                Log.i(TAG, "Not the viewfinder: " + viewfinder.getClass().getName());
                rejected.put(viewfinder, Boolean.TRUE);
            }
            viewfinder = null;
            emptyFrames = 0;
            failedCopies = 0;
            front = null;
            if (view != null) {
                view.setFrame(null);
                if (findViewfinder() == null) view.setStatus("Can't read the preview");
            }
        }

        /**
         * The viewfinder: the largest visible SurfaceView of the app's own, leaving out the face box
         * overlay (also a SurfaceView, transparent and covering the screen) and any surface that gave
         * only empty frames.
         */
        private SurfaceView findViewfinder() {
            View content = activity.findViewById(ANDROID_CONTENT_ID);
            if (content == null) return null;
            return largestSurface(content.getRootView(), null);
        }

        private boolean isOverlay(View view) {
            for (Class<?> c = view.getClass(); c != null && c != SurfaceView.class; c = c.getSuperclass()) {
                String name = c.getName();
                if (name.startsWith("app.methos.") || name.contains("FaceView") || name.contains(".faceboxes.")) return true;
            }
            return false;
        }

        private SurfaceView largestSurface(View view, SurfaceView best) {
            if (view instanceof SurfaceView && view.isShown() && !rejected.containsKey(view) && !isOverlay(view)) {
                SurfaceView surface = (SurfaceView) view;
                long area = (long) surface.getWidth() * surface.getHeight();
                long bestArea = best == null ? 0 : (long) best.getWidth() * best.getHeight();
                if (area > bestArea) best = surface;
            }
            if (view instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) view;
                for (int i = 0; i < group.getChildCount(); i++) best = largestSurface(group.getChildAt(i), best);
            }
            return best;
        }

        // endregion

        // region Dragging and tapping

        @Override
        public void onMoved() {
            if (!copying) {
                main.removeCallbacks(tick);
                copyNextFrame();
            }
        }

        @Override
        public void onDragEnded() {
            View content = activity.findViewById(ANDROID_CONTENT_ID);
            if (view == null || content == null || content.getWidth() == 0) return;
            int size = view.getWidth();
            float cx = clamp(view.getX() + size / 2f, 0, content.getWidth());
            float cy = clamp(view.getY() + size / 2f, 0, content.getHeight());
            view.setX(cx - size / 2f);
            view.setY(cy - size / 2f);
            MagnifierSettings.setCenter(cx / content.getWidth(), cy / content.getHeight());
        }

        /** Sends a tap at the magnifier's centre to the viewfinder, which focuses there. */
        @Override
        public void onTapped() {
            if (view == null) return;
            view.getLocationInWindow(location);
            float x = location[0] + view.getWidth() / 2f;
            float y = location[1] + view.getHeight() / 2f;
            long now = SystemClock.uptimeMillis();
            MotionEvent down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, y, 0);
            MotionEvent up = MotionEvent.obtain(now, now + 40, MotionEvent.ACTION_UP, x, y, 0);
            view.passThrough = true;
            try {
                activity.dispatchTouchEvent(down);
                activity.dispatchTouchEvent(up);
            } catch (Throwable t) {
                Log.w(TAG, "Could not focus at the magnifier", t);
            } finally {
                view.passThrough = false;
                down.recycle();
                up.recycle();
            }
        }

        // endregion
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }
}
