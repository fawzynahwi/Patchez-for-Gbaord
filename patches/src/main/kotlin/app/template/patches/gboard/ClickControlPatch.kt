package app.template.patches.gboard

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.bytecodePatch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction3rc
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val CONTROL = "Lapp/template/extension/ClickControl;"
private const val TOOL = "Lapp/template/extension/ClickControlTool;"

// GboardWu's runtime that builds Gboard's toolbar tool list and controller
private const val WU_ACCESS_POINTS =
    "Ldev/jason/gboardpatches/extension/accesspoint/GboardAccessPointContributionsRuntime;"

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
        "vibration. Needs GboardWu's access point support for the toolbar tool.",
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
    }

    // After every patch has run, so GboardWu's classes are there whatever order they were applied in
    finalize {
        var wuPresent = false
        classDefForEach { if (it.type == WU_ACCESS_POINTS) wuPresent = true }
        if (!wuPresent) {
            println("Click control: GboardWu's access point support was not found, so the toolbar tool is not added. " +
                "Volume and vibration control are still in the Gboard sounds screen.")
            return@finalize
        }
        val runtime = mutableClassDefBy(WU_ACCESS_POINTS)

        // The tool list: add our tool before it is returned
        val include = runtime.methods.first { it.name == "includeOrderCatalog" }
        include.implementation!!.instructions.toList()
            .mapIndexedNotNull { i, ins ->
                if (ins.opcode == Opcode.RETURN_OBJECT) i to (ins as OneRegisterInstruction).registerA else null
            }
            .asReversed()
            .forEach { (index, register) ->
                // Replace the return itself: jumps that target it must run our call too.
                // Instructions inserted in front of it would be jumped over.
                include.replaceInstruction(
                    index,
                    "invoke-static/range { v$register .. v$register }, " +
                        "$TOOL->extendOrderCatalog(Ljava/lang/Object;)Ljava/lang/Object;",
                )
                include.addInstructions(
                    index + 1,
                    "move-result-object v$register\n" +
                        "return-object v$register",
                )
            }

        // The controller: remember it on the way in, register our tool once it is built
        val after = runtime.methods.first { it.name == "afterControllerCreated" }
        after.implementation!!.instructions.toList()
            .mapIndexedNotNull { i, ins -> i.takeIf { ins.opcode == Opcode.RETURN_VOID } }
            .asReversed()
            .forEach { index ->
                after.replaceInstruction(index, "invoke-static { }, $TOOL->register()V")
                after.addInstructions(index + 1, "return-void")
            }
        after.addInstructions(0, "invoke-static/range { p0 .. p0 }, $TOOL->capture(Ljava/lang/Object;)V")
    }
}
