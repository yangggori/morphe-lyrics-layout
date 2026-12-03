/*
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.morphe.addon.patches

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.patch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction

// Navigation, refresh and prefetch in Music 9.30.53 use this BrowseEndpoint converter.
private object MusicBrowseNavigation : Fingerprint(
    definingClass = "Lksq;",
    name = "a",
    parameters = listOf("Lbqlf;"),
    returnType = "Laqop;",
    strings = listOf("FEmusic_home", "command must be a BrowseEndpoint")
)

@Suppress("unused")
val defaultKoreanCharts = patch(
    name = "Default charts country to Korea",
    description = "Open the native Charts page with South Korea selected. You can still select another country in the menu.",
    default = false
) {
    compatibleWith(*musicTargets)
    execute {
        val method = MusicBrowseNavigation.method
        val instructions = method.implementation!!.instructions.toList()
        val references = instructions.filterIsInstance<ReferenceInstruction>()
            .map { it.reference.toString() }.toSet()
        // Confirm this version's selected-values builder and the native form destination.
        check("Lbpqe;->b(Ljava/lang/Iterable;)V" in references &&
                "Laqop;->d:Lbpqf;" in references &&
                "Laqop;->L(Ljava/lang/String;)V" in references) {
            "Unsupported Music charts navigation form"
        }
        val index = instructions.indices.single { instructions[it].opcode == Opcode.RETURN_OBJECT }
        val request = (instructions[index] as OneRegisterInstruction).registerA
        check(request in 3..15) { "Unsupported navigation return register" }

        // The native path for an endpoint without form data jumps directly to this return.
        // Replacing the return in place retains its incoming labels. Only the request is live.
        method.replaceInstruction(index, "iget-object v0, v$request, Laqop;->a:Ljava/lang/String;")
        method.addInstructions(index + 1, """
            const-string v1, "FEmusic_charts"
            invoke-virtual {v1, v0}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z
            move-result v0
            if-eqz v0, :return_request
            iget-object v0, v$request, Laqop;->e:Lbstt;
            if-nez v0, :return_request
            sget-object v1, Lbpqf;->a:Lbpqf;
            iget-object v0, v$request, Laqop;->d:Lbpqf;
            if-eqz v0, :apply_country
            invoke-virtual {v1, v0}, Ljava/lang/Object;->equals(Ljava/lang/Object;)Z
            move-result v0
            if-eqz v0, :return_request
            :apply_country
            invoke-virtual {v1}, Lbnil;->createBuilder()Lbnid;
            move-result-object v1
            check-cast v1, Lbpqe;
            const-string v0, "KR"
            invoke-static {v0}, Ljava/util/Collections;->singletonList(Ljava/lang/Object;)Ljava/util/List;
            move-result-object v0
            invoke-virtual {v1, v0}, Lbpqe;->b(Ljava/lang/Iterable;)V
            invoke-virtual {v1}, Lbnid;->build()Lbnil;
            move-result-object v0
            check-cast v0, Lbpqf;
            iput-object v0, v$request, Laqop;->d:Lbpqf;
            :return_request
            return-object v$request
        """.trimIndent())
    }
}
