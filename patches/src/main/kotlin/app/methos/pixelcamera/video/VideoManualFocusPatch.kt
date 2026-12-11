package app.methos.pixelcamera.video

import app.methos.pixelcamera.quickaccess.instructionList
import app.methos.pixelcamera.quickaccess.methodRef
import app.methos.pixelcamera.quickaccess.stringRef
import app.methos.pixelcamera.shared.Constants.COMPATIBILITY_PIXEL_CAMERA
import app.methos.pixelcamera.shared.sharedExtensionPatch
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourcePatch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.w3c.dom.Element

/*
 * Manual focus in every video mode (Video, Cinematic, Slow motion, Time lapse, Night Sight video,
 * Pan), before and during recording.
 *
 * A focus slider is shown on the right edge of the viewfinder in video modes. Its label shows "AF"
 * or the focus distance; tap it to switch between auto and manual focus, drag the track to focus.
 *
 * App changes:
 *  - Every CameraDevice.createCaptureRequest, CaptureRequest.Builder.build and
 *    CameraCaptureSession.setRepeatingRequest call in the app goes through the extension
 *    (VideoFocus), which sets CONTROL_AF_MODE = OFF and LENS_FOCUS_DISTANCE while manual focus is on
 *    in a video mode, and re-issues the repeating request when the slider moves.
 *  - The mode switcher reports each mode it switches to (the method that stores the new mode, in the
 *    class that logs "CameraModeController not ready; cannot perform supermode switch.").
 *  - The manifest gets a content provider that starts the extension when the camera starts.
 */

private const val EXTENSION = "Lapp/methos/pixelcamera/extension/videofocus/VideoFocus;"
private const val EXTENSION_PACKAGE = "app.methos.pixelcamera.extension.videofocus"
private const val MODE_SWITCHER_STRING = "CameraModeController not ready; cannot perform supermode switch."

private class Redirect(val definingClass: String, val name: String, val parameters: List<String>, val returnType: String, val replacement: String)

private val redirects = listOf(
    Redirect(
        "Landroid/hardware/camera2/CameraDevice;", "createCaptureRequest", listOf("I"),
        "Landroid/hardware/camera2/CaptureRequest\$Builder;",
        "$EXTENSION->createCaptureRequest(Landroid/hardware/camera2/CameraDevice;I)Landroid/hardware/camera2/CaptureRequest\$Builder;",
    ),
    Redirect(
        "Landroid/hardware/camera2/CaptureRequest\$Builder;", "build", emptyList(),
        "Landroid/hardware/camera2/CaptureRequest;",
        "$EXTENSION->build(Landroid/hardware/camera2/CaptureRequest\$Builder;)Landroid/hardware/camera2/CaptureRequest;",
    ),
    Redirect(
        "Landroid/hardware/camera2/CameraCaptureSession;", "setRepeatingRequest",
        listOf(
            "Landroid/hardware/camera2/CaptureRequest;",
            "Landroid/hardware/camera2/CameraCaptureSession\$CaptureCallback;",
            "Landroid/os/Handler;",
        ),
        "I",
        "$EXTENSION->setRepeatingRequest(Landroid/hardware/camera2/CameraCaptureSession;" +
            "Landroid/hardware/camera2/CaptureRequest;Landroid/hardware/camera2/CameraCaptureSession\$CaptureCallback;" +
            "Landroid/os/Handler;)I",
    ),
)

private fun redirectFor(instruction: Instruction): Redirect? {
    if (instruction.opcode != Opcode.INVOKE_VIRTUAL && instruction.opcode != Opcode.INVOKE_VIRTUAL_RANGE) return null
    val reference = instruction.methodRef() ?: return null
    return redirects.firstOrNull {
        it.definingClass == reference.definingClass && it.name == reference.name &&
            it.returnType == reference.returnType &&
            it.parameters == reference.parameterTypes.map { p -> p.toString() }
    }
}

