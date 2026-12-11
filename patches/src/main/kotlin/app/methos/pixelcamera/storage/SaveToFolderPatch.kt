package app.methos.pixelcamera.storage

import app.methos.pixelcamera.shared.Constants.COMPATIBILITY_PIXEL_CAMERA
import app.methos.pixelcamera.shared.addGeneralSettingsRow
import app.methos.pixelcamera.shared.sharedExtensionPatch
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.resourcePatch
import org.w3c.dom.Element

/*
 * Adds "Save photos to a folder" to Pixel Camera's settings, under General after Storage.
 *
 * The row opens a small screen from the extension (SaveToFolderActivity) with an on/off switch and the
 * system folder picker. When it's on, SaveToFolder moves each new photo the camera saves into that
 * folder and deletes the phone copy.
 *
 * No app code is changed. The manifest gets:
 *  - the settings screen, opened by the row through an intent action, and
 *  - a content provider that serves no data. Android creates it when the camera starts, which
 *    starts the photo watcher.
 */

private const val EXTENSION_PACKAGE = "app.methos.pixelcamera.extension.savetofolder"
private const val SETTINGS_ACTION = "app.methos.pixelcamera.action.SAVE_TO_FOLDER_SETTINGS"
private const val PREFERENCE_KEY = "pref_morphe_save_to_folder"
private const val ROW_TITLE = "Save photos to a folder"
private const val ROW_SUMMARY = "Move new photos to a folder you choose, such as a USB drive, so they don't take up space on the phone"

@Suppress("unused")
val saveToFolderPatch = resourcePatch(
    name = "Save photos to a folder",
    description = "Adds a setting that moves every new photo to a folder you choose (USB drive, SD card, " +
        "cloud storage) and removes it from the phone to save space.",
) {
    compatibleWith(COMPATIBILITY_PIXEL_CAMERA)
    dependsOn(sharedExtensionPatch)

    execute {
        document("AndroidManifest.xml").use { manifest ->
            val packageName = manifest.documentElement.getAttribute("package")
            val application = manifest.getElementsByTagName("application").item(0) as? Element
                ?: throw PatchException("The manifest has no application element")

            application.appendChild(
                manifest.createElement("activity").apply {
                    setAttribute("android:name", "$EXTENSION_PACKAGE.SaveToFolderActivity")
                    setAttribute("android:label", ROW_TITLE)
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
            application.appendChild(
                manifest.createElement("provider").apply {
                    setAttribute("android:name", "$EXTENSION_PACKAGE.SaveToFolderStartup")
                    setAttribute("android:authorities", "$packageName.morphe.savetofolder")
                    setAttribute("android:exported", "false")
                },
            )
        }

        addGeneralSettingsRow(PREFERENCE_KEY, tag = { it.preference }) { document ->
            setAttribute("android:title", ROW_TITLE)
            setAttribute("android:summary", ROW_SUMMARY)
            appendChild(document.createElement("intent").apply {
                setAttribute("android:action", SETTINGS_ACTION)
            })
        }
    }
}
