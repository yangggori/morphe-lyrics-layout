/*
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.morphe.addon.patches

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.patch
import com.android.tools.smali.dexlib2.Opcode

private const val DOCK = "Lapp/morphe/addon/lyrics/ResponsiveLyricsDock;"

private const val MANAGER = "Lapp/morphe/extension/music/patches/lyrics/LyricsManager;"
private const val VIDEO = "Lapp/morphe/extension/music/shared/VideoInformation;"

private object LyricsLoad : Fingerprint(
    definingClass = MANAGER, name = "load", returnType = "V",
    parameters = listOf("Lapp/morphe/extension/music/patches/lyrics/model/TrackInfo;", "Z")
)

private object LyricsRebind : Fingerprint(
    definingClass = MANAGER, name = "deferTrackRebinding", returnType = "V",
    parameters = listOf("Ljava/lang/String;", "Ljava/lang/String;", "Ljava/lang/String;", "Landroid/net/Uri;")
)

private object PlayerResumeFingerprint : Fingerprint(
    definingClass = "Lcom/google/android/apps/youtube/music/activities/MusicActivity;",
    name = "onResume",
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
    description = "Opens the existing Music lyrics sheet on the right of the tablet player using the original lyrics button.",
    default = true
) {
    compatibleWith(*musicTargets)
    extendWith("extensions/extension.mpe")

    finalize {
        val resume = PlayerResumeFingerprint.method
        val resumeReturns = resume.implementation!!.instructions.mapIndexedNotNull { index, instruction ->
            index.takeIf { instruction.opcode == Opcode.RETURN_VOID }
        }
        check(resumeReturns.isNotEmpty()) { "Unsupported MusicActivity.onResume" }
        for (index in resumeReturns.asReversed()) {
            resume.addInstruction(index, "invoke-static/range { p0 .. p0 }, ${DOCK}->onPlayerResumed(Landroid/app/Activity;)V")
        }

        // Morphe 2.2.0 normally retains the previous result while resolving a
        // delayed metadata event. A different playback ID invalidates that result.
        // Stock-only installs have neither extension method.
        LyricsRebind.methodOrNull?.apply {
            check(implementation!!.registerCount in 6..16)
            addInstructions(0, """
                iget-object v0, p0, ${MANAGER}->loadedForVideoId:Ljava/lang/String;
                invoke-virtual {p1, v0}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z
                move-result v0
                if-nez v0, :same_request
                invoke-direct {p0}, ${MANAGER}->dropStaleLyrics()V
                :same_request
                nop
            """.trimIndent())
        }
        LyricsLoad.methodOrNull?.apply {
            check(implementation!!.registerCount in 5..16)
            addInstructions(0, """
                iget-object v0, p0, ${MANAGER}->lyricsVideoId:Ljava/lang/String;
                invoke-static {}, ${VIDEO}->getVideoId()Ljava/lang/String;
                move-result-object v1
                invoke-static {p2, v0, v1}, ${DOCK}->keepLyrics(ZLjava/lang/String;Ljava/lang/String;)Z
                move-result p2
            """.trimIndent())
        }
    }
}
