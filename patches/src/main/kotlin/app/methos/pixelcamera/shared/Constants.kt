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

    /** The same entry as the Google Photos patches from MGP Patch, so the app is listed once. */
    val COMPATIBILITY_GOOGLE_PHOTOS = app.morphe.patches.shared.compat.AppCompatibilities.GOOGLE_PHOTOS

    val COMPATIBILITY_YOUTUBE = Compatibility(
        name = "YouTube",
        packageName = "com.google.android.youtube",
        apkFileType = ApkFileType.APK,
        appIconColor = 0xFF0033,
        targets = listOf(
            AppTarget(version = "21.47.483"),
            // Hooks Android's MediaSession calls, which every version makes.
            AppTarget(version = null, isExperimental = true),
        ),
    )
}
