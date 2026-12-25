package app.methos.pixelcamera.gallery

import app.methos.pixelcamera.quickaccess.instructionList
import app.methos.pixelcamera.quickaccess.stringRef
import app.methos.pixelcamera.shared.Constants.COMPATIBILITY_PIXEL_CAMERA
import app.methos.pixelcamera.shared.addGeneralSettingsRow
import app.methos.pixelcamera.shared.sharedExtensionPatch
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourcePatch
import com.android.tools.smali.dexlib2.AccessFlags
import org.w3c.dom.Element

/*
 * Lets the user choose which app opens when the photo thumbnail next to the shutter is tapped,
 * instead of Google Photos.
 *
 * App changes:
 *  - The manifest gets the "Gallery app" screen (extension gallery.GalleryAppActivity), and
 *    <queries> entries for apps that view images and videos and for Google Photos' review actions,
 *    so the camera can list and start them (Android 11+ package visibility).
 *  - Settings > General gets a "Gallery app" row that opens that screen.
 *  - The method that starts the thumbnail's review intent (in the class that uses the
 *    "photos:filmstrip_transition_view" transition name; (Intent, View, Bitmap) → boolean) passes
 *    the intent through GalleryApp.configureReviewIntent first. For a Google Photos build under
 *    another package name (such as a patched Photos) it only changes the package; for any other app
 *    it becomes a plain VIEW intent. With nothing chosen it is left for Google Photos.
 *
 * The hook is added in finalize at the start of the method, so it runs before the Pro Manual
 * Controls patch's own hook there (which only acts on intents for Google Photos).
 */

private const val EXTENSION_PACKAGE = "app.methos.pixelcamera.extension.gallery"
private const val EXTENSION_CLASS = "Lapp/methos/pixelcamera/extension/gallery/GalleryApp;"
private const val SETTINGS_ACTION = "app.methos.pixelcamera.action.GALLERY_APP_SETTINGS"
private const val PREFERENCE_KEY = "pref_morphe_gallery_app"
private const val TRANSITION_NAME = "photos:filmstrip_transition_view"

private val galleryAppResourcePatch = resourcePatch {
    execute {
        document("AndroidManifest.xml").use { manifest ->
            val root = manifest.documentElement
            val application = manifest.getElementsByTagName("application").item(0) as? Element
                ?: throw PatchException("The manifest has no application element")

            application.appendChild(
                manifest.createElement("activity").apply {
                    setAttribute("android:name", "$EXTENSION_PACKAGE.GalleryAppActivity")
                    setAttribute("android:label", "Gallery app")
                    setAttribute("android:exported", "true")
                    setAttribute("android:excludeFromRecents", "true")
                    appendChild(
                        manifest.createElement("intent-filter").apply {
                            appendChild(manifest.createElement("action").apply {
                                setAttribute("android:name", SETTINGS_ACTION)
                            })
                            appendChild(manifest.createElement("category").apply {
                                setAttribute("android:name", "android.intent.category.DEFAULT")
                            })
                        },
                    )
                },
            )

            val queries = manifest.getElementsByTagName("queries").item(0) as? Element
                ?: manifest.createElement("queries").also { root.insertBefore(it, application) }
            // Google Photos builds under another package name (such as a patched Photos) handle the
            // review actions Pixel Camera uses for Google Photos.
            listOf(
                "android.provider.action.REVIEW",
                "android.provider.action.REVIEW_SECURE",
                "com.google.android.apps.photos.mars.api.ACTION_REVIEW",
                "com.google.android.apps.photos.mars.api.ACTION_REVIEW_SECURE",
            ).forEach { action ->
                queries.appendChild(
                    manifest.createElement("intent").apply {
                        appendChild(manifest.createElement("action").apply {
                            setAttribute("android:name", action)
                        })
                    },
                )
            }
            listOf("image/*", "video/*").forEach { mimeType ->
                queries.appendChild(
                    manifest.createElement("intent").apply {
                        appendChild(manifest.createElement("action").apply {
                            setAttribute("android:name", "android.intent.action.VIEW")
                        })
                        appendChild(manifest.createElement("data").apply {
                            setAttribute("android:mimeType", mimeType)
                        })
                    },
                )
            }
        }

        addGeneralSettingsRow(PREFERENCE_KEY, tag = { it.preference }) { document ->
            setAttribute("android:title", "Gallery app")
            setAttribute("android:summary", "The app that opens when you tap the photo thumbnail")
            appendChild(document.createElement("intent").apply {
                setAttribute("android:action", SETTINGS_ACTION)
            })
        }
    }
}

@Suppress("unused")
val galleryAppPatch = bytecodePatch(
    name = "Choose the gallery app",
    description = "Adds a setting to choose which app opens when you tap the photo thumbnail, instead of " +
        "Google Photos.",
) {
    compatibleWith(COMPATIBILITY_PIXEL_CAMERA)
    dependsOn(sharedExtensionPatch, galleryAppResourcePatch)

    finalize {
        val targets = mutableListOf<Pair<String, String>>()
        classDefForEach { classDef ->
            val usesTransition = classDef.methods.any { method ->
                method.instructionList().orEmpty().any { it.stringRef() == TRANSITION_NAME }
            }
            if (!usesTransition) return@classDefForEach
            classDef.methods
                .filter { it.returnType == "Z" }
                .filter {
                    it.parameterTypes.map { p -> p.toString() } ==
                        listOf("Landroid/content/Intent;", "Landroid/view/View;", "Landroid/graphics/Bitmap;")
                }
                .filter { method -> method.instructionList().orEmpty().any { it.stringRef() == TRANSITION_NAME } }
                .forEach { targets += classDef.type to it.name }
        }
        if (targets.size != 1) {
            throw PatchException("Could not find the method that opens the thumbnail's photo (found ${targets.size})")
        }

        val (classType, methodName) = targets.single()
        val method = mutableClassDefBy(classType).methods.first {
            it.name == methodName && it.returnType == "Z" &&
                it.parameterTypes.firstOrNull()?.toString() == "Landroid/content/Intent;"
        }
        val static = AccessFlags.STATIC.isSet(method.accessFlags)
        val intent = if (static) "p0" else "p1"
        val view = if (static) "p1" else "p2"
        method.addInstructions(
            0,
            """
                invoke-static {$intent, $view}, $EXTENSION_CLASS->configureReviewIntent(Landroid/content/Intent;Landroid/view/View;)Landroid/content/Intent;
                move-result-object $intent
            """.trimIndent(),
        )
    }
}
