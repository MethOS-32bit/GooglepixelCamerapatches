package android.content;
import android.database.ContentObserver;
import android.database.Cursor;
import android.net.Uri;
import java.io.InputStream;
import java.io.OutputStream;
public abstract class ContentResolver {
    public final Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) { throw new RuntimeException(); }
    public final void registerContentObserver(Uri uri, boolean notifyForDescendants, ContentObserver observer) { throw new RuntimeException(); }
    public final InputStream openInputStream(Uri uri) throws java.io.FileNotFoundException { throw new RuntimeException(); }
    public final OutputStream openOutputStream(Uri uri) throws java.io.FileNotFoundException { throw new RuntimeException(); }
    public final OutputStream openOutputStream(Uri uri, String mode) throws java.io.FileNotFoundException { throw new RuntimeException(); }
    public final Uri insert(Uri url, ContentValues values) { throw new RuntimeException(); }
    public final int update(Uri uri, ContentValues values, String where, String[] selectionArgs) { throw new RuntimeException(); }
    public final int delete(Uri url, String where, String[] selectionArgs) { throw new RuntimeException(); }
    public void takePersistableUriPermission(Uri uri, int modeFlags) { throw new RuntimeException(); }
    public final String getType(android.net.Uri url) { throw new RuntimeException(); }
}
