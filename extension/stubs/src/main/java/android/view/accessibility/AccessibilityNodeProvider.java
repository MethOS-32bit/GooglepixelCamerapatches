package android.view.accessibility;
public abstract class AccessibilityNodeProvider {
    public AccessibilityNodeInfo createAccessibilityNodeInfo(int virtualViewId) { throw new RuntimeException(); }
    public boolean performAction(int virtualViewId, int action, android.os.Bundle arguments) { throw new RuntimeException(); }
}
