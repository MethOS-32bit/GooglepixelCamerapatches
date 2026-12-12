package app.methos.pixelcamera.shared

import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.ResourcePatchContext
import org.w3c.dom.Document
import org.w3c.dom.Element

/** The settings screens: the current one (GM3) and the older one, with their row element names. */
private val settingsScreens = listOf(
    SettingsScreen(
        "res/xml/camera_gm3_preferences.xml",
        preference = "androidx.preference.Preference",
        switch = "com.google.android.apps.camera.ui.preference.ManagedSwitchPreferenceCompat",
    ),
    SettingsScreen(
        "res/xml/camera_preferences.xml",
        preference = "Preference",
        switch = "com.google.android.apps.camera.ui.preference.ManagedSwitchPreference",
    ),
)

class SettingsScreen(val path: String, val preference: String, val switch: String)

/**
 * Adds a row to Settings > General on every settings screen, right after Storage.
 * [tag] picks the row element for a screen; [configure] sets its attributes and children.
 */
fun ResourcePatchContext.addGeneralSettingsRow(
    key: String,
    tag: (SettingsScreen) -> String,
    configure: Element.(Document) -> Unit,
) {
    var added = 0
    settingsScreens.forEach { screen ->
        // copy = true: with on-request decoding (UPM, Morphe 2.8) only that decodes the file; false gives a path
        // that does not exist yet.
        if (!get(screen.path, true).exists()) return@forEach
        document(screen.path).use { preferences ->
            if (addRow(preferences, key, tag(screen), configure)) added++
        }
    }
    if (added == 0) throw PatchException("Could not find the General settings category")
}

private fun addRow(preferences: Document, key: String, tag: String, configure: Element.(Document) -> Unit): Boolean {
    val elements = preferences.getElementsByTagName("*")
    val all = (0 until elements.length).map { elements.item(it) as Element }
    if (all.any { it.getAttribute("android:key") == key }) return true

    val general = all.firstOrNull { it.getAttribute("android:key") == "pref_category_general" } ?: return false
    val row = preferences.createElement(tag).apply {
        setAttribute("android:key", key)
        configure(preferences)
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
