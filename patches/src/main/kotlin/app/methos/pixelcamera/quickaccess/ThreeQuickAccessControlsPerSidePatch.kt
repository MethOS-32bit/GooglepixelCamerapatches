package app.methos.pixelcamera.quickaccess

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

/*
 * Pixel Camera 11.1 hard-codes two Quick access control slots per side of the viewfinder:
 *
 *  - a slot enum:          LEFT_1, LEFT_2, RIGHT_1, RIGHT_2, AVAILABLE
 *  - four int preferences: pref_quick_access_slot_{left,right}_{1,2}_id
 *  - a slot -> preference map used by the settings screen to load and persist assignments
 *  - the settings screen, which renders the slot lists [LEFT_1, LEFT_2] and [RIGHT_1, RIGHT_2]
 *  - the viewfinder controller, which reads two preferences per side into a list of controls
 *
 * The viewfinder layout itself is already count-agnostic: each control's length is
 * min(160dp, (available height - gaps) / count * 0.85) and the column is centered, so a third
 * control fits on the standard display size of a Pixel 10 Pro XL without layout changes.
 *
 * This patch adds a third slot per side (LEFT_3, RIGHT_3) with its own preference and wires it
 * through the settings screen and the viewfinder. Every target is found by strings and code
 * shape, not by obfuscated names, so the patch survives re-obfuscation between builds.
 */

private const val LEFT_3 = "LEFT_3"
private const val RIGHT_3 = "RIGHT_3"
private const val LEFT_3_PREF_KEY = "pref_quick_access_slot_left_3_id"
private const val RIGHT_3_PREF_KEY = "pref_quick_access_slot_right_3_id"

private const val LEFT_3_PREF_FIELD = "morpheQuickAccessSlotLeft3"
private const val RIGHT_3_PREF_FIELD = "morpheQuickAccessSlotRight3"

@Suppress("unused")
val threeQuickAccessControlsPerSidePatch = bytecodePatch(
    name = "Three quick access controls per side",
    description = "Adds a third Quick access control slot to the left and right side of the viewfinder. " +
        "Assign it in Settings > Quick access controls. Requires Quick access control customization to be available.",
    default = true,
) {
    compatibleWith(COMPATIBILITY_PIXEL_CAMERA)

    execute {
        val slotEnum = findSlotEnum()
        val prefs = findSlotPreferences()

        addThirdSlotsToEnum(slotEnum)
        addThirdSlotPreferences(prefs)
        extendSlotPreferenceMap(slotEnum, prefs)
        extendSettingsSlotLists(slotEnum)
        extendViewfinderSlotLists(prefs)
    }
}

// region Targets

/** The slot enum: LEFT_1, LEFT_2, RIGHT_1, RIGHT_2, AVAILABLE. */
private class SlotEnum(
    val type: String,
    val left1: String,
    val left2: String,
    val right2: String,
    val valuesField: String,
) {
    fun field(name: String) = "$type->$name:$type"
    val left3 get() = field(LEFT_3)
    val right3 get() = field(RIGHT_3)
}

