package app.methos.youtube.extension.widget;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.res.Resources;
import android.media.session.MediaController;
import android.util.Log;
import android.view.View;
import android.widget.RemoteViews;

/**
 * The YouTube player widget: thumbnail, title, channel, previous, play/pause and next. Tapping the
 * widget opens YouTube. The buttons control YouTube's own media session in this process; when nothing
 * is playing (YouTube closed), play opens YouTube. The widget has no update schedule
 * (updatePeriodMillis 0): it changes only when {@link PlayerWidget} pushes a new state.
 */
public final class PlayerWidgetProvider extends AppWidgetProvider {
    private static final String TAG = "MorpheYouTubeWidget";
    static final String ACTION_PLAY_PAUSE = "app.methos.youtube.widget.PLAY_PAUSE";
    static final String ACTION_NEXT = "app.methos.youtube.widget.NEXT";
    static final String ACTION_PREVIOUS = "app.methos.youtube.widget.PREVIOUS";

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        PlayerWidget.init(context);
        try {
            manager.updateAppWidget(ids, views(context));
        } catch (Throwable t) {
            Log.w(TAG, "onUpdate", t);
        }
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        if (ACTION_PLAY_PAUSE.equals(action) || ACTION_NEXT.equals(action) || ACTION_PREVIOUS.equals(action)) {
            PlayerWidget.init(context);
            MediaController controller = PlayerWidget.controller();
            if (controller == null) {
                openYouTube(context);
                return;
            }
            try {
                MediaController.TransportControls controls = controller.getTransportControls();
                if (ACTION_NEXT.equals(action)) {
                    controls.skipToNext();
                } else if (ACTION_PREVIOUS.equals(action)) {
                    controls.skipToPrevious();
                } else if (PlayerWidget.playing) {
                    controls.pause();
                } else {
                    controls.play();
                }
            } catch (Throwable t) {
                Log.w(TAG, "control", t);
                openYouTube(context);
            }
            return;
        }
        super.onReceive(context, intent);
    }

    static RemoteViews views(Context context) {
        Resources res = context.getResources();
        String pkg = context.getPackageName();
        RemoteViews views = new RemoteViews(pkg, res.getIdentifier("morphe_player_widget", "layout", pkg));
        int titleId = id(res, pkg, "morphe_widget_title");
        int channelId = id(res, pkg, "morphe_widget_channel");
        int artId = id(res, pkg, "morphe_widget_art");
        int playId = id(res, pkg, "morphe_widget_play");
        int nextId = id(res, pkg, "morphe_widget_next");
        int previousId = id(res, pkg, "morphe_widget_previous");

        String title = PlayerWidget.title;
        boolean active = PlayerWidget.session.get() != null;
        views.setTextViewText(titleId, title != null ? title : "YouTube");
        String channel = PlayerWidget.channel;
        views.setTextViewText(channelId, channel != null ? channel : (active ? "" : "Tap to open"));
        if (PlayerWidget.art != null) {
            views.setImageViewBitmap(artId, PlayerWidget.art);
        } else {
            views.setImageViewResource(artId, res.getIdentifier("morphe_widget_placeholder", "drawable", pkg));
        }
        views.setImageViewResource(playId, res.getIdentifier(
                PlayerWidget.playing ? "morphe_widget_ic_pause" : "morphe_widget_ic_play", "drawable", pkg));
        views.setContentDescription(playId, PlayerWidget.playing ? "Pause" : "Play");
        views.setViewVisibility(nextId, !active || PlayerWidget.canSkipNext ? View.VISIBLE : View.INVISIBLE);
        views.setViewVisibility(previousId, !active || PlayerWidget.canSkipPrevious ? View.VISIBLE : View.INVISIBLE);

        Intent launch = context.getPackageManager().getLaunchIntentForPackage(pkg);
        PendingIntent open = launch == null ? null : PendingIntent.getActivity(context, 4, launch,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        if (active || open == null) {
            views.setOnClickPendingIntent(playId, broadcast(context, ACTION_PLAY_PAUSE, 1));
            views.setOnClickPendingIntent(nextId, broadcast(context, ACTION_NEXT, 2));
            views.setOnClickPendingIntent(previousId, broadcast(context, ACTION_PREVIOUS, 3));
        } else {
            // Nothing to control: the buttons open YouTube (a broadcast may not start an activity).
            views.setOnClickPendingIntent(playId, open);
            views.setOnClickPendingIntent(nextId, open);
            views.setOnClickPendingIntent(previousId, open);
        }
        if (open != null) views.setOnClickPendingIntent(id(res, pkg, "morphe_widget_root"), open);
        return views;
    }

    private static int id(Resources res, String pkg, String name) {
        return res.getIdentifier(name, "id", pkg);
    }

    private static PendingIntent broadcast(Context context, String action, int request) {
        Intent intent = new Intent(action).setComponent(new ComponentName(context, PlayerWidgetProvider.class));
        return PendingIntent.getBroadcast(context, request, intent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private static void openYouTube(Context context) {
        Intent launch = context.getPackageManager().getLaunchIntentForPackage(context.getPackageName());
        if (launch == null) return;
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            context.startActivity(launch);
        } catch (Throwable t) {
            Log.w(TAG, "open", t);
        }
    }

    @Override
    public void onEnabled(Context context) {
        PlayerWidget.init(context);
    }
}
