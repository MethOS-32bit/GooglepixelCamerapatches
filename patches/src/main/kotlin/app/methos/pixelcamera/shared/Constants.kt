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

    /**
     * Only Pixel Camera 11.1.040.982810059.19. For the patches ported from the
     * Akshayykadam/Pixel-Camera bundle, which name the app's obfuscated classes directly
     * (Lksf;, Lvku;, ...) and replace whole classes, so they can't work on another release.
     */
    val COMPATIBILITY_PIXEL_CAMERA_11_1 = Compatibility(
        name = "Pixel Camera",
        packageName = PIXEL_CAMERA_PACKAGE,
        apkFileType = ApkFileType.APK,
        appIconColor = 0x1A73E8,
        targets = listOf(AppTarget(version = "11.1.040.982810059.19")),
    )

    const val GOOGLE_PHOTOS_PACKAGE = "com.google.android.apps.photos"

    val COMPATIBILITY_GOOGLE_PHOTOS = Compatibility(
        name = "Google Photos",
        packageName = GOOGLE_PHOTOS_PACKAGE,
        apkFileType = ApkFileType.APKM,
        appIconColor = 0x4285F4,
        targets = listOf(
            AppTarget(version = "8.3.0.1035852144"),
            // Found by strings and code shape, not obfuscated names.
            AppTarget(version = null, isExperimental = true),
        ),
    )
}