/** The class holding the slot preferences, the preference type and its (String, Integer) constructor. */
private class SlotPreferences(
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

private fun BytecodePatchContext.findSlotEnum(): SlotEnum {
    val names = listOf("LEFT_1", "LEFT_2", "RIGHT_1", "RIGHT_2", "AVAILABLE")

    val classDef = classDefByStrings("RIGHT_2").singleOrNull { classDef ->
        classDef.superclass == "Ljava/lang/Enum;" &&
            classDef.staticInitializer()?.constStrings()?.containsAll(names) == true
    } ?: throw PatchException("Could not find the Quick access slot enum")

    val fieldAfter = classDef.staticInitializer()!!.fieldStoredAfterString()
    return SlotEnum(
        type = classDef.type,
        left1 = fieldAfter.getValue("LEFT_1"),
        left2 = fieldAfter.getValue("LEFT_2"),
        right2 = fieldAfter.getValue("RIGHT_2"),
        valuesField = classDef.fields.single { it.type == "[${classDef.type}" }.name,
    )
}

private fun BytecodePatchContext.findSlotPreferences(): SlotPreferences {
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

private val slotPrefKeys = listOf(
    "pref_quick_access_slot_left_1_id",
    "pref_quick_access_slot_left_2_id",
    "pref_quick_access_slot_right_1_id",
    "pref_quick_access_slot_right_2_id",
)

// endregion

// region Patches

/** Adds LEFT_3 and RIGHT_3 to the slot enum, appended after the existing values. */
private fun BytecodePatchContext.addThirdSlotsToEnum(slotEnum: SlotEnum) {
    val enumClass = mutableClassDefBy(slotEnum.type)
    val type = slotEnum.type
    val values = "$type->${slotEnum.valuesField}:[$type"

    listOf(LEFT_3, RIGHT_3).forEach { name ->
        enumClass.addStaticField(
            name, type,
            AccessFlags.PUBLIC.value or AccessFlags.STATIC.value or AccessFlags.ENUM.value,
        )
    }
    // The values array is reassigned outside <clinit>.
    enumClass.clearFinal(slotEnum.valuesField)

    val init = enumClass.addMethod(
        "morpheAddThirdSlots", emptyList(), "V",
        AccessFlags.PRIVATE.value or AccessFlags.STATIC.value, registers = 4,
        """
            sget-object v3, $values
            array-length v2, v3
            new-instance v0, $type
            const-string v1, "$LEFT_3"
            invoke-direct {v0, v1, v2}, Ljava/lang/Enum;-><init>(Ljava/lang/String;I)V
            sput-object v0, ${slotEnum.left3}
            add-int/lit8 v2, v2, 0x1
            new-instance v0, $type
            const-string v1, "$RIGHT_3"
            invoke-direct {v0, v1, v2}, Ljava/lang/Enum;-><init>(Ljava/lang/String;I)V
            sput-object v0, ${slotEnum.right3}
            add-int/lit8 v1, v2, 0x1
            invoke-static {v3, v1}, Ljava/util/Arrays;->copyOf([Ljava/lang/Object;I)[Ljava/lang/Object;
            move-result-object v3
            check-cast v3, [$type
            sget-object v0, ${slotEnum.right3}
            aput-object v0, v3, v2
            add-int/lit8 v2, v2, -0x1
            sget-object v0, ${slotEnum.left3}
            aput-object v0, v3, v2
            sput-object v3, $values
            return-void
        """,
    )

    // Settings slot lists: copy the fixed-size list and append the third slot.
    listOf("morpheWithLeft3" to slotEnum.left3, "morpheWithRight3" to slotEnum.right3).forEach { (name, slot) ->
        enumClass.addMethod(
            name, listOf("Ljava/util/List;"), "Ljava/util/List;",
            AccessFlags.PUBLIC.value or AccessFlags.STATIC.value, registers = 3,
            """
                new-instance v0, Ljava/util/ArrayList;
                invoke-direct {v0, v2}, Ljava/util/ArrayList;-><init>(Ljava/util/Collection;)V
                sget-object v1, $slot
                invoke-virtual {v0, v1}, Ljava/util/ArrayList;->add(Ljava/lang/Object;)Z
                return-object v0
            """,
        )
    }

    enumClass.callAtEndOfStaticInitializer(init)
}

/** Adds the preferences that persist the control assigned to each third slot. */
private fun BytecodePatchContext.addThirdSlotPreferences(prefs: SlotPreferences) {
    val holder = mutableClassDefBy(prefs.holder)
    listOf(LEFT_3_PREF_FIELD, RIGHT_3_PREF_FIELD).forEach {
        holder.addStaticField(it, prefs.prefType, AccessFlags.PUBLIC.value or AccessFlags.STATIC.value)
    }

    val init = holder.addMethod(
        "morpheAddThirdSlotPreferences", emptyList(), "V",
        AccessFlags.PRIVATE.value or AccessFlags.STATIC.value, registers = 3,
        """
            const/4 v1, -0x1
            invoke-static {v1}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;
            move-result-object v1
            new-instance v0, ${prefs.prefType}
            const-string v2, "$LEFT_3_PREF_KEY"
            invoke-direct {v0, v2, v1}, ${prefs.constructor}
            sput-object v0, ${prefs.left3}
            new-instance v0, ${prefs.prefType}
            const-string v2, "$RIGHT_3_PREF_KEY"
            invoke-direct {v0, v2, v1}, ${prefs.constructor}
            sput-object v0, ${prefs.right3}
            return-void
        """,
    )
    holder.callAtEndOfStaticInitializer(init)
}

/**
 * The settings state holder maps each slot to its preference in a static map, which it uses to
 * load the assignments and to persist them after every drag. Add the third slots to that map.
 */
private fun BytecodePatchContext.extendSlotPreferenceMap(slotEnum: SlotEnum, prefs: SlotPreferences) {
    var target: Pair<ClassDef, FieldReference>? = null
    classDefForEach { classDef ->
        if (target != null) return@classDefForEach
        val instructions = classDef.staticInitializer()?.instructionList() ?: return@classDefForEach
        val readsSlot = instructions.any { it.fieldRef()?.toString() == "${slotEnum.type}->${slotEnum.left1}:${slotEnum.type}" }
        val prefIndex = instructions.indexOfFirst {
            it.opcode == Opcode.SGET_OBJECT && it.fieldRef()?.toString() == prefs.field(prefs.right2)
        }
        if (!readsSlot || prefIndex < 0) return@classDefForEach

        val mapField = instructions.drop(prefIndex).firstOrNull {
            it.opcode == Opcode.SPUT_OBJECT && it.fieldRef()?.type == "Ljava/util/Map;"
        }?.fieldRef() ?: return@classDefForEach
        if (mapField.definingClass == classDef.type) target = classDef to mapField
    }
    val (classDef, mapField) = target ?: throw PatchException("Could not find the Quick access slot preference map")

    val holder = mutableClassDefBy(classDef.type)
    holder.clearFinal(mapField.name)

    val extend = holder.addMethod(
        "morpheAddThirdSlotsToPreferenceMap", emptyList(), "V",
        AccessFlags.PRIVATE.value or AccessFlags.STATIC.value, registers = 3,
        """
            new-instance v0, Ljava/util/LinkedHashMap;
            sget-object v1, $mapField
            invoke-direct {v0, v1}, Ljava/util/LinkedHashMap;-><init>(Ljava/util/Map;)V
            sget-object v1, ${slotEnum.left3}
            sget-object v2, ${prefs.left3}
            invoke-interface {v0, v1, v2}, Ljava/util/Map;->put(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;
            sget-object v1, ${slotEnum.right3}
            sget-object v2, ${prefs.right3}
            invoke-interface {v0, v1, v2}, Ljava/util/Map;->put(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;
            sput-object v0, $mapField
            return-void
        """,
    )

    // Call it right after the map is assigned, so the rest of <clinit> already sees the new slots.
    val clinit = holder.methods.first { it.name == "<clinit>" }
    val storeIndex = clinit.instructions.indexOfFirst {
        it.opcode == Opcode.SPUT_OBJECT && it.fieldRef()?.toString() == mapField.toString()
    }
    clinit.addInstructions(storeIndex + 1, "invoke-static {}, ${extend.reference()}")
}

/**
 * The settings screen builds the slot lists as listOf(LEFT_1, LEFT_2) and listOf(RIGHT_1, RIGHT_2).
 * Append LEFT_3 and RIGHT_3 to them.
 */
private fun BytecodePatchContext.extendSettingsSlotLists(slotEnum: SlotEnum) {
    val sides = mapOf(
        "${slotEnum.type}->${slotEnum.left2}:${slotEnum.type}" to "morpheWithLeft3",
        "${slotEnum.type}->${slotEnum.right2}:${slotEnum.type}" to "morpheWithRight3",
    )
    val found = mutableListOf<Triple<String, Method, String>>()

    classDefForEach { classDef ->
        classDef.methods.forEach methods@{ method ->
            val instructions = method.instructionList() ?: return@methods
            // sget-object LEFT_2/RIGHT_2; aput-object; invoke-static listOf(Object[]): List; move-result-object
            for (i in 0 until instructions.size - 3) {
                val helper = instructions[i].takeIf { it.opcode == Opcode.SGET_OBJECT }?.fieldRef()?.toString()?.let { sides[it] }
                    ?: continue
                if (instructions[i + 1].opcode != Opcode.APUT_OBJECT) continue
                val call = instructions[i + 2].methodRef() ?: continue
                if (instructions[i + 2].opcode != Opcode.INVOKE_STATIC || call.returnType != "Ljava/util/List;") continue
                if (instructions[i + 3].opcode != Opcode.MOVE_RESULT_OBJECT) continue
                found += Triple(classDef.type, method, helper)
            }
        }
    }

    if (found.count { it.third == "morpheWithLeft3" } != 1 || found.count { it.third == "morpheWithRight3" } != 1) {
        throw PatchException("Could not find the Quick access settings slot lists (found ${found.size})")
    }

    found.groupBy { it.first to it.second }.forEach { (key, _) ->
        val (type, method) = key
        val mutableMethod = mutableClassDefBy(type).methods.first { it.matches(method) }
        // Insert from the last match backwards so earlier indices stay valid.
        val instructions = mutableMethod.instructions
        for (i in instructions.size - 4 downTo 0) {
            val helper = instructions[i].takeIf { it.opcode == Opcode.SGET_OBJECT }?.fieldRef()?.toString()?.let { sides[it] }
                ?: continue
            if (instructions[i + 1].opcode != Opcode.APUT_OBJECT ||
                instructions[i + 2].opcode != Opcode.INVOKE_STATIC ||
                instructions[i + 3].opcode != Opcode.MOVE_RESULT_OBJECT
            ) continue
            val listRegister = (instructions[i + 3] as OneRegisterInstruction).registerA
            mutableMethod.addInstructions(
                i + 4,
                """
                    ${invoke("invoke-static", listOf(listRegister), "${slotEnum.type}->$helper(Ljava/util/List;)Ljava/util/List;")}
                    move-result-object v$listRegister
                """,
            )
        }
    }
}

/**
 * The viewfinder controller reads each side's slot preferences into a list of controls:
 * listOfNotNull(read(LEFT_1), read(LEFT_2)). Append the control assigned to the third slot.
 */
private fun BytecodePatchContext.extendViewfinderSlotLists(prefs: SlotPreferences) {
    val sides = mapOf(prefs.field(prefs.left2) to prefs.left3, prefs.field(prefs.right2) to prefs.right3)

    var target: Pair<ClassDef, Method>? = null
    classDefForEach { classDef ->
        if (target != null || classDef.type == prefs.holder) return@classDefForEach
        classDef.methods.forEach { method ->
            val instructions = method.instructionList() ?: return@forEach
            if (sides.keys.all { key -> findViewfinderSite(classDef, instructions, key) != null }) {
                target = classDef to method
            }
        }
    }
    val (classDef, method) = target ?: throw PatchException("Could not find the Quick access viewfinder controller")
    val controller = mutableClassDefBy(classDef.type)
    val mutableMethod = controller.methods.first { it.matches(method) }

    val sites = sides.map { (key, thirdPref) ->
        Triple(findViewfinderSite(classDef, mutableMethod.instructions, key)!!, key, thirdPref)
    }.sortedByDescending { it.first.listIndex }

    sites.forEach { (site, key, thirdPref) ->
        val helperName = if (key == prefs.field(prefs.left2)) "morpheAppendLeft3" else "morpheAppendRight3"
        val helper = controller.addMethod(
            helperName, listOf("Ljava/util/List;"), "V",
            AccessFlags.PUBLIC.value or AccessFlags.FINAL.value, registers = 3,
            """
                sget-object v0, $thirdPref
                ${invoke(site.readerOpcode, listOf(1, 0), site.reader.toString())}
                move-result-object v0
                if-eqz v0, :skip
                invoke-interface {v2, v0}, Ljava/util/List;->contains(Ljava/lang/Object;)Z
                move-result v1
                if-nez v1, :skip
                invoke-interface {v2, v0}, Ljava/util/List;->add(Ljava/lang/Object;)Z
                :skip
                return-void
            """,
        )
        mutableMethod.addInstructions(
            site.listIndex + 1,
            invoke("invoke-virtual", listOf(site.thisRegister, site.listRegister), helper.reference()),
        )
    }
}

private class ViewfinderSite(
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
private fun findViewfinderSite(classDef: ClassDef, instructions: List<Instruction>, prefField: String): ViewfinderSite? {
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

// endregion

// region Helpers

private fun ClassDef.staticInitializer() = methods.firstOrNull { it.name == "<clinit>" }

private fun Method.instructionList(): List<Instruction>? = implementation?.instructions?.toList()

private fun Instruction.stringRef() = ((this as? ReferenceInstruction)?.reference as? StringReference)?.string
private fun Instruction.fieldRef() = (this as? ReferenceInstruction)?.reference as? FieldReference
private fun Instruction.methodRef() = (this as? ReferenceInstruction)?.reference as? MethodReference

private fun Method.constStrings() = instructionList().orEmpty().mapNotNull { it.stringRef() }

/** For each const-string, the name of the first static field stored after it. */
private fun Method.fieldStoredAfterString(): Map<String, String> {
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

private fun Method.matches(other: Method) =
    name == other.name && returnType == other.returnType && parameterTypes.map { it.toString() } == other.parameterTypes.map { it.toString() }

private fun MutableMethod.reference() =
    "$definingClass->$name(${parameterTypes.joinToString("")})$returnType"

/** Formats an invoke for the given registers, using the range form when a register is above v15. */
private fun invoke(opcode: String, registers: List<Int>, reference: String): String {
    if (registers.all { it < 16 }) return "$opcode {${registers.joinToString { "v$it" }}}, $reference"
    val isRange = registers.zipWithNext().all { (a, b) -> b == a + 1 }
    if (!isRange) throw PatchException("Unsupported register layout for $reference: $registers")
    return "$opcode/range {v${registers.first()} .. v${registers.last()}}, $reference"
}

private fun MutableClass.addStaticField(name: String, type: String, accessFlags: Int) {
    if (fields.any { it.name == name }) throw PatchException("$this already has a field named $name")
    staticFields.add(ImmutableField(this.type, name, type, accessFlags, null, null, null).toMutable())
}

private fun MutableClass.clearFinal(fieldName: String) {
    val field = fields.first { it.name == fieldName }
    field.accessFlags = field.accessFlags and AccessFlags.FINAL.value.inv()
}

private fun MutableClass.addMethod(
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
    methods.add(method)
    return method
}

/** Calls [method] before every return of the class' static initializer. */
private fun MutableClass.callAtEndOfStaticInitializer(method: MutableMethod) {
    val clinit = methods.first { it.name == "<clinit>" }
    clinit.instructions.withIndex()
        .filter { it.value.opcode == Opcode.RETURN_VOID }
        .map { it.index }
        .sortedDescending()
        .forEach { clinit.addInstructions(it, "invoke-static {}, ${method.reference()}") }
}

// endregion
