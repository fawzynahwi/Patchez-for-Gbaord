package app.template.patches.gboard

import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourcePatch
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction3rc
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.w3c.dom.Element

private const val EXTENSION = "Lapp/template/extension/KeySounds;"

private val settingsActivityPatch = resourcePatch {
    execute {
        document("AndroidManifest.xml").use { doc ->
            fun element(tag: String, vararg attributes: Pair<String, String>): Element =
                doc.createElement(tag).apply { attributes.forEach { setAttribute(it.first, it.second) } }

            val activity = element(
                "activity",
                "android:name" to "app.template.extension.SoundPickerActivity",
                "android:label" to "Gboard sounds",
                "android:exported" to "true",
                "android:theme" to "@android:style/Theme.DeviceDefault",
            )
            val filter = element("intent-filter")
            filter.appendChild(element("action", "android:name" to "android.intent.action.MAIN"))
            filter.appendChild(element("category", "android:name" to "android.intent.category.LAUNCHER"))
            activity.appendChild(filter)
            doc.getElementsByTagName("application").item(0).appendChild(activity)
        }
    }
}

private fun Instruction.soundCall(): MethodReference? =
    ((this as? ReferenceInstruction)?.reference as? MethodReference)?.takeIf {
        it.definingClass == "Landroid/media/AudioManager;" && it.name == "playSoundEffect"
    }

private fun Method.playsSound() = implementation?.instructions?.any { it.soundCall() != null } == true

@Suppress("unused")
val customKeySoundsPatch = bytecodePatch(
    name = "Custom key sounds",
    description = "Lets you pick your own keypress sounds.",
) {
    compatibleWith(
        Compatibility(
            name = "Gboard",
            packageName = "com.google.android.inputmethod.latin",
            targets = listOf(app.morphe.patcher.patch.AppTarget(version = null, isExperimental = true)),
        )
    )
    dependsOn(settingsActivityPatch)
    extendWith("extensions/extension.mpe")

    execute {
        val targets = mutableListOf<String>()
        classDefForEach { c ->
            // Skip our own class, or its fallback call would call itself forever.
            if (!c.type.startsWith("Lapp/template/extension/") && c.methods.any { it.playsSound() }) {
                targets += c.type
            }
        }
        check(targets.isNotEmpty()) { "No playSoundEffect calls found in this Gboard version" }

        targets.forEach { type ->
            mutableClassDefBy(type).methods.filter { it.playsSound() }.forEach { method ->
                method.implementation!!.instructions.toList().forEachIndexed { index, instruction ->
                    val call = instruction.soundCall() ?: return@forEachIndexed
                    val params = call.parameterTypes.joinToString("")
                    val target = "$EXTENSION->play(Landroid/media/AudioManager;$params)V"
                    val smali = when (instruction) {
                        is Instruction35c -> {
                            val registers = listOf(instruction.registerC, instruction.registerD, instruction.registerE)
                                .take(instruction.registerCount)
                                .joinToString { "v$it" }
                            "invoke-static { $registers }, $target"
                        }
                        is Instruction3rc -> {
                            val first = instruction.startRegister
                            val last = first + instruction.registerCount - 1
                            "invoke-static/range { v$first .. v$last }, $target"
                        }
                        else -> return@forEachIndexed
                    }
                    method.replaceInstruction(index, smali)
                }
            }
        }
    }
}
