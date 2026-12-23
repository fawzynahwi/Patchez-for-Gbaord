package app.template.patches.gboard

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.bytecodePatch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction3rc
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val CONTROL = "Lapp/template/extension/ClickControl;"
private const val TOOL = "Lapp/template/extension/ClickControlTool;"

/** The vibration calls Gboard makes for key presses, and what to call instead. */
private fun Instruction.hapticTarget(): String? {
    val ref = (this as? ReferenceInstruction)?.reference as? MethodReference ?: return null
    val params = ref.parameterTypes.map { it.toString() }
    val joined = params.joinToString("")

    val isVibrate = ref.definingClass == "Landroid/os/Vibrator;" && ref.name == "vibrate" &&
        (params == listOf("J") || params == listOf("Landroid/os/VibrationEffect;"))

    val isHaptic = ref.name == "performHapticFeedback" &&
        (ref.definingClass.startsWith("Landroid/view/") || ref.definingClass.startsWith("Landroid/widget/")) &&
        params.isNotEmpty() && params.size <= 2 && params.all { it == "I" }

    if (isVibrate) return "$CONTROL->vibrate(Landroid/os/Vibrator;$joined)V"
    if (isHaptic) return "$CONTROL->haptic(Landroid/view/View;$joined)Z"
    return null
}

@Suppress("unused")
val clickControlPatch = bytecodePatch(
    name = "Click control",
    description = "Adds a Click control tool to Gboard's toolbar tools for key click volume and " +
        "vibration. Built for Gboard 18.8.3.",
) {
    compatibleWith(
        Compatibility(
            name = "Gboard",
            packageName = "com.google.android.inputmethod.latin",
            targets = listOf(AppTarget(version = null, isExperimental = true)),
        )
    )
    dependsOn(customKeySoundsPatch) // the volume is applied where the key sounds are played
    extendWith("extensions/extension.mpe")

    execute {
        // Vibration: route Gboard's own vibrate and haptic calls through ClickControl
        val targets = mutableListOf<String>()
        classDefForEach { c ->
            if (!c.type.startsWith("Lapp/template/extension/") &&
                c.methods.any { m -> m.implementation?.instructions?.any { it.hapticTarget() != null } == true }
            ) {
                targets += c.type
            }
        }
        targets.forEach { type ->
            mutableClassDefBy(type).methods.forEach { method ->
                val instructions = method.implementation?.instructions?.toList() ?: return@forEach
                instructions.forEachIndexed { index, instruction ->
                    val target = instruction.hapticTarget() ?: return@forEachIndexed
                    val smali = when (instruction) {
                        is Instruction35c -> {
                            val registers = listOf(
                                instruction.registerC, instruction.registerD, instruction.registerE,
                            ).take(instruction.registerCount).joinToString { "v$it" }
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

        // Toolbar tool: hook Gboard directly, so GboardWu is not needed
        // The tool list: p3 is the catalog of tool names
        val factory = mutableClassDefBy("Lmwr;").methods.first {
            it.name == "m" && it.returnType == "Lmwr;" && it.parameterTypes.size == 5
        }
        factory.addInstructions(
            0,
            """
                invoke-static/range { p3 .. p3 }, $TOOL->extendOrderCatalog(Ljava/lang/Object;)Ljava/lang/Object;
                move-result-object p3
                check-cast p3, Lxaf;
            """,
        )

        // The controller: register our tool once its constructor has finished
        val constructor = mutableClassDefBy("Lmyf;").methods.first {
            it.name == "<init>" &&
                it.parameterTypes.map { type -> type.toString() } == listOf("Landroid/content/Context;", "Lmzl;")
        }
        constructor.implementation!!.instructions.toList()
            .mapIndexedNotNull { i, ins -> i.takeIf { ins.opcode == Opcode.RETURN_VOID } }
            .asReversed()
            .forEach { index ->
                constructor.addInstructions(
                    index,
                    """
                        invoke-static/range { p0 .. p0 }, $TOOL->capture(Ljava/lang/Object;)V
                        invoke-static { }, $TOOL->register()V
                    """,
                )
            }
    }
}
