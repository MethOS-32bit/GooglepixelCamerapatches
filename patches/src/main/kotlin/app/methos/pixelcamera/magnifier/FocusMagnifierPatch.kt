package app.methos.pixelcamera.magnifier

import app.methos.pixelcamera.shared.Constants.COMPATIBILITY_PIXEL_CAMERA
import app.methos.pixelcamera.shared.addGeneralSettingsRow
import app.methos.pixelcamera.shared.sharedExtensionPatch
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourcePatch
import org.w3c.dom.Element

/*
 * Focus magnifier: a draggable round loupe over the viewfinder that shows the area under its
 * centre magnified 2× to 10×, to check focus. Tapping it focuses there.
 *
 * Almost everything runs in the extension (magnifier.FocusMagnifier): a content provider starts it
 * with the app, and it adds the loupe and a button to the camera activity when it resumes. This patch
 * adds the provider, the settings screen and two Settings > General rows (an on/off switch and the
 * settings).
 *
 * Pixel Camera doesn't draw the preview into its viewfinder SurfaceView's own surface (so PixelCopy
 * finds no data there): it posts each frame as a HardwareBuffer on a child SurfaceControl
 * ("gca-viewfinder-sc") through SurfaceControlBufferFlinger.d(buffer, crop, destination, transform,
 * dataspace, timestamp). The one app change is a call at the start of that method that hands each
 * frame to the extension, which draws the magnified part of it.
 * The extension also adds a button at the top right of the viewfinder that turns it on and off.
 */

private const val EXTENSION_PACKAGE = "app.methos.pixelcamera.extension.magnifier"
private const val SETTINGS_ACTION = "app.methos.pixelcamera.action.FOCUS_MAGNIFIER_SETTINGS"
private const val PREFERENCE_KEY = "pref_morphe_focus_magnifier"
// Read by MagnifierSettings through AppSwitches; the viewfinder button changes it too.
private const val SWITCH_KEY = "pref_morphe_focus_magnifier_enabled"

private const val BUFFER_FLINGER =
    "Lcom/google/android/apps/camera/viewfindereffects/bufferflinger/SurfaceControlBufferFlinger;"
private const val FRAME_HOOK = "Lapp/methos/pixelcamera/extension/magnifier/FocusMagnifier;->onViewfinderBuffer(" +
    "Landroid/hardware/HardwareBuffer;Landroid/graphics/Rect;Landroid/graphics/Rect;II)V"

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
            setAttribute("android:title", "Focus magnifier settings")
            setAttribute("android:summary", "Magnification, size and the viewfinder button")
            appendChild(document.createElement("intent").apply {
                setAttribute("android:action", SETTINGS_ACTION)
            })
        }
        // Added after the settings row so that it shows above it.
        addGeneralSettingsRow(SWITCH_KEY, tag = { it.switch }) {
            setAttribute("android:title", "Focus magnifier")
            setAttribute("android:summary", "A draggable 2× to 10× magnifier over the viewfinder to check focus")
            setAttribute("android:defaultValue", "false")
        }
    }
}

@Suppress("unused")
val focusMagnifierPatch = bytecodePatch(
    name = "Focus magnifier",
    description = "Adds a focus magnifier, turned on in Settings > General or with a button on the viewfinder: " +
        "a round magnifier (2× to 10×) over the viewfinder shows the middle up close to check focus. Drag it to " +
        "check another spot; tap it to focus there.",
) {
    compatibleWith(COMPATIBILITY_PIXEL_CAMERA)
    dependsOn(sharedExtensionPatch, focusMagnifierResourcePatch)

    // finalize, not execute: "Camera Looks Backport" also changes this method (around its native call).
    finalize {
        if (classDefByOrNull(BUFFER_FLINGER) == null) {
            throw PatchException("Could not find the viewfinder buffer flinger")
        }
        val display = mutableClassDefBy(BUFFER_FLINGER).methods.firstOrNull { method ->
            method.returnType == "Z" && method.parameterTypes.map { it.toString() } == listOf(
                "Landroid/hardware/HardwareBuffer;", "Landroid/graphics/Rect;", "Landroid/graphics/Rect;", "I", "I", "J",
            )
        } ?: throw PatchException("Could not find the method that shows viewfinder frames")
        // p1 buffer, p2 crop, p3 destination, p4 transform, p5 dataspace (p6-p7: timestamp).
        display.addInstructions(0, "invoke-static/range {p1 .. p5}, $FRAME_HOOK")
    }
}
