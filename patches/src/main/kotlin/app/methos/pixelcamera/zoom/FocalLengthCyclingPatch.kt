package app.methos.pixelcamera.zoom

import app.methos.pixelcamera.quickaccess.addMethod
import app.methos.pixelcamera.quickaccess.instructionList
import app.methos.pixelcamera.quickaccess.invoke
import app.methos.pixelcamera.quickaccess.methodRef
import app.methos.pixelcamera.quickaccess.reference
import app.methos.pixelcamera.quickaccess.stringRef
import app.methos.pixelcamera.shared.Constants.COMPATIBILITY_PIXEL_CAMERA
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

/*
 * Tapping the 1× zoom button while the main camera is already in use steps through three framings:
 *
 *     24 mm (1.0×)  →  28 mm (1.2×)  →  35 mm (1.5×)  →  24 mm (1.0×)  → …
 *
 * Tapping 1× from another lens (0.5×, 2×, 5×, …) always lands on 24 mm (1.0×).
 *
 * How it works: when a zoom button is tapped, the viewfinder's zoom controller reads the button's
 * zoom value from its list of zoom stops, compares it with the current zoom
 * (Intrinsics.areEqual(Float, float)) and, if they differ, animates to it through the method that
 * logs "zoomTo". The patch finds that comparison by this shape, without relying on obfuscated
 * names. It passes the tapped value through morpheFocalLengthTarget(current, tapped) first. That
 * method only changes taps on the 1× button.
 *
 * The comparison instruction is replaced in place rather than having code inserted in front of it.
 * Branches that jump straight to it, such as the one in the "10x Viewfinder Quick Zoom" patch of
 * the Akshayykadam/Pixel-Camera bundle, still go through the new code.
 */

private const val HELPER_NAME = "morpheFocalLengthTarget"
private const val SEARCH_WINDOW = 48

@Suppress("unused")
val focalLengthCyclingPatch = bytecodePatch(
    name = "1x focal length cycling",
    description = "Tapping the 1× zoom button again while on the main camera cycles 24 mm (1.0×), " +
        "28 mm (1.2×) and 35 mm (1.5×). Tapping 1× from another lens always goes to 1.0×.",
) {
    compatibleWith(COMPATIBILITY_PIXEL_CAMERA)

    // finalize, not execute: the "Viewfinder Quick Access Controls" / "10x Viewfinder Quick Zoom"
    // patches (ported from Akshayykadam/Pixel-Camera) replace whole classes this patch edits. Run
    // after every patch's execute so that edit is made on the final class and never overwritten.
    finalize {
        val zoomToMethods = mutableSetOf<String>()
        classDefForEach { classDef ->
            val logsZoomTo = classDef.methods.any { method ->
                method.instructionList().orEmpty().any { it.stringRef() == "zoomTo" }
            }
            if (!logsZoomTo) return@classDefForEach
            classDef.methods
                .filter { AccessFlags.STATIC.isSet(it.accessFlags) }
                .filter { it.parameterTypes.firstOrNull()?.toString() == classDef.type }
                .filter { it.parameterTypes.count { p -> p.toString() == "F" } >= 2 }
                .forEach { zoomToMethods += signature(it.definingClass, it.name, it.parameterTypes, it.returnType) }
        }
        if (zoomToMethods.isEmpty()) throw PatchException("Could not find the zoom animation method")

        // Collect the sites first, then patch, so the class iteration is not changed while running.
        val sites = mutableListOf<Pair<String, Pair<String, List<String>>>>()
        classDefForEach { classDef ->
            classDef.methods.forEach methods@{ method ->
                val instructions = method.instructionList() ?: return@methods
                if (instructions.indices.any { isTapComparison(instructions, it, zoomToMethods) }) {
                    sites += classDef.type to (method.name to method.parameterTypes.map { it.toString() })
                }
            }
        }
        if (sites.isEmpty()) throw PatchException("Could not find the zoom button tap handler")

        sites.groupBy { it.first }.forEach { (classType, classSites) ->
            val mutableClass = mutableClassDefBy(classType)
            val helper = mutableClass.methods.firstOrNull { it.name == HELPER_NAME }
                ?: mutableClass.addMethod(
                    name = HELPER_NAME,
                    parameters = listOf("Ljava/lang/Float;", "F"),
                    returnType = "F",
                    accessFlags = AccessFlags.PUBLIC.value or AccessFlags.STATIC.value,
                    registers = 6,
                    smali = FOCAL_LENGTH_TARGET_SMALI,
                )

            classSites.map { it.second }.distinct().forEach { (methodName, parameters) ->
                val method = mutableClass.methods.first {
                    it.name == methodName && it.parameterTypes.map { p -> p.toString() } == parameters
                }
                // Patch from the end so earlier indexes stay valid.
                val indexes = method.instructions.toList().let { list ->
                    list.indices.filter { isTapComparison(list, it, zoomToMethods) }
                }.sortedDescending()

                indexes.forEach { index ->
                    val call = method.instructions[index] as FiveRegisterInstruction
                    val original = call.methodRef()!!
                    val current = call.registerC
                    val tapped = call.registerD
                    method.replaceInstruction(
                        index,
                        invoke("invoke-static", listOf(current, tapped), helper.reference()),
                    )
                    method.addInstructions(
                        index + 1,
                        """
                            move-result v$tapped
                            ${invoke("invoke-static", listOf(current, tapped), original.asString())}
                        """.trimIndent(),
                    )
                }
            }
        }
    }
}

