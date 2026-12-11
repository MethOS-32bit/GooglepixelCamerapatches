package app.methos.pixelcamera.video

import app.methos.pixelcamera.shared.Constants.COMPATIBILITY_PIXEL_CAMERA
import app.methos.pixelcamera.shared.cameraRequestHooksPatch
import app.methos.pixelcamera.shared.enableExtensionFeature
import app.morphe.patcher.patch.bytecodePatch

/*
 * Manual focus in every video mode (Video, Cinematic, Slow motion, Time lapse, Night Sight video,
 * Pan), before and during recording.
 *
 * A focus slider is shown on the right edge of the viewfinder in video modes. Its label shows "AF"
 * or the focus distance; tap it to switch between auto and manual focus, drag the track to focus.
 *
 * In auto focus the camera's requests are left untouched. While manual focus is on, the extension
 * (videofocus.VideoFocus) sets CONTROL_AF_MODE = OFF and LENS_FOCUS_DISTANCE on the requests the
 * app builds, and re-issues the preview/recording request when the slider moves. The app's camera
 * calls reach it through the shared camera request hooks.
 */

@Suppress("unused")
val videoManualFocusPatch = bytecodePatch(
    name = "Manual focus in video",
    description = "Adds a manual focus slider to every video mode that works before and during recording. " +
        "Tap its label to switch between auto and manual focus, and drag it to focus.",
) {
    compatibleWith(COMPATIBILITY_PIXEL_CAMERA)
    dependsOn(cameraRequestHooksPatch)

    execute {
        enableExtensionFeature("Lapp/methos/pixelcamera/extension/videofocus/VideoFocus;")
    }
}
