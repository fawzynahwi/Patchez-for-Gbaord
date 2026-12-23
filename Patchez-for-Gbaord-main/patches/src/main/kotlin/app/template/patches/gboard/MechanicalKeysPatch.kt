package app.template.patches.gboard

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.bytecodePatch
import com.android.tools.smali.dexlib2.Opcode

@Suppress("unused")
val mechanicalKeysPatch = bytecodePatch(
    name = "Mechanical keys",
    description = "Raised keycaps with a smooth press animation, red accent keys and a glow.",
) {
    compatibleWith(
        Compatibility(
            name = "Gboard",
            packageName = "com.google.android.inputmethod.latin",
            targets = listOf(AppTarget(version = null, isExperimental = true)),
        )
    )
    extendWith("extensions/extension.mpe")

    execute {
        val types = mutableListOf<String>()
        classDefForEach { if (it.type.endsWith("/SoftKeyView;")) types += it.type }
        check(types.isNotEmpty()) { "SoftKeyView not found in this Gboard version" }

        types.forEach { type ->
            mutableClassDefBy(type).methods.filter { it.name == "<init>" }.forEach { method ->
                val returns = method.implementation!!.instructions.toList()
                    .mapIndexedNotNull { i, ins -> i.takeIf { ins.opcode == Opcode.RETURN_VOID } }
                returns.asReversed().forEach { index ->
                    method.addInstructions(
                        index,
                        "invoke-static/range { p0 .. p0 }, " +
                            "Lapp/template/extension/MechanicalKeys;->attach(Landroid/view/View;)V",
                    )
                }
            }
        }
    }
}
