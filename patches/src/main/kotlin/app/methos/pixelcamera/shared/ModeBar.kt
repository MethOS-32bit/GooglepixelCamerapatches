package app.methos.pixelcamera.shared

import app.methos.pixelcamera.quickaccess.fieldRef
import app.methos.pixelcamera.quickaccess.instructionList
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.BytecodePatchContext
import app.morphe.patcher.patch.PatchException
import com.android.tools.smali.dexlib2.Opcode

private const val MODE_SWITCHER = "Lcom/google/android/apps/camera/ui/modeswitcher/ModeSwitcher;"

/**
 * Makes Pixel Camera call [entryClass].onModesReady(View modeSwitcher, Object superMode) each time it
 * fills the mode bar, so the entry can add its own chip (see extension camera.ModeBarChip).
 *
 * The mode bar is ModeSwitcher, a HorizontalScrollView with one row of chips. Its controller (spb in
 * 11.1) clears and refills the row whenever the group of modes changes (photo, video...), then calls
 * d(group, mode, enabled) before the row is laid out: a method (group, mode, Z)V that reads the
 * controller's ModeSwitcher field and sets the switcher's "set up" flag (ModeSwitcher.d:Z). The call
 * goes at its start. Several patches can each add their own call.
 */
internal fun BytecodePatchContext.addModeBarEntry(entryClass: String) {
    val targets = mutableListOf<Triple<String, String, String>>()
    classDefForEach { classDef ->
        if (classDef.type.startsWith("Lapp/methos/")) return@classDefForEach
        val switcherField = classDef.fields.firstOrNull { it.type == MODE_SWITCHER } ?: return@classDefForEach
        classDef.methods.forEach { method ->
            if (method.returnType != "V" || method.parameterTypes.size != 3) return@forEach
            if (method.parameterTypes[2].toString() != "Z") return@forEach
            val code = method.instructionList() ?: return@forEach
            val setsFlag = code.any {
                it.opcode == Opcode.IPUT_BOOLEAN && it.fieldRef()?.definingClass == MODE_SWITCHER
            }
            val readsSwitcher = code.any {
                it.opcode == Opcode.IGET_OBJECT && it.fieldRef()?.name == switcherField.name &&
                    it.fieldRef()?.definingClass == classDef.type
            }
            if (setsFlag && readsSwitcher) {
                targets += Triple(classDef.type, method.name, switcherField.name)
            }
        }
    }
    val (type, name, field) = targets.distinct().singleOrNull()
        ?: throw PatchException("Could not find the mode bar setup method (found ${targets.size})")

    val method = mutableClassDefBy(type).methods.first {
        it.name == name && it.returnType == "V" && it.parameterTypes.size == 3
    }
    val registers = method.implementation!!.registerCount
    val parameters = 1 + method.parameterTypes.size
    if (registers - parameters < 1) throw PatchException("The mode bar setup method has no free register")
    method.addInstructions(
        0,
        """
            iget-object v0, p0, $type->$field:$MODE_SWITCHER
            invoke-static {v0, p1}, $entryClass->onModesReady(Landroid/view/View;Ljava/lang/Object;)V
        """,
    )
}
