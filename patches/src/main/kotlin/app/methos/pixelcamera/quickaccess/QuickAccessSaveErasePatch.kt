package app.methos.pixelcamera.quickaccess

import app.methos.pixelcamera.shared.Constants.COMPATIBILITY_PIXEL_CAMERA
import app.methos.pixelcamera.shared.sharedExtensionPatch
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.patch.BytecodePatchContext
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

/*
 * Adds a "Save and erase buttons" switch to Settings > Quick access controls. When it is on, the
 * open Quick access panel shows an erase button on the left side and a save button on the right:
 *
 *  - Save stores the current position of every control on the panel.
 *  - Erase deletes the stored positions.
 *  - Stored positions are applied the first time the panel opens after the camera starts.
 *
 * The buttons, storage and setting live in the extension (QuickAccessPresets). This patch wires it
 * into the app:
 *
 *  - The Quick access controller implements QuickAccessHost, which reads and moves controls.
 *  - The controller reports when the panel is built, when each control is bound to it (before its
 *    slider reads the position, so applied positions show up on the sliders), and when it hides.
 *  - A switch row is added under the "Quick access controls" switch in settings, backed by a
 *    Compose MutableState so it updates when tapped.
 */

private const val EXTENSION_PACKAGE = "Lapp/methos/pixelcamera/extension/quickaccess"
private const val PRESETS = "$EXTENSION_PACKAGE/QuickAccessPresets;"
private const val HOST = "$EXTENSION_PACKAGE/QuickAccessHost;"
private const val TOGGLE = "$EXTENSION_PACKAGE/QuickAccessPresetsToggle;"

@Suppress("unused")
val quickAccessSaveErasePatch = bytecodePatch(
    name = "Quick access save and erase buttons",
    description = "Adds a setting that shows an erase button on the left and a save button on the right of the " +
        "Quick access controls panel. Save stores the current control positions, which are applied the next " +
        "time the panel opens; erase deletes them.",
    default = true,
) {
    compatibleWith(COMPATIBILITY_PIXEL_CAMERA)
    dependsOn(sharedExtensionPatch)

    // finalize, not execute: the "Viewfinder Quick Access Controls" / "10x Viewfinder Quick Zoom"
    // patches (ported from Akshayykadam/Pixel-Camera) replace whole classes this patch edits. Run
    // after every patch's execute so that edit is made on the final class and never overwritten.
    finalize {
        val controller = findQuickAccessController()
        implementQuickAccessHost(controller)
        hookPanelLifecycle(controller)
        addSettingsSwitch()
    }
}

// region Controller

/** The Quick access controller and the app types the extension needs to reach through it. */
internal class QuickAccessController(
    val type: String,
    /** Builds a side's panel items from a list of control types: (List, Z) -> list. */
    val listBuilder: Method,
    /** Panel entry (control type + control) held by the controller's control map. */
    val entryType: String,
    /** The entry's method returning its control type enum. */
    val entryKeyMethod: MethodReference,
    /** Abstract slider control: position getter ()F and setter (F, Z, reason)V. */
    val controlType: String,
    val getter: MethodReference,
    val setter: MethodReference,
    /** "DRAG_END" value of the setter's reason enum. */
    val dragEndReason: FieldReference,
    /** View field holding the inflated Quick access controls. */
    val viewField: FieldReference,
)

