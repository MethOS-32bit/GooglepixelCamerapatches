package app.methos.pixelcamera.shared

import app.morphe.patcher.patch.bytecodePatch

/**
 * Adds the extension (the Java code in extension/src) to the app. Patches that use extension classes
 * depend on this, so the extension is merged once however many of them are selected.
 */
val sharedExtensionPatch = bytecodePatch {
    extendWith("extensions/pixelcamera.mpe")
}
