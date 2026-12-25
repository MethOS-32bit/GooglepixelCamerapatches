package app.methos.pixelcamera.extension.gallery;

import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.util.Log;
import android.view.View;

/**
 * Opens the photo behind the viewfinder's thumbnail in the gallery app the user chose, instead of
 * Google Photos.
 *
 * Pixel Camera builds an intent for Google Photos (a Photos-only review action, with the photo's
 * MediaStore URI) and starts it when the thumbnail is tapped. The patch calls
 * {@link #configureReviewIntent} with that intent just before it is started. When another app is
 * chosen, the intent becomes a plain ACTION_VIEW of the same URI for that app, with read access to
 * it.
 *
 * It is left alone (so Google Photos opens) when:
 *  - no other app is chosen, or the chosen app is uninstalled or can't open this file type;
 *  - the phone is locked, or the camera was opened from the lock screen: only Google Photos has the
 *    secure mode that shows just the photos taken in that session.
 */
public final class GalleryApp {
    private static final String TAG = "MorpheGallery";
    private static final String PREFS_NAME = "morphe_gallery_app";
    private static final String KEY_PACKAGE = "package";
    static final String GOOGLE_PHOTOS = "com.google.android.apps.photos";

    private GalleryApp() {}

    /** Called by Pixel Camera with the intent that opens the thumbnail's photo, before it is started. */
    public static Intent configureReviewIntent(Intent intent, View view) {
        if (intent == null || view == null) return intent;
        try {
            Context context = view.getContext();
            String chosen = chosenPackage(context);
            if (chosen.isEmpty() || chosen.equals(GOOGLE_PHOTOS)) return intent;

            String action = intent.getAction();
            if (action != null && action.contains("SECURE")) return intent;
            KeyguardManager keyguard = (KeyguardManager) context.getSystemService(Context.KEYGUARD_SERVICE);
            if (keyguard != null && keyguard.isKeyguardLocked()) return intent;

            Uri data = intent.getData();
            if (data == null) return intent;
            String type = intent.getType();
            if (type == null) {
                try {
                    type = context.getContentResolver().getType(data);
                } catch (Throwable t) {
                    type = null;
                }
            }

            PackageManager pm = context.getPackageManager();
            Intent viewIntent = new Intent(Intent.ACTION_VIEW);
            viewIntent.setDataAndType(data, type);
            viewIntent.setPackage(chosen);
            if (viewIntent.resolveActivity(pm) == null) {
                Log.i(TAG, chosen + " can't open " + type + "; opening Google Photos");
                return intent;
            }

            intent.setAction(Intent.ACTION_VIEW);
            intent.setComponent(null);
            intent.setDataAndType(data, type);
            intent.setPackage(chosen);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            Log.i(TAG, "Opening " + data + " in " + chosen);
        } catch (Throwable t) {
            Log.w(TAG, "Could not redirect the thumbnail", t);
        }
        return intent;
    }

    /** The chosen app's package, or "" for Google Photos. */
    static String chosenPackage(Context context) {
        SharedPreferences prefs = prefs(context);
        String value = prefs == null ? null : prefs.getString(KEY_PACKAGE, "");
        return value == null ? "" : value;
    }

    static void choose(Context context, String packageName) {
        SharedPreferences prefs = prefs(context);
        if (prefs != null) prefs.edit().putString(KEY_PACKAGE, packageName == null ? "" : packageName).apply();
    }

    private static SharedPreferences prefs(Context context) {
        try {
            Context app = context.getApplicationContext();
            return (app != null ? app : context).getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        } catch (Throwable t) {
            return null;
        }
    }
}
