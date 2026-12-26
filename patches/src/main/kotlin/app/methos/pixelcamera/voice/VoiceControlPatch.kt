package app.methos.pixelcamera.voice

import app.methos.pixelcamera.quickaccess.addMethod
import app.methos.pixelcamera.quickaccess.instructionList
import app.methos.pixelcamera.quickaccess.invoke
import app.methos.pixelcamera.quickaccess.methodRef
import app.methos.pixelcamera.quickaccess.quickAccessControllerPatch
import app.methos.pixelcamera.quickaccess.quickAccessSaveErasePatch
import app.methos.pixelcamera.quickaccess.stringRef
import app.methos.pixelcamera.shared.Constants.COMPATIBILITY_PIXEL_CAMERA
import app.methos.pixelcamera.shared.addGeneralSettingsRow
import app.methos.pixelcamera.shared.cameraRequestHooksPatch
import app.methos.pixelcamera.shared.enableExtensionFeature
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.patch.BytecodePatchContext
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourcePatch
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import org.w3c.dom.Element

/*
 * Voice control: a mic button on the viewfinder; tap it and say a command. Recognition is Android's
 * on-device speech recognition (offline). The extension (voice.VoiceControl) does the work; this
 * patch wires it in:
 *
 *  - The manifest gets the settings screen (with the command list), Settings > General a "Voice
 *    control" row, and a <queries> entry for speech recognition services.
 *  - Pixel Camera's remote control key receiver (the one a Pixel Watch's camera remote talks to,
 *    registered for "com.google.android.apps.camera.remotecontrol.remotekey") is reported to the
 *    extension when it is created, so the shutter, record and focus commands press the same keys.
 *  - Pixel Camera's zoom controller (the class whose zoomTo animation the zoom buttons use) reports
 *    itself when it is created and implements voice.ZoomController: the current zoom, zoomTo (the
 *    same call a zoom button tap makes), and the zoom limits from its ZoomUiConfig.
 *  - Focus distances go through the shared manual focus code (camera request hooks); Quick access
 *    sliders through the Quick access controller (Quick access save and erase buttons patch).
 *
 * The receiver and zoom hooks are made in finalize: the ported "10x Viewfinder Quick Zoom" patch
 * replaces classes of the zoom code with its own copies.
 */

private const val EXTENSION_PACKAGE = "app.methos.pixelcamera.extension.voice"
private const val VOICE = "Lapp/methos/pixelcamera/extension/voice/VoiceControl;"
private const val VOICE_FOCUS = "Lapp/methos/pixelcamera/extension/voice/VoiceFocus;"
private const val ZOOM_CONTROLLER = "Lapp/methos/pixelcamera/extension/voice/ZoomController;"
private const val SETTINGS_ACTION = "app.methos.pixelcamera.action.VOICE_CONTROL_SETTINGS"
private const val PREFERENCE_KEY = "pref_morphe_voice_control"
private const val REMOTE_KEY_ACTION = "com.google.android.apps.camera.remotecontrol.remotekey"
private const val BROADCAST_RECEIVER = "Landroid/content/BroadcastReceiver;"
private const val ZOOM_UI_CONFIG = "ZoomUiConfig(targetConfig="

