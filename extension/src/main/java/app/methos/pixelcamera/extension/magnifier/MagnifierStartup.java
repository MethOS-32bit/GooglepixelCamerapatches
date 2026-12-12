package app.methos.pixelcamera.extension.magnifier;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;

/**
 * Declared in the manifest only so Android creates it when the camera starts; it serves no data.
 * Its onCreate starts {@link FocusMagnifier}.
 */
public final class MagnifierStartup extends ContentProvider {
    @Override
    public boolean onCreate() {
        try {
            android.content.Context context = getContext();
            if (context != null && !(context instanceof android.app.Application)) context = context.getApplicationContext();
            FocusMagnifier.start(context);
        } catch (Throwable ignored) {
        }
        return true;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        return null;
    }

    @Override
    public String getType(Uri uri) {
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        return 0;
    }
}
