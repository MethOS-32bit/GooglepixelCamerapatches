package app.methos.pixelcamera.kadam.portrait

import app.methos.pixelcamera.kadam.kadamExtensionPatch
import app.methos.pixelcamera.shared.Constants.COMPATIBILITY_PIXEL_CAMERA_11_1

import app.morphe.patcher.patch.bytecodePatch
import app.methos.pixelcamera.kadam.PixelCameraPatchUtils

val portraitModeFixPatch = bytecodePatch(
    name = "Permanent Portrait Mode Fix",
    description = "Fixes front camera total blur and rear camera flat/bokeh-less portraits by routing portrait processing to Google's pure-TFLite monocular depth pipeline across all cameras.",
    default = true
) {
    dependsOn(kadamExtensionPatch)

    compatibleWith(COMPATIBILITY_PIXEL_CAMERA_11_1)
    execute {
        // Replaces portrait processing and device configuration classes with verified pure-TFLite implementations:
        // - qge: Routes all portrait captures unconditionally to zzd.e (kMonocular), enables matting, disables lancet upscaler
        // - qfz: Loads monocular depth model (midasnet) unconditionally on all cameras
        // - qfr: Forces Gouda EdgeTPU flags (n, o, p, q, r) to false
        // - qgh: Hardened PortraitSegmenterManager (synchronous init in a(), 1c33 fallback in b(), CPU/GPU retry)
        // - kov: EdgeTPU PD models nulled, gouda TPU flags disabled (was kic in 11.0)
        // - jex: Catshark bypass for portrait capture looks (was ioy in 11.0)
        PixelCameraPatchUtils.replaceClassesFromDexResource(this, "PortraitControllers.dex")

        // Hook klm feature flags and model routing via TomteInitHelper
        mutableClassDefByOrNull("Lksf;")?.let { clazz ->
            PixelCameraPatchUtils.hookKlmFlags(clazz)
            PixelCameraPatchUtils.hookKlmFlagA(clazz)
            PixelCameraPatchUtils.hookKlmFlagH(clazz)
            PixelCameraPatchUtils.hookKlmFlagR(clazz)
        }
    }
}