/** The same registers, calling [target] as a static method. */
private fun staticCall(instruction: Instruction, target: String): String = when (instruction) {
    is RegisterRangeInstruction -> {
        val last = instruction.startRegister + instruction.registerCount - 1
        "invoke-static/range {v${instruction.startRegister} .. v$last}, $target"
    }
    is FiveRegisterInstruction -> {
        val registers = listOf(
            instruction.registerC, instruction.registerD, instruction.registerE,
            instruction.registerF, instruction.registerG,
        ).take(instruction.registerCount)
        "invoke-static {${registers.joinToString { "v$it" }}}, $target"
    }
    else -> throw PatchException("Unexpected invoke format: $instruction")
}

private val videoFocusStartupPatch = resourcePatch {
    execute {
        document("AndroidManifest.xml").use { manifest ->
            val packageName = manifest.documentElement.getAttribute("package")
            val application = manifest.getElementsByTagName("application").item(0) as? Element
                ?: throw PatchException("The manifest has no application element")
            application.appendChild(
                manifest.createElement("provider").apply {
                    setAttribute("android:name", "$EXTENSION_PACKAGE.VideoFocusStartup")
                    setAttribute("android:authorities", "$packageName.morphe.videofocus")
                    setAttribute("android:exported", "false")
                },
            )
        }
    }
}

@Suppress("unused")
val videoManualFocusPatch = bytecodePatch(
    name = "Manual focus in video",
    description = "Adds a manual focus slider to every video mode that works before and during recording. " +
        "Tap its label to switch between auto and manual focus, and drag it to focus.",
) {
    compatibleWith(COMPATIBILITY_PIXEL_CAMERA)
    dependsOn(sharedExtensionPatch, videoFocusStartupPatch)

    execute {
        // 1. Camera request calls.
        val callers = mutableListOf<String>()
        classDefForEach { classDef ->
            if (classDef.type.startsWith("Lapp/methos/")) return@classDefForEach
            val calls = classDef.methods.any { method ->
                method.instructionList().orEmpty().any { redirectFor(it) != null }
            }
            if (calls) callers += classDef.type
        }
        if (callers.isEmpty()) throw PatchException("Could not find the camera request calls")

        var replaced = 0
        val redirected = mutableSetOf<String>()
        callers.forEach { type ->
            mutableClassDefBy(type).methods.forEach { method ->
                val list = method.instructions.toList()
                list.indices.forEach { index ->
                    val redirect = redirectFor(list[index]) ?: return@forEach
                    // Same registers and the same result, so the move-result after it still applies.
                    method.replaceInstruction(index, staticCall(list[index], redirect.replacement))
                    redirected += redirect.name
                    replaced++
                }
            }
        }
        listOf("build", "setRepeatingRequest").forEach {
            if (it !in redirected) throw PatchException("Could not find any $it call to redirect")
        }

        // 2. Mode switcher.
        val switcher = classDefByStrings(MODE_SWITCHER_STRING).singleOrNull()
            ?: throw PatchException("Could not find the mode switcher")
        val modeSetter = switcher.methods.firstOrNull { method ->
            if (method.returnType != "V" || method.parameterTypes.size != 1) return@firstOrNull false
            val modeType = method.parameterTypes[0].toString()
            val code = method.instructionList() ?: return@firstOrNull false
            // this.previous = this.current; this.current = mode; ...
            // Other patches (Camera Looks Backport) put their own calls in front, so look anywhere.
            code.indices.any { i ->
                i + 2 < code.size &&
                    code[i].opcode == Opcode.IGET_OBJECT && code[i].fieldType() == modeType &&
                    code[i + 1].opcode == Opcode.IPUT_OBJECT && code[i + 1].fieldType() == modeType &&
                    code[i + 2].opcode == Opcode.IPUT_OBJECT && code[i + 2].fieldType() == modeType
            }
        } ?: throw PatchException("Could not find the method that stores the current mode")

        mutableClassDefBy(switcher.type).methods
            .first { it.name == modeSetter.name && it.parameterTypes == modeSetter.parameterTypes && it.returnType == "V" }
            .addInstructions(0, "invoke-static/range {p1 .. p1}, $EXTENSION->onModeChanged(Ljava/lang/Object;)V")
    }
}

private fun Instruction.fieldType() =
    ((this as? com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction)?.reference as? FieldReference)?.type
