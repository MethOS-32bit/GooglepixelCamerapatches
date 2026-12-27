package app.methos.youtube.extension.widget;

import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.graphics.Bitmap;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Log;

import java.lang.ref.WeakReference;

/**
 * State of the YouTube player widget. The patch calls the on* hooks right after YouTube's own calls
 * to MediaSession.setMetadata, setPlaybackState and release (the session behind its media
 * notification). Nothing here polls or runs in the background: the widget is redrawn only when the
 * video, the play state or the available controls change, at most once per {@link #DEBOUNCE_MS}.
 */
public final class PlayerWidget {
    private static final String TAG = "MorpheYouTubeWidget";
    private static final long DEBOUNCE_MS = 400;
    /** Longest side of the thumbnail sent to the launcher (keeps the update small). */
    private static final int ART_SIZE = 240;

    static volatile WeakReference<MediaSession> session = new WeakReference<MediaSession>(null);
    static volatile String title;
    static volatile String channel;
    static volatile Bitmap art;
    static volatile boolean playing;
    static volatile boolean canSkipNext;
    static volatile boolean canSkipPrevious;

    private static Context appContext;
    private static Handler main;
    private static boolean scheduled;
    private static String lastRendered;

    private PlayerWidget() {
    }

    // region Hooks

    public static void onMetadata(MediaSession mediaSession, MediaMetadata metadata) {
        try {
            remember(mediaSession);
            if (metadata == null) return;
            String newTitle = text(metadata, MediaMetadata.METADATA_KEY_TITLE, MediaMetadata.METADATA_KEY_DISPLAY_TITLE);
            String newChannel = text(metadata, MediaMetadata.METADATA_KEY_ARTIST, MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE);
            Bitmap newArt = metadata.getBitmap(MediaMetadata.METADATA_KEY_ART);
            if (newArt == null) newArt = metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
            if (newArt == null) newArt = metadata.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
            boolean changed = !TextUtils.equals(newTitle, title) || !TextUtils.equals(newChannel, channel);
            if (newArt != null && (changed || art == null)) art = scaled(newArt);
            else if (changed) art = null;
            title = newTitle;
            channel = newChannel;
            schedule();
        } catch (Throwable t) {
            Log.w(TAG, "metadata", t);
        }
    }

    public static void onPlaybackState(MediaSession mediaSession, PlaybackState state) {
        try {
            remember(mediaSession);
            if (state == null) return;
            int s = state.getState();
            playing = s == PlaybackState.STATE_PLAYING || s == PlaybackState.STATE_BUFFERING
                    || s == PlaybackState.STATE_CONNECTING;
            long actions = state.getActions();
            canSkipNext = (actions & PlaybackState.ACTION_SKIP_TO_NEXT) != 0;
            canSkipPrevious = (actions & PlaybackState.ACTION_SKIP_TO_PREVIOUS) != 0;
            schedule(); // Redraws only if what the widget shows changed (see render key).
        } catch (Throwable t) {
            Log.w(TAG, "state", t);
        }
    }

    public static void onRelease(MediaSession mediaSession) {
        try {
            if (session.get() == mediaSession) {
                session = new WeakReference<MediaSession>(null);
                playing = false;
                schedule();
            }
        } catch (Throwable t) {
            Log.w(TAG, "release", t);
        }
    }

    // endregion

    static MediaController controller() {
        MediaSession current = session.get();
        if (current == null) return null;
        try {
            return current.getController();
        } catch (Throwable t) {
            return null;
        }
    }

    static void init(Context context) {
        if (appContext == null) {
            Context app = context.getApplicationContext();
            appContext = app != null ? app : context;
        }
        if (main == null) main = new Handler(Looper.getMainLooper());
    }

    private static void remember(MediaSession mediaSession) {
        if (mediaSession != null && session.get() != mediaSession) {
            session = new WeakReference<MediaSession>(mediaSession);
        }
        if (appContext == null) {
            try {
                // The session has no public context getter; the app's context comes from the
                // current Application, found once.
                Object app = Class.forName("android.app.ActivityThread")
                        .getMethod("currentApplication").invoke(null);
                if (app instanceof Context) init((Context) app);
            } catch (Throwable ignored) {
            }
        }
    }

    private static synchronized void schedule() {
        if (appContext == null || main == null || scheduled) return;
        scheduled = true;
        main.postDelayed(new Runnable() {
            @Override
            public void run() {
                synchronized (PlayerWidget.class) {
                    scheduled = false;
                }
                push(appContext, false);
            }
        }, DEBOUNCE_MS);
    }

    /** Sends the current state to every placed widget, unless it is what they already show. */
    static void push(Context context, boolean force) {
        try {
            init(context);
            AppWidgetManager manager = AppWidgetManager.getInstance(context);
            int[] ids = manager.getAppWidgetIds(new ComponentName(context, PlayerWidgetProvider.class));
            if (ids == null || ids.length == 0) return; // No widget placed: nothing to do.
            String key = title + "\u0000" + channel + "\u0000" + playing + canSkipNext + canSkipPrevious
                    + "\u0000" + (art == null ? 0 : System.identityHashCode(art));
            if (!force && key.equals(lastRendered)) return;
            lastRendered = key;
            manager.updateAppWidget(ids, PlayerWidgetProvider.views(context));
        } catch (Throwable t) {
            Log.w(TAG, "update", t);
        }
    }

    private static String text(MediaMetadata metadata, String key, String fallback) {
        CharSequence value = metadata.getText(key);
        if (TextUtils.isEmpty(value)) value = metadata.getText(fallback);
        return value == null ? null : value.toString();
    }

    private static Bitmap scaled(Bitmap source) {
        int w = source.getWidth(), h = source.getHeight();
        int longest = Math.max(w, h);
        if (longest <= ART_SIZE) return source.copy(Bitmap.Config.ARGB_8888, false);
        float f = ART_SIZE / (float) longest;
        return Bitmap.createScaledBitmap(source, Math.max(1, Math.round(w * f)), Math.max(1, Math.round(h * f)), true);
    }
}
