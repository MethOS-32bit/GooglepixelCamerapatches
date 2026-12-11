package android.database;
public interface Cursor extends java.io.Closeable {
    boolean moveToNext();
    int getColumnIndexOrThrow(String columnName);
    long getLong(int columnIndex);
    String getString(int columnIndex);
    void close();
}
