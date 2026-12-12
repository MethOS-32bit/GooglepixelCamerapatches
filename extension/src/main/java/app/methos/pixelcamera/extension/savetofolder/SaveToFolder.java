package app.methos.pixelcamera.extension.savetofolder;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.ContentObserver;
import android.database.Cursor;
import android.net.Uri;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.provider.DocumentsContract;
import android.util.Log;
import android.widget.Toast;

import app.methos.pixelcamera.extension.stamp.PhotoStamp;

import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Moves photos that Pixel Camera saves into a folder the user picked with the system folder picker
 * (a USB drive, SD card, cloud provider, …), then deletes the copy on the phone.
 *
 * Pixel Camera still writes each photo to the phone first. This class watches the photo library and,
 * once a new photo of this app has been finished and left unchanged for a few seconds, copies it to
 * the folder, checks the copy, and deletes the original. If the folder can't be reached the photo stays
 * on the phone and is moved the next time the camera runs with the folder available.
 *
 * Only photos taken after the setting was turned on are moved. Videos are not touched.
 */
public final class SaveToFolder {
    private static final String TAG = "MorpheSaveToFolder";

    static final String PREFS = "morphe_save_to_folder";
    static final String KEY_ENABLED = "enabled";
    static final String KEY_TREE = "tree_uri";
    static final String KEY_SINCE = "enabled_since";
    private static final String KEY_KEPT = "kept_ids";

    private static final Uri IMAGES = Uri.parse("content://media/external/images/media");
    private static final String[] COLUMNS = {"_id", "_display_name", "mime_type", "_size", "date_modified", "date_added"};

    /** How long a finished photo must stay unchanged before it is moved. */
    private static final long STABLE_MS = 4000;
    private static final long RESCAN_MS = 2500;
    private static final long RETRY_MS = 30000;

    private static Context context;
    private static Handler worker;
    private static Handler main;
    private static boolean warned;

    private static final Map<Long, String> signatures = new HashMap<>();
    private static final Map<Long, Long> unchangedSince = new HashMap<>();

    private static final Runnable SCAN = new Runnable() {
        @Override
        public void run() {
            try {
                scan();
            } catch (Throwable t) {
                Log.w(TAG, "scan failed", t);
                schedule(RETRY_MS);
            }
        }
    };

    private SaveToFolder() {
    }

    /** Starts watching for new photos. Safe to call more than once. */
    public static synchronized void start(Context ctx) {
        if (worker != null) return;
        Context app = ctx.getApplicationContext();
        context = app != null ? app : ctx;

        HandlerThread thread = new HandlerThread(TAG);
        thread.start();
        worker = new Handler(thread.getLooper());
        main = new Handler(Looper.getMainLooper());

        try {
            context.getContentResolver().registerContentObserver(IMAGES, true, new ContentObserver(worker) {
                @Override
                public void onChange(boolean selfChange) {
                    schedule(1500);
                }
            });
        } catch (Throwable t) {
            Log.w(TAG, "could not watch the photo library", t);
        }
        schedule(1500);
    }

    /** Called by the settings screen after a change. */
    static void settingsChanged(Context ctx) {
        warned = false;
        start(ctx);
        schedule(500);
    }

    static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static void schedule(long delayMs) {
        Handler handler = worker;
        if (handler == null) return;
        handler.removeCallbacks(SCAN);
        handler.postDelayed(SCAN, delayMs);
    }

    private static void scan() {
        SharedPreferences prefs = prefs(context);
        if (!prefs.getBoolean(KEY_ENABLED, false)) return;
        String tree = prefs.getString(KEY_TREE, null);
        if (tree == null) return;
        long since = prefs.getLong(KEY_SINCE, 0);
        Set<String> kept = new HashSet<>(prefs.getStringSet(KEY_KEPT, Collections.<String>emptySet()));

        ContentResolver resolver = context.getContentResolver();
        List<Photo> ready = new ArrayList<>();
        boolean waiting = false;
        long now = System.currentTimeMillis();

        Cursor cursor = queryOwnPhotos(resolver, since);
        if (cursor == null) return;
        try {
            int idColumn = cursor.getColumnIndexOrThrow("_id");
            int nameColumn = cursor.getColumnIndexOrThrow("_display_name");
            int mimeColumn = cursor.getColumnIndexOrThrow("mime_type");
            int sizeColumn = cursor.getColumnIndexOrThrow("_size");
            int modifiedColumn = cursor.getColumnIndexOrThrow("date_modified");
            int addedColumn = cursor.getColumnIndexOrThrow("date_added");
            while (cursor.moveToNext()) {
                long id = cursor.getLong(idColumn);
                if (kept.contains(Long.toString(id))) continue;
                long size = cursor.getLong(sizeColumn);
                String signature = size + ":" + cursor.getLong(modifiedColumn);
                if (!signature.equals(signatures.get(id))) {
                    signatures.put(id, signature);
                    unchangedSince.put(id, now);
                    waiting = true;
                    continue;
                }
                Long stableFrom = unchangedSince.get(id);
                if (stableFrom == null || now - stableFrom < STABLE_MS) {
                    waiting = true;
                    continue;
                }
                // Let the photo stamp finish first, so the stamped photo is the one moved.
                if (PhotoStamp.holdsBack(id, cursor.getLong(addedColumn))) {
                    waiting = true;
                    continue;
                }
                ready.add(new Photo(id, cursor.getString(nameColumn), cursor.getString(mimeColumn), size));
            }
        } finally {
            cursor.close();
        }

        boolean failed = false;
        for (Photo photo : ready) {
            int result = move(resolver, Uri.parse(tree), photo);
            if (result == FAILED) {
                failed = true;
                break;
            }
            signatures.remove(photo.id);
            unchangedSince.remove(photo.id);
            if (result == KEPT) {
                kept.add(Long.toString(photo.id));
                prefs.edit().putStringSet(KEY_KEPT, new HashSet<>(kept)).apply();
            } else {
                warned = false;
            }
        }

        if (failed) {
            warnOnce();
            schedule(RETRY_MS);
        } else if (waiting) {
            schedule(RESCAN_MS);
        }
    }

