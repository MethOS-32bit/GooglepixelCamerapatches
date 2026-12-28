package app.methos.pixelcamera.photos

import app.methos.pixelcamera.quickaccess.addMethod
import app.methos.pixelcamera.quickaccess.fieldRef
import app.methos.pixelcamera.quickaccess.instructionList
import app.methos.pixelcamera.quickaccess.methodRef
import app.methos.pixelcamera.quickaccess.stringRef
import app.methos.pixelcamera.shared.Constants.COMPATIBILITY_GOOGLE_PHOTOS
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.smali.ExternalLabel
import app.morphe.patches.shared.misc.mapping.ResourceType
import app.morphe.patches.shared.misc.mapping.getResourceId
import app.morphe.patches.shared.misc.mapping.resourceMappingPatch
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction

/*
 * Adds "Select all" to an album's ⋮ menu, under "Select photos": it starts selection mode and
 * selects every photo and video in the album.
 *
 * How it works (found by strings and code shape, not obfuscated names):
 * - The album menu items are an enum (SAVE_PHOTOS, SELECT, PLAY_HIGHLIGHTS, ...). The class that
 *   builds the menu adds the SELECT item, built from the enum, to a list; the patch adds its own item
 *   after it, built the same way (the menu item builder, a title, build) with Photos' own "Select all"
 *   text (photos_mapexplore_ui_select_all, translated).
 * - The same class handles taps by menu item id (SELECT starts selection mode). A tap on the new item
 *   runs that same SELECT handling, then asks the selection helper that selects a whole collection
 *   (the one the map's "Select all" and the picker's preselected album use, recognisable by its
 *   "...selection.ExtraCollectionPreselected" key) to select the album's collection. The helper is
 *   looked up optionally: where the album screen has none, the item just starts selection mode.
 */

private const val SELECT_ALL_ID = 0x4d530a11
private const val PRESELECTED_KEY = "com.google.android.apps.photos.selection.ExtraCollectionPreselected"

private fun Method.sig() = name + parameterTypes.joinToString("", "(", ")") + returnType
private fun Method.ref(owner: String) = "$owner->${sig()}"
private fun isStatic(method: Method) = AccessFlags.STATIC.isSet(method.accessFlags)

