/*
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.morphe.addon.patches

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.patch
import com.android.tools.smali.dexlib2.Opcode

private const val DOCK = "Lapp/morphe/addon/lyrics/ResponsiveLyricsDock;"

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

    }
}
