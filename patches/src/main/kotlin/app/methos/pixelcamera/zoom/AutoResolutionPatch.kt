package app.methos.pixelcamera.zoom

import app.methos.pixelcamera.quickaccess.fieldRef
import app.methos.pixelcamera.quickaccess.instructionList
import app.methos.pixelcamera.quickaccess.methodRef
import app.methos.pixelcamera.quickaccess.stringRef
import app.methos.pixelcamera.shared.Constants.COMPATIBILITY_PIXEL_CAMERA
import app.methos.pixelcamera.shared.addGeneralSettingsRow
import app.methos.pixelcamera.shared.cameraRequestHooksPatch
import app.methos.pixelcamera.shared.enableExtensionFeature
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourcePatch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.reference.FieldReference

/*
 * 12 MP when zoomed in: with 50 MP selected, zooming to 5x or more switches the camera's resolution
 * to 12 MP, and zooming back out switches it back (see the extension, zoom.AutoResolution).
 *
 * The patch hands the extension two things when they are created:
 *  - the app's current-zoom observable: the field that its error logger prints as "currentZoom=%f",
 *    stored by that class's constructor;
 *  - the capture-resolution setting: the observable a constructor gets for the setting declared with
 *    the key "pref_capture_resolution" and stores in a field.
 * The extension checks the zoom on each new preview request (cameraRequestHooksPatch).
 */

private const val EXTENSION = "Lapp/methos/pixelcamera/extension/zoom/AutoResolution;"
private const val PREFERENCE_KEY = "pref_morphe_auto_12mp"

private val autoResolutionSettingPatch = resourcePatch {
    execute {
        addGeneralSettingsRow(PREFERENCE_KEY, tag = { it.switch }) {
            setAttribute("android:title", "12 MP when zoomed in")
            setAttribute(
                "android:summary",
                "With 50 MP selected, use 12 MP at 5× zoom and more (the telephoto camera), and 50 MP again when you zoom out",
            )
            setAttribute("android:defaultValue", "true")
        }
    }
}

@Suppress("unused")
val autoResolutionPatch = bytecodePatch(
    name = "12 MP when zoomed in",
    description = "With 50 MP selected, switches to 12 MP while zoomed to 5× or more (where 50 MP shots can " +
        "fail on the telephoto camera) and back to 50 MP when you zoom out. Adds a switch in Settings > General.",
) {
    compatibleWith(COMPATIBILITY_PIXEL_CAMERA)
    dependsOn(cameraRequestHooksPatch, autoResolutionSettingPatch)

    execute {
        enableExtensionFeature(EXTENSION)

        // The zoom observable: the field read right before "currentZoom=%f" is logged.
        var zoomField: FieldReference? = null
        // The resolution setting's static field: set in a <clinit> right after "pref_capture_resolution".
        var settingKey: FieldReference? = null
        classDefForEach { classDef ->
            classDef.methods.forEach { m ->
                val code = m.instructionList() ?: return@forEach
                code.forEachIndexed { i, ins ->
                    when (ins.stringRef()) {
                        "currentZoom=%f" -> if (zoomField == null) {
                            zoomField = (i downTo 0).map { code[it] }.firstOrNull {
                                it.opcode == Opcode.IGET_OBJECT && it.fieldRef()?.definingClass == classDef.type
                            }?.fieldRef()
                        }
                        "pref_capture_resolution" -> if (settingKey == null && m.name == "<clinit>") {
                            settingKey = (i until code.size).map { code[it] }.firstOrNull {
                                it.opcode == Opcode.SPUT_OBJECT
                            }?.fieldRef()
                        }
                    }
                }
            }
        }
        val zoom = zoomField ?: throw PatchException("Could not find the current zoom")
        val key = settingKey ?: throw PatchException("Could not find the resolution setting")

        // Constructor of the zoom holder: hand over the field at the end.
        mutableClassDefBy(zoom.definingClass).methods.filter { it.name == "<init>" }.forEach { ctor ->
            val code = ctor.instructionList()!!
            if (code.none { it.opcode == Opcode.IPUT_OBJECT && it.fieldRef()?.name == zoom.name }) return@forEach
            val end = code.indexOfLast { it.opcode == Opcode.RETURN_VOID }
            ctor.addInstructions(
                end,
                """
                    iget-object v0, p0, ${zoom.definingClass}->${zoom.name}:${zoom.type}
                    invoke-static {v0}, $EXTENSION->onZoomSource(Ljava/lang/Object;)V
                """,
            )
        }

        // The constructor that gets the setting's observable (sget key; invoke ...; move-result; iput).
        var hooked = 0
        val holders = mutableListOf<String>()
        classDefForEach { classDef ->
            if (classDef.methods.any { m ->
                    m.name == "<init>" && m.instructionList().orEmpty().any {
                        it.opcode == Opcode.SGET_OBJECT && it.fieldRef()?.let { f ->
                            f.definingClass == key.definingClass && f.name == key.name
                        } == true
                    }
                }
            ) holders += classDef.type
        }
        holders.forEach { type ->
            mutableClassDefBy(type).methods.filter { it.name == "<init>" }.forEach { ctor ->
                val code = ctor.instructionList()!!
                val sget = code.indexOfFirst {
                    it.opcode == Opcode.SGET_OBJECT && it.fieldRef()?.name == key.name &&
                        it.fieldRef()?.definingClass == key.definingClass
                }
                if (sget < 0) return@forEach
                val call = (sget until minOf(code.size, sget + 4)).firstOrNull {
                    code[it].methodRef() != null
                } ?: return@forEach
                val store = (call until minOf(code.size, call + 4)).map { code[it] }.firstOrNull {
                    it.opcode == Opcode.IPUT_OBJECT && it.fieldRef()?.definingClass == type
                }?.fieldRef() ?: return@forEach
                val end = code.indexOfLast { it.opcode == Opcode.RETURN_VOID }
                ctor.addInstructions(
                    end,
                    """
                        iget-object v0, p0, ${store.definingClass}->${store.name}:${store.type}
                        invoke-static {v0}, $EXTENSION->onSetting(Ljava/lang/Object;)V
                    """,
                )
                hooked++
            }
        }
        if (hooked == 0) throw PatchException("Could not find where the resolution setting is kept")
    }
}
