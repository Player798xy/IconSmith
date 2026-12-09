package com.iconsmith.studio.distribution

import android.content.Context
import android.content.Intent
import androidx.activity.result.ActivityResultLauncher
import com.iconsmith.studio.data.InstalledAppInfo
import com.iconsmith.studio.data.InstalledAppsRepository
import com.iconsmith.studio.data.PackSlot
import com.iconsmith.studio.engine.IconStyleConfig
import java.io.File

sealed interface PackDistributionResult {
    data class ApkReady(
        val file: File,
        val appCount: Int,
        val requiresUninstallFirst: Boolean = false,
        val packPackageName: String = PackSlot.PRIMARY.packageName,
    ) : PackDistributionResult
    data class ZipReady(val file: File, val appCount: Int) : PackDistributionResult
}

data class DistributionProgress(
    val fraction: Float,
    val statusText: String,
)

interface PackDistributor {
    val supportsDirectApkInstall: Boolean

    fun primaryButtonLabel(appCount: Int, isPackInstalled: Boolean): String

    fun buildTitleFallback(): String

    fun isGeneratedPackInstalled(
        context: Context,
        packageName: String = PackSlot.PRIMARY.packageName,
    ): Boolean

    fun guideTitle(isSamsung: Boolean): String

    fun guideStatusText(isPackInstalled: Boolean): String

    fun guideStepsText(isSamsung: Boolean): String

    fun executePrimaryAction(
        context: Context,
        repository: InstalledAppsRepository,
        apps: List<InstalledAppInfo>,
        globalConfig: IconStyleConfig,
        perAppOverrides: Map<String, IconStyleConfig>,
        packPackageName: String = PackSlot.PRIMARY.packageName,
        packLabel: String = PackSlot.PRIMARY.defaultLabel,
        onProgress: (DistributionProgress) -> Unit,
    ): PackDistributionResult

    fun requestApkInstall(
        context: Context,
        apkFile: File,
        unknownSourcesLauncher: ActivityResultLauncher<Intent>,
        onPendingInstall: (File?) -> Unit,
        onFeedback: (String) -> Unit,
    )

    fun handleUnknownSourcesResult(
        context: Context,
        pendingApk: File?,
        onFeedback: (String) -> Unit,
    )
}
