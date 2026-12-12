package app.methos.pixelcamera.kadam.quality

import app.methos.pixelcamera.shared.Constants.COMPATIBILITY_PIXEL_CAMERA_11_1

import app.morphe.patcher.patch.resourcePatch
import app.methos.pixelcamera.kadam.PixelCameraPatchUtils
import app.methos.pixelcamera.kadam.looks.cameraLooksPatch

val proImageQualityPatch = resourcePatch(
    name = "Pro Image Quality & Denoise Tuning",
    description = "Adds in-app Camera Settings menus for JPEG Quality (100% Maximum Quality, 98% High Quality, 95% Stock) and Spatial Noise Reduction (Stock, Minimal, Off to preserve micro-textures).",
    default = true
) {
    dependsOn(cameraLooksPatch)

    compatibleWith(COMPATIBILITY_PIXEL_CAMERA_11_1)

    execute {
        PixelCameraPatchUtils.injectImageQualityPreferences(this)
        PixelCameraPatchUtils.injectPhotoTimestampPreferences(this)
    }
}
