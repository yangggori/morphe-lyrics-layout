/*
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.morphe.addon.patches

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.Opcode

private const val LYRICS_MANAGER = "Lapp/morphe/extension/music/patches/lyrics/LyricsManager;"
private const val LYRICS_VIEW = "Lapp/morphe/extension/music/patches/lyrics/ui/LyricsPanelView;"
private const val DOCK = "Lapp/morphe/addon/lyrics/ResponsiveLyricsDock;"

private object MetadataFingerprint : Fingerprint(
    definingClass = LYRICS_MANAGER,
    name = "onSetMetadata",
    returnType = "V",
    parameters = listOf("Landroid/media/MediaMetadata;")
)

private object TrackFingerprint : Fingerprint(
    definingClass = LYRICS_MANAGER,
    name = "onDisplayedTrackChanged",
    returnType = "V",
    parameters = listOf("Ljava/lang/String;", "Ljava/lang/String;", "Landroid/net/Uri;")
)

private object LyricsVisibilityFingerprint : Fingerprint(
    definingClass = LYRICS_VIEW,
    name = "applyOverlayVisibility",
    returnType = "V",
    parameters = emptyList()
)

@Suppress("unused")
val responsiveLyricsPatch = patch(
    name = "Responsive lyrics (UI only)",
    description = "Shows existing lyrics in the right-hand queue area on landscape tablets (600dp or wider).",
    default = true
) {
    compatibleWith(
        Compatibility(
            name = "Morphe Music (existing lyrics UI)",
            packageName = "app.morphe.android.apps.youtube.music",
            apkFileType = ApkFileType.APK,
            appIconColor = 0xFF0045,
            targets = listOf(AppTarget(version = "9.30.53"))
        )
    )
    extendWith("extensions/extension.mpe")

    execute {
        // The registered extension methods and register count were checked on
        // the matching APK. Fail closed if the UI implementation differs.
        val visibility = LyricsVisibilityFingerprint.method
        check(visibility.implementation?.registerCount == 7) {
            "Unsupported lyrics view implementation"
        }
        visibility.addInstructionsWithLabels(
            0,
            """
                invoke-static { p0 }, ${DOCK}->isDocked(Landroid/view/View;)Z
                move-result v0
                if-eqz v0, :original
                iget-boolean v0, p0, ${LYRICS_VIEW}->overlayVisible:Z
                invoke-static { p0, v0 }, ${DOCK}->applyDockVisibility(Landroid/view/View;Z)V
                return-void
            """.trimIndent(),
            ExternalLabel("original", 0)
        )

        for (method in listOf(MetadataFingerprint.method, TrackFingerprint.method)) {
            val returns = method.implementation!!.instructions.mapIndexedNotNull { index, instruction ->
                index.takeIf { instruction.opcode == Opcode.RETURN_VOID }
            }
            check(returns.isNotEmpty()) { "Unsupported lyrics metadata hook" }
            for (index in returns.asReversed()) {
                method.addInstruction(index, "invoke-static {}, ${DOCK}->refresh()V")
            }
        }
    }
}
