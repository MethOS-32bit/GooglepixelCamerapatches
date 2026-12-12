package app.methos.pixelcamera.extension.stamp;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.ContentObserver;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Log;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Stamps a name and the date onto the photos Pixel Camera saves, in the corner chosen in the settings.
 *
 * It watches the photo library. Once a new JPEG of this app has been left unchanged for a few seconds
 * (the camera may first save a quick version and replace it when processing finishes), it decodes it,
 * draws the text, encodes it again at high quality with the original EXIF data, and writes it back in
 * place. A JPEG comment marks stamped photos so that none is stamped twice; if the camera later replaces
 * the photo with a new version, the new version is stamped.
 *
 * Only photos taken while the stamp is turned on are stamped, never older ones.
 */
public final class PhotoStamp {
    private static final String TAG = "MorphePhotoStamp";

    private static final Uri IMAGES = Uri.parse("content://media/external/images/media");
    private static final String[] COLUMNS = {"_id", "mime_type", "_size", "date_modified", "date_added", "datetaken"};
    private static final String DONE_PREFS = "morphe_photo_stamp_done";
    private static final int MAX_DONE = 400;

    /** Written into stamped JPEGs as a comment segment. */
    private static final byte[] MARKER = ascii("MorphePhotoStamp");

    /** How long a photo must stay unchanged before it is stamped. */
    private static final long STABLE_MS = 5000;
    private static final long RESCAN_MS = 2000;
    /** SaveToFolder waits at most this long after a photo is added for it to be stamped. */
    private static final long HOLD_BACK_MS = 90000;

    private static Context context;
    private static Handler worker;
    /** Photos added before this time (seconds) are never stamped: taken before the stamp was on. */
    private static volatile long sinceSeconds;

    private static final Map<Long, String> signatures = new HashMap<>();
    private static final Map<Long, Long> unchangedSince = new HashMap<>();

    private static final Runnable SCAN = new Runnable() {
        @Override
        public void run() {
            try {
                scan();
            } catch (Throwable t) {
                Log.w(TAG, "scan failed", t);
            }
        }
    };

    private PhotoStamp() {
    }

    /** Starts watching for new photos. Safe to call more than once. */
    public static synchronized void start(Context ctx) {
        if (worker != null) return;
        Context app = ctx.getApplicationContext();
        context = app != null ? app : ctx;
        PhotoStampSettings.init(context);
        sinceSeconds = System.currentTimeMillis() / 1000 - 2;

        HandlerThread thread = new HandlerThread(TAG);
        thread.start();
        worker = new Handler(thread.getLooper());
        try {
            context.getContentResolver().registerContentObserver(IMAGES, true, new ContentObserver(worker) {
                @Override
                public void onChange(boolean selfChange) {
                    schedule(1000);
                }
            });
        } catch (Throwable t) {
            Log.w(TAG, "could not watch the photo library", t);
        }
    }

    private static void schedule(long delayMs) {
        Handler handler = worker;
        if (handler == null) return;
        handler.removeCallbacks(SCAN);
        handler.postDelayed(SCAN, delayMs);
    }

    private static boolean active() {
        return PhotoStampSettings.isEnabled() && PhotoStampSettings.lines(new Date()).length > 0;
    }

    /**
     * For SaveToFolder: true while a new photo may still be stamped, so that it is moved only after.
     * Gives up after a while so that a photo that can't be stamped is still moved.
     */
    public static boolean holdsBack(long id, long dateAddedSeconds) {
        try {
            if (worker == null || !active()) return false;
            if (dateAddedSeconds < sinceSeconds) return false;
            if (System.currentTimeMillis() - dateAddedSeconds * 1000 > HOLD_BACK_MS) return false;
            return !done().contains(Long.toString(id));
        } catch (Throwable t) {
            return false;
        }
    }

    private static SharedPreferences done() {
        return context.getSharedPreferences(DONE_PREFS, Context.MODE_PRIVATE);
    }

