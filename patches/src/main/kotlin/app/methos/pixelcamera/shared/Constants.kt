package app.methos.pixelcamera.shared

import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility

object Constants {
    const val PIXEL_CAMERA_PACKAGE = "com.google.android.GoogleCamera"

    val COMPATIBILITY_PIXEL_CAMERA = Compatibility(
        name = "Pixel Camera",
        packageName = PIXEL_CAMERA_PACKAGE,
        apkFileType = ApkFileType.APK,
        appIconColor = 0x1A73E8,
        targets = listOf(
            // Version the patch was developed and verified against.
            AppTarget(version = "11.1.040.982810059.19"),
            // Targets are located by strings and code shape rather than obfuscated
            // class names, so nearby releases will likely work as well.
            AppTarget(version = null, isExperimental = true),
        ),
    )
}
