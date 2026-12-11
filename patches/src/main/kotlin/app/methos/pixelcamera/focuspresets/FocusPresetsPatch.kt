package app.methos.pixelcamera.focuspresets

import app.methos.pixelcamera.quickaccess.constStrings
import app.methos.pixelcamera.quickaccess.instructionList
import app.methos.pixelcamera.quickaccess.methodRef
import app.methos.pixelcamera.shared.Constants.COMPATIBILITY_PIXEL_CAMERA
import app.methos.pixelcamera.shared.addGeneralSettingsRow
import app.methos.pixelcamera.shared.cameraRequestHooksPatch
import app.methos.pixelcamera.shared.enableExtensionFeature
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourcePatch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction

/*
 * Night Sight's Focus setting (Auto, Near, Far) in every photo mode, and optionally a focus button
 * in place of the Camera Coach button.
 *
 * App changes:
 *  - The Focus setting in the mode settings sheet is shown when the mode is Night Sight. Both of its
 *    variants (one per camera direction) are defined by a predicate that checks the camera, then
 *    calls mode.equals(NIGHT_SIGHT). That call is replaced with FocusPresets.showFocusOption, which
 *    accepts every photo mode.
 *  - The app applies the setting itself only in Night Sight. In the other photo modes the extension
 *    (focuspresets.FocusPresets) applies it through the shared camera request hooks, with the
 *    distances the app uses: near 2 diopters (0.5 m), far 1 diopter (1 m), on the back camera.
 */

private const val EXTENSION = "Lapp/methos/pixelcamera/extension/focuspresets/FocusPresets;"

private fun Instruction.isNoArgBooleanCall(name: String): Boolean {
    val reference = methodRef() ?: return false
    return reference.name == name && reference.parameterTypes.isEmpty() && reference.returnType == "Z"
}

@Suppress("unused")
val focusPresetsPatch = bytecodePatch(
    name = "Focus options in all photo modes",
    description = "Shows the Focus setting from Night Sight (Auto, Near, Far) in every photo mode's settings, " +
        "and applies it there.",
) {
    compatibleWith(COMPATIBILITY_PIXEL_CAMERA)
    dependsOn(cameraRequestHooksPatch)

    execute {
        enableExtensionFeature(EXTENSION)

        // Enums that name the camera modes (more than one does; the checks below pick the call).
        val modeTypes = mutableSetOf<String>()
        classDefForEach { classDef ->
            if (classDef.superclass != "Ljava/lang/Enum;") return@classDefForEach
            val strings = classDef.methods.flatMap { it.constStrings() }
            if ("NIGHT_SIGHT" in strings && "VIDEO_NIGHT_SIGHT" in strings) modeTypes += classDef.type
        }
        if (modeTypes.isEmpty()) throw PatchException("Could not find the camera mode enum")

        // mode.equals(NIGHT_SIGHT) calls with a camera direction check, E(), and a capability check,
        // B(), just before them, in a Predicate.test.
        val sites = mutableListOf<Pair<String, Int>>()
        classDefForEach { classDef ->
            if (classDef.type.startsWith("Lapp/methos/")) return@classDefForEach
            if ("Ljava/util/function/Predicate;" !in classDef.interfaces) return@classDefForEach
            val test = classDef.methods.firstOrNull {
                it.name == "test" && it.returnType == "Z" && it.parameterTypes.size == 1
            } ?: return@classDefForEach
            val code = test.instructionList() ?: return@classDefForEach
            code.forEachIndexed { index, instruction ->
                if (instruction.opcode != Opcode.INVOKE_VIRTUAL) return@forEachIndexed
                val reference = instruction.methodRef() ?: return@forEachIndexed
                if (reference.definingClass !in modeTypes || reference.name != "equals") return@forEachIndexed
                val before = code.subList(maxOf(0, index - 12), index)
                if (before.any { it.isNoArgBooleanCall("E") } && before.any { it.isNoArgBooleanCall("B") }) {
                    sites += classDef.type to index
                }
            }
        }
        if (sites.isEmpty()) throw PatchException("Could not find the Focus setting's mode check")

        sites.groupBy({ it.first }, { it.second }).forEach { (type, indices) ->
            val test = mutableClassDefBy(type).methods.first {
                it.name == "test" && it.returnType == "Z" && it.parameterTypes.size == 1
            }
            indices.forEach { index ->
                val call = test.instructions[index] as FiveRegisterInstruction
                // Same registers: (NIGHT_SIGHT, current mode); the move-result after it still applies.
                test.replaceInstruction(
                    index,
                    "invoke-static {v${call.registerC}, v${call.registerD}}, " +
                        "$EXTENSION->showFocusOption(Ljava/lang/Object;Ljava/lang/Object;)Z",
                )
            }
        }
    }
}

private const val REPLACE_COACH_KEY = "pref_morphe_replace_coach"

private val replaceCoachSettingPatch = resourcePatch {
    execute {
        addGeneralSettingsRow(REPLACE_COACH_KEY, tag = { it.switch }) {
            setAttribute("android:title", "Focus button instead of Camera Coach")
            setAttribute(
                "android:summary",
                "Replace the Camera Coach button at the top of the viewfinder with a button for Auto, Near and Far focus",
            )
            setAttribute("android:defaultValue", "false")
        }
    }
}

@Suppress("unused")
val replaceCoachPatch = bytecodePatch(
    name = "Replace Camera Coach with focus button",
    description = "Adds a setting that replaces the Camera Coach button in photo modes with a button that switches " +
        "focus between Auto, Near and Far.",
) {
    compatibleWith(COMPATIBILITY_PIXEL_CAMERA)
    dependsOn(focusPresetsPatch, replaceCoachSettingPatch)

    execute {
        enableExtensionFeature("Lapp/methos/pixelcamera/extension/focuspresets/CoachReplacement;")
    }
}