    private static void scan() {
        if (!active()) {
            // Photos taken while the stamp is off are left as they are, even if it is turned on later.
            sinceSeconds = System.currentTimeMillis() / 1000 + 1;
            signatures.clear();
            unchangedSince.clear();
            return;
        }
        ContentResolver resolver = context.getContentResolver();
        SharedPreferences done = done();
        List<long[]> ready = new ArrayList<>();
        boolean waiting = false;
        long now = System.currentTimeMillis();

        Cursor cursor = queryOwnPhotos(resolver, sinceSeconds);
        if (cursor == null) return;
        try {
            int idColumn = cursor.getColumnIndexOrThrow("_id");
            int mimeColumn = cursor.getColumnIndexOrThrow("mime_type");
            int sizeColumn = cursor.getColumnIndexOrThrow("_size");
            int modifiedColumn = cursor.getColumnIndexOrThrow("date_modified");
            int addedColumn = cursor.getColumnIndexOrThrow("date_added");
            int takenColumn = cursor.getColumnIndexOrThrow("datetaken");
            while (cursor.moveToNext()) {
                long id = cursor.getLong(idColumn);
                long size = cursor.getLong(sizeColumn);
                String key = Long.toString(id);
                // Already stamped (or skipped) and not replaced since.
                if (done.getLong(key, Long.MIN_VALUE) == size) continue;
                String mime = cursor.getString(mimeColumn);
                if (mime == null || !mime.equalsIgnoreCase("image/jpeg")) {
                    done.edit().putLong(key, size).apply();
                    continue;
                }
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
                long taken = cursor.getLong(takenColumn);
                if (taken <= 0) taken = cursor.getLong(addedColumn) * 1000;
                ready.add(new long[]{id, size, taken});
            }
        } finally {
            cursor.close();
        }

        for (long[] photo : ready) {
            long id = photo[0];
            signatures.remove(id);
            unchangedSince.remove(id);
            long newSize = stamp(resolver, id, photo[2]);
            // Remember the size it now has, stamped or not, so it is looked at again only if it changes.
            done.edit().putLong(Long.toString(id), newSize >= 0 ? newSize : photo[1]).apply();
        }
        if (!ready.isEmpty()) pruneDone(done);
        if (waiting) schedule(RESCAN_MS);
    }

    private static Cursor queryOwnPhotos(ContentResolver resolver, long since) {
        String[] args = {context.getPackageName(), Long.toString(since)};
        try {
            return resolver.query(IMAGES, COLUMNS, "owner_package_name = ? AND date_added >= ?", args, "_id ASC");
        } catch (Throwable t) {
            Log.w(TAG, "owner query failed, using the camera folder", t);
        }
        try {
            return resolver.query(IMAGES, COLUMNS, "relative_path LIKE ? AND date_added >= ?",
                    new String[]{"DCIM/Camera/%", Long.toString(since)}, "_id ASC");
        } catch (Throwable t) {
            Log.w(TAG, "could not list the photos", t);
            return null;
        }
    }

    private static void pruneDone(SharedPreferences done) {
        Map<String, ?> all = done.getAll();
        if (all.size() <= MAX_DONE) return;
        List<Long> ids = new ArrayList<>();
        for (String key : all.keySet()) {
            try {
                ids.add(Long.parseLong(key));
            } catch (NumberFormatException ignored) {
            }
        }
        java.util.Collections.sort(ids);
        SharedPreferences.Editor editor = done.edit();
        for (int i = 0; i < ids.size() - MAX_DONE; i++) editor.remove(Long.toString(ids.get(i)));
        editor.apply();
    }

    // region Stamping

