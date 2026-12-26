package android.view.accessibility;
public class AccessibilityNodeInfo {
    public static final int ACTION_CLICK = 16;
    public boolean isVisibleToUser() { throw new RuntimeException(); }
    public boolean isClickable() { throw new RuntimeException(); }
    public boolean isCheckable() { throw new RuntimeException(); }
    public boolean isChecked() { throw new RuntimeException(); }
    public CharSequence getText() { throw new RuntimeException(); }
    public CharSequence getContentDescription() { throw new RuntimeException(); }
    public int getChildCount() { throw new RuntimeException(); }
    public java.util.List<AccessibilityAction> getActionList() { throw new RuntimeException(); }
    public static final class AccessibilityAction {
        public int getId() { throw new RuntimeException(); }
    }
}