internal fun BytecodePatchContext.findQuickAccessController(): QuickAccessController {
    val prefs = findSlotPreferences()
    val left2 = prefs.field(prefs.left2)

    var found: Pair<ClassDef, ViewfinderSite>? = null
    classDefForEach { classDef ->
        if (found != null || classDef.type == prefs.holder) return@classDefForEach
        classDef.methods.forEach { method ->
            val site = method.instructionList()?.let { findViewfinderSite(classDef, it, left2) }
            if (site != null) found = classDef to site
        }
    }
    val (classDef, site) = found ?: throw PatchException("Could not find the Quick access controller")
    val controlKeyType = site.reader.returnType

    // for (key in keys) { entry = map[key]; ...; control = entry.e as? Control ?: continue; control.k(); ... }
    val listBuilder = classDef.methods.singleOrNull { method ->
        method.parameterTypes.map { it.toString() } == listOf("Ljava/util/List;", "Z") &&
            method.instructionList().orEmpty().any { it.opcode == Opcode.INSTANCE_OF }
    } ?: throw PatchException("Could not find the Quick access panel builder")

    val instructions = listBuilder.instructionList()!!
    val instanceOfIndex = instructions.indexOfFirst { it.opcode == Opcode.INSTANCE_OF }
    val controlType = (instructions[instanceOfIndex] as com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction)
        .reference.toString()
    val entryField = instructions[instanceOfIndex - 1].takeIf { it.opcode == Opcode.IGET_OBJECT }?.fieldRef()
        ?: throw PatchException("Unexpected Quick access panel builder")
    val entryType = entryField.definingClass

    val entryClass = classDefBy(entryType)
    val entryKeyMethod = entryClass.methods.singleOrNull {
        it.parameterTypes.isEmpty() && it.returnType == controlKeyType && (it.accessFlags and AccessFlags.STATIC.value) == 0
    } ?: throw PatchException("Could not find the Quick access entry key")

    val controlClass = classDefBy(controlType)
    val getter = controlClass.methods.singleOrNull { it.parameterTypes.isEmpty() && it.returnType == "F" }
        ?: throw PatchException("Could not find the Quick access control position getter")
    val setter = controlClass.methods.singleOrNull {
        it.returnType == "V" && it.parameterTypes.size == 3 &&
            it.parameterTypes[0].toString() == "F" && it.parameterTypes[1].toString() == "Z"
    } ?: throw PatchException("Could not find the Quick access control position setter")

    val reasonType = setter.parameterTypes[2].toString()
    val reasonField = classDefBy(reasonType).staticInitializer()?.fieldStoredAfterString()?.get("DRAG_END")
        ?: throw PatchException("Could not find the slider DRAG_END reason")

    // this.view = ((ViewStub) ...).inflate()
    val viewField = classDef.methods.firstNotNullOfOrNull { method ->
        val list = method.instructionList() ?: return@firstNotNullOfOrNull null
        val inflate = list.indexOfFirst { it.methodRef()?.toString() == "Landroid/view/ViewStub;->inflate()Landroid/view/View;" }
        if (inflate < 0) return@firstNotNullOfOrNull null
        list.drop(inflate).firstOrNull {
            it.opcode == Opcode.IPUT_OBJECT && it.fieldRef()?.definingClass == classDef.type
        }?.fieldRef()
    } ?: throw PatchException("Could not find the Quick access view")

    return QuickAccessController(
        type = classDef.type,
        listBuilder = listBuilder,
        entryType = entryType,
        entryKeyMethod = entryKeyMethod.asReference(),
        controlType = controlType,
        getter = getter.asReference(),
        setter = setter.asReference(),
        dragEndReason = fieldReference(reasonType, reasonField, reasonType),
        viewField = viewField,
    )
}

