package com.iconsmith.studio.distribution

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.result.ActivityResultLauncher
import androidx.core.content.FileProvider
import androidx.core.net.toUri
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

    override fun isGeneratedPackInstalled(context: Context): Boolean =
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    IconPackApkBuilder.DEFAULT_PACK_PACKAGE,
                    PackageManager.PackageInfoFlags.of(0L),
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(IconPackApkBuilder.DEFAULT_PACK_PACKAGE, 0)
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
        onProgress: (DistributionProgress) -> Unit,
    ): PackDistributionResult {
        repository.clearMemoryCaches()
        val entries = ArrayList<IconPackApkBuilder.AppIconEntry>(apps.size)
        for ((index, app) in apps.withIndex()) {
            onProgress(
                DistributionProgress(
                    fraction = (index + 1).toFloat() / apps.size.coerceAtLeast(1) * 0.85f,
                    statusText = "Generating ${index + 1}/${apps.size}: ${app.label}",
                ),
            )
            val pngBytes = try {
                val cfg = perAppOverrides[app.componentInfo] ?: globalConfig
                val bmp = repository.renderForExport(app, cfg, IconStyleRenderer.OUTPUT_SIZE) ?: continue
                InstalledAppsRepository.encodeBitmapToPngAndRecycle(bmp)
            } catch (_: Throwable) {
                continue
            }
            entries.add(
                IconPackApkBuilder.AppIconEntry(
                    componentInfo = app.componentInfo,
                    drawableName = app.drawableName,
                    pngBytes = pngBytes,
                ),
            )
        }

        onProgress(DistributionProgress(0.90f, "Compiling resources.arsc & appfilter.xml..."))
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

        val versionCode = ((System.currentTimeMillis() / 1000L) - 1_700_000_000L).toInt().coerceAtLeast(1)
        val versionName = SimpleDateFormat("yyyy.MM.dd.HHmm", Locale.US).format(Date())

        val workDir = File(context.cacheDir, "apk_build")
        val outputDir = File(context.filesDir, "generated_packs")
        val outputApk = File(outputDir, "iconsmith_pack.apk")
        val keystoreFile = File(context.filesDir, "autopack_keystore.p12")

        onProgress(DistributionProgress(0.96f, "Signing Icon Pack APK (v1/v2/v3)..."))
        val builtApk = try {
            IconPackApkBuilder.buildSignedApk(
                request = IconPackApkBuilder.BuildRequest(
                    packageName = IconPackApkBuilder.DEFAULT_PACK_PACKAGE,
                    packLabel = IconPackApkBuilder.DEFAULT_PACK_LABEL,
                    versionCode = versionCode,
                    versionName = versionName,
                    packIconPng = packIconPng,
                    iconBackPng = backPng,
                    iconMaskPng = maskPng,
                    iconUponPng = uponPng,
                    entries = entries,
                ),
                workDir = workDir,
                outputApk = outputApk,
                keystoreFile = keystoreFile,
            )
        } finally {
            workDir.deleteRecursively()
        }
        return PackDistributionResult.ApkReady(file = builtApk, appCount = apps.size)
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
