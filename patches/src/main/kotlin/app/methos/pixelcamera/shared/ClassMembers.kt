package app.methos.pixelcamera.shared

import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import app.morphe.patcher.util.proxy.mutableTypes.MutableField
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.util.MethodUtil

/*
 * MutableClass keeps its members in a base set (methods, fields) and derived sets (direct/virtual
 * methods, static/instance fields). The derived sets are filled from the base set the first time
 * they are read, and the dex writer reads only the derived sets. A member added to the base set
 * after that first read is therefore left out of the output. "Viewfinder Quick Access Controls"
 * and "10x Viewfinder Quick Zoom" replace whole classes and fill the derived sets themselves, so
 * every member added to a class must go into both sets. Adding it twice is harmless: the derived
 * sets compare members by signature.
 */

/** Adds [method] to [this] class so that the dex writer sees it. */
fun MutableClass.addMethodToAllSets(method: MutableMethod) {
    methods.add(method)
    if (MethodUtil.isDirect(method)) directMethods.add(method) else virtualMethods.add(method)
}

/** Adds [field] to [this] class so that the dex writer sees it. */
fun MutableClass.addFieldToAllSets(field: MutableField) {
    fields.add(field)
    if (field.accessFlags and AccessFlags.STATIC.value != 0) staticFields.add(field) else instanceFields.add(field)
}

/** Removes [method] from every set of [this] class. */
fun MutableClass.removeMethodFromAllSets(method: MutableMethod) {
    methods.remove(method)
    directMethods.remove(method)
    virtualMethods.remove(method)
}