/** Makes the controller implement the extension's QuickAccessHost. */
private fun BytecodePatchContext.implementQuickAccessHost(controller: QuickAccessController) {
    val clazz = mutableClassDefBy(controller.type)
    clazz.interfaces.add(HOST)
    val public = AccessFlags.PUBLIC.value or AccessFlags.FINAL.value

    val visible = findPanelVisibleFlag(clazz, controller)
    // Registers: locals first, then this, then parameters.
    clazz.addMethod(
        "morpheIsPanelVisible", emptyList(), "Z", public, registers = 3,
        """
            iget-object v0, v2, ${visible.stateHolder}
            invoke-virtual {v0}, ${visible.getter}
            move-result-object v0
            instance-of v1, v0, ${visible.stateType}
            if-eqz v1, :not_visible
            check-cast v0, ${visible.stateType}
            iget-boolean v1, v0, ${visible.flag}
            return v1
            :not_visible
            const/4 v1, 0x0
            return v1
        """,
    )
    clazz.addMethod(
        "morpheQuickAccessView", emptyList(), "Landroid/view/View;", public, registers = 2,
        """
            iget-object v0, v1, ${controller.viewField}
            return-object v0
        """,
    )
    clazz.addMethod(
        "morpheControlKey", listOf("Ljava/lang/Object;"), "Ljava/lang/String;", public, registers = 3,
        """
            check-cast v2, ${controller.entryType}
            invoke-virtual {v2}, ${controller.entryKeyMethod}
            move-result-object v0
            if-nez v0, :has_key
            # Return a null constant: the null-checked register is still typed as the enum,
            # and ART rejects returning it from a String method.
            const/4 v0, 0x0
            return-object v0
            :has_key
            invoke-virtual {v0}, Ljava/lang/Enum;->name()Ljava/lang/String;
            move-result-object v0
            return-object v0
        """,
    )
    clazz.addMethod(
        "morpheGetControlValue", listOf("Ljava/lang/Object;"), "F", public, registers = 3,
        """
            check-cast v2, ${controller.controlType}
            invoke-virtual {v2}, ${controller.getter}
            move-result v0
            return v0
        """,
    )
    clazz.addMethod(
        "morpheSetControlValue", listOf("Ljava/lang/Object;", "F"), "V", public, registers = 5,
        """
            check-cast v3, ${controller.controlType}
            sget-object v0, ${controller.dragEndReason}
            const/4 v1, 0x1
            invoke-virtual {v3, v4, v1, v0}, ${controller.setter}
            return-void
        """,
    )
}

/** Reports panel build, control binding and hide to the extension. */
private fun BytecodePatchContext.hookPanelLifecycle(controller: QuickAccessController) {
    val clazz = mutableClassDefBy(controller.type)
    val listBuilder = clazz.methods.first { it.matches(controller.listBuilder) }
    val listBuilderRef = listBuilder.reference()

    // Control bound: right after the builder confirms the entry holds a slider control.
    run {
        val instructions = listBuilder.instructions
        val instanceOfIndex = instructions.indexOfFirst { it.opcode == Opcode.INSTANCE_OF }
        val entryFieldRead = instructions[instanceOfIndex - 1] as TwoRegisterInstruction
        val controlRegister = entryFieldRead.registerA
        val entryRegister = entryFieldRead.registerB
        // this.controls() - the control map getter is the first call on this.
        val thisRegister = instructions.firstNotNullOfOrNull { instruction ->
            val ref = instruction.methodRef() ?: return@firstNotNullOfOrNull null
            if (ref.definingClass == controller.type && ref.parameterTypes.isEmpty()) {
                (instruction as FiveRegisterInstruction).registerC
            } else null
        } ?: throw PatchException("Could not find the controller register")

        // The first call on the (cast) control, e.g. control.prepare().
        val bindIndex = (instanceOfIndex + 1 until instructions.size).firstOrNull { i ->
            val instruction = instructions[i]
            instruction.methodRef() != null && instruction is FiveRegisterInstruction &&
                instruction.registerCount == 1 && instruction.registerC == controlRegister
        } ?: throw PatchException("Could not find where Quick access controls are bound")

        listBuilder.addInstructions(
            bindIndex + 1,
            invoke(
                "invoke-static",
                listOf(thisRegister, entryRegister, controlRegister),
                "$PRESETS->onControlBound(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;)V",
            ),
        )
    }

    // Panel building: before the first side is built in the show method.
    run {
        val (show, index) = clazz.methods.firstNotNullOfOrNull { method ->
            if (method.matches(controller.listBuilder)) return@firstNotNullOfOrNull null
            val i = method.instructions.indexOfFirst { it.methodRef()?.toString() == listBuilderRef }
            if (i >= 0) method to i else null
        } ?: throw PatchException("Could not find where the Quick access panel is shown")
        val thisRegister = (show.instructions[index] as FiveRegisterInstruction).registerC
        // Insert ahead of a new-instance that the call's result feeds, so no uninitialized
        // object is live across the added call.
        val insertAt = (index - 1 downTo maxOf(0, index - 4))
            .firstOrNull { show.instructions[it].opcode == Opcode.NEW_INSTANCE } ?: index
        show.addInstructions(
            insertAt,
            invoke("invoke-static", listOf(thisRegister), "$PRESETS->onPanelBuilding(Ljava/lang/Object;)V"),
        )
    }

    // Panel hidden.
    run {
        val hide = clazz.methods.first { it.matches(findPanelHideMethod(clazz, controller)) }
        val thisRegister = hide.implementation!!.registerCount - 1
        hide.addInstructions(
            0,
            invoke("invoke-static", listOf(thisRegister), "$PRESETS->onPanelHidden(Ljava/lang/Object;)V"),
        )
    }
}

