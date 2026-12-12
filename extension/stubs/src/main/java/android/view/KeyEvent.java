package android.view;

public class KeyEvent {
    public static final int ACTION_DOWN = 0;
    public static final int ACTION_UP = 1;
    public static final int KEYCODE_UNKNOWN = 0;
    public static final int KEYCODE_BACK = 4;
    public int getKeyCode() { throw new RuntimeException(); }
    public int getAction() { throw new RuntimeException(); }
    public int getRepeatCount() { throw new RuntimeException(); }
    public int getDeviceId() { throw new RuntimeException(); }
    public final InputDevice getDevice() { throw new RuntimeException(); }
    public static String keyCodeToString(int keyCode) { throw new RuntimeException(); }
}
