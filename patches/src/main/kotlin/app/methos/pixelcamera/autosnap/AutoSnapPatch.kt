package app.methos.pixelcamera.autosnap

import app.methos.pixelcamera.shared.Constants.COMPATIBILITY_PIXEL_CAMERA
import app.methos.pixelcamera.shared.addGeneralSettingsRow
import app.methos.pixelcamera.shared.addModeBarEntry
import app.methos.pixelcamera.shared.sharedExtensionPatch
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourcePatch
import org.w3c.dom.Element

/*
 * AutoSnap: a camera inside Pixel Camera whose focus magnifier is always on and whose shutter waits
 * for perfect focus.
 *
 * The AutoSnap screen (extension autosnap.AutoSnapActivity) runs its own camera session: a viewfinder
 * with a draggable magnifier (no way to turn it off), auto or manual focus, and a shutter that, with
 * Auto shoot on, arms and takes the photo by itself the moment the area under the magnifier is at its
 * sharpest (extension autosnap.FocusDetector). With Auto shoot off it shoots straight away.
 *
 * App changes:
 *  - The manifest gets the AutoSnap camera and its settings screen.
 *  - Settings > General gets an "AutoSnap camera" row that opens the AutoSnap settings.
 *  - An "AutoSnap" chip at the end of the photo modes in the mode bar opens the AutoSnap camera
 *    (shared/ModeBar.kt, extension autosnap.AutoSnapEntry).
 */

private const val EXTENSION_PACKAGE = "app.methos.pixelcamera.extension.autosnap"
private const val SETTINGS_ACTION = "app.methos.pixelcamera.action.AUTOSNAP_SETTINGS"
private const val PREFERENCE_KEY = "pref_morphe_autosnap"
private const val ENTRY = "Lapp/methos/pixelcamera/extension/autosnap/AutoSnapEntry;"

private val autoSnapResourcePatch = resourcePatch {
    execute {
        document("AndroidManifest.xml").use { manifest ->
            val application = manifest.getElementsByTagName("application").item(0) as? Element
                ?: throw PatchException("The manifest has no application element")

            application.appendChild(
                manifest.createElement("activity").apply {
                    setAttribute("android:name", "$EXTENSION_PACKAGE.AutoSnapActivity")
                    setAttribute("android:label", "AutoSnap")
                    setAttribute("android:exported", "false")
                    setAttribute("android:screenOrientation", "portrait")
                    setAttribute("android:configChanges", "orientation|screenSize|screenLayout|keyboardHidden")
                },
            )
            application.appendChild(
                manifest.createElement("activity").apply {
                    setAttribute("android:name", "$EXTENSION_PACKAGE.AutoSnapSettingsActivity")
                    setAttribute("android:label", "AutoSnap camera")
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
            setAttribute("android:title", "AutoSnap camera")
            setAttribute("android:summary", "Auto shoot, focus, magnifier and more for the AutoSnap camera")
            appendChild(document.createElement("intent").apply {
                setAttribute("android:action", SETTINGS_ACTION)
            })
        }
    }
}

@Suppress("unused")
val autoSnapPatch = bytecodePatch(
    name = "AutoSnap",
    description = "Adds an AutoSnap mode to the mode bar with the photo modes. It opens a camera with a focus " +
        "magnifier that is always on and can be dragged anywhere; with Auto shoot on, pressing the shutter waits " +
        "and takes the photo by itself the moment the subject in the magnifier is in perfect focus.",
) {
    compatibleWith(COMPATIBILITY_PIXEL_CAMERA)
    dependsOn(sharedExtensionPatch, autoSnapResourcePatch)

    execute {
        addModeBarEntry(ENTRY)
    }
}