    private static Cursor queryOwnPhotos(ContentResolver resolver, long since) {
        String[] args = {context.getPackageName(), Long.toString(since)};
        try {
            return resolver.query(IMAGES, COLUMNS,
                    "owner_package_name = ? AND date_added >= ?", args, "_id ASC");
        } catch (Throwable t) {
            Log.w(TAG, "owner query failed, using the camera folder", t);
        }
        return resolver.query(IMAGES, COLUMNS,
                "relative_path LIKE ? AND date_added >= ?",
                new String[]{"DCIM/Camera/%", Long.toString(since)}, "_id ASC");
    }

    private static final int MOVED = 0;
    private static final int KEPT = 1;
    private static final int FAILED = 2;

    /** Copies the photo to the folder and deletes the original. */
    private static int move(ContentResolver resolver, Uri tree, Photo photo) {
        Uri source = ContentUris.withAppendedId(IMAGES, photo.id);
        Uri target;
        try {
            Uri folder = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree));
            String mime = photo.mime != null ? photo.mime : "image/jpeg";
            String name = photo.name != null ? photo.name : "IMG_" + photo.id;
            target = DocumentsContract.createDocument(resolver, folder, mime, name);
        } catch (Throwable t) {
            Log.w(TAG, "could not create the file in the folder", t);
            return FAILED;
        }
        if (target == null) return FAILED;

        long copied = 0;
        boolean copyOk;
        InputStream in = null;
        OutputStream out = null;
        try {
            in = resolver.openInputStream(source);
            out = resolver.openOutputStream(target);
            if (in == null || out == null) throw new java.io.IOException("could not open streams");
            byte[] buffer = new byte[256 * 1024];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
                copied += read;
            }
            out.flush();
            copyOk = true;
        } catch (Throwable t) {
            Log.w(TAG, "copy failed", t);
            copyOk = false;
        } finally {
            closeQuietly(in);
            // Closing the output can be where a slow or removed drive reports the failure.
            try {
                if (out != null) out.close();
            } catch (Throwable t) {
                Log.w(TAG, "closing the copy failed", t);
                copyOk = false;
            }
        }
        if (!copyOk || copied == 0 || (photo.size > 0 && copied != photo.size)) {
            try {
                DocumentsContract.deleteDocument(resolver, target);
            } catch (Throwable ignored) {
            }
            return FAILED;
        }

        int deleted;
        try {
            deleted = resolver.delete(source, null, null);
        } catch (Throwable t) {
            Log.w(TAG, "could not delete the phone copy", t);
            deleted = 0;
        }
        return deleted > 0 ? MOVED : KEPT;
    }

    private static void warnOnce() {
        if (warned) return;
        warned = true;
        main.post(new Runnable() {
            @Override
            public void run() {
                try {
                    Toast.makeText(context,
                            "Can't reach the photo folder. Photos stay on the phone until it's available.",
                            Toast.LENGTH_LONG).show();
                } catch (Throwable ignored) {
                }
            }
        });
    }

    private static void closeQuietly(java.io.Closeable closeable) {
        if (closeable == null) return;
        try {
            closeable.close();
        } catch (Throwable ignored) {
        }
    }

    private static final class Photo {
        final long id;
        final String name;
        final String mime;
        final long size;

        Photo(long id, String name, String mime, long size) {
            this.id = id;
            this.name = name;
            this.mime = mime;
            this.size = size;
        }
    }
}
