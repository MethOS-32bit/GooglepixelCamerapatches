package app.methos.pixelcamera.extension.burst;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.net.Uri;
import android.provider.MediaStore;
import android.util.Log;

import java.io.OutputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Saves burst photos to the gallery on background threads. Photos wait in memory until written;
 * when too much is waiting, new photos are dropped rather than running out of memory.
 */
public final class BurstWriter {
    private static final String TAG = "MorpheBurst";

    private final ContentResolver resolver;
    private final String folder;
    private final String prefix;
    private final long maxPendingBytes;
    private final ExecutorService threads = Executors.newFixedThreadPool(2);
    private final AtomicLong pendingBytes = new AtomicLong();
    private final AtomicInteger saved = new AtomicInteger();
    private final AtomicInteger failed = new AtomicInteger();

    /**
     * @param folder the gallery folder, such as "DCIM/Burst/BURST_20261211_093000"
     * @param prefix the start of each file name
     */
    public BurstWriter(ContentResolver resolver, String folder, String prefix) {
        this.resolver = resolver;
        this.folder = folder;
        this.prefix = prefix;
        // A third of the heap the app may use, at most 512 MB.
        maxPendingBytes = Math.min(512L * 1024 * 1024, Runtime.getRuntime().maxMemory() / 3);
    }

    /** Queues a photo. Returns false if it was dropped because too much is waiting. */
    public boolean add(final byte[] jpeg, final int number, final long takenAt) {
        if (pendingBytes.get() + jpeg.length > maxPendingBytes) return false;
        pendingBytes.addAndGet(jpeg.length);
        threads.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    write(jpeg, number, takenAt);
                    saved.incrementAndGet();
                } catch (Throwable t) {
                    failed.incrementAndGet();
                    Log.w(TAG, "could not save burst photo " + number, t);
                } finally {
                    pendingBytes.addAndGet(-jpeg.length);
                }
            }
        });
        return true;
    }

    public int saved() {
        return saved.get();
    }

    public int failed() {
        return failed.get();
    }

    /** How full the memory buffer is, 0 to 1. */
    float bufferUse() {
        return (float) pendingBytes.get() / maxPendingBytes;
    }

    /** Lets queued photos finish, then stops the threads. */
    public void finish() {
        threads.shutdown();
    }

    public boolean awaitFinished(long timeoutMs) {
        try {
            return threads.awaitTermination(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            return false;
        }
    }

    private void write(byte[] jpeg, int number, long takenAt) throws Exception {
        ContentValues values = new ContentValues();
        values.put("_display_name", prefix + "_" + pad(number) + ".jpg");
        values.put("mime_type", "image/jpeg");
        values.put("relative_path", folder);
        values.put("datetaken", takenAt);
        values.put("is_pending", 1);
        Uri uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
        if (uri == null) throw new IllegalStateException("MediaStore refused the photo");
        OutputStream out = resolver.openOutputStream(uri);
        try {
            out.write(jpeg);
        } finally {
            out.close();
        }
        ContentValues done = new ContentValues();
        done.put("is_pending", 0);
        resolver.update(uri, done, null, null);
    }

    private static String pad(int number) {
        String text = Integer.toString(number);
        while (text.length() < 4) text = "0" + text;
        return text;
    }
}
