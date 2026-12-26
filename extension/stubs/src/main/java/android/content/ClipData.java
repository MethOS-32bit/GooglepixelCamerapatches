package android.content;
public class ClipData {
    public static ClipData newRawUri(CharSequence label, android.net.Uri uri) { throw new RuntimeException(); }
    public void addItem(Item item) { throw new RuntimeException(); }
    public static class Item {
        public Item(android.net.Uri uri) { throw new RuntimeException(); }
    }
    public static ClipData newPlainText(CharSequence label, CharSequence text) { throw new RuntimeException(); }
}
