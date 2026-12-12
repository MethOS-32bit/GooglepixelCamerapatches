package app.methos.pixelcamera.kadam.video

import app.methos.pixelcamera.shared.Constants.COMPATIBILITY_PIXEL_CAMERA_11_1

import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.smali.ExternalLabel
import app.methos.pixelcamera.kadam.PixelCameraPatchUtils
import app.methos.pixelcamera.kadam.looks.cameraLooksPatch

val hdr10BitVideoPatch = bytecodePatch(
    name = "4K 60 FPS 10-bit HDR & Log Video",
    description = "Enables 10-bit HDR and Amethyst Log video where supported. Uses stock video-session capabilities on the Pixel 10 family.",
    default = true
) {
    dependsOn(cameraLooksPatch)

    compatibleWith(COMPATIBILITY_PIXEL_CAMERA_11_1)
    execute {
        // Preserve the stock device predicate on Pixel 10 and use the backport elsewhere.
        mutableClassDefByOrNull("Lvku;")?.methods?.firstOrNull {
            it.name == "f" && it.parameterTypes.isEmpty() && it.returnType == "Z"
        }?.let { method ->
            val stock = method.implementation?.instructions?.firstOrNull() ?: return@let
            method.addInstructionsWithLabels(
                0,
                """
                    invoke-static {}, Lcom/google/android/patch/cameralooks/TomteInitHelper;->isPixel10Family()Z
                    move-result v0
                    if-nez v0, :stock_hdr60
                    invoke-static {}, Lcom/google/android/patch/cameralooks/TomteInitHelper;->is60FpsHdrSupported()Z
                    move-result v0
                    return v0
                """.trimIndent(),
                ExternalLabel("stock_hdr60", stock)
            )
        }

        mutableClassDefByOrNull("Lksf;")?.let { clazz ->
            PixelCameraPatchUtils.hookKlmFlags(clazz)
        }
    }
}
