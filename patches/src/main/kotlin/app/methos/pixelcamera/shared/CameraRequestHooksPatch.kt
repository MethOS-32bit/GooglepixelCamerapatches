package app.methos.pixelcamera.shared

import app.methos.pixelcamera.quickaccess.instructionList
import app.methos.pixelcamera.quickaccess.methodRef
import app.methos.pixelcamera.shared.Constants.COMPATIBILITY_PIXEL_CAMERA
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.BytecodePatchContext
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourcePatch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import org.w3c.dom.Element

/*
 * Routes the app's camera request calls through the extension (camera.CameraRequests), for the
 * patches that change or read the camera's requests ("Manual focus in video", "Focus distance
 * readout"). On its own it changes nothing: each feature is switched on by its patch.
 *
 * App changes:
 *  - Every CameraDevice.createCaptureRequest, CaptureRequest.Builder.build and
 *    CameraCaptureSession.setRepeatingRequest call in the app calls CameraRequests instead, which
 *    makes the same call.
 *  - The mode switcher reports each mode it switches to (the method that stores the new mode, in the
 *    class that logs "CameraModeController not ready; cannot perform supermode switch.").
 *  - The manifest gets a content provider that starts the extension when the camera starts.
 */

private const val EXTENSION = "Lapp/methos/pixelcamera/extension/camera/CameraRequests;"
private const val EXTENSION_PACKAGE = "app.methos.pixelcamera.extension.camera"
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

private val cameraStartupPatch = resourcePatch {
    execute {
        document("AndroidManifest.xml").use { manifest ->
            val packageName = manifest.documentElement.getAttribute("package")
            val application = manifest.getElementsByTagName("application").item(0) as? Element
                ?: throw PatchException("The manifest has no application element")
            application.appendChild(
                manifest.createElement("provider").apply {
                    setAttribute("android:name", "$EXTENSION_PACKAGE.CameraStartup")
                    setAttribute("android:authorities", "$packageName.morphe.camera")
                    setAttribute("android:exported", "false")
                },
            )
        }
    }
}

val cameraRequestHooksPatch = bytecodePatch {
    compatibleWith(COMPATIBILITY_PIXEL_CAMERA)
    dependsOn(sharedExtensionPatch, cameraStartupPatch)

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

private fun Instruction.fieldType() = ((this as? ReferenceInstruction)?.reference as? FieldReference)?.type

/**
 * Switches on an extension feature: its `static boolean enabled()` returns false until patched, and
 * this makes it return true.
 */
fun BytecodePatchContext.enableExtensionFeature(type: String) {
    val method = mutableClassDefBy(type).methods.firstOrNull {
        it.name == "enabled" && it.parameterTypes.isEmpty() && it.returnType == "Z"
    } ?: throw PatchException("$type has no enabled() method")
    val first = method.instructions.first()
    if (first.opcode != Opcode.CONST_4) throw PatchException("Unexpected $type.enabled(): $first")
    method.replaceInstruction(0, "const/4 v${(first as OneRegisterInstruction).registerA}, 0x1")
}
