package app.methos.pixelcamera.debug

import app.methos.pixelcamera.shared.Constants.COMPATIBILITY_PIXEL_CAMERA
import app.methos.pixelcamera.shared.addGeneralSettingsRow
import app.methos.pixelcamera.shared.sharedExtensionPatch
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourcePatch
import org.w3c.dom.Element

/*
 * Debug log: Settings > General > Debug log (a switch, off by default). While it is on, each camera
 * start writes Download/PixelCameraPatches/pixel-camera-debug-<date>-<time>.txt: a report (phone,
 * app version, the patch screens and services in the app, which patch features are switched on,
 * permissions, every setting of the camera and of the patches, speech recognition, the cameras),
 * then the camera app's own log (logcat for its process, so every patch's lines, the app's lines
 * and crashes) as it runs. The extension (debug.DebugLog) does the work; this patch adds a startup
 * provider that starts it and the switch.
 */

private const val EXTENSION_PACKAGE = "app.methos.pixelcamera.extension.debug"
private const val PREFERENCE_KEY = "pref_morphe_debug_log"

private val debugLogResourcePatch = resourcePatch {
    execute {
        document("AndroidManifest.xml").use { manifest ->
            val packageName = manifest.documentElement.getAttribute("package")
            val application = manifest.getElementsByTagName("application").item(0) as? Element
                ?: throw PatchException("The manifest has no application element")
            application.appendChild(
                manifest.createElement("provider").apply {
                    setAttribute("android:name", "$EXTENSION_PACKAGE.DebugLogStartup")
                    setAttribute("android:authorities", "$packageName.morphe.debuglog")
                    setAttribute("android:exported", "false")
                    // Start before the other patches' startup providers, to catch their first lines.
                    setAttribute("android:initOrder", "1000")
                },
            )
        }

        addGeneralSettingsRow(PREFERENCE_KEY, tag = { it.switch }) {
            setAttribute("android:title", "Debug log")
            setAttribute(
                "android:summary",
                "Write a log file for troubleshooting to Download/PixelCameraPatches each time the camera starts",
            )
            setAttribute("android:defaultValue", "false")
        }
    }
}

@Suppress("unused")
val debugLogPatch = bytecodePatch(
    name = "Debug log",
    description = "Adds Settings > General > Debug log. While it is on, the camera writes a troubleshooting " +
        "file to Download/PixelCameraPatches: phone and app details, patch features and settings, " +
        "permissions, speech recognition, the cameras, and the app's full log including crashes.",
) {
    compatibleWith(COMPATIBILITY_PIXEL_CAMERA)
    dependsOn(sharedExtensionPatch, debugLogResourcePatch)
}
