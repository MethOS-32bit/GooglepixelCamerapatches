package app.methos.pixelcamera.burst

import app.methos.pixelcamera.shared.Constants.COMPATIBILITY_PIXEL_CAMERA
import app.methos.pixelcamera.shared.addGeneralSettingsRow
import app.methos.pixelcamera.shared.cameraRequestHooksPatch
import app.methos.pixelcamera.shared.enableExtensionFeature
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
 *  - A "BURST" button on the viewfinder in photo modes opens the burst camera (extension
 *    burst.BurstEntry; it needs the current mode, from the shared camera request hooks).
 */

private const val EXTENSION_PACKAGE = "app.methos.pixelcamera.extension.burst"
private const val SETTINGS_ACTION = "app.methos.pixelcamera.action.BURST_SETTINGS"
private const val PREFERENCE_KEY = "pref_morphe_burst"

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
    description = "Adds a burst camera: a BURST button in photo modes opens it; hold the shutter to take up to " +
        "hundreds of photos at the camera's full speed. Settings for speed, photo limit, resolution, quality, " +
        "focus and exposure lock, and more.",
) {
    compatibleWith(COMPATIBILITY_PIXEL_CAMERA)
    dependsOn(cameraRequestHooksPatch, burstCameraResourcePatch)

    execute {
        enableExtensionFeature("Lapp/methos/pixelcamera/extension/burst/BurstEntry;")
    }
}
