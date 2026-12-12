package app.methos.pixelcamera.stamp

import app.methos.pixelcamera.shared.Constants.COMPATIBILITY_PIXEL_CAMERA
import app.methos.pixelcamera.shared.addGeneralSettingsRow
import app.methos.pixelcamera.shared.sharedExtensionPatch
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourcePatch
import org.w3c.dom.Element

/*
 * Photo stamp: writes a name and the date (in a chosen format, font, size and colour) into a chosen
 * corner of each photo.
 *
 * Everything runs in the extension (stamp.PhotoStamp): a content provider starts it with the app; it
 * watches the photo library and, once a new JPEG of the app is finished, draws the text onto it and
 * writes it back with its EXIF data. This patch only adds the provider, the settings screen and two
 * Settings > General rows (an on/off switch and the settings); no app code is changed.
 */

private const val EXTENSION_PACKAGE = "app.methos.pixelcamera.extension.stamp"
private const val SETTINGS_ACTION = "app.methos.pixelcamera.action.PHOTO_STAMP_SETTINGS"
private const val PREFERENCE_KEY = "pref_morphe_photo_stamp"
// Read by PhotoStampSettings through AppSwitches.
private const val SWITCH_KEY = "pref_morphe_photo_stamp_enabled"

private val photoStampResourcePatch = resourcePatch {
    execute {
        document("AndroidManifest.xml").use { manifest ->
            val packageName = manifest.documentElement.getAttribute("package")
            val application = manifest.getElementsByTagName("application").item(0) as? Element
                ?: throw PatchException("The manifest has no application element")
            application.appendChild(
                manifest.createElement("provider").apply {
                    setAttribute("android:name", "$EXTENSION_PACKAGE.PhotoStampStartup")
                    setAttribute("android:authorities", "$packageName.morphe.photostamp")
                    setAttribute("android:exported", "false")
                },
            )
            application.appendChild(
                manifest.createElement("activity").apply {
                    setAttribute("android:name", "$EXTENSION_PACKAGE.PhotoStampSettingsActivity")
                    setAttribute("android:label", "Photo stamp")
                    setAttribute("android:exported", "true")
                    setAttribute("android:excludeFromRecents", "true")
                    setAttribute("android:windowSoftInputMode", "adjustResize")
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
            setAttribute("android:title", "Photo stamp settings")
            setAttribute("android:summary", "Name, date format, font, size, colour and corner")
            appendChild(document.createElement("intent").apply {
                setAttribute("android:action", SETTINGS_ACTION)
            })
        }
        // Added after the settings row so that it shows above it.
        addGeneralSettingsRow(SWITCH_KEY, tag = { it.switch }) {
            setAttribute("android:title", "Photo stamp")
            setAttribute("android:summary", "Stamp your name and the date in a corner of each photo")
            setAttribute("android:defaultValue", "false")
        }
    }
}

@Suppress("unused")
val photoStampPatch = bytecodePatch(
    name = "Photo stamp",
    description = "Adds Settings > General > Photo stamp: stamps your name and the date (your choice of date " +
        "format, time, font, size and colour) in the corner of your choice on each photo you take.",
) {
    compatibleWith(COMPATIBILITY_PIXEL_CAMERA)
    dependsOn(sharedExtensionPatch, photoStampResourcePatch)
}
