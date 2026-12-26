package app.methos.pixelcamera.photos

import app.methos.pixelcamera.quickaccess.instructionList
import app.methos.pixelcamera.quickaccess.methodRef
import app.methos.pixelcamera.quickaccess.stringRef
import app.methos.pixelcamera.shared.Constants.COMPATIBILITY_GOOGLE_PHOTOS
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction

/*
 * Google Photos stops a share of more than 200 items with "Selection too large: You can share up to
 * 200 items this way. If you 'Get link' to share the limit is 500." The 200 is a server-set flag, read
 * by a static getter (and 500, for links, by another); the check sits in the method that shows the
 * dialog with the tag "selection_too_large_tag" and the argument "is_share_by_link":
 *
 *     long limit = byLink ? linkLimit() : shareLimit();
 *     if (selected.size() > (int) limit) { show "Selection too large"; return }
 *
 * The patch sets the result of the second getter (the one for sharing to apps) to Integer.MAX_VALUE.
 * The link limit stays: Google's servers make links, and would refuse a larger one.
 *
 * Photos keeps its other check, on the actual size of the share request (256 KB, to stay below
 * Android's limit on what one share can carry); it shows a similar "Selection too large" dialog,
 * at roughly 800 to 2000 items.
 */
@Suppress("unused")
val photosShareLimitPatch = bytecodePatch(
    name = "Remove share limit",
    description = "Removes Google Photos' limit of 200 items when sharing to other apps. Sharing by link keeps " +
        "its limit of 500, which Google's servers enforce.",
) {
    compatibleWith(COMPATIBILITY_GOOGLE_PHOTOS)

    execute {
        val found = mutableListOf<Pair<String, String>>()
        classDefForEach { classDef ->
            classDef.methods.forEach methods@{ method ->
                val strings = method.instructionList().orEmpty().mapNotNull { it.stringRef() }
                if ("selection_too_large_tag" !in strings || "is_share_by_link" !in strings) return@methods
                found += classDef.type to (method.name + method.parameterTypes.joinToString("", "(", ")") + method.returnType)
            }
        }
        if (found.isEmpty()) throw PatchException("Could not find the share limit check")

        found.forEach { (type, signature) ->
            val method = mutableClassDefBy(type).methods.first {
                it.name + it.parameterTypes.joinToString("", "(", ")") + it.returnType == signature
            }
            val instructions = method.instructionList()!!
            val size = instructions.indexOfFirst {
                it.methodRef()?.let { ref -> ref.name == "size" && ref.definingClass == "Ljava/util/List;" } == true
            }
            if (size < 0) throw PatchException("The share limit check has no selection count")
            // The limit getters: static, no parameters, return a long, before the count.
            val getters = (0 until size).filter { index ->
                val instruction = instructions[index]
                val ref = instruction.methodRef()
                instruction.opcode == Opcode.INVOKE_STATIC && ref != null && ref.parameterTypes.isEmpty() &&
                    ref.returnType == "J" && instructions.getOrNull(index + 1)?.opcode == Opcode.MOVE_RESULT_WIDE
            }
            if (getters.size != 2) throw PatchException("Expected two share limits, found ${getters.size}")
            val result = getters.last() + 1
            val register = (instructions[result] as OneRegisterInstruction).registerA
            method.addInstructions(result + 1, "const-wide/32 v$register, 0x7fffffff")
        }
    }
}
