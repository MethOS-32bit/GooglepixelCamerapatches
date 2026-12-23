package app.methos.pixelcamera.burst

import app.methos.pixelcamera.shared.Constants.COMPATIBILITY_PIXEL_CAMERA
import app.methos.pixelcamera.shared.addGeneralSettingsRow
import app.methos.pixelcamera.shared.addModeBarEntry
import app.methos.pixelcamera.shared.sharedExtensionPatch
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourcePatch
import org.w3c.dom.Element

/*
 * A burst camera inside Pixel Camera.
 *
 * Pixel Camera 11 has no burst: holding the shutter records video. This adds a burst camera screen
 * (extension burst.BurstActivity) with its own camera session: hold the shutter to take photos as
 * fast as the camera delivers them (or at a chosen speed), saved straight to the gallery.
 *
 * App changes:
 *  - The manifest gets the burst camera and its settings screen.
 *  - Settings > General gets a "Burst camera" row that opens the burst settings.
 *  - A "Burst" chip at the end of the photo modes in the mode bar (with Photo, Night Sight,
 *    Panorama...) opens the burst camera (extension burst.BurstEntry).
 *
 * The mode bar setup method gets a call to BurstEntry.onModesReady(modeSwitcher, group), which adds
 * the Burst chip for the photo group (see shared/ModeBar.kt). Tapping a chip goes to the chip's own
 * click listener; swiping selects the centred mode from the switcher's own mode map, which doesn't
 * hold the Burst chip, so swiping never stops on it.
 */

private const val EXTENSION_PACKAGE = "app.methos.pixelcamera.extension.burst"
private const val SETTINGS_ACTION = "app.methos.pixelcamera.action.BURST_SETTINGS"
private const val PREFERENCE_KEY = "pref_morphe_burst"
private const val ENTRY = "Lapp/methos/pixelcamera/extension/burst/BurstEntry;"

private val burstCameraResourcePatch = resourcePatch {
    execute {
        document("AndroidManifest.xml").use { manifest ->
            val application = manifest.getElementsByTagName("application").item(0) as? Element
                ?: throw PatchException("The manifest has no application element")

            application.appendChild(
                manifest.createElement("activity").apply {
                    setAttribute("android:name", "$EXTENSION_PACKAGE.BurstActivity")
                    setAttribute("android:label", "Burst")
                    setAttribute("android:exported", "false")
                    setAttribute("android:screenOrientation", "portrait")
                    setAttribute("android:configChanges", "orientation|screenSize|screenLayout|keyboardHidden")
                },
            )
            application.appendChild(
                manifest.createElement("activity").apply {
                    setAttribute("android:name", "$EXTENSION_PACKAGE.BurstSettingsActivity")
                    setAttribute("android:label", "Burst camera")
                    setAttribute("android:exported", "true")
                    setAttribute("android:excludeFromRecents", "true")
                    appendChild(
                        manifest.createElement("intent-filter").apply {
                            appendChild(manifest.createElement("action").apply {
                                setAttribute("android:name", SETTINGS_ACTION)
                            })
                            appendChild(manifest.createElement("category").apply {
                                setAttribute("android:name", "android.intent.category.DEFAULT")
                            })
                        },
                    )
                },
            )
        }

        addGeneralSettingsRow(PREFERENCE_KEY, tag = { it.preference }) { document ->
            setAttribute("android:title", "Burst camera")
            setAttribute("android:summary", "Speed, photo limit, resolution and more for the burst camera")
            appendChild(document.createElement("intent").apply {
                setAttribute("android:action", SETTINGS_ACTION)
            })
        }
    }
}

@Suppress("unused")
val burstCameraPatch = bytecodePatch(
    name = "Burst camera",
    description = "Adds a Burst mode to the mode bar with the photo modes; it opens a burst camera: hold the " +
        "shutter to take up to hundreds of photos at the camera's full speed. Settings for speed, photo limit, " +
        "resolution, quality, focus and exposure lock, and more.",
) {
    compatibleWith(COMPATIBILITY_PIXEL_CAMERA)
    dependsOn(sharedExtensionPatch, burstCameraResourcePatch)

    execute {
        addModeBarEntry(ENTRY)
    }
}
