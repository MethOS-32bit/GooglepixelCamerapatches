package app.methos.pixelcamera.kadam.photosaving

import app.methos.pixelcamera.kadam.kadamExtensionPatch
import app.methos.pixelcamera.shared.Constants.COMPATIBILITY_PIXEL_CAMERA_11_1
import app.methos.pixelcamera.shared.addGeneralSettingsRow
import app.methos.pixelcamera.shared.sharedExtensionPatch
import app.methos.pixelcamera.kadam.PixelCameraPatchUtils
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourcePatch
import app.morphe.patcher.util.smali.ExternalLabel

private const val FLAGS_HELPER = "Lcom/google/android/patch/cameralooks/TomteInitHelper;"
private const val GUARD = "Lapp/methos/pixelcamera/extension/camera/SavingFixFlags;"

private val savingFixSettingResourcePatch = resourcePatch {
    execute {
        addGeneralSettingsRow("pref_morphe_pixel10_saving_flags", tag = { it.switch }) {
            setAttribute("android:title", "Pixel 10 12 MP saving fix")
            setAttribute(
                "android:summary",
                "Turns off Flare removal, Eclipse exposure and two other features so 12 MP photos save. " +
                    "Turn this off if 50 MP shots crash the camera. Applies when the camera restarts.",
            )
            setAttribute("android:defaultValue", "true")
        }
    }
}

val photoSavingFixPatch = bytecodePatch(
    name = "Pixel 10 Photo Saving Fix",
    description = "Resolves Pixel 10 & Pro 12MP photos not saving by disabling failing Flare Removal (ceftazidime) and Eclipse AE, mapping binned RAW stream dimensions, and guarding telephoto streams. " +
        "Adds Settings > General > Pixel 10 12 MP saving fix to turn the disabled features back on (for 50 MP).",
    default = true
) {
    dependsOn(kadamExtensionPatch, sharedExtensionPatch, savingFixSettingResourcePatch)

    compatibleWith(COMPATIBILITY_PIXEL_CAMERA_11_1)
    execute {
        // Hook klm feature flags and binned RAW dimension fallbacks
        mutableClassDefByOrNull("Lksf;")?.let { clazz ->
            PixelCameraPatchUtils.hookKlmFlags(clazz)
            PixelCameraPatchUtils.hookKlmFlagA(clazz)
        }

        // The setting: with it off, the four disabled features keep Google's value (-1 = no override).
        mutableClassDefByOrNull(FLAGS_HELPER)?.methods?.firstOrNull {
            it.name == "getFlagOverride" && it.parameterTypes.map(Any::toString) == listOf("Ljava/lang/String;")
        }?.let { method ->
            val first = method.implementation!!.instructions.first()
            method.addInstructionsWithLabels(
                0,
                """
                    invoke-static {p0}, $GUARD->keepDefault(Ljava/lang/String;)Z
                    move-result v0
                    if-eqz v0, :override
                    const/4 v0, -0x1
                    return v0
                """,
                ExternalLabel("override", first),
            )
        }

        // Patch Lvfa to synchronize CLOCK_BOOTTIME vs CLOCK_MONOTONIC and enforce >= 8.33ms tolerance
        mutableClassDefByOrNull("Lvfa;")?.let { clazz ->
            PixelCameraPatchUtils.patchVfaTimestampSync(clazz)
        }

        // Patch Lwst to pass 8.33ms tolerance (v14, v15) instead of 0 to Lvfa
        mutableClassDefByOrNull("Lwst;")?.let { clazz ->
            PixelCameraPatchUtils.patchWstTolerance(clazz)
        }
    }
}
