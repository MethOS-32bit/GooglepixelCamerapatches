package app.methos.pixelcamera.storage

import app.methos.pixelcamera.shared.Constants.COMPATIBILITY_PIXEL_CAMERA
import app.methos.pixelcamera.shared.sharedExtensionPatch
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.resourcePatch
import org.w3c.dom.Document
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

        var rowsAdded = 0
        listOf(
            "res/xml/camera_gm3_preferences.xml" to "androidx.preference.Preference",
            "res/xml/camera_preferences.xml" to "Preference",
        ).forEach { (path, rowTag) ->
            if (!get(path, false).exists()) return@forEach
            document(path).use { preferences ->
                if (addSettingsRow(preferences, rowTag)) rowsAdded++
            }
        }
        if (rowsAdded == 0) throw PatchException("Could not find the General settings category")
    }
}

/** Adds the row to the General category, after the Storage row when there is one. */
private fun addSettingsRow(preferences: Document, rowTag: String): Boolean {
    val elements = preferences.getElementsByTagName("*")
    val all = (0 until elements.length).map { elements.item(it) as Element }
    if (all.any { it.getAttribute("android:key") == PREFERENCE_KEY }) return true

    val general = all.firstOrNull { it.getAttribute("android:key") == "pref_category_general" } ?: return false
    val row = preferences.createElement(rowTag).apply {
        setAttribute("android:key", PREFERENCE_KEY)
        setAttribute("android:title", ROW_TITLE)
        setAttribute("android:summary", ROW_SUMMARY)
        appendChild(preferences.createElement("intent").apply {
            setAttribute("android:action", SETTINGS_ACTION)
        })
    }

    val storage = all.firstOrNull { it.getAttribute("android:key") == "pref_category_storage" && it.parentNode == general }
    // Rows here have explicit orders, so the order decides the position: take the one after Storage
    // and move the later rows down by one.
    storage?.getAttribute("android:order")?.toIntOrNull()?.let { storageOrder ->
        (0 until general.childNodes.length)
            .mapNotNull { general.childNodes.item(it) as? Element }
            .forEach { sibling ->
                val order = sibling.getAttribute("android:order").toIntOrNull() ?: return@forEach
                if (order > storageOrder) sibling.setAttribute("android:order", (order + 1).toString())
            }
        row.setAttribute("android:order", (storageOrder + 1).toString())
    }

    val after = storage?.nextSibling
    if (after != null) general.insertBefore(row, after) else general.appendChild(row)
    return true
}
