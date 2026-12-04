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

private object PlayerResumeFingerprint : Fingerprint(
    definingClass = "Lcom/google/android/apps/youtube/music/activities/MusicActivity;",
    name = "onResume",
    returnType = "V",
    parameters = emptyList()
)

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

internal val musicTargets = arrayOf(
    Compatibility(
        name = "YouTube Music",
        packageName = "com.google.android.apps.youtube.music",
        apkFileType = ApkFileType.APK_REQUIRED,
        appIconColor = 0xFF0000,
        signatures = setOf(
            "6a2f65ec694a6a632acdcb5080912a565f903d4b8d83f0eb8e44fbdf2660d8e1",
            "a2a1ad7ba7f41dfca4514e2afeb90691719af6d0fdbed4b09bbf0ed897701ceb"
        ),
        targets = listOf(AppTarget(version = "9.30.53", minSdk = 26))
    ),
    Compatibility(
        name = "Morphe Music (existing lyrics UI)",
        packageName = "app.morphe.android.apps.youtube.music",
        apkFileType = ApkFileType.APK,
        appIconColor = 0xFF0045,
        targets = listOf(AppTarget(version = "9.30.53"))
    )
)

@Suppress("unused")
val responsiveLyricsPatch = patch(
    name = "Responsive lyrics (UI only)",
    description = "Shows lyrics in the right-hand queue on landscape tablets. For the original app, also select Third-party lyrics from your existing Music patch source.",
    default = true
) {
    compatibleWith(*musicTargets)
    extendWith("extensions/extension.mpe")

    // The other selected source installs the lyrics renderer during execution.
    // Resolve these methods after execution of every source, in either source order.
    finalize {
        val visibility = requireNotNull(LyricsVisibilityFingerprint.methodOrNull) {
            "Select Third-party lyrics from the Music patch source for YouTube Music 9.30.53."
        }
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

        val resume = PlayerResumeFingerprint.method
        val resumeReturns = resume.implementation!!.instructions.mapIndexedNotNull { index, instruction ->
            index.takeIf { instruction.opcode == Opcode.RETURN_VOID }
        }
        check(resumeReturns.isNotEmpty()) { "Unsupported MusicActivity.onResume" }
        for (index in resumeReturns.asReversed()) {
            resume.addInstruction(index, "invoke-static/range { p0 .. p0 }, ${DOCK}->onPlayerResumed(Landroid/app/Activity;)V")
        }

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
