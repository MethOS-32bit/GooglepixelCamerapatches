package app.methos.pixelcamera.extension.magnifier;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.graphics.Bitmap;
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
import android.widget.FrameLayout;

/**
 * Focus magnifier: a round loupe over the viewfinder that shows the area under its centre
 * magnified 2× to 10×, to check focus. It starts in the middle of the viewfinder; drag it anywhere,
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
                    if (isCameraActivity(activity) && MagnifierSettings.isEnabled()) {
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
        private SurfaceView viewfinder;
        private boolean running;
        private boolean copying;
        /** Two frames: one is drawn while PixelCopy fills the other. */
        private Bitmap front;
        private Bitmap back;
        private final Rect sourceRect = new Rect();
        private final int[] location = new int[2];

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
            if (!attach()) return;
            view.setLabel(MagnifierSettings.magnificationLabel());
            running = true;
            main.removeCallbacks(tick);
            main.post(tick);
        }

        void pause() {
            running = false;
            main.removeCallbacks(tick);
        }

        void remove() {
            pause();
            if (view != null && view.getParent() instanceof ViewGroup) {
                ((ViewGroup) view.getParent()).removeView(view);
            }
            view = null;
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
            if (!running || view == null) return;
            if (copying) return;
            try {
                if (viewfinder == null || !viewfinder.isAttachedToWindow()) {
                    viewfinder = findViewfinder();
                    if (viewfinder == null) {
                        view.setVisibility(View.INVISIBLE);
                        main.postDelayed(tick, FIND_RETRY_MS);
                        return;
                    }
                }
                if (!viewfinder.isShown() || viewfinder.getWidth() == 0) {
                    view.setVisibility(View.INVISIBLE);
                    main.postDelayed(tick, FIND_RETRY_MS);
                    return;
                }
                if (view.getVisibility() != View.VISIBLE) {
                    view.setVisibility(View.VISIBLE);
                    view.bringToFront();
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
                                if (copyResult == PixelCopy.SUCCESS && view != null) {
                                    back = front;
                                    front = target;
                                    view.setFrame(front);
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

        /** The viewfinder: the largest visible SurfaceView of the app's own. */
        private SurfaceView findViewfinder() {
            View content = activity.findViewById(ANDROID_CONTENT_ID);
            if (content == null) return null;
            return largestSurface(content.getRootView(), null);
        }

        private SurfaceView largestSurface(View view, SurfaceView best) {
            if (view instanceof SurfaceView && view.isShown() && !view.getClass().getName().startsWith("app.methos.")) {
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
