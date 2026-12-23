// SPDX-License-Identifier: GPL-3.0-only
package app.morphe.addon.patches

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.patch

private object ProfileTabs : Fingerprint(
    definingClass = "Lapp/morphe/extension/newx/misc/ProfileTabFilter;",
    name = "filter",
    returnType = "Ljava/util/List;",
    parameters = listOf("Ljava/util/List;")
)

private object CurrentActivity : Fingerprint(
    definingClass = "Lapp/morphe/extension/newx/utils/NewXUtils;",
    name = "findUsableActivity",
    returnType = "Landroid/app/Activity;",
    parameters = listOf("Landroid/content/Context;")
)

@Suppress("unused")
val localProfileLists = patch(
    name = "NewX: Shared likes (local)",
    description = "Shows a temporary button when Piko builds profile tabs. Choose a handle manually and add shared links. Does not fetch private likes. Requires Piko 3.12.0 NewX: Customize profile tabs.",
    default = false
) {
    compatibleWith(Compatibility(
        name = "NewX",
        packageName = "com.twitter.android",
        apkFileType = ApkFileType.APKM,
        appIconColor = 0x000000,
        targets = listOf(AppTarget(version = "12.48.1-prod.01", minSdk = 29))
    ))
    extendWith("extensions/extension.mpe")
    finalize {
        check(CurrentActivity.methodOrNull != null) { "Piko NewX 3.12.0 is required in the same patch run" }
        val filter = checkNotNull(ProfileTabs.methodOrNull) { "Select Piko NewX: Customize profile tabs too" }
        filter.addInstruction(0, "invoke-static {}, Lapp/morphe/addon/xshared/SharedProfile;->onProfileBuilt()V")
    }
}
