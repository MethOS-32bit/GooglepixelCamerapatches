package app.methos.pixelcamera.extension.quickaccess;

/**
 * Callback of the "Save and erase buttons" switch in Settings > Quick access controls.
 * The patch makes this class implement the app's Compose callback interface.
 */
@SuppressWarnings("unused")
public final class QuickAccessPresetsToggle {
    public static String title() {
        return QuickAccessPresets.SETTING_TITLE;
    }

    public static boolean isEnabled() {
        return QuickAccessPresets.areButtonsEnabled();
    }

    /** Called with the switch's new Boolean value. */
    public static void setEnabled(Object value) {
        QuickAccessPresets.setButtonsEnabled(Boolean.TRUE.equals(value));
    }
}