    /** Stamps one photo in place. Returns its new size in bytes, or -1 if it was left as it was. */
    private static long stamp(ContentResolver resolver, long id, long takenMillis) {
        Uri uri = ContentUris.withAppendedId(IMAGES, id);
        byte[] original;
        try {
            original = readAll(resolver, uri);
        } catch (Throwable t) {
            Log.w(TAG, "could not read photo " + id, t);
            return -1;
        }
        if (original == null || original.length < 4 || (original[0] & 0xFF) != 0xFF || (original[1] & 0xFF) != 0xD8) {
            return -1;
        }
        if (hasMarker(original)) return original.length;

        int orientation = ExifInterface.ORIENTATION_NORMAL;
        Date taken = new Date(takenMillis > 0 ? takenMillis : System.currentTimeMillis());
        try {
            ExifInterface exif = new ExifInterface(new ByteArrayInputStream(original));
            orientation = exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            String date = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL);
            if (date == null) date = exif.getAttribute(ExifInterface.TAG_DATETIME);
            if (date != null) {
                Date parsed = new SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).parse(date.trim());
                if (parsed != null) taken = parsed;
            }
        } catch (Throwable t) {
            Log.w(TAG, "could not read the EXIF data of photo " + id, t);
        }

        String[] lines = PhotoStampSettings.lines(taken);
        if (lines.length == 0) return -1;

        byte[] stamped;
        Bitmap bitmap = null;
        try {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inMutable = true;
            options.inPreferredConfig = Bitmap.Config.ARGB_8888;
            bitmap = BitmapFactory.decodeByteArray(original, 0, original.length, options);
            if (bitmap == null) return -1;
            draw(bitmap, orientation, lines);
            ByteArrayOutputStream out = new ByteArrayOutputStream(original.length + 65536);
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 95, out)) return -1;
            stamped = withExifAndMarker(out.toByteArray(), original);
        } catch (OutOfMemoryError e) {
            Log.w(TAG, "photo " + id + " is too large to stamp", e);
            return -1;
        } catch (Throwable t) {
            Log.w(TAG, "could not stamp photo " + id, t);
            return -1;
        } finally {
            if (bitmap != null) bitmap.recycle();
        }

        OutputStream out = null;
        try {
            out = resolver.openOutputStream(uri, "wt");
            if (out == null) return -1;
            out.write(stamped);
            out.flush();
        } catch (Throwable t) {
            Log.w(TAG, "could not write photo " + id + "; writing the original back", t);
            closeQuietly(out);
            out = null;
            restore(resolver, uri, original);
            return -1;
        } finally {
            closeQuietly(out);
        }
        return stamped.length;
    }

    private static void restore(ContentResolver resolver, Uri uri, byte[] original) {
        OutputStream out = null;
        try {
            out = resolver.openOutputStream(uri, "wt");
            if (out != null) out.write(original);
        } catch (Throwable t) {
            Log.w(TAG, "could not write the original back", t);
        } finally {
            closeQuietly(out);
        }
    }

    /** Draws the lines in the chosen corner, upright as the photo is shown (after its EXIF rotation). */
    static void draw(Bitmap bitmap, int orientation, String[] lines) {
        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        boolean turned = orientation == ExifInterface.ORIENTATION_ROTATE_90
                || orientation == ExifInterface.ORIENTATION_ROTATE_270;
        float shownWidth = turned ? height : width;
        float shownHeight = turned ? width : height;

        Canvas canvas = new Canvas(bitmap);
        // Map the photo as shown onto the stored pixels.
        if (orientation == ExifInterface.ORIENTATION_ROTATE_90) {
            canvas.translate(0, height);
            canvas.rotate(-90);
        } else if (orientation == ExifInterface.ORIENTATION_ROTATE_180) {
            canvas.translate(width, height);
            canvas.rotate(180);
        } else if (orientation == ExifInterface.ORIENTATION_ROTATE_270) {
            canvas.translate(width, 0);
            canvas.rotate(90);
        }

        float shortSide = Math.min(shownWidth, shownHeight);
        float textSize = Math.max(12f, shortSide * PhotoStampSettings.sizeFraction());
        float margin = shortSide * 0.035f;
        float lineHeight = textSize * 1.22f;
        int color = PhotoStampSettings.textColor();

        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setTypeface(PhotoStampSettings.typeface());
        paint.setTextSize(textSize);
        paint.setColor(color);
        boolean darkText = color == 0xFF000000;
        paint.setShadowLayer(textSize * 0.12f, textSize * 0.04f, textSize * 0.04f,
                darkText ? 0x99FFFFFF : 0xA0000000);

        int corner = PhotoStampSettings.corner();
        boolean right = corner == PhotoStampSettings.TOP_RIGHT || corner == PhotoStampSettings.BOTTOM_RIGHT;
        boolean top = corner == PhotoStampSettings.TOP_LEFT || corner == PhotoStampSettings.TOP_RIGHT;
        paint.setTextAlign(right ? Paint.Align.RIGHT : Paint.Align.LEFT);
        float x = right ? shownWidth - margin : margin;
        float firstBaseline = top
                ? margin + textSize * 0.95f
                : shownHeight - margin - textSize * 0.25f - (lines.length - 1) * lineHeight;
        for (int i = 0; i < lines.length; i++) {
            canvas.drawText(lines[i], x, firstBaseline + i * lineHeight, paint);
        }
    }

    // endregion

    // region JPEG segments

    /**
     * The new JPEG with the original's EXIF segment (camera, lens, settings, location, orientation) and
     * the stamp marker put right after its start, in place of any JFIF or EXIF segment of its own.
     */
    private static byte[] withExifAndMarker(byte[] encoded, byte[] original) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(encoded.length + 65536);
        out.write(0xFF);
        out.write(0xD8);
        int[] exif = findExif(original);
        if (exif != null) out.write(original, exif[0], exif[1]);

        // COM segment with the marker.
        int length = MARKER.length + 2;
        out.write(0xFF);
        out.write(0xFE);
        out.write(length >> 8);
        out.write(length & 0xFF);
        out.write(MARKER, 0, MARKER.length);

        int position = 2;
        while (position + 4 <= encoded.length && (encoded[position] & 0xFF) == 0xFF) {
            int marker = encoded[position + 1] & 0xFF;
            int segmentLength = ((encoded[position + 2] & 0xFF) << 8) | (encoded[position + 3] & 0xFF);
            boolean jfif = marker == 0xE0 && startsWith(encoded, position + 4, ascii("JFIF\0"));
            boolean ownExif = marker == 0xE1 && startsWith(encoded, position + 4, ascii("Exif\0\0"));
            if (!jfif && !ownExif) break;
            position += 2 + segmentLength;
        }
        out.write(encoded, position, encoded.length - position);
        return out.toByteArray();
    }

    /** Start and length of the APP1 EXIF segment, or null. */
    private static int[] findExif(byte[] jpeg) {
        int position = 2;
        while (position + 4 <= jpeg.length && (jpeg[position] & 0xFF) == 0xFF) {
            int marker = jpeg[position + 1] & 0xFF;
            if (marker == 0xDA || marker == 0xD9) break;
            int length = ((jpeg[position + 2] & 0xFF) << 8) | (jpeg[position + 3] & 0xFF);
            if (length < 2 || position + 2 + length > jpeg.length) break;
            if (marker == 0xE1 && startsWith(jpeg, position + 4, ascii("Exif\0\0"))) {
                return new int[]{position, 2 + length};
            }
            position += 2 + length;
        }
        return null;
    }

    /** True if the JPEG has the stamp's comment segment before its image data. */
    private static boolean hasMarker(byte[] jpeg) {
        int position = 2;
        while (position + 4 <= jpeg.length && (jpeg[position] & 0xFF) == 0xFF) {
            int marker = jpeg[position + 1] & 0xFF;
            if (marker == 0xDA || marker == 0xD9) break;
            int length = ((jpeg[position + 2] & 0xFF) << 8) | (jpeg[position + 3] & 0xFF);
            if (length < 2) break;
            if (marker == 0xFE && startsWith(jpeg, position + 4, MARKER)) return true;
            position += 2 + length;
        }
        return false;
    }

    private static boolean startsWith(byte[] data, int offset, byte[] prefix) {
        if (offset < 0 || offset + prefix.length > data.length) return false;
        for (int i = 0; i < prefix.length; i++) {
            if (data[offset + i] != prefix[i]) return false;
        }
        return true;
    }

    private static byte[] ascii(String text) {
        byte[] bytes = new byte[text.length()];
        for (int i = 0; i < bytes.length; i++) bytes[i] = (byte) text.charAt(i);
        return bytes;
    }

    // endregion

    private static byte[] readAll(ContentResolver resolver, Uri uri) throws java.io.IOException {
        InputStream in = resolver.openInputStream(uri);
        if (in == null) return null;
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream(8 * 1024 * 1024);
            byte[] buffer = new byte[256 * 1024];
            int read;
            while ((read = in.read(buffer)) != -1) out.write(buffer, 0, read);
            return out.toByteArray();
        } finally {
            closeQuietly(in);
        }
    }

    private static void closeQuietly(java.io.Closeable closeable) {
        if (closeable == null) return;
        try {
            closeable.close();
        } catch (Throwable ignored) {
        }
    }
}
