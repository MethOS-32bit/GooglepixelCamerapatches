package app.methos.pixelcamera.quickaccess

import app.methos.pixelcamera.shared.addFieldToAllSets
import app.methos.pixelcamera.shared.addMethodToAllSets
import app.methos.pixelcamera.shared.Constants.COMPATIBILITY_PIXEL_CAMERA
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.patch.BytecodePatchContext
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import app.morphe.patcher.util.proxy.mutableTypes.MutableField.Companion.toMutable
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.immutable.ImmutableField
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter

// Lookups and bytecode helpers shared by the Quick access patches.

internal const val LEFT_3_PREF_FIELD = "morpheQuickAccessSlotLeft3"
internal const val RIGHT_3_PREF_FIELD = "morpheQuickAccessSlotRight3"
/** The class holding the slot preferences, the preference type and its (String, Integer) constructor. */
internal class SlotPreferences(
    val holder: String,
    val prefType: String,
    val constructor: String,
    val left1: String,
    val left2: String,
    val right2: String,
) {
    fun field(name: String) = "$holder->$name:$prefType"
    val left3 get() = field(LEFT_3_PREF_FIELD)
    val right3 get() = field(RIGHT_3_PREF_FIELD)
}
internal fun BytecodePatchContext.findSlotPreferences(): SlotPreferences {
    val left2Key = "pref_quick_access_slot_left_2_id"

    for (classDef in classDefByStrings(left2Key)) {
        val instructions = classDef.staticInitializer()?.instructionList() ?: continue
        val stores = classDef.staticInitializer()!!.fieldStoredAfterString()
        if (!stores.keys.containsAll(slotPrefKeys)) continue

        // new-instance; const-string key; invoke-direct <init>(String, Integer); sput-object
        val keyIndex = instructions.indexOfFirst { it.stringRef() == left2Key }
        val constructor = instructions.drop(keyIndex).firstNotNullOfOrNull { instruction ->
            (instruction.takeIf { it.opcode == Opcode.INVOKE_DIRECT } as? ReferenceInstruction)
                ?.reference as? MethodReference
        } ?: continue
        if (constructor.name != "<init>" ||
            constructor.parameterTypes.map { it.toString() } != listOf("Ljava/lang/String;", "Ljava/lang/Integer;")
        ) continue

        return SlotPreferences(
            holder = classDef.type,
            prefType = constructor.definingClass,
            constructor = constructor.toString(),
            left1 = stores.getValue("pref_quick_access_slot_left_1_id"),
            left2 = stores.getValue(left2Key),
            right2 = stores.getValue("pref_quick_access_slot_right_2_id"),
        )
    }
    throw PatchException("Could not find the Quick access slot preferences")
}

internal val slotPrefKeys = listOf(
    "pref_quick_access_slot_left_1_id",
    "pref_quick_access_slot_left_2_id",
    "pref_quick_access_slot_right_1_id",
    "pref_quick_access_slot_right_2_id",
)
internal class ViewfinderSite(
    val reader: MethodReference,
    val readerOpcode: String,
    val thisRegister: Int,
    val listIndex: Int,
    val listRegister: Int,
)

/**
 * sget-object <second pref>; [...]; invoke-direct {this, pref}, this->read(Pref)Control;
 * move-result-object; aput-object; invoke-static listOfNotNull(Object[]): List; move-result-object list
 */
internal fun findViewfinderSite(classDef: ClassDef, instructions: List<Instruction>, prefField: String): ViewfinderSite? {
    val prefIndex = instructions.indexOfFirst {
        it.opcode == Opcode.SGET_OBJECT && it.fieldRef()?.toString() == prefField
    }
    if (prefIndex < 0) return null

    var reader: Pair<MethodReference, Instruction>? = null
    for (i in prefIndex + 1 until minOf(prefIndex + 12, instructions.size - 1)) {
        val instruction = instructions[i]
        val ref = instruction.methodRef() ?: continue
        if (reader == null) {
            if (ref.definingClass == classDef.type &&
                ref.parameterTypes.map { it.toString() } == listOf(prefField.substringAfterLast(':'))
            ) reader = ref to instruction
            continue
        }
        if (instruction.opcode == Opcode.INVOKE_STATIC && ref.returnType == "Ljava/util/List;" &&
            instructions[i + 1].opcode == Opcode.MOVE_RESULT_OBJECT
        ) {
            val (readerRef, readerCall) = reader
            val opcode = when (readerCall.opcode) {
                Opcode.INVOKE_DIRECT -> "invoke-direct"
                Opcode.INVOKE_VIRTUAL -> "invoke-virtual"
                else -> return null
            }
            return ViewfinderSite(
                reader = readerRef,
                readerOpcode = opcode,
                thisRegister = (readerCall as FiveRegisterInstruction).registerC,
                listIndex = i + 1,
                listRegister = (instructions[i + 1] as OneRegisterInstruction).registerA,
            )
        }
    }
    return null
}
// region Helpers