@Suppress("unused")
val photosAlbumSelectAllPatch = bytecodePatch(
    name = "Select all in albums",
    description = "Adds \"Select all\" to an album's ⋮ menu, which selects every photo and video in the album.",
) {
    compatibleWith(COMPATIBILITY_GOOGLE_PHOTOS)
    dependsOn(resourceMappingPatch)

    execute {
        val title = getResourceId(ResourceType.STRING, "photos_mapexplore_ui_select_all")
            ?: throw PatchException("Could not find the \"Select all\" text")

        // The album menu enum and its SELECT constant.
        var menuEnum: ClassDef? = null
        var selectField: String? = null
        var selectId: Int? = null
        var selectionHelper: ClassDef? = null
        classDefForEach { classDef ->
            if (menuEnum == null && classDef.superclass == "Ljava/lang/Enum;") {
                val clinit = classDef.methods.firstOrNull { it.name == "<clinit>" }?.instructionList()
                if (clinit != null) {
                    val strings = clinit.mapNotNull { it.stringRef() }
                    if ("SELECT" in strings && "PLAY_HIGHLIGHTS" in strings && "SAVE_PHOTOS" in strings) {
                        menuEnum = classDef
                        val at = clinit.indexOfFirst { it.stringRef() == "SELECT" }
                        selectField = clinit.drop(at).first { it.opcode == Opcode.SPUT_OBJECT }.fieldRef()!!.toString()
                    }
                }
            }
            if (selectionHelper == null && classDef.methods.any { m ->
                    m.instructionList().orEmpty().any { it.stringRef() == PRESELECTED_KEY }
                }
            ) {
                // The helper also has a method (collection key, boolean select).
                if (classDef.methods.any { it.parameterTypes.size == 2 && it.parameterTypes[1] == "Z" && it.returnType == "V" }) {
                    selectionHelper = classDef
                }
            }
        }
        val enumType = menuEnum?.type ?: throw PatchException("Could not find the album menu items")
        val helper = selectionHelper ?: throw PatchException("Could not find the collection selection helper")
        val select = selectField!!

        // The menu class: one method adds SELECT to the menu list, one handles taps (I)Z.
        var hostType: String? = null
        classDefForEach { classDef ->
            if (hostType != null || classDef.type == enumType) return@classDefForEach
            val uses = classDef.methods.filter { m -> m.instructionList().orEmpty().any { it.fieldRef()?.toString() == select } }
            if (uses.any { it.parameterTypes.map(Any::toString) == listOf("I") && it.returnType == "Z" } &&
                uses.any { m -> m.instructionList().orEmpty().any { it.methodRef()?.name == "add" && it.methodRef()?.definingClass == "Ljava/util/List;" } }
            ) {
                hostType = classDef.type
            }
        }
        val host = mutableClassDefBy(hostType ?: throw PatchException("Could not find the album menu"))

        // SELECT's menu id: the int field of the enum read in the tap handler right after SELECT.
        val onTap = host.methods.first { m ->
            m.parameterTypes.map(Any::toString) == listOf("I") && m.returnType == "Z" &&
                m.instructionList().orEmpty().any { it.fieldRef()?.toString() == select }
        }
        run {
            val code = onTap.instructionList()!!
            val at = code.indexOfFirst { it.fieldRef()?.toString() == select }
            val idField = code[at + 1].fieldRef()
                ?: throw PatchException("The album menu reads no id after SELECT")
            if (code[at + 1].opcode != Opcode.IGET) throw PatchException("Unexpected album menu id read")
            // Read the value the enum's constructor gets for that field: find it in <clinit>.
            val enumClass = mutableClassDefBy(enumType)
            val ctor = enumClass.methods.first { it.name == "<init>" }
            val ctorCode = ctor.instructionList()!!
            val put = ctorCode.first { it.opcode == Opcode.IPUT && it.fieldRef()?.name == idField.name }
            val paramRegister = (put as com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction).registerA
            val paramIndex = paramRegister - (ctor.implementation!!.registerCount - ctor.parameterTypes.size - 1) - 1
            val clinit = enumClass.methods.first { it.name == "<clinit>" }.instructionList()!!
            val nameAt = clinit.indexOfFirst { it.stringRef() == "SELECT" }
            // The constructor call for SELECT and the constant in its argument register.
            val callAt = (nameAt until clinit.size).first { clinit[it].methodRef()?.name == "<init>" && clinit[it].methodRef()?.definingClass == enumType }
            val call = clinit[callAt]
            val argRegister = when (call) {
                is com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction -> call.startRegister + 1 + paramIndex
                is FiveRegisterInstruction -> listOf(call.registerC, call.registerD, call.registerE, call.registerF, call.registerG)[1 + paramIndex]
                else -> throw PatchException("Unexpected SELECT constructor call")
            }
            val const = (callAt downTo 0).map { clinit[it] }.firstOrNull { ins ->
                ins is OneRegisterInstruction && ins.registerA == argRegister && ins is NarrowLiteralInstruction &&
                    ins.opcode in setOf(Opcode.CONST, Opcode.CONST_HIGH16, Opcode.CONST_4, Opcode.CONST_16)
            } as? NarrowLiteralInstruction ?: throw PatchException("Could not read SELECT's menu id")
            selectId = const.narrowLiteral
        }

        // The menu builder: after SELECT, a static call builds the item, then List.add.
        val buildMenu = host.methods.first { m ->
            m != onTap && m.instructionList().orEmpty().any { it.fieldRef()?.toString() == select }
        }
        val menuCode = buildMenu.instructionList()!!
        val selectAt = menuCode.indexOfFirst { it.fieldRef()?.toString() == select }
        val itemFactoryAt = (selectAt until menuCode.size).first { menuCode[it].opcode == Opcode.INVOKE_STATIC }
        val itemFactory = menuCode[itemFactoryAt].methodRef()!!
        val itemType = itemFactory.returnType
        val addAt = (itemFactoryAt until menuCode.size).first {
            menuCode[it].methodRef()?.let { r -> r.name == "add" && r.definingClass == "Ljava/util/List;" } == true
        }
        val add = menuCode[addAt] as FiveRegisterInstruction
        val listRegister = add.registerC
        val itemRegister = add.registerD

        // The item builder, from the factory's code: Item.a(id) -> Builder, the first Builder.(I)V is
        // the title, and Builder's no-argument method returning Item builds it.
        val factoryCode = classDefBy(itemFactory.definingClass).methods.first { it.sig() == itemFactory.name +
            itemFactory.parameterTypes.joinToString("", "(", ")") + itemFactory.returnType }.instructionList()!!
        val newBuilder = factoryCode.first { it.opcode == Opcode.INVOKE_STATIC && it.methodRef()?.definingClass == itemType }.methodRef()!!
        val builderType = newBuilder.returnType
        val setTitle = factoryCode.first {
            it.opcode == Opcode.INVOKE_VIRTUAL && it.methodRef()?.let { r ->
                r.definingClass == builderType && r.parameterTypes.map(Any::toString) == listOf("I") && r.returnType == "V"
            } == true
        }.methodRef()!!
        val build = classDefBy(builderType).methods.first {
            it.parameterTypes.isEmpty() && it.returnType == itemType && !isStatic(it)
        }

        val newItem = host.addMethod(
            name = "morpheSelectAllItem",
            parameters = emptyList(),
            returnType = itemType,
            accessFlags = AccessFlags.PRIVATE.value or AccessFlags.STATIC.value,
            registers = 2,
            smali = """
                const v0, $SELECT_ALL_ID
                invoke-static {v0}, $newBuilder
                move-result-object v0
                const v1, $title
                invoke-virtual {v0, v1}, $setTitle
                invoke-virtual {v0}, ${build.ref(builderType)}
                move-result-object v0
                return-object v0
            """,
        )
        buildMenu.addInstructions(
            addAt + 1,
            """
                invoke-static {}, $hostType->morpheSelectAllItem()$itemType
                move-result-object v$itemRegister
                invoke-interface {v$listRegister, v$itemRegister}, Ljava/util/List;->add(Ljava/lang/Object;)Z
            """,
        )

        // Select the album: the helper's (key, select) method, the key's (collection, account) constructor.
        val selectCollection = helper.methods.first {
            it.parameterTypes.size == 2 && it.parameterTypes[1] == "Z" && it.returnType == "V" && !isStatic(it) &&
                it.parameterTypes[0].toString().startsWith("L")
        }
        val keyType = selectCollection.parameterTypes[0].toString()
        val keyCtor = classDefBy(keyType).methods.first {
            it.name == "<init>" && it.parameterTypes.size == 2 && it.parameterTypes[1] == "I"
        }
        val collectionType = keyCtor.parameterTypes[0].toString()

        // The album collection, as the menu class reads it: this.x() -> P, P.f -> Q (nullable), Q.g.
        val hostCode = host.methods.flatMap { it.instructionList().orEmpty() }
        val collectionRead = hostCode.indices.firstOrNull { index ->
            val field = hostCode[index].fieldRef()
            hostCode[index].opcode == Opcode.IGET_OBJECT && field?.type == collectionType
        } ?: throw PatchException("Could not find how the album menu reads the album")
        val collectionField = hostCode[collectionRead].fieldRef()!!
        val holderType = collectionField.definingClass
        val holderRead = (collectionRead downTo 0).first {
            hostCode[it].opcode == Opcode.IGET_OBJECT && hostCode[it].fieldRef()?.type == holderType
        }
        val holderField = hostCode[holderRead].fieldRef()!!
        val stateGetter = host.methods.first {
            it.parameterTypes.isEmpty() && it.returnType == holderField.definingClass && !isStatic(it)
        }

        // The account id: a no-argument getter of the menu class returning an interface with d()I.
        val accountCall = hostCode.indices.firstOrNull { index ->
            val ref = hostCode[index].methodRef()
            hostCode[index].opcode == Opcode.INVOKE_INTERFACE && ref?.name == "d" && ref.returnType == "I" &&
                ref.parameterTypes.isEmpty() && host.methods.any {
                    it.parameterTypes.isEmpty() && it.returnType == ref.definingClass && !isStatic(it)
                }
        } ?: throw PatchException("Could not find the account id")
        val accountRef = hostCode[accountCall].methodRef()!!
        val accountGetter = host.methods.first {
            it.parameterTypes.isEmpty() && it.returnType == accountRef.definingClass && !isStatic(it)
        }

        // The fragment's binder: a field whose class can look a type up optionally (.e(Class, Object)).
        val binderField = host.fields.firstOrNull { field ->
            if (!field.type.startsWith("L") || field.type.startsWith("Ljava/") || field.type.startsWith("Landroid/")) {
                return@firstOrNull false
            }
            val type = runCatching { classDefBy(field.type) }.getOrNull() ?: return@firstOrNull false
            type.methods.count { it.parameterTypes.map(Any::toString) == listOf("Ljava/lang/Class;", "Ljava/lang/Object;") } >= 2
        } ?: throw PatchException("Could not find the album screen's binder")
        val binderClass = classDefBy(binderField.type)
        val optionalLookup = binderClass.methods.filter {
            it.parameterTypes.map(Any::toString) == listOf("Ljava/lang/Class;", "Ljava/lang/Object;")
        }.firstOrNull { m ->
            m.instructionList().orEmpty().any { it.opcode == Opcode.CONST_4 && (it as NarrowLiteralInstruction).narrowLiteral == 1 }
        } ?: throw PatchException("Could not find the optional lookup")
        val lazyType = optionalLookup.returnType
        val lazyGet = classDefBy(lazyType).methods.first {
            it.name == "a" && it.parameterTypes.isEmpty() && it.returnType == "Ljava/lang/Object;"
        }

        // The grid's own collection, as Photos' "select this day" uses it: a binder object whose field
        // holds the grid's collection, read right before the key's (collection, options, account)
        // constructor. The menu's album collection can be a partial list (it selected only 15 items).
        val gridField = run {
            val fullCtor = "$keyType-><init>($collectionType"
            var found: com.android.tools.smali.dexlib2.iface.reference.FieldReference? = null
            classDefForEach { classDef ->
                if (found != null || classDef.type.startsWith("Lapp/") || classDef.type == keyType) return@classDefForEach
                classDef.methods.forEach { m ->
                    if (found != null) return@forEach
                    val code = m.instructionList() ?: return@forEach
                    val ctorAt = code.indexOfFirst {
                        val r = it.methodRef()
                        r != null && r.definingClass == keyType && r.name == "<init>" && r.parameterTypes.size == 3 &&
                            r.parameterTypes[0].toString() == collectionType
                    }
                    if (ctorAt < 0) return@forEach
                    found = (ctorAt downTo 0).map { code[it] }.firstOrNull {
                        it.opcode == Opcode.IGET_OBJECT && it.fieldRef()?.type == collectionType &&
                            it.fieldRef()?.definingClass != keyType && it.fieldRef()?.definingClass != classDef.type
                    }?.fieldRef()
                }
            }
            found
        }
        val gridSmali = if (gridField == null) "" else """
                iget-object v1, p0, ${host.type}->${binderField.name}:${binderField.type}
                const-class v2, ${gridField.definingClass}
                const/4 v3, 0x0
                invoke-virtual {v1, v2, v3}, ${optionalLookup.ref(binderField.type)}
                move-result-object v1
                invoke-virtual {v1}, ${lazyGet.ref(lazyType)}
                move-result-object v1
                instance-of v2, v1, Lj${'$'}/util/Optional;
                if-eqz v2, :menu_collection
                check-cast v1, Lj${'$'}/util/Optional;
                invoke-virtual {v1}, Lj${'$'}/util/Optional;->isPresent()Z
                move-result v2
                if-eqz v2, :menu_collection
                invoke-virtual {v1}, Lj${'$'}/util/Optional;->get()Ljava/lang/Object;
                move-result-object v1
                check-cast v1, ${gridField.definingClass}
                iget-object v1, v1, ${gridField.definingClass}->${gridField.name}:${gridField.type}
                if-nez v1, :have_collection
                :menu_collection
        """
        val stateRef = "${host.type}->${stateGetter.sig()}"
        host.addMethod(
            name = "morpheSelectAll",
            parameters = emptyList(),
            returnType = "V",
            accessFlags = AccessFlags.PRIVATE.value,
            registers = 5,
            smali = """
                const v0, ${selectId!!}
                invoke-virtual {p0, v0}, ${onTap.ref(host.type)}
                iget-object v0, p0, ${host.type}->${binderField.name}:${binderField.type}
                const-class v1, ${helper.type}
                const/4 v2, 0x0
                invoke-virtual {v0, v1, v2}, ${optionalLookup.ref(binderField.type)}
                move-result-object v0
                invoke-virtual {v0}, ${lazyGet.ref(lazyType)}
                move-result-object v0
                instance-of v1, v0, Lj${'$'}/util/Optional;
                if-eqz v1, :done
                check-cast v0, Lj${'$'}/util/Optional;
                invoke-virtual {v0}, Lj${'$'}/util/Optional;->isPresent()Z
                move-result v1
                if-eqz v1, :done
                invoke-virtual {v0}, Lj${'$'}/util/Optional;->get()Ljava/lang/Object;
                move-result-object v0
                check-cast v0, ${helper.type}
                $gridSmali
                invoke-direct {p0}, $stateRef
                move-result-object v1
                if-eqz v1, :done
                iget-object v1, v1, $holderField
                if-eqz v1, :done
                iget-object v1, v1, $collectionField
                if-eqz v1, :done
                :have_collection
                invoke-direct {p0}, ${host.type}->${accountGetter.sig()}
                move-result-object v2
                invoke-interface {v2}, $accountRef
                move-result v2
                new-instance v3, $keyType
                invoke-direct {v3, v1, v2}, ${keyCtor.ref(keyType)}
                # false, as Photos' own "select this day" passes: the loaded items are added to the
                # visible selection (ticks and count), not only to the collection's preselection.
                const/4 v1, 0x0
                invoke-virtual {v0, v3, v1}, ${selectCollection.ref(helper.type)}
                :done
                return-void
            """,
        )

        val tap = host.methods.first { it.sig() == onTap.sig() }
        tap.addInstructionsWithLabels(
            0,
            """
                const v0, $SELECT_ALL_ID
                if-ne p1, v0, :not_select_all
                invoke-direct {p0}, ${host.type}->morpheSelectAll()V
                const/4 v0, 0x1
                return v0
            """,
            ExternalLabel("not_select_all", tap.instructionList()!!.first()),
        )
    }
}
