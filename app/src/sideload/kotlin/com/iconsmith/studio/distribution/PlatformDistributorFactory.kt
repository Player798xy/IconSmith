package com.iconsmith.studio.distribution

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.result.ActivityResultLauncher
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import com.iconsmith.studio.apk.ApkSignerHelper
import com.iconsmith.studio.apk.IconPackApkBuilder
import com.iconsmith.studio.data.InstalledAppInfo
import com.iconsmith.studio.data.InstalledAppsRepository
import com.iconsmith.studio.engine.IconStyleConfig
import com.iconsmith.studio.engine.IconStyleRenderer
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object PlatformDistributorFactory {
    fun create(): PackDistributor = SideloadPackDistributor
}

private object SideloadPackDistributor : PackDistributor {
    override val supportsDirectApkInstall: Boolean = true

    override fun primaryButtonLabel(appCount: Int, isPackInstalled: Boolean): String =
        if (isPackInstalled) {
            "REBUILD & UPDATE PACK ($appCount)"
        } else {
            "BUILD & INSTALL ICON PACK ($appCount)"
        }

    override fun buildTitleFallback(): String = "Building Icon Pack APK..."

    override fun isGeneratedPackInstalled(context: Context, packageName: String): Boolean =
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    packageName,
                    PackageManager.PackageInfoFlags.of(0L),
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(packageName, 0)
            }
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }

    override fun guideTitle(isSamsung: Boolean): String =
        if (isSamsung) "APPLY ON ONE UI 9 (THEME PARK)" else "HOW TO APPLY YOUR ICON PACK"

    override fun guideStatusText(isPackInstalled: Boolean): String =
        if (isPackInstalled) {
            "Status: '${IconPackApkBuilder.DEFAULT_PACK_LABEL}' APK is installed and ready."
        } else {
            "Step 1: Tap 'BUILD & INSTALL ICON PACK' first to compile and install '${IconPackApkBuilder.DEFAULT_PACK_LABEL}'."
        }

    override fun guideStepsText(isSamsung: Boolean): String = buildString {
        append("• System-Wide on One UI 9 Home (Good Lock → Theme Park):\n")
        append("  1. Open Good Lock → Theme Park → Icon\n")
        append("  2. Tap Create New → Iconpack → '${IconPackApkBuilder.DEFAULT_PACK_LABEL}'\n")
        append("  3. Optional: Tap the top-right 3-dot menu to swap individual icons from the pack, or set Shape to None / Full Bleed\n")
        append("  4. Tap Save (top right) → Apply\n")
        append("  (Tip: Use the 'One UI 9 Theme Park' preset chip if you let Theme Park apply its own Circle/Squircle mask.)\n\n")
        append("• Third-Party Launchers (Lawnchair, Nova, Niagara, Smart Launcher): Launcher Settings → Icon Pack → '${IconPackApkBuilder.DEFAULT_PACK_LABEL}'.")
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
        repository.clearMemoryCaches()
        val renderedEntries = repository.renderPackEntriesInParallel(
            apps = apps,
            globalConfig = globalConfig,
            perAppOverrides = perAppOverrides,
            size = IconStyleRenderer.OUTPUT_SIZE,
        ) { done, total, app ->
            onProgress(
                DistributionProgress(
                    fraction = done.toFloat() / total.coerceAtLeast(1) * 0.85f,
                    statusText = "Generating $done/$total: ${app.label}",
                ),
            )
        }
        val entries = renderedEntries.map { (app, pngFile) ->
            IconPackApkBuilder.AppIconEntry(
                componentInfo = app.componentInfo,
                drawableName = app.drawableName,
                pngFile = pngFile,
            )
        }

        onProgress(DistributionProgress(0.88f, "Generating dynamic calendar (31 days)..."))
        val calendarDayPngs = (1..31).map { day ->
            InstalledAppsRepository.encodeBitmapToPngAndRecycle(
                IconStyleRenderer.renderCalendarDayIcon(day, globalConfig, IconStyleRenderer.OUTPUT_SIZE),
            )
        }

        onProgress(DistributionProgress(0.92f, "Compiling resources.arsc & appfilter.xml..."))
        val packIconPng = InstalledAppsRepository.encodeBitmapToPngAndRecycle(
            IconStyleRenderer.renderPackLauncherIcon(),
        )
        val backPng = InstalledAppsRepository.encodeBitmapToPngAndRecycle(
            IconStyleRenderer.renderFallbackIconBack(globalConfig),
        )
        val maskPng = InstalledAppsRepository.encodeBitmapToPngAndRecycle(
            IconStyleRenderer.renderFallbackIconMask(globalConfig),
        )
        val uponPng = InstalledAppsRepository.encodeBitmapToPngAndRecycle(
            IconStyleRenderer.renderFallbackIconUpon(globalConfig),
        )

        val timeBasedVersionCode = ((System.currentTimeMillis() / 1000L) - 1_700_000_000L).coerceAtLeast(1L)
        val installedVersionCode = getInstalledPackVersionCode(context, packPackageName)
        val versionCode = maxOf(timeBasedVersionCode, installedVersionCode + 1L)
            .coerceIn(1L, Int.MAX_VALUE.toLong())
            .toInt()
        val versionName = SimpleDateFormat("yyyy.MM.dd.HHmm", Locale.US).format(Date())

        val slotSuffix = packPackageName.substringAfterLast('.').ifBlank { "autopack" }
        val workDir = File(context.cacheDir, "apk_build_$slotSuffix")
        val outputDir = File(context.filesDir, "generated_packs")
        val outputApk = File(outputDir, "iconsmith_${slotSuffix}.apk")
        val keystoreFile = File(context.filesDir, "autopack_keystore.p12")

        onProgress(DistributionProgress(0.96f, "Signing Icon Pack APK (v2/v3)..."))
        val builtApk = try {
            IconPackApkBuilder.buildSignedApk(
                request = IconPackApkBuilder.BuildRequest(
                    packageName = packPackageName,
                    packLabel = packLabel,
                    versionCode = versionCode,
                    versionName = versionName,
                    packIconPng = packIconPng,
                    iconBackPng = backPng,
                    iconMaskPng = maskPng,
                    iconUponPng = uponPng,
                    entries = entries,
                    calendarDayPngs = calendarDayPngs,
                ),
                workDir = workDir,
                outputApk = outputApk,
                keystoreFile = keystoreFile,
            )
        } finally {
            workDir.deleteRecursively()
            repository.pruneRenderedDiskCache()
        }
        val sigCompatible = ApkSignerHelper.isInstalledPackSignatureCompatible(
            context = context,
            packageName = packPackageName,
            keystoreFile = keystoreFile,
        )
        return PackDistributionResult.ApkReady(
            file = builtApk,
            appCount = apps.size,
            requiresUninstallFirst = !sigCompatible,
            packPackageName = packPackageName,
        )
    }

    @Suppress("DEPRECATION")
    private fun getInstalledPackVersionCode(context: Context, packageName: String): Long =
        try {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0L))
            } else {
                context.packageManager.getPackageInfo(packageName, 0)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode
            } else {
                info.versionCode.toLong()
            }
        } catch (_: Throwable) {
            0L
        }

    override fun requestApkInstall(
        context: Context,
        apkFile: File,
        unknownSourcesLauncher: ActivityResultLauncher<Intent>,
        onPendingInstall: (File?) -> Unit,
        onFeedback: (String) -> Unit,
    ) {
        if (context.packageManager.canRequestPackageInstalls()) {
            if (!launchApkInstaller(context, apkFile)) {
                onFeedback("No package installer available for ${apkFile.name}")
            }
        } else {
            onPendingInstall(apkFile)
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                "package:${context.packageName}".toUri(),
            )
            try {
                unknownSourcesLauncher.launch(intent)
            } catch (_: Exception) {
                onPendingInstall(null)
                onFeedback("Enable 'Install unknown apps' in system settings")
            }
        }
    }

    override fun handleUnknownSourcesResult(
        context: Context,
        pendingApk: File?,
        onFeedback: (String) -> Unit,
    ) {
        if (pendingApk == null) return
        if (context.packageManager.canRequestPackageInstalls()) {
            if (!launchApkInstaller(context, pendingApk)) {
                onFeedback("No package installer available for ${pendingApk.name}")
            }
        } else {
            onFeedback("Enable 'Install unknown apps' to install the generated pack")
        }
    }

    private fun launchApkInstaller(context: Context, apkFile: File): Boolean =
        try {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
}
