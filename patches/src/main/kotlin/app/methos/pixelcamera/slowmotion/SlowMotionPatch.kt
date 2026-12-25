package app.methos.pixelcamera.slowmotion

import app.methos.pixelcamera.quickaccess.instructionList
import app.methos.pixelcamera.quickaccess.methodRef
import app.methos.pixelcamera.quickaccess.stringRef
import app.methos.pixelcamera.shared.Constants.COMPATIBILITY_PIXEL_CAMERA
import app.methos.pixelcamera.shared.addGeneralSettingsRow
import app.methos.pixelcamera.shared.cameraRequestHooksPatch
import app.methos.pixelcamera.shared.enableExtensionFeature
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourcePatch
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import org.w3c.dom.Element

/*
 * Settings for Pixel Camera's Slow motion mode, in the spirit of pro video apps such as mcpro24fps:
 * the frame rate the file plays at (24, 25, 30 or 60 fps, so the clip is already slowed down in any
 * player or editor), bitrate, codec, sound, and exposure and white balance locks while recording.
 *
 * Pixel Camera records Slow motion (120 or 240 fps, at 30 fps playback) with MediaRecorder through a
 * small wrapper class (one method per MediaRecorder call), set up in one constructor (it logs
 * "immediateFailedFuture: MediaRecorder.prepare() exception: "). Each wrapper method is matched to
 * the MediaRecorder method it calls, so the calls are found without relying on obfuscated names.
 * In that constructor the patch:
 *  - after the video profile is loaded, passes it to SlowMotion.begin (reads the capture frame rate);
 *  - after the audio profile is loaded, passes it through SlowMotion.audio (null = no sound);
 *  - passes the values for setVideoEncoder, setVideoEncodingBitRate, setVideoFrameRate and
 *    setAudioSamplingRate through SlowMotion first, and tells it the setVideoSize values;
 *  - calls SlowMotion.setProfileLevel instead of MediaRecorder.setVideoEncodingProfileLevel.
 * In the same class, MediaRecorder.stop through the wrapper first calls SlowMotion.recordingStopped.
 *
 * The locks are set on the camera requests built during the recording, through the shared camera
 * request hooks. The manifest gets the settings screen, and Settings > General a "Slow motion" row.
 */

private const val EXTENSION_PACKAGE = "app.methos.pixelcamera.extension.slowmotion"
private const val EXTENSION_CLASS = "Lapp/methos/pixelcamera/extension/slowmotion/SlowMotion;"
private const val SETTINGS_ACTION = "app.methos.pixelcamera.action.SLOW_MOTION_SETTINGS"
private const val PREFERENCE_KEY = "pref_morphe_slow_motion"
private const val MEDIA_RECORDER = "Landroid/media/MediaRecorder;"
private const val PREPARE_FAILED_LOG = "immediateFailedFuture: MediaRecorder.prepare() exception: "