internal fun ClassDef.staticInitializer() = methods.firstOrNull { it.name == "<clinit>" }

internal fun Method.instructionList(): List<Instruction>? = implementation?.instructions?.toList()

internal fun Instruction.stringRef() = ((this as? ReferenceInstruction)?.reference as? StringReference)?.string
internal fun Instruction.fieldRef() = (this as? ReferenceInstruction)?.reference as? FieldReference
internal fun Instruction.methodRef() = (this as? ReferenceInstruction)?.reference as? MethodReference

internal fun Method.constStrings() = instructionList().orEmpty().mapNotNull { it.stringRef() }

/** For each const-string, the name of the first static field stored after it. */
internal fun Method.fieldStoredAfterString(): Map<String, String> {
    val result = mutableMapOf<String, String>()
    var pending: String? = null
    for (instruction in instructionList().orEmpty()) {
        instruction.stringRef()?.let { pending = it }
        if (instruction.opcode == Opcode.SPUT_OBJECT && pending != null) {
            result[pending!!] = instruction.fieldRef()!!.name
            pending = null
        }
    }
    return result
}

internal fun Method.matches(other: Method) =
    name == other.name && returnType == other.returnType && parameterTypes.map { it.toString() } == other.parameterTypes.map { it.toString() }

internal fun MutableMethod.reference() =
    "$definingClass->$name(${parameterTypes.joinToString("")})$returnType"

/** Formats an invoke for the given registers, using the range form when a register is above v15. */
internal fun invoke(opcode: String, registers: List<Int>, reference: String): String {
    if (registers.all { it < 16 }) return "$opcode {${registers.joinToString { "v$it" }}}, $reference"
    val isRange = registers.zipWithNext().all { (a, b) -> b == a + 1 }
    if (!isRange) throw PatchException("Unsupported register layout for $reference: $registers")
    return "$opcode/range {v${registers.first()} .. v${registers.last()}}, $reference"
}

internal fun MutableClass.addStaticField(name: String, type: String, accessFlags: Int) {
    if (fields.any { it.name == name }) throw PatchException("$this already has a field named $name")
    addFieldToAllSets(ImmutableField(this.type, name, type, accessFlags, null, null, null).toMutable())
}

internal fun MutableClass.clearFinal(fieldName: String) {
    val field = fields.first { it.name == fieldName }
    field.accessFlags = field.accessFlags and AccessFlags.FINAL.value.inv()
}

internal fun MutableClass.addMethod(
    name: String,
    parameters: List<String>,
    returnType: String,
    accessFlags: Int,
    registers: Int,
    smali: String,
): MutableMethod {
    val method = ImmutableMethod(
        type, name,
        parameters.map { ImmutableMethodParameter(it, null, null) },
        returnType, accessFlags, null, null,
        MutableMethodImplementation(registers),
    ).toMutable()
    method.addInstructions(0, smali.trimIndent())
    addMethodToAllSets(method)
    return method
}

/** Calls [method] before every return of the class' static initializer. */
internal fun MutableClass.callAtEndOfStaticInitializer(method: MutableMethod) {
    val clinit = methods.first { it.name == "<clinit>" }
    clinit.instructions.withIndex()
        .filter { it.value.opcode == Opcode.RETURN_VOID }
        .map { it.index }
        .sortedDescending()
        .forEach { clinit.addInstructions(it, "invoke-static {}, ${method.reference()}") }
}

// endregion