/** Where the app keeps the panel's state and its "visible" flag. */
private class PanelVisibleFlag(
    /** The controller's state holder field (a StateFlow-like holder). */
    val stateHolder: FieldReference,
    /** The holder's current value getter: ()Ljava/lang/Object;. */
    val getter: MethodReference,
    /** QuickAccessControllerState. */
    val stateType: String,
    /** QuickAccessControllerState.visible. */
    val flag: FieldReference,
)

/**
 * The hide method reads the controller's state holder, casts its value to
 * QuickAccessControllerState and writes a copy with visible = false. The visible flag is the
 * boolean field that the state's toString prints after ", visible=".
 */
private fun BytecodePatchContext.findPanelVisibleFlag(controllerClass: ClassDef, controller: QuickAccessController): PanelVisibleFlag {
    // classDefByStrings matches whole strings; the class name's string also holds the first field name.
    val stateClass = classDefByStrings(", visible=").singleOrNull { classDef ->
        classDef.methods.any { it.name == "toString" && it.constStrings().any { s -> s.startsWith("QuickAccessControllerState(") } }
    } ?: throw PatchException("Could not find the Quick access panel state")

    val toString = stateClass.methods.first { it.name == "toString" && it.parameterTypes.isEmpty() }.instructionList()!!
    val label = toString.indexOfFirst { it.stringRef() == ", visible=" }
    if (label < 0) throw PatchException("Could not find the Quick access panel visible flag")
    val flag = toString.drop(label).firstOrNull {
        it.opcode == Opcode.IGET_BOOLEAN && it.fieldRef()?.definingClass == stateClass.type
    }?.fieldRef() ?: throw PatchException("Could not find the Quick access panel visible flag")

    val hide = findPanelHideMethod(controllerClass, controller).instructionList()!!
    val cast = hide.indexOfFirst {
        it.opcode == Opcode.CHECK_CAST &&
            (it as com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction).reference.toString() == stateClass.type
    }
    if (cast < 0) throw PatchException("Could not find where the Quick access panel state is read")
    val getterIndex = (cast - 1 downTo 0).firstOrNull { i ->
        val ref = hide[i].methodRef()
        ref != null && ref.parameterTypes.isEmpty() && ref.returnType == "Ljava/lang/Object;"
    } ?: throw PatchException("Could not find the Quick access panel state getter")
    val holder = (getterIndex - 1 downTo 0).firstNotNullOfOrNull { i ->
        hide[i].takeIf { it.opcode == Opcode.IGET_OBJECT }?.fieldRef()?.takeIf { it.definingClass == controller.type }
    } ?: throw PatchException("Could not find the Quick access panel state holder")
    val getter = hide[getterIndex].methodRef()!!
    if (getter.definingClass != holder.type) throw PatchException("Unexpected Quick access panel state getter")

    return PanelVisibleFlag(holder, getter, stateClass.type, flag)
}

