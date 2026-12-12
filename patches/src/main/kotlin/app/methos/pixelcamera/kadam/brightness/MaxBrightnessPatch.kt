package app.methos.pixelcamera.kadam.brightness

import app.methos.pixelcamera.shared.Constants.COMPATIBILITY_PIXEL_CAMERA_11_1

import app.morphe.patcher.patch.resourcePatch
import app.methos.pixelcamera.kadam.PixelCameraPatchUtils
import app.methos.pixelcamera.kadam.looks.cameraLooksPatch

val maxBrightnessPatch = resourcePatch(
    name = "Max Display Brightness",
    description = "Enforces 100% display backlight exclusively on viewfinder activities while preserving default system brightness in Settings, with an in-app toggle in Camera Settings.",
    default = true
) {
    dependsOn(cameraLooksPatch)

    compatibleWith(COMPATIBILITY_PIXEL_CAMERA_11_1)

    execute {
        PixelCameraPatchUtils.injectMaxBrightnessPreferences(this)
    }
}