/**
 * True for `invoke-static {current, tapped}, …(Ljava/lang/Float;F)Z` that reads a zoom stop from a
 * List shortly before and starts the zoom animation shortly after.
 */
private fun isTapComparison(instructions: List<Instruction>, index: Int, zoomToMethods: Set<String>): Boolean {
    val instruction = instructions[index]
    if (instruction.opcode != Opcode.INVOKE_STATIC) return false
    val reference = instruction.methodRef() ?: return false
    if (reference.returnType != "Z") return false
    if (reference.parameterTypes.map { it.toString() } != listOf("Ljava/lang/Float;", "F")) return false
    if ((instruction as FiveRegisterInstruction).registerCount != 2) return false
    // The float argument takes one register here, so the two registers are the two arguments.

    val before = instructions.subList(maxOf(0, index - SEARCH_WINDOW), index)
    val readsZoomStop = before.any {
        val ref = it.methodRef()
        it.opcode == Opcode.INVOKE_INTERFACE && ref != null &&
            ref.definingClass == "Ljava/util/List;" && ref.name == "get"
    }
    if (!readsZoomStop) return false

    val after = instructions.subList(index + 1, minOf(instructions.size, index + 1 + SEARCH_WINDOW))
    return after.any { next ->
        val ref = next.methodRef() ?: return@any false
        signature(ref.definingClass, ref.name, ref.parameterTypes, ref.returnType) in zoomToMethods
    }
}

private fun signature(definingClass: String, name: String, parameters: List<CharSequence>, returnType: String) =
    "$definingClass->$name(${parameters.joinToString("")})$returnType"

private fun MethodReference.asString() =
    signature(definingClass, name, parameterTypes, returnType)

/*
 * static float morpheFocalLengthTarget(Float current, float tapped)
 *
 * v4 = current, v5 = tapped.
 * Leaves every tap other than 1× unchanged. For 1×, steps 1.0× → 1.2× → 1.5× → 1.0× while the zoom
 * is already within the main camera's range (0.95×–1.85×), and goes to 1.0× otherwise.
 * The bands are wide so that a slightly pinched zoom still steps to the expected framing.
 */
private const val FOCAL_LENGTH_TARGET_SMALI = """
    if-eqz v4, :unchanged
    const/high16 v0, 0x3f800000
    sub-float v1, v5, v0
    invoke-static {v1}, Ljava/lang/Math;->abs(F)F
    move-result v1
    const v2, 0x3a83126f
    cmpl-float v1, v1, v2
    if-gtz v1, :unchanged
    invoke-virtual {v4}, Ljava/lang/Float;->floatValue()F
    move-result v1
    const v2, 0x3f733333
    cmpg-float v3, v1, v2
    if-ltz v3, :to_24mm
    const v2, 0x3feccccd
    cmpg-float v3, v1, v2
    if-gez v3, :to_24mm
    const v2, 0x3f8ccccd
    cmpg-float v3, v1, v2
    if-gez v3, :not_24mm
    const v0, 0x3f99999a
    return v0
    :not_24mm
    const v2, 0x3faccccd
    cmpg-float v3, v1, v2
    if-gez v3, :to_24mm
    const/high16 v0, 0x3fc00000
    return v0
    :to_24mm
    const/high16 v0, 0x3f800000
    return v0
    :unchanged
    return v5
"""