/** The no-argument method that closes the panel scope and clears it. */
internal fun findPanelHideMethod(controllerClass: ClassDef, controller: QuickAccessController): Method =
    controllerClass.methods.singleOrNull { method ->
        if (method.parameterTypes.isNotEmpty() || method.returnType != "V" ||
            (method.accessFlags and AccessFlags.STATIC.value) != 0
        ) return@singleOrNull false
        val instructions = method.implementation?.instructions?.toList() ?: return@singleOrNull false
        val closes = instructions.any { it.methodRef()?.let { ref -> ref.name == "close" && ref.parameterTypes.isEmpty() } == true }
        val clears = instructions.any { it.opcode == Opcode.IPUT_OBJECT && it.fieldRef()?.definingClass == controller.type }
        closes && clears
    } ?: throw PatchException("Could not find where the Quick access panel is hidden")

// endregion

// region Settings

/**
 * Adds a switch row right after the "Quick access controls" switch, reusing the app's switch row
 * composable and its modifiers.
 */
private fun BytecodePatchContext.addSettingsSwitch() {
    // switchRow(title: String, checked: Z, onChange: (Any) -> Any, rowModifier, Z, switchModifier, composer, changed: I)
    var found: Triple<ClassDef, Method, Int>? = null
    classDefByStrings("quick_access_controls_switch").forEach { classDef ->
        classDef.methods.forEach { method ->
            val instructions = method.instructionList() ?: return@forEach
            val tag = instructions.indexOfFirst { it.stringRef() == "quick_access_controls_switch" }
            if (tag < 0) return@forEach
            val call = (tag until instructions.size).firstOrNull { i ->
                val ref = instructions[i].methodRef()
                instructions[i].opcode == Opcode.INVOKE_STATIC_RANGE && ref != null && ref.isSwitchRow()
            } ?: return@forEach
            found = Triple(classDef, method, call)
        }
    }
    val (classDef, method, callIndex) = found ?: throw PatchException("Could not find the Quick access settings switch")
    val call = method.instructionList()!![callIndex]
    val switchRow = call.methodRef()!!
    val start = (call as RegisterRangeInstruction).startRegister
    val types = switchRow.parameterTypes.map { it.toString() }
    val callbackType = types[2]
    val modifierType = types[3]
    val composerType = types[6]

    val state = findMutableState()
    val unit = findKotlinUnit()
    val toggle = mutableClassDefBy(TOGGLE)

    toggle.addStaticField("morpheState", state.type, AccessFlags.PRIVATE.value or AccessFlags.STATIC.value)
    val stateField = "$TOGGLE->morpheState:${state.type}"

    val stateGetter = toggle.addMethod(
        "morpheState", emptyList(), state.type, AccessFlags.PRIVATE.value or AccessFlags.STATIC.value, registers = 3,
        """
            sget-object v0, $stateField
            if-nez v0, :created
            invoke-static {}, $TOGGLE->isEnabled()Z
            move-result v1
            invoke-static {v1}, Ljava/lang/Boolean;->valueOf(Z)Ljava/lang/Boolean;
            move-result-object v1
            sget-object v2, ${state.policy}
            new-instance v0, ${state.type}
            invoke-direct {v0, v1, v2}, ${state.constructor}
            sput-object v0, $stateField
            :created
            return-object v0
        """,
    )

    // The switch's onChange callback: store the setting and update the state, which recomposes the row.
    val callbackMethod = classDefBy(callbackType).methods.single { (it.accessFlags and AccessFlags.ABSTRACT.value) != 0 }
    toggle.interfaces.add(callbackType)
    toggle.addMethod(
        callbackMethod.name, listOf("Ljava/lang/Object;"), "Ljava/lang/Object;",
        AccessFlags.PUBLIC.value or AccessFlags.FINAL.value, registers = 3,
        """
            invoke-static {v2}, $TOGGLE->setEnabled(Ljava/lang/Object;)V
            invoke-static {}, ${stateGetter.reference()}
            move-result-object v0
            invoke-virtual {v0, v2}, ${state.setter}
            sget-object v0, $unit
            return-object v0
        """,
    )

    val row = toggle.addMethod(
        "morpheSwitchRow", listOf(modifierType, modifierType, composerType), "V",
        AccessFlags.PUBLIC.value or AccessFlags.STATIC.value, registers = 11,
        """
            invoke-static {}, $TOGGLE->title()Ljava/lang/String;
            move-result-object v0
            invoke-static {}, ${stateGetter.reference()}
            move-result-object v1
            invoke-virtual {v1}, ${state.getter}
            move-result-object v1
            check-cast v1, Ljava/lang/Boolean;
            invoke-virtual {v1}, Ljava/lang/Boolean;->booleanValue()Z
            move-result v1
            new-instance v2, $TOGGLE
            invoke-direct {v2}, $TOGGLE-><init>()V
            move-object v3, v8
            const/4 v4, 0x0
            move-object v5, v9
            move-object v6, v10
            const/4 v7, 0x0
            invoke-static/range {v0 .. v7}, $switchRow
            return-void
        """,
    )

    mutableClassDefBy(classDef.type).methods.first { it.matches(method) }.addInstructions(
        callIndex + 1,
        invoke("invoke-static", listOf(start + 3, start + 5, start + 6), row.reference()),
    )
}

