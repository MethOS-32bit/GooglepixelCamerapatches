package app.methos.pixelcamera.frames

import app.methos.pixelcamera.quickaccess.fieldRef
import app.methos.pixelcamera.quickaccess.instructionList
import app.methos.pixelcamera.quickaccess.methodRef
import app.methos.pixelcamera.quickaccess.stringRef
import app.methos.pixelcamera.shared.Constants.COMPATIBILITY_PIXEL_CAMERA
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction

/*
 * 50 MP shots crashed the camera on Pixel 10 Pro XL: during the multi-frame capture a RAW stream
 * delivered a second image for a frame that already had one, and the camera's frame matcher treats
 * that as a fatal error ("Received a valid image but a non-null image was already set for frame").
 * This patch makes the matcher close the extra image and carry on: the frame keeps its first image.
 */

private const val MESSAGE = "Received a valid image but a non-null image was already set for frame"

@Suppress("unused")
val duplicateFramePatch = bytecodePatch(
    name = "Fix 50 MP crash",
    description = "Stops the camera crashing when a 50 MP shot delivers the same frame twice " +
        "(\"a non-null image was already set for frame\"): the extra image is dropped.",
) {
    compatibleWith(COMPATIBILITY_PIXEL_CAMERA)

    execute {
        var patched = 0
        val targets = mutableListOf<Pair<String, String>>()
        classDefForEach { classDef ->
            classDef.methods.forEach { m ->
                if (m.instructionList().orEmpty().any { it.stringRef()?.startsWith(MESSAGE) == true }) {
                    targets += classDef.type to (m.name + m.parameterTypes.joinToString("", "(", ")") + m.returnType)
                }
            }
        }
        targets.forEach { (type, signature) ->
            val method = mutableClassDefBy(type).methods.first {
                it.name + it.parameterTypes.joinToString("", "(", ")") + it.returnType == signature
            }
            if (method.parameterTypes.size != 1) return@forEach
            val code = method.instructionList()!!
            val messageAt = code.indexOfFirst { it.stringRef()?.startsWith(MESSAGE) == true }
            // The check: invoke-static {ok, message, frame, stream}, ...->C(ZLjava/lang/String;...)V
            val check = (messageAt until code.size).map { code[it] }.firstOrNull {
                it.opcode == Opcode.INVOKE_STATIC && it.methodRef()?.parameterTypes?.firstOrNull()?.toString() == "Z"
            } as? FiveRegisterInstruction ?: return@forEach
            val okRegister = check.registerC
            // The new image: the first field read of the argument's image (a closeable interface).
            val imageRead = code.firstOrNull {
                it.opcode == Opcode.IGET_OBJECT && it.fieldRef()?.definingClass == method.parameterTypes[0].toString()
            } ?: return@forEach
            val imageRegister = (imageRead as OneRegisterInstruction).registerA
            val imageType = imageRead.fieldRef()!!.type
            if (imageRegister == okRegister) return@forEach
            val synchronizedOnThis = code.any {
                it.opcode == Opcode.MONITOR_ENTER && (it as OneRegisterInstruction).registerA == method.implementation!!.registerCount - 2
            }
            val unlock = if (synchronizedOnThis) "monitor-exit p0" else ""

            method.addInstructionsWithLabels(
                messageAt,
                """
                    if-nez v$okRegister, :check
                    invoke-interface {v$imageRegister}, Ljava/lang/AutoCloseable;->close()V
                    $unlock
                    return-void
                """,
                ExternalLabel("check", code[messageAt]),
            )
            patched++
        }
        if (patched == 0) throw PatchException("Could not find the camera's frame matcher")
    }
}