private val slowMotionResourcePatch = resourcePatch {
    execute {
        document("AndroidManifest.xml").use { manifest ->
            val application = manifest.getElementsByTagName("application").item(0) as? Element
                ?: throw PatchException("The manifest has no application element")
            application.appendChild(
                manifest.createElement("activity").apply {
                    setAttribute("android:name", "$EXTENSION_PACKAGE.SlowMotionSettingsActivity")
                    setAttribute("android:label", "Slow motion")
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
        }

        addGeneralSettingsRow(PREFERENCE_KEY, tag = { it.preference }) { document ->
            setAttribute("android:title", "Slow motion")
            setAttribute("android:summary", "Playback frame rate, bitrate, codec, sound and exposure lock for Slow motion videos")
            appendChild(document.createElement("intent").apply {
                setAttribute("android:action", SETTINGS_ACTION)
            })
        }
    }
}

@Suppress("unused")
val slowMotionPatch = bytecodePatch(
    name = "Slow motion settings",
    description = "Adds Slow motion settings like a pro video app: save the clip at 24, 25, 30 or 60 fps so it " +
        "plays slowed down anywhere, choose bitrate and codec, turn sound off, and lock exposure and white " +
        "balance while recording.",
) {
    compatibleWith(COMPATIBILITY_PIXEL_CAMERA)
    dependsOn(cameraRequestHooksPatch, slowMotionResourcePatch)

    execute {
        enableExtensionFeature(EXTENSION_CLASS)

        // The MediaRecorder wrapper: wrapper interface method name+descriptor -> MediaRecorder method.
        var wrapperInterface: String? = null
        val recorderCalls = mutableMapOf<String, String>()
        classDefForEach { classDef ->
            if (wrapperInterface != null) return@classDefForEach
            if (classDef.interfaces.size != 1) return@classDefForEach
            if (classDef.fields.none { it.type == MEDIA_RECORDER && !AccessFlags.STATIC.isSet(it.accessFlags) }) return@classDefForEach
            val calls = mutableMapOf<String, String>()
            classDef.methods.forEach { method ->
                val recorderMethods = method.instructionList().orEmpty()
                    .mapNotNull { it.methodRef() }
                    .filter { it.definingClass == MEDIA_RECORDER && it.name != "<init>" }
                    .map { it.name }
                    .distinct()
                if (recorderMethods.size == 1) calls[key(method.name, method.parameterTypes.map { it.toString() }, method.returnType)] = recorderMethods.single()
            }
            if ("setCaptureRate" in calls.values && "setVideoFrameRate" in calls.values) {
                wrapperInterface = classDef.interfaces.single()
                recorderCalls += calls
            }
        }
        val wrapper = wrapperInterface ?: throw PatchException("Could not find Pixel Camera's MediaRecorder wrapper")

        fun recorderCall(instruction: Instruction): String? {
            if (instruction.opcode != Opcode.INVOKE_INTERFACE) return null
            val ref = instruction.methodRef() ?: return null
            if (ref.definingClass != wrapper) return null
            return recorderCalls[key(ref.name, ref.parameterTypes.map { it.toString() }, ref.returnType)]
        }

        // The constructor that sets up the MediaRecorder.
        var setupClass: String? = null
        var setupMethod: Pair<String, List<String>>? = null
        classDefForEach { classDef ->
            classDef.methods.forEach { method ->
                if (method.instructionList().orEmpty().any { it.stringRef() == PREPARE_FAILED_LOG }) {
                    if (setupMethod != null) throw PatchException("More than one MediaRecorder setup method")
                    setupClass = classDef.type
                    setupMethod = method.name to method.parameterTypes.map { it.toString() }
                }
            }
        }
        val setupType = setupClass ?: throw PatchException("Could not find the MediaRecorder setup")
        val mutableSetupClass = mutableClassDefBy(setupType)
        val setup = mutableSetupClass.methods.first {
            it.name == setupMethod!!.first && it.parameterTypes.map { p -> p.toString() } == setupMethod!!.second
        }

        val instructions = setup.instructions.toList()
        val edits = mutableListOf<Pair<Int, String>>() // index to insert at, smali
        val replacements = mutableListOf<Pair<Int, String>>()

        fun valueHook(call: String, hook: String) {
            val index = instructions.indexOfFirst { recorderCall(it) == call }
            if (index < 0) throw PatchException("The MediaRecorder setup doesn't call $call")
            val value = (instructions[index] as FiveRegisterInstruction).registerD
            checkRegister(value)
            edits += index to """
                invoke-static {v$value}, $EXTENSION_CLASS->$hook(I)I
                move-result v$value
            """.trimIndent()
        }
        valueHook("setVideoEncoder", "videoEncoder")
        valueHook("setVideoEncodingBitRate", "videoBitrate")
        valueHook("setVideoFrameRate", "videoFrameRate")
        valueHook("setAudioSamplingRate", "audioSampleRate")

        // setVideoSize(width, height): note the size.
        instructions.indexOfFirst { recorderCall(it) == "setVideoSize" }.let { index ->
            if (index < 0) throw PatchException("The MediaRecorder setup doesn't call setVideoSize")
            val call = instructions[index] as FiveRegisterInstruction
            checkRegister(call.registerD)
            checkRegister(call.registerE)
            edits += index to "invoke-static {v${call.registerD}, v${call.registerE}}, $EXTENSION_CLASS->noteSize(II)V"
        }

        // MediaRecorder.setVideoEncodingProfileLevel(profile, level), called directly.
        instructions.forEachIndexed { index, instruction ->
            val ref = instruction.methodRef() ?: return@forEachIndexed
            if (instruction.opcode == Opcode.INVOKE_VIRTUAL && ref.definingClass == MEDIA_RECORDER &&
                ref.name == "setVideoEncodingProfileLevel"
            ) {
                val call = instruction as FiveRegisterInstruction
                replacements += index to "invoke-static {v${call.registerC}, v${call.registerD}, v${call.registerE}}, " +
                    "$EXTENSION_CLASS->setProfileLevel(${MEDIA_RECORDER}II)V"
            }
        }

        // The video profile: the object whose getter gives setVideoFrameRate's value; the audio
        // profile: the object whose field gives setAudioSamplingRate's value. Hook where each is
        // loaded from the builder.
        val frameRateIndex = instructions.indexOfFirst { recorderCall(it) == "setVideoFrameRate" }
        val videoProfileType = instructions.subList(0, frameRateIndex).lastOrNull {
            it.opcode == Opcode.INVOKE_VIRTUAL && it.methodRef()?.returnType == "I"
        }?.methodRef()?.definingClass ?: throw PatchException("Could not find the video profile")
        val sampleRateIndex = instructions.indexOfFirst { recorderCall(it) == "setAudioSamplingRate" }
        val audioProfileType = instructions.subList(0, sampleRateIndex).lastOrNull {
            it.opcode == Opcode.IGET && it.fieldRef()?.type == "I"
        }?.fieldRef()?.definingClass ?: throw PatchException("Could not find the audio profile")

        fun afterLoad(type: String, hook: String, returnsValue: Boolean) {
            val index = instructions.indexOfFirst {
                it.opcode == Opcode.IGET_OBJECT && it.fieldRef()?.type == type
            }
            if (index < 0) throw PatchException("The MediaRecorder setup doesn't load $type")
            val register = (instructions[index] as TwoRegisterInstruction).registerA
            checkRegister(register)
            edits += index + 1 to if (returnsValue) {
                """
                    invoke-static {v$register}, $EXTENSION_CLASS->$hook(Ljava/lang/Object;)Ljava/lang/Object;
                    move-result-object v$register
                    check-cast v$register, $type
                """.trimIndent()
            } else {
                "invoke-static {v$register}, $EXTENSION_CLASS->$hook(Ljava/lang/Object;)V"
            }
        }
        afterLoad(videoProfileType, "begin", returnsValue = false)
        afterLoad(audioProfileType, "audio", returnsValue = true)

        // Apply from the end so earlier indexes stay valid.
        replacements.forEach { (index, smali) -> setup.replaceInstruction(index, smali) }
        edits.sortedByDescending { it.first }.forEach { (index, smali) -> setup.addInstructions(index, smali) }

        // MediaRecorder.stop through the wrapper, anywhere in the recorder class.
        mutableSetupClass.methods.forEach { method ->
            val list = method.instructions.toList()
            list.indices.filter { recorderCall(list[it]) == "stop" }.sortedDescending().forEach { index ->
                method.addInstructions(index, "invoke-static {}, $EXTENSION_CLASS->recordingStopped()V")
            }
        }
    }
}

private fun key(name: String, parameters: List<String>, returnType: String) =
    "$name(${parameters.joinToString("")})$returnType"

private fun Instruction.fieldRef() = (this as? ReferenceInstruction)?.reference as? FieldReference

private fun checkRegister(register: Int) {
    if (register > 15) throw PatchException("Register v$register is out of range for the slow motion hook")
}