private fun MethodReference.isSwitchRow(): Boolean {
    val types = parameterTypes.map { it.toString() }
    return returnType == "V" && types.size == 8 &&
        types[0] == "Ljava/lang/String;" && types[1] == "Z" && types[4] == "Z" && types[7] == "I" &&
        types[3] == types[5]
}

private class MutableStateTypes(
    val type: String,
    val constructor: String,
    val getter: String,
    val setter: String,
    val policy: String,
)

/** Compose's SnapshotMutableStateImpl and a SnapshotMutationPolicy instance. */
private fun BytecodePatchContext.findMutableState(): MutableStateTypes {
    val state = classDefByStrings("MutableState(value=").singleOrNull()
        ?: throw PatchException("Could not find Compose MutableState")
    val constructor = state.methods.single {
        it.name == "<init>" && it.parameterTypes.size == 2 && it.parameterTypes[0].toString() == "Ljava/lang/Object;"
    }
    val nonStatic = state.methods.filter { (it.accessFlags and AccessFlags.STATIC.value) == 0 && it.name != "<init>" }
    val getter = nonStatic.single { it.parameterTypes.isEmpty() && it.returnType == "Ljava/lang/Object;" }
    val setter = nonStatic.single {
        it.returnType == "V" && it.parameterTypes.map { p -> p.toString() } == listOf("Ljava/lang/Object;")
    }

    val policyInterface = constructor.parameterTypes[1].toString()
    val policyClass = classDefByStrings("StructuralEqualityPolicy").singleOrNull { policyInterface in it.interfaces }
        ?: throw PatchException("Could not find Compose SnapshotMutationPolicy")
    val policyField = policyClass.fields.first {
        (it.accessFlags and AccessFlags.STATIC.value) != 0 && it.type == policyClass.type
    }

    return MutableStateTypes(
        type = state.type,
        constructor = constructor.asReference().toString(),
        getter = getter.asReference().toString(),
        setter = setter.asReference().toString(),
        policy = "${policyClass.type}->${policyField.name}:${policyClass.type}",
    )
}

/** kotlin.Unit's instance field. */
private fun BytecodePatchContext.findKotlinUnit(): String {
    val unit = classDefByStrings("kotlin.Unit").singleOrNull { classDef ->
        classDef.methods.any { it.name == "toString" && it.parameterTypes.isEmpty() } &&
            classDef.fields.any { (it.accessFlags and AccessFlags.STATIC.value) != 0 && it.type == classDef.type }
    } ?: throw PatchException("Could not find kotlin.Unit")
    val field = unit.fields.first { (it.accessFlags and AccessFlags.STATIC.value) != 0 && it.type == unit.type }
    return "${unit.type}->${field.name}:${unit.type}"
}

// endregion

private fun Method.asReference(): MethodReference = com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference(
    definingClass, name, parameterTypes.map { it.toString() }, returnType,
)

private fun fieldReference(definingClass: String, name: String, type: String): FieldReference =
    com.android.tools.smali.dexlib2.immutable.reference.ImmutableFieldReference(definingClass, name, type)
