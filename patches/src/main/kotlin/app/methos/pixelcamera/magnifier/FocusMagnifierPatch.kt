package app.methos.pixelcamera.magnifier

import app.methos.pixelcamera.shared.Constants.COMPATIBILITY_PIXEL_CAMERA
import app.methos.pixelcamera.shared.addGeneralSettingsRow
import app.methos.pixelcamera.shared.sharedExtensionPatch
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourcePatch
import org.w3c.dom.Element

/*
 * Focus magnifier: a draggable round loupe over the viewfinder that shows the area under its
 * centre magnified 2× to 10×, to check focus. Tapping it focuses there.
 *
 * Everything runs in the extension (magnifier.FocusMagnifier): a content provider starts it with
 * the app, it adds the loupe to the camera activity when it resumes and copies the magnified area
 * from the viewfinder's SurfaceView with PixelCopy. This patch only adds the provider, the settings
 * screen and a Settings > General row; no app code is changed.
 */

private const val EXTENSION_PACKAGE = "app.methos.pixelcamera.extension.magnifier"
private const val SETTINGS_ACTION = "app.methos.pixelcamera.action.FOCUS_MAGNIFIER_SETTINGS"
private const val PREFERENCE_KEY = "pref_morphe_focus_magnifier"

private val focusMagnifierResourcePatch = resourcePatch {
    execute {
        document("AndroidManifest.xml").use { manifest ->
            val packageName = manifest.documentElement.getAttribute("package")
            val application = manifest.getElementsByTagName("application").item(0) as? Element
                ?: throw PatchException("The manifest has no application element")
            application.appendChild(
                manifest.createElement("provider").apply {
                    setAttribute("android:name", "$EXTENSION_PACKAGE.MagnifierStartup")
                    setAttribute("android:authorities", "$packageName.morphe.magnifier")
                    setAttribute("android:exported", "false")
                },
            )
            application.appendChild(
                manifest.createElement("activity").apply {
                    setAttribute("android:name", "$EXTENSION_PACKAGE.MagnifierSettingsActivity")
                    setAttribute("android:label", "Focus magnifier")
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
            setAttribute("android:title", "Focus magnifier")
            setAttribute("android:summary", "A draggable 2× to 10× magnifier over the viewfinder to check focus")
            appendChild(document.createElement("intent").apply {
                setAttribute("android:action", SETTINGS_ACTION)
            })
        }
    }
}

@Suppress("unused")
val focusMagnifierPatch = bytecodePatch(
    name = "Focus magnifier",
    description = "Adds Settings > General > Focus magnifier: when it is on, a round magnifier (2× to 10×) " +
        "over the viewfinder shows the middle up close to check focus. Drag it to check another spot; tap it " +
        "to focus there.",
) {
    compatibleWith(COMPATIBILITY_PIXEL_CAMERA)
    dependsOn(sharedExtensionPatch, focusMagnifierResourcePatch)
}
