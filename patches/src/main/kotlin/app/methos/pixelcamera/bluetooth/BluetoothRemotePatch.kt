package app.methos.pixelcamera.bluetooth

import app.methos.pixelcamera.quickaccess.addMethod
import app.methos.pixelcamera.quickaccess.findPanelHideMethod
import app.methos.pixelcamera.quickaccess.findQuickAccessController
import app.methos.pixelcamera.quickaccess.instructionList
import app.methos.pixelcamera.quickaccess.invoke
import app.methos.pixelcamera.quickaccess.matches
import app.methos.pixelcamera.quickaccess.methodRef
import app.methos.pixelcamera.quickaccess.quickAccessSaveErasePatch
import app.methos.pixelcamera.quickaccess.reference
import app.methos.pixelcamera.shared.Constants.COMPATIBILITY_PIXEL_CAMERA
import app.methos.pixelcamera.shared.addGeneralSettingsRow
import app.methos.pixelcamera.shared.sharedExtensionPatch
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.patch.BytecodePatchContext
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourcePatch
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import org.w3c.dom.Element

/*
 * Bluetooth remote for the viewfinder's Quick access controls.
 *
 * Settings > General > Bluetooth remote (extension bluetooth.BluetoothRemoteActivity) binds buttons
 * on a paired Bluetooth device to five actions: open or close the panel, select the next or
 * previous control, and increase or decrease the selected control. The extension
 * (bluetooth.BluetoothRemote) does the work; this patch wires it in:
 *
 *  - The manifest gets the settings screen, and Settings > General a row that opens it.
 *  - The Quick access controller reports itself to the extension when it is created, and implements
 *    QuickAccessPanel, which opens the panel (through the controller's own "show for a time" method,
 *    as the app's gesture does) and closes it (through its hide method).
 *  - Key events reach the extension first: the camera activity's dispatchKeyEvent comes from a final
 *    AndroidX method (FragmentActivity's or AppCompatActivity's) in its superclass chain, and the
 *    extension's dispatchKeyEvent(activity, event) runs at its start. It handles bound buttons
 *    only in the camera screens and returns true for them, so the app does not see them.
 *
 * Reading and moving controls, and knowing which are on the panel, reuse the Quick access save
 * and erase patch's QuickAccessHost and panel hooks.
 */

private const val EXTENSION_PACKAGE = "app.methos.pixelcamera.extension.bluetooth"
private const val REMOTE = "Lapp/methos/pixelcamera/extension/bluetooth/BluetoothRemote;"
private const val PANEL = "Lapp/methos/pixelcamera/extension/quickaccess/QuickAccessPanel;"
private const val SETTINGS_ACTION = "app.methos.pixelcamera.action.BLUETOOTH_REMOTE_SETTINGS"
private const val PREFERENCE_KEY = "pref_morphe_bluetooth_remote"
private const val CAMERA_ACTIVITY = "Lcom/google/android/apps/camera/activity/main/CameraActivity;"
private const val DISPATCH_KEY_EVENT = "dispatchKeyEvent"
private const val KEY_EVENT = "Landroid/view/KeyEvent;"

private val bluetoothRemoteResourcePatch = resourcePatch {
    execute {
        document("AndroidManifest.xml").use { manifest ->
            val application = manifest.getElementsByTagName("application").item(0) as? Element
                ?: throw PatchException("The manifest has no application element")
            application.appendChild(
                manifest.createElement("activity").apply {
                    setAttribute("android:name", "$EXTENSION_PACKAGE.BluetoothRemoteActivity")
                    setAttribute("android:label", "Bluetooth remote")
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
            setAttribute("android:title", "Bluetooth remote")
            setAttribute("android:summary", "Control the quick access controls with buttons on a Bluetooth device")
            appendChild(document.createElement("intent").apply {
                setAttribute("android:action", SETTINGS_ACTION)
            })
        }
    }
}

@Suppress("unused")
val bluetoothRemotePatch = bytecodePatch(
    name = "Bluetooth remote for quick access controls",
    description = "Adds Settings > General > Bluetooth remote, where buttons on a paired Bluetooth remote, " +
        "keyboard or controller are bound to open or close the Quick access controls, select the next or " +
        "previous control, and increase or decrease it. Includes the Quick access save and erase buttons patch.",
) {
    compatibleWith(COMPATIBILITY_PIXEL_CAMERA)
    dependsOn(sharedExtensionPatch, quickAccessSaveErasePatch, bluetoothRemoteResourcePatch)

    execute {
        hookKeyEvents()
    }

    // finalize, not execute: "Viewfinder Quick Access Controls" and "10x Viewfinder Quick Zoom"
    // replace the Quick access controller class with their own copy, which would drop these edits.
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
            invoke("invoke-static", listOf(thisRegister), "$REMOTE->onControllerCreated(Ljava/lang/Object;)V"),
        )
    }
}

/** Calls the extension at the start of the camera activity's dispatchKeyEvent. */
private fun BytecodePatchContext.hookKeyEvents() {
    // The first class in CameraActivity's superclass chain that implements dispatchKeyEvent.
    var type: String? = CAMERA_ACTIVITY
    var target: String? = null
    while (type != null && target == null) {
        val classDef = classDefByOrNull(type) ?: break
        val defines = classDef.methods.any { it.isDispatchKeyEvent() && it.implementation != null }
        if (defines) target = type else type = classDef.superclass
    }
    target ?: throw PatchException("Could not find the camera activity's dispatchKeyEvent")

    val method = mutableClassDefBy(target).methods.first { it.isDispatchKeyEvent() }
    val implementation = method.implementation!!
    // p0 and p1 are this and the event; v0 must be a local.
    if (implementation.registerCount < 3) throw PatchException("dispatchKeyEvent has no free register")
    method.addInstructionsWithLabels(
        0,
        """
            invoke-static {p0, p1}, $REMOTE->$DISPATCH_KEY_EVENT(Ljava/lang/Object;$KEY_EVENT)Z
            move-result v0
            if-eqz v0, :morphe_not_handled
            return v0
        """,
        ExternalLabel("morphe_not_handled", implementation.instructions[0]),
    )
}

private fun com.android.tools.smali.dexlib2.iface.Method.isDispatchKeyEvent() =
    name == DISPATCH_KEY_EVENT && returnType == "Z" &&
        parameterTypes.map { it.toString() } == listOf(KEY_EVENT) &&
        (accessFlags and AccessFlags.STATIC.value) == 0
