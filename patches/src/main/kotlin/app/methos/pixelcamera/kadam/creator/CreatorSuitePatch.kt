package app.methos.pixelcamera.kadam.creator

import app.methos.pixelcamera.shared.Constants.COMPATIBILITY_PIXEL_CAMERA_11_1

import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.smali.toInstructions
import app.methos.pixelcamera.kadam.PixelCameraPatchUtils

import app.methos.pixelcamera.kadam.looks.cameraLooksPatch

val creatorSuitePatch = bytecodePatch(
    name = "Pixel Camera Creator Suite",
    description = "Enables Teleprompter HUD (Biotite), Live Audio VU Meter (Mica), and Social Framing Guides (Slate).",
    default = true
) {
    dependsOn(cameraLooksPatch)
    compatibleWith(COMPATIBILITY_PIXEL_CAMERA_11_1)
    execute {
        // ── 1. Unlock Creator Suite feature getters in kow.smali ─────────────────────────
        mutableClassDefByOrNull("Lkow;")?.let { clazz ->
            for (m in listOf("a", "b", "c", "d", "e", "f", "g")) {
                PixelCameraPatchUtils.forceReturnTrue(clazz, m)
            }
        }

        // ── 2. Neutralize 'Save to a project' button in kww.smali to prevent cloud crash ──
        mutableClassDefByOrNull("Lkww;")?.let { clazz ->
            PixelCameraPatchUtils.forceReturnFalse(clazz, "q")
            PixelCameraPatchUtils.forceReturnFalse(clazz, "u")
            PixelCameraPatchUtils.forceReturnVoid(clazz, "l")
            PixelCameraPatchUtils.forceReturnVoid(clazz, "k")
        }
    }
}