private val voiceControlResourcePatch = resourcePatch {
    execute {
        document("AndroidManifest.xml").use { manifest ->
            val root = manifest.documentElement
            val application = manifest.getElementsByTagName("application").item(0) as? Element
                ?: throw PatchException("The manifest has no application element")
            application.appendChild(
                manifest.createElement("activity").apply {
                    setAttribute("android:name", "$EXTENSION_PACKAGE.VoiceSettingsActivity")
                    setAttribute("android:label", "Voice control")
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

            // Android's voice input screen, used when listening in the viewfinder fails.
            application.appendChild(
                manifest.createElement("activity").apply {
                    setAttribute("android:name", "$EXTENSION_PACKAGE.VoiceInputActivity")
                    setAttribute("android:exported", "false")
                    setAttribute("android:excludeFromRecents", "true")
                    setAttribute("android:theme", "@android:style/Theme.Translucent.NoTitleBar")
                },
            )

            // Package visibility: the speech recognition service, for the non-on-device fallback.
            val queries = manifest.createElement("queries")
            queries.appendChild(manifest.createElement("intent").apply {
                appendChild(manifest.createElement("action").apply {
                    setAttribute("android:name", "android.speech.RecognitionService")
                })
            })
            queries.appendChild(manifest.createElement("intent").apply {
                appendChild(manifest.createElement("action").apply {
                    setAttribute("android:name", "android.speech.action.RECOGNIZE_SPEECH")
                })
            })
            root.insertBefore(queries, application)

            val hasRecordAudio = (0 until manifest.getElementsByTagName("uses-permission").length).any {
                (manifest.getElementsByTagName("uses-permission").item(it) as Element)
                    .getAttribute("android:name") == "android.permission.RECORD_AUDIO"
            }
            if (!hasRecordAudio) {
                root.insertBefore(manifest.createElement("uses-permission").apply {
                    setAttribute("android:name", "android.permission.RECORD_AUDIO")
                }, application)
            }
        }

        addGeneralSettingsRow(PREFERENCE_KEY, tag = { it.preference }) { document ->
            setAttribute("android:title", "Voice control")
            setAttribute("android:summary", "Control the camera by voice, offline: shutter, zoom, focus, modes and settings")
            appendChild(document.createElement("intent").apply {
                setAttribute("android:action", SETTINGS_ACTION)
            })
        }
    }
}

@Suppress("unused")
val voiceControlPatch = bytecodePatch(
    name = "Voice control",
    description = "Adds a mic button to the viewfinder: tap it and say a command, recognised offline. Take " +
        "photos, record, zoom, focus, switch camera and mode, move Quick access sliders, and tap any button " +
        "or setting by name. Settings > General > Voice control lists the commands. Includes the Quick " +
        "access save and erase buttons patch.",
) {
    compatibleWith(COMPATIBILITY_PIXEL_CAMERA)
    dependsOn(cameraRequestHooksPatch, quickAccessSaveErasePatch, quickAccessControllerPatch, voiceControlResourcePatch)

    execute {
        enableExtensionFeature(VOICE)
        enableExtensionFeature(VOICE_FOCUS)
    }

    finalize {
        hookRemoteKeys()
        hookZoomController()
    }
}

/** Reports Pixel Camera's remote control key receiver to the extension when it is created. */
private fun BytecodePatchContext.hookRemoteKeys() {
    // The class that registers the receiver: it uses the action string and has a receiver field.
    var owner: String? = null
    classDefForEach { classDef ->
        if (owner != null) return@classDefForEach
        if (classDef.fields.none { it.type == BROADCAST_RECEIVER && !AccessFlags.STATIC.isSet(it.accessFlags) }) {
            return@classDefForEach
        }
        if (classDef.methods.any { m -> m.instructionList().orEmpty().any { it.stringRef() == REMOTE_KEY_ACTION } }) {
            owner = classDef.type
        }
    }
    val type = owner ?: throw PatchException("Could not find Pixel Camera's remote control key receiver")
    val clazz = mutableClassDefBy(type)
    var hooked = 0
    clazz.methods.filter { it.name == "<init>" }.forEach { constructor ->
        val instructions = constructor.instructions.toList()
        instructions.indices.reversed().forEach { index ->
            val instruction = instructions[index]
            val field = instruction.fieldRef() ?: return@forEach
            if (instruction.opcode != Opcode.IPUT_OBJECT || field.definingClass != type || field.type != BROADCAST_RECEIVER) {
                return@forEach
            }
            val value = (instruction as TwoRegisterInstruction).registerA
            constructor.addInstructions(
                index + 1,
                invoke("invoke-static", listOf(value), "$VOICE->onRemoteKeyReceiver($BROADCAST_RECEIVER)V"),
            )
            hooked++
        }
    }
    if (hooked == 0) throw PatchException("Could not find where the remote control key receiver is created")
}

/** Makes Pixel Camera's zoom controller implement voice.ZoomController and report itself. */
private fun BytecodePatchContext.hookZoomController() {
    // ZoomUiConfig(targetConfig, defaultZoom, normalizationFactor, minZoom, maxZoom, reset): the
    // float fields in the order its toString prints them.
    var configType: String? = null
    var configFloats: List<FieldReference> = emptyList()
    classDefForEach { classDef ->
        if (configType != null) return@classDefForEach
        val toString = classDef.methods.firstOrNull { it.name == "toString" && it.parameterTypes.isEmpty() }
            ?: return@classDefForEach
        val instructions = toString.instructionList().orEmpty()
        if (instructions.none { it.stringRef()?.startsWith(ZOOM_UI_CONFIG) == true }) return@classDefForEach
        configType = classDef.type
        configFloats = instructions.mapNotNull { it.fieldRef() }.filter { it.type == "F" && it.definingClass == classDef.type }
    }
    val config = configType ?: throw PatchException("Could not find Pixel Camera's zoom configuration")
    if (configFloats.size != 4) throw PatchException("Unexpected zoom configuration fields: $configFloats")
    val (_, normalization, minZoom, maxZoom) = configFloats

    // The zoom controller: the class whose static method starts the "zoomTo" animation.
    var controllerType: String? = null
    var zoomTo: com.android.tools.smali.dexlib2.iface.Method? = null
    classDefForEach { classDef ->
        if (controllerType != null) return@classDefForEach
        val method = classDef.methods.firstOrNull { m ->
            AccessFlags.STATIC.isSet(m.accessFlags) && m.parameterTypes.firstOrNull()?.toString() == classDef.type &&
                m.instructionList().orEmpty().any { it.stringRef() == "zoomTo" }
        } ?: return@classDefForEach
        controllerType = classDef.type
        zoomTo = method
    }
    val controller = controllerType ?: throw PatchException("Could not find Pixel Camera's zoom controller")
    val animate = zoomTo!!
    val parameters = animate.parameterTypes.map { it.toString() }
    if (parameters.size != 7 || parameters[0] != controller || parameters[1] != "F" || parameters[2] != "F" ||
        parameters[3] != "I" || parameters[6] != "I" || !parameters[4].startsWith("L") || !parameters[5].startsWith("L")
    ) {
        throw PatchException("Unexpected zoomTo method: $parameters")
    }
    val zoomToReference = "$controller->${animate.name}(${parameters.joinToString("")})${animate.returnType}"

    val controllerClass = classDefBy(controller)
    val currentZoom = findCurrentZoom(controllerClass)
    val configLoad = findConfigLoad(controllerClass, config)

    val clazz = mutableClassDefBy(controller)
    clazz.interfaces.add(ZOOM_CONTROLLER)
    val public = AccessFlags.PUBLIC.value or AccessFlags.FINAL.value
    // Registers: locals first, then this, then parameters.
    clazz.addMethod(
        "morpheCurrentZoom", emptyList(), "Ljava/lang/Float;", public, registers = 2,
        """
            iget-object v0, v1, ${currentZoom.field}
            ${currentZoom.invokeOpcode} {v0}, ${currentZoom.getter}
            move-result-object v0
            check-cast v0, Ljava/lang/Float;
            return-object v0
        """,
    )
    clazz.addMethod(
        "morpheZoomRange", emptyList(), "[F", public, registers = 5,
        """
            ${configLoad.fields.mapIndexed { i, field -> "iget-object v0, ${if (i == 0) "v4" else "v0"}, $field" }.joinToString("\n")}
            ${configLoad.invokeOpcode} {v0}, ${configLoad.getter}
            move-result-object v0
            if-eqz v0, :none
            check-cast v0, $config
            const/4 v1, 0x3
            new-array v1, v1, [F
            iget v2, v0, ${normalization.reference()}
            const/4 v3, 0x0
            aput v2, v1, v3
            iget v2, v0, ${minZoom.reference()}
            const/4 v3, 0x1
            aput v2, v1, v3
            iget v2, v0, ${maxZoom.reference()}
            const/4 v3, 0x2
            aput v2, v1, v3
            return-object v1
            :none
            const/4 v1, 0x0
            return-object v1
        """,
    )
    // As a zoom button tap does: zoomTo(this, from, to, 0, null, null, 0x1c): the flags pick the
    // default animation and listeners.
    clazz.addMethod(
        "morpheZoomTo", listOf("F", "F"), "V", public, registers = 10,
        """
            move-object v0, v7
            move v1, v8
            move v2, v9
            const/4 v3, 0x0
            const/4 v4, 0x0
            const/4 v5, 0x0
            const/16 v6, 0x1c
            invoke-static/range {v0 .. v6}, $zoomToReference
            return-void
        """,
    )

    // Report the controller right after its super constructor call.
    val superType = controllerClass.superclass
    val constructors = clazz.methods.filter { it.name == "<init>" }
    if (constructors.isEmpty()) throw PatchException("The zoom controller has no constructor")
    constructors.forEach { constructor ->
        val instructions = constructor.instructions
        val superCall = instructions.indexOfFirst { instruction ->
            val ref = instruction.methodRef() ?: return@indexOfFirst false
            (instruction.opcode == Opcode.INVOKE_DIRECT || instruction.opcode == Opcode.INVOKE_DIRECT_RANGE) &&
                ref.name == "<init>" && ref.definingClass == superType
        }
        if (superCall < 0) throw PatchException("Could not find the zoom controller's super constructor call")
        val thisRegister = when (val call = instructions[superCall]) {
            is FiveRegisterInstruction -> call.registerC
            is RegisterRangeInstruction -> call.startRegister
            else -> throw PatchException("Unexpected super constructor call: $call")
        }
        constructor.addInstructions(
            superCall + 1,
            invoke("invoke-static", listOf(thisRegister), "$VOICE->onZoomController(Ljava/lang/Object;)V"),
        )
    }
}

private class Getter(val fields: List<String>, val invokeOpcode: String, val getter: String) {
    val field get() = fields.single()
}

/**
 * The current zoom: `(Float) this.h.d()` — an instance field of the controller, a no-argument
 * getter returning Object, then a cast to Float or Number.
 */
private fun findCurrentZoom(controller: ClassDef): Getter {
    val counts = mutableMapOf<String, Int>()
    val found = mutableMapOf<String, Getter>()
    controller.methods.forEach { method ->
        val instructions = method.instructionList().orEmpty()
        for (i in 0 until instructions.size - 3) {
            val field = instructions[i].fieldRef() ?: continue
            if (instructions[i].opcode != Opcode.IGET_OBJECT || field.definingClass != controller.type) continue
            val call = instructions[i + 1]
            val getter = call.methodRef() ?: continue
            if (getter.parameterTypes.isNotEmpty() || getter.returnType != "Ljava/lang/Object;") continue
            if (call.opcode != Opcode.INVOKE_INTERFACE && call.opcode != Opcode.INVOKE_VIRTUAL) continue
            if (instructions[i + 2].opcode != Opcode.MOVE_RESULT_OBJECT) continue
            val cast = instructions.subList(i + 3, minOf(instructions.size, i + 6)).firstOrNull { it.opcode == Opcode.CHECK_CAST }
                ?: continue
            val castType = ((cast as ReferenceInstruction).reference as TypeReference).type
            if (castType != "Ljava/lang/Float;" && castType != "Ljava/lang/Number;") continue
            val key = field.reference()
            counts[key] = (counts[key] ?: 0) + 1
            found[key] = Getter(listOf(key), opcodeName(call.opcode), getter.toString())
        }
    }
    val best = counts.maxByOrNull { it.value }?.key ?: throw PatchException("Could not find the current zoom")
    return found.getValue(best)
}

/** The zoom configuration: `(ZoomUiConfig) this.a.b.c()`, one or two fields then a getter. */
private fun findConfigLoad(controller: ClassDef, config: String): Getter {
    controller.methods.forEach { method ->
        val implementation = method.implementation ?: return@forEach
        if (AccessFlags.STATIC.isSet(method.accessFlags)) return@forEach
        val parameterRegisters = method.parameters.map { p -> if (p.type == "J" || p.type == "D") 2 else 1 }.sum()
        val thisRegister = implementation.registerCount - parameterRegisters - 1
        val instructions = implementation.instructions.toList()
        for (i in instructions.indices) {
            val cast = instructions[i]
            if (cast.opcode != Opcode.CHECK_CAST || ((cast as ReferenceInstruction).reference as TypeReference).type != config) continue
            if (i < 4 || instructions[i - 1].opcode != Opcode.MOVE_RESULT_OBJECT) continue
            val call = instructions[i - 2]
            val getter = call.methodRef() ?: continue
            if (getter.parameterTypes.isNotEmpty()) continue
            if (call.opcode != Opcode.INVOKE_INTERFACE && call.opcode != Opcode.INVOKE_VIRTUAL) continue
            val callRegister = (call as FiveRegisterInstruction).registerC
            // Walk back through the field loads that produce the getter's receiver, to `this`.
            val fields = mutableListOf<String>()
            var register = callRegister
            var j = i - 3
            while (j >= 0 && fields.size < 3) {
                val load = instructions[j]
                val field = load.fieldRef()
                if (load.opcode != Opcode.IGET_OBJECT || field == null) break
                val two = load as TwoRegisterInstruction
                if (two.registerA != register) break
                fields.add(0, field.reference())
                register = two.registerB
                if (register == thisRegister && field.definingClass == controller.type) {
                    return Getter(fields.toList(), opcodeName(call.opcode), getter.toString())
                }
                j--
            }
        }
    }
    throw PatchException("Could not find how the zoom controller reads its configuration")
}

private fun opcodeName(opcode: Opcode) = if (opcode == Opcode.INVOKE_INTERFACE) "invoke-interface" else "invoke-virtual"

private fun Instruction.fieldRef() = (this as? ReferenceInstruction)?.reference as? FieldReference

private fun FieldReference.reference() = "$definingClass->$name:$type"
