package app.methos.pixelcamera.quickaccess

import app.methos.pixelcamera.shared.sharedExtensionPatch
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.patch.BytecodePatchContext
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction

/*
 * Shared by the patches that open the Quick access panel or move its controls from outside the
 * viewfinder (Bluetooth remote, Voice control):
 *
 *  - The Quick access controller reports itself to the extension (QuickAccessPresets.onControllerCreated)
 *    when it is created.
 *  - It implements QuickAccessPanel, which opens the panel (through the controller's own "show for a
 *    time" method, as the app's gesture does) and closes it (through its hide method).
 *
 * In finalize, not execute: "Viewfinder Quick Access Controls" and "10x Viewfinder Quick Zoom"
 * replace the Quick access controller class with their own copy, which would drop these edits.
 */

private const val PRESETS = "Lapp/methos/pixelcamera/extension/quickaccess/QuickAccessPresets;"
private const val PANEL = "Lapp/methos/pixelcamera/extension/quickaccess/QuickAccessPanel;"

val quickAccessControllerPatch = bytecodePatch {
    dependsOn(sharedExtensionPatch)

    finalize {
        hookQuickAccessController()
    }
}

/** Implements QuickAccessPanel on the controller and reports each new controller to the extension. */
private fun BytecodePatchContext.hookQuickAccessController() {
    val controller = findQuickAccessController()
    val clazz = mutableClassDefBy(controller.type)
    val hide = clazz.methods.first { it.matches(findPanelHideMethod(clazz, controller)) }

    // The controller's show method takes a duration (the panel closes after it); its (I)V
    // overload takes milliseconds and converts them.
    val showMillis = clazz.methods.singleOrNull { method ->
        method.returnType == "V" && method.parameterTypes.map { it.toString() } == listOf("I") &&
            (method.accessFlags and AccessFlags.STATIC.value) == 0 &&
            method.instructionList().orEmpty().any { instruction ->
                val ref = instruction.methodRef() ?: return@any false
                ref.returnType == "V" && ref.parameterTypes.map { it.toString() } == listOf("J")
            }
    } ?: throw PatchException("Could not find the Quick access panel show method")

    clazz.interfaces.add(PANEL)
    val public = AccessFlags.PUBLIC.value or AccessFlags.FINAL.value
    // Registers: locals first, then this, then parameters.
    clazz.addMethod(
        "morpheShowPanel", listOf("I"), "V", public, registers = 2,
        """
            invoke-virtual {v0, v1}, ${showMillis.reference()}
            return-void
        """,
    )
    clazz.addMethod(
        "morpheHidePanel", emptyList(), "V", public, registers = 1,
        """
            invoke-virtual {v0}, ${hide.reference()}
            return-void
        """,
    )

    // Report the controller right after its super constructor call, from the register that call
    // used for `this` (constructors often copy p0 to another register first).
    val superType = classDefBy(controller.type).superclass
    val constructors = clazz.methods.filter { it.name == "<init>" }
    if (constructors.isEmpty()) throw PatchException("The Quick access controller has no constructor")
    constructors.forEach { constructor ->
        val instructions = constructor.instructions
        val superCall = instructions.indexOfFirst { instruction ->
            val ref = instruction.methodRef() ?: return@indexOfFirst false
            (instruction.opcode == Opcode.INVOKE_DIRECT || instruction.opcode == Opcode.INVOKE_DIRECT_RANGE) &&
                ref.name == "<init>" && ref.definingClass == superType
        }
        if (superCall < 0) throw PatchException("Could not find the Quick access controller's super constructor call")
        val thisRegister = when (val call = instructions[superCall]) {
            is FiveRegisterInstruction -> call.registerC
            is RegisterRangeInstruction -> call.startRegister
            else -> throw PatchException("Unexpected super constructor call: $call")
        }
        constructor.addInstructions(
            superCall + 1,
            invoke("invoke-static", listOf(thisRegister), "$PRESETS->onControllerCreated(Ljava/lang/Object;)V"),
        )
    }
}

