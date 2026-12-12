package app.methos.pixelcamera.extension.quickaccess;

/**
 * Implemented on the app's Quick access controller by the Bluetooth remote patch: opens and closes
 * the Quick access panel as the app's own gesture does.
 */
public interface QuickAccessPanel {
    /** Opens the panel; it closes by itself after [timeoutMs] without use. */
    void morpheShowPanel(int timeoutMs);

    /** Closes the panel. */
    void morpheHidePanel();
}
