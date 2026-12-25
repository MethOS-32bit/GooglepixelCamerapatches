package app.methos.pixelcamera.zoom

import app.methos.pixelcamera.quickaccess.instructionList
import app.methos.pixelcamera.quickaccess.methodRef
import app.methos.pixelcamera.shared.Constants.COMPATIBILITY_PIXEL_CAMERA
import app.morphe.patcher.patch.bytecodePatch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction10x
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction20t
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import java.util.logging.Logger

/*
 * Makes every zoom button (0.5×, 1×, 2×, 5×, 10×, …) go to its zoom when tapped, in every mode.
 *
 * The "10x Viewfinder Quick Zoom" patch (ported from Akshayykadam/Pixel-Camera) replaces the zoom
 * button tap handler with its own version. That version has a branch for when Pixel Camera's
 * "Manual lens selection" setting is on, or when a mode's zoom buttons are exactly three stops that
 * start at 1× (no 0.5×). In that branch every tap except on the second button goes to 1.0×, so tapping
 * 2× or 5× does nothing while at 1×.
 *
 * This patch skips that branch: right after the handler checks `TomteInitHelper.isManualLensActive`,
 * it jumps to the normal path, which reads the tapped button's zoom from the list of zoom stops and
 * zooms there (with focal length cycling on the 1× button where that is turned on). The call and its
 * result are replaced in place, so nothing that jumps to them breaks.
 *
 * It is done in finalize, after the 10x zoom patch has replaced the class. Without that patch the
 * stock handler has no such branch, and this patch changes nothing.
 */

private const val MANUAL_LENS_CHECK = "isManualLensActive"
private const val HELPER_CLASS = "Lcom/google/android/patch/cameralooks/TomteInitHelper;"

@Suppress("unused")
val zoomButtonTapsPatch = bytecodePatch(
    name = "Zoom buttons work in every mode",
    description = "Tapping a zoom button (0.5×, 1×, 2×, 5×, …) always zooms to it. Fixes taps doing nothing " +
        "with \"10x Viewfinder Quick Zoom\" when Manual lens selection is on, or in modes whose zoom " +
        "buttons start at 1×.",
) {
    compatibleWith(COMPATIBILITY_PIXEL_CAMERA)

    finalize {
        val logger = Logger.getLogger("ZoomButtonTaps")

        val sites = mutableListOf<Pair<String, Pair<String, List<String>>>>()
        classDefForEach { classDef ->
            classDef.methods.forEach methods@{ method ->
                val instructions = method.instructionList() ?: return@methods
                if (instructions.indices.any { manualLensBranchTarget(instructions, it) != null }) {
                    sites += classDef.type to (method.name to method.parameterTypes.map { it.toString() })
                }
            }
        }
        if (sites.isEmpty()) {
            logger.info("The zoom button tap handler has no manual lens branch; nothing to change")
            return@finalize
        }

        sites.forEach { (classType, site) ->
            val (methodName, parameters) = site
            val method = mutableClassDefBy(classType).methods.first {
                it.name == methodName && it.parameterTypes.map { p -> p.toString() } == parameters
            }
            val implementation = method.implementation!!
            // From the end, although each change keeps the instruction count.
            val indexes = implementation.instructions.toList().let { list ->
                list.indices.filter { manualLensBranchTarget(list, it) != null }
            }.sortedDescending()

            indexes.forEach { index ->
                val list = implementation.instructions.toList()
                val skipTo = (list[manualLensBranchTarget(list, index)!!] as BuilderOffsetInstruction).target
                implementation.replaceInstruction(index, BuilderInstruction20t(Opcode.GOTO_16, skipTo))
                implementation.replaceInstruction(index + 1, BuilderInstruction10x(Opcode.NOP))
            }
            logger.info("Zoom button taps always go to the tapped zoom: $classType->$methodName")
        }
    }
}

/**
 * For `invoke-static {kmo}, TomteInitHelper->isManualLensActive(Object)Z` / `move-result vX` /
 * `if-nez vX, :manual` / `if-eqz list, :normal`: the index of the `if-eqz` whose target is the
 * normal tap path. Null for anything else.
 */
private fun manualLensBranchTarget(instructions: List<Instruction>, index: Int): Int? {
    val call = instructions[index]
    if (call.opcode != Opcode.INVOKE_STATIC) return null
    val reference = call.methodRef() ?: return null
    if (reference.definingClass != HELPER_CLASS || reference.name != MANUAL_LENS_CHECK) return null
    if (reference.returnType != "Z") return null

    if (instructions.getOrNull(index + 1)?.opcode != Opcode.MOVE_RESULT) return null
    if (instructions.getOrNull(index + 2)?.opcode != Opcode.IF_NEZ) return null
    val normal = index + 3
    if (instructions.getOrNull(normal)?.opcode != Opcode.IF_EQZ) return null

    // Only the zoom button tap handler: it reads the zoom stops from a List.
    val readsList = instructions.any {
        val ref = it.methodRef()
        ref != null && ref.definingClass == "Ljava/util/List;" && ref.name == "get"
    }
    return if (readsList) normal else null
}
