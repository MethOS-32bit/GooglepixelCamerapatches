package app.methos.pixelcamera.extension.gallery;

import android.app.KeyguardManager;
import android.content.ClipData;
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
 * {@link #configureReviewIntent} with that intent just before it is started.
 *
 *  - A Google Photos build under another package name (such as a patched Photos installed next to
 *    the stock one) handles that review action. The intent is kept as it is and only sent to that
 *    package, with read access to the photo and to the camera's "still processing" URI, so it opens
 *    exactly like Google Photos does, also in secure mode on the lock screen.
 *  - Any other app gets a plain ACTION_VIEW of the same URI, with read access to it.
 *
 * It is left alone (so Google Photos opens) when:
 *  - no other app is chosen, or the chosen app is uninstalled or can't open this file type;
 *  - for an app that is not a Google Photos build: the phone is locked, or the camera was opened
 *    from the lock screen, because only Google Photos has the secure mode that shows just the photos
 *    taken in that session.
 */
public final class GalleryApp {
    private static final String TAG = "MorpheGallery";
    private static final String PREFS_NAME = "morphe_gallery_app";
    private static final String KEY_PACKAGE = "package";
    private static final String PROCESSING_URI_EXTRA = "processing_uri_intent_extra";
    static final String GOOGLE_PHOTOS = "com.google.android.apps.photos";

    private GalleryApp() {}

    /** Called by Pixel Camera with the intent that opens the thumbnail's photo, before it is started. */
    public static Intent configureReviewIntent(Intent intent, View view) {
        if (intent == null || view == null) return intent;
        try {
            Context context = view.getContext();
            String chosen = chosenPackage(context);
            if (chosen.isEmpty() || chosen.equals(GOOGLE_PHOTOS)) return intent;
            PackageManager pm = context.getPackageManager();
            Uri data = intent.getData();

            // A Google Photos build: keep Pixel Camera's own review intent, for that package.
            String previousPackage = intent.getPackage();
            intent.setPackage(chosen);
            if (intent.resolveActivity(pm) != null) {
                grantAccess(context, intent, chosen, data);
                Log.i(TAG, "Opening " + data + " in " + chosen + " (Google Photos review)");
                return intent;
            }
            intent.setPackage(previousPackage);

            String action = intent.getAction();
            if (action != null && action.contains("SECURE")) return intent;
            KeyguardManager keyguard = (KeyguardManager) context.getSystemService(Context.KEYGUARD_SERVICE);
            if (keyguard != null && keyguard.isKeyguardLocked()) return intent;

            if (data == null) return intent;
            String type = intent.getType();
            if (type == null) {
                try {
                    type = context.getContentResolver().getType(data);
                } catch (Throwable t) {
                    type = null;
                }
            }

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

    /**
     * Read access for the target app to the photo and to the camera's URI for a photo that is still
     * processing. Google Photos itself gets that through Google's signature; another build doesn't.
     */
    private static void grantAccess(Context context, Intent intent, String packageName, Uri data) {
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        Uri processing = null;
        try {
            Object extra = intent.getParcelableExtra(PROCESSING_URI_EXTRA);
            if (extra instanceof Uri) processing = (Uri) extra;
        } catch (Throwable ignored) {
        }
        try {
            ClipData clip = null;
            if (data != null) clip = ClipData.newRawUri("media_uri", data);
            if (processing != null) {
                if (clip == null) clip = ClipData.newRawUri("processing_uri", processing);
                else clip.addItem(new ClipData.Item(processing));
            }
            if (clip != null) intent.setClipData(clip);
        } catch (Throwable t) {
            Log.w(TAG, "Could not attach the photo's URIs", t);
        }
        grant(context, packageName, data);
        grant(context, packageName, processing);
    }

    private static void grant(Context context, String packageName, Uri uri) {
        if (uri == null) return;
        try {
            context.grantUriPermission(packageName, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (Throwable t) {
            Log.w(TAG, "Could not grant " + packageName + " access to " + uri, t);
        }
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
