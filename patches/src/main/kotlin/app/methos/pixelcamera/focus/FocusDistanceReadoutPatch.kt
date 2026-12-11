package app.methos.pixelcamera.focus

import app.methos.pixelcamera.shared.Constants.COMPATIBILITY_PIXEL_CAMERA
import app.methos.pixelcamera.shared.addGeneralSettingsRow
import app.methos.pixelcamera.shared.cameraRequestHooksPatch
import app.methos.pixelcamera.shared.enableExtensionFeature
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourcePatch

/*
 * Shows the distance the lens is focusing at, in meters, on the viewfinder while focus is set by
 * hand, and fades it out 1.5 s after the last change. Works with any manual focus that sets the
 * distance on the camera's preview/recording requests, such as "Manual focus in video".
 *
 * App changes:
 *  - Settings > General gets a "Show focus distance" switch (off by default).
 *  - The extension (focusreadout.FocusReadout) sees every preview/recording request through the
 *    shared camera request hooks; when auto focus is off and LENS_FOCUS_DISTANCE changes, it shows
 *    1 / distance (the request gives diopters) as meters.
 */

private const val PREFERENCE_KEY = "pref_morphe_focus_distance_readout"

private val focusReadoutSettingPatch = resourcePatch {
    execute {
        addGeneralSettingsRow(PREFERENCE_KEY, tag = { it.switch }) {
            setAttribute("android:title", "Show focus distance")
            setAttribute("android:summary", "While you focus by hand, show the distance in meters on the viewfinder")
            setAttribute("android:defaultValue", "false")
        }
    }
}

@Suppress("unused")
val focusDistanceReadoutPatch = bytecodePatch(
    name = "Focus distance readout",
    description = "Adds a setting that shows the focus distance in meters on the viewfinder while you focus by hand.",
) {
    compatibleWith(COMPATIBILITY_PIXEL_CAMERA)
    dependsOn(cameraRequestHooksPatch, focusReadoutSettingPatch)

    execute {
        enableExtensionFeature("Lapp/methos/pixelcamera/extension/focusreadout/FocusReadout;")
    }
}
