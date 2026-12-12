package app.methos.pixelcamera.kadam

import app.morphe.patcher.patch.bytecodePatch

/**
 * Adds the runtime helpers of the patches ported from the Akshayykadam/Pixel-Camera bundle
 * (com.google.android.patch.cameralooks.*: TomteInitHelper and friends) to the app.
 *
 * Upstream, every patch called extendWith on the same dex, so it was merged once per selected
 * patch. Here the patches depend on this one, so it is merged once.
 *
 * The dex is upstream's prebuilt TomteInitHelper.dex; its sources are upstream's smali_patches
 * and java_patches directories. It embeds ProPatcher's native library (upstream jni/propatcher),
 * which TomteProPatcherLoader unpacks into the app's private code cache and loads.
 */
val kadamExtensionPatch = bytecodePatch {
    extendWith("kadam/TomteInitHelper.dex")
}
