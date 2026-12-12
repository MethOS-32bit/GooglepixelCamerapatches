package app.methos.pixelcamera.extension.quickaccess;

import android.view.View;

/**
 * Implemented on the app's Quick access controller by the patch. Bridges to obfuscated app code.
 */
public interface QuickAccessHost {
    /** Whether the panel is open, from the app's own panel state (its "visible" flag). */
    boolean morpheIsPanelVisible();

    /** The inflated Quick access controls view, or null before it is inflated. */
    View morpheQuickAccessView();

    /** A stable key (the control type name) for a control entry. */
    String morpheControlKey(Object entry);

    /** The control's current slider position, 0..1. */
    float morpheGetControlValue(Object control);

    /** Moves the control to a slider position, 0..1, as if the user finished dragging it. */
    void morpheSetControlValue(Object control, float value);
}
