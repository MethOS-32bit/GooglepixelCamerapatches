package app.methos.pixelcamera.extension.voice;

/**
 * Implemented by the voice control patch on Pixel Camera's zoom controller (the class whose
 * zoomTo animation the zoom buttons use). Zoom values here are the controller's own: the zoom shown
 * on screen times the normalization factor of {@link #morpheZoomRange()}.
 */
public interface ZoomController {
    /** The current zoom, or null before the camera is open. */
    Float morpheCurrentZoom();

    /** Animates from one zoom to another, as a zoom button tap does. */
    void morpheZoomTo(float from, float to);

    /** {normalization factor, minimum zoom, maximum zoom}, or null before the camera is open. */
    float[] morpheZoomRange();
}
