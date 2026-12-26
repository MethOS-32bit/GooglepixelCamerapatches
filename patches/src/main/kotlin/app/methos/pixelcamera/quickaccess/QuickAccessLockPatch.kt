package app.methos.pixelcamera.quickaccess

import app.methos.pixelcamera.shared.Constants.COMPATIBILITY_PIXEL_CAMERA
import app.methos.pixelcamera.shared.addGeneralSettingsRow
import app.methos.pixelcamera.shared.cameraRequestHooksPatch
import app.methos.pixelcamera.shared.enableExtensionFeature
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourcePatch

/*
 * Keep quick access controls open: Settings > General gets a switch; while it is on, the extension
 * (quickaccess.QuickAccessLock) opens the Quick access panel when the camera starts and again
 * whenever it closes, through the shared Quick access controller hook (QuickAccessPanel). Whether
 * the panel is open comes from the Quick access save and erase buttons patch's panel hooks.
 */

private const val LOCK = "Lapp/methos/pixelcamera/extension/quickaccess/QuickAccessLock;"
private const val PREFERENCE_KEY = "pref_morphe_quick_access_lock"

private val quickAccessLockResourcePatch = resourcePatch {
    execute {
        addGeneralSettingsRow(PREFERENCE_KEY, tag = { it.switch }) {
            setAttribute("android:title", "Keep quick access controls open")
            setAttribute("android:summary", "Lock the Quick access panel open on the viewfinder, so its sliders stay on screen")
            setAttribute("android:defaultValue", "false")
        }
    }
}

@Suppress("unused")
val quickAccessLockPatch = bytecodePatch(
    name = "Lock quick access controls open",
    description = "Adds Settings > General > Keep quick access controls open: the Quick access panel opens when " +
        "the camera starts and reopens whenever it closes, so its sliders stay on screen. Includes the Quick " +
        "access save and erase buttons patch.",
) {
    compatibleWith(COMPATIBILITY_PIXEL_CAMERA)
    dependsOn(cameraRequestHooksPatch, quickAccessSaveErasePatch, quickAccessControllerPatch, quickAccessLockResourcePatch)

    execute {
        enableExtensionFeature(LOCK)
    }
}
