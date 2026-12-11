package android.provider;
import android.content.ContentResolver;
import android.net.Uri;
public final class DocumentsContract {
    public static String getTreeDocumentId(Uri documentUri) { throw new RuntimeException(); }
    public static Uri buildDocumentUriUsingTree(Uri treeUri, String documentId) { throw new RuntimeException(); }
    public static Uri createDocument(ContentResolver content, Uri parentDocumentUri, String mimeType, String displayName) throws java.io.FileNotFoundException { throw new RuntimeException(); }
    public static boolean deleteDocument(ContentResolver content, Uri documentUri) throws java.io.FileNotFoundException { throw new RuntimeException(); }
}
