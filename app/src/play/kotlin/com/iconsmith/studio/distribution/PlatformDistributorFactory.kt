package com.iconsmith.studio.distribution

import android.content.Context
import android.content.Intent
import androidx.activity.result.ActivityResultLauncher
import com.iconsmith.studio.data.InstalledAppInfo
import com.iconsmith.studio.data.InstalledAppsRepository
import com.iconsmith.studio.engine.IconStyleConfig
import java.io.File

object PlatformDistributorFactory {
    fun create(): PackDistributor = PlayPackDistributor
}

private object PlayPackDistributor : PackDistributor {
    override val supportsDirectApkInstall: Boolean = false

    override fun primaryButtonLabel(appCount: Int, isPackInstalled: Boolean): String =
        "EXPORT ICON PACK ZIP ($appCount)"

    override fun buildTitleFallback(): String = "Exporting Icon Pack ZIP..."

    override fun isGeneratedPackInstalled(context: Context, packageName: String): Boolean = false

    override fun guideTitle(isSamsung: Boolean): String =
        if (isSamsung) "HOW TO USE ON ONE UI / LAUNCHERS" else "HOW TO USE YOUR EXPORTED ICONS"

    override fun guideStatusText(isPackInstalled: Boolean): String =
        "Play Store edition exports clean themed PNG bundles (with appfilter.xml), single PNGs, and pinned home shortcuts without sideloading APKs."

    override fun guideStepsText(isSamsung: Boolean): String = buildString {
        append("• Full ZIP Bundle: Tap 'EXPORT ICON PACK ZIP' to generate high-res 432×432 PNGs + appfilter.xml for compatible icon builders or backups.\n\n")
        if (isSamsung) {
            append("• On Samsung One UI Home (Good Lock → Theme Park): Tap any app in the grid → 'SHARE / SAVE PNG' to save that icon, then in Theme Park → Icon tap the top-right 3-dot menu to replace individual icons with your saved PNGs.\n\n")
        }
        append("• Instant Single-App Icons: Tap any app in the grid → 'PIN SINGLE SHORTCUT TO HOME SCREEN' on any supported launcher.")
    }

    override fun executePrimaryAction(
        context: Context,
        repository: InstalledAppsRepository,
        apps: List<InstalledAppInfo>,
        globalConfig: IconStyleConfig,
        perAppOverrides: Map<String, IconStyleConfig>,
        packPackageName: String,
        packLabel: String,
        onProgress: (DistributionProgress) -> Unit,
    ): PackDistributionResult {
        val zip = repository.exportIconsZip(
            apps = apps,
            globalConfig = globalConfig,
            perAppOverrides = perAppOverrides,
        ) { cur, total ->
            onProgress(
                DistributionProgress(
                    fraction = cur.toFloat() / total.coerceAtLeast(1),
                    statusText = "Exporting $cur/$total PNGs...",
                ),
            )
        }
        return PackDistributionResult.ZipReady(file = zip, appCount = apps.size)
    }

    override fun requestApkInstall(
        context: Context,
        apkFile: File,
        unknownSourcesLauncher: ActivityResultLauncher<Intent>,
        onPendingInstall: (File?) -> Unit,
        onFeedback: (String) -> Unit,
    ) = Unit

    override fun handleUnknownSourcesResult(
        context: Context,
        pendingApk: File?,
        onFeedback: (String) -> Unit,
    ) = Unit
}
