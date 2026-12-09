package com.iconsmith.studio.ui.components

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.iconsmith.studio.R
import com.iconsmith.studio.distribution.PackDistributor
import com.iconsmith.studio.ui.theme.AmoledBlack
import com.iconsmith.studio.ui.theme.HairlineDivider
import com.iconsmith.studio.ui.theme.InkMuted
import com.iconsmith.studio.ui.theme.InkPrimary
import com.iconsmith.studio.ui.theme.InkSecondary
import com.iconsmith.studio.ui.theme.StudioAccentRed
import com.iconsmith.studio.ui.theme.StudioAccentRedTint
import com.iconsmith.studio.ui.theme.StatusGreen
import com.iconsmith.studio.ui.theme.StatusGreenTint
import com.iconsmith.studio.ui.theme.SurfaceContainer
import com.iconsmith.studio.ui.theme.SurfaceHigh
import com.iconsmith.studio.ui.theme.SurfaceLow
import com.iconsmith.studio.ui.theme.TabularValueStyle

private const val THEME_PARK_PACKAGE = "com.samsung.android.themedesigner"
private const val GOOD_LOCK_PACKAGE = "com.samsung.android.goodlock"

internal data class GuideStep(
    val number: String,
    val title: String,
    val description: String,
)

internal enum class ApplyGuideTarget(val label: String) {
    SAMSUNG("Samsung"),
    NOTHING("Nothing"),
    PIXEL("Pixel"),
    XIAOMI("Xiaomi"),
    MOTOROLA("Motorola"),
    HUAWEI("Huawei"),
    LAUNCHERS("Launchers"),
}

internal fun detectDefaultGuideTarget(
    manufacturer: String = Build.MANUFACTURER.orEmpty(),
    brand: String = Build.BRAND.orEmpty(),
): ApplyGuideTarget {
    val combined = "$manufacturer $brand".lowercase(Locale.ROOT)
    return when {
        "samsung" in combined -> ApplyGuideTarget.SAMSUNG
        "nothing" in combined -> ApplyGuideTarget.NOTHING
        "google" in combined || "pixel" in combined -> ApplyGuideTarget.PIXEL
        "xiaomi" in combined || "redmi" in combined || "poco" in combined -> ApplyGuideTarget.XIAOMI
        "motorola" in combined || "moto" in combined -> ApplyGuideTarget.MOTOROLA
        "huawei" in combined || "honor" in combined -> ApplyGuideTarget.HUAWEI
        else -> ApplyGuideTarget.LAUNCHERS
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ApplyGuideSheet(
    distributor: PackDistributor,
    isPackInstalled: Boolean,
    onApplyThemeParkPreset: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    isThemeParkPresetActive: Boolean = false,
    canExportDiagnostic: Boolean = false,
    onExportDiagnosticPack: () -> Unit = {},
    diagnosticUnlocked: Boolean = false,
    onUnlockDiagnostic: () -> Unit = {},
    totalAppCount: Int = 0,
    onSelectAppsForDiagnostic: () -> Unit = {},
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var selectedTarget by remember { mutableStateOf(detectDefaultGuideTarget()) }
    var hasThemePark by remember { mutableStateOf(isPackageInstalled(context, THEME_PARK_PACKAGE)) }
    var hasGoodLock by remember { mutableStateOf(isPackageInstalled(context, GOOD_LOCK_PACKAGE)) }
    var versionTapCount by remember { mutableIntStateOf(0) }
    var localDiagnosticUnlocked by remember(diagnosticUnlocked) { mutableStateOf(diagnosticUnlocked) }
    val unlocked = diagnosticUnlocked || localDiagnosticUnlocked

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasThemePark = isPackageInstalled(context, THEME_PARK_PACKAGE)
                hasGoodLock = isPackageInstalled(context, GOOD_LOCK_PACKAGE)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SurfaceLow,
        contentColor = InkPrimary,
        dragHandle = { BottomSheetDefaults.DragHandle(color = SurfaceHigh) },
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val versionLabel = remember(context) { getAppVersionLabel(context) }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "How to apply",
                        style = MaterialTheme.typography.headlineSmall,
                        color = InkPrimary,
                    )
                    val versionInteraction = remember { MutableInteractionSource() }
                    Text(
                        text = "IconSmith $versionLabel",
                        style = MaterialTheme.typography.labelMedium,
                        color = InkSecondary,
                        modifier = Modifier.clickable(
                            interactionSource = versionInteraction,
                            indication = null,
                        ) {
                            versionTapCount += 1
                            if (!unlocked) {
                                if (versionTapCount in 3..4) {
                                    Toast.makeText(
                                        context,
                                        "${5 - versionTapCount} more taps for diagnostic export",
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                } else if (versionTapCount >= 5) {
                                    localDiagnosticUnlocked = true
                                    onUnlockDiagnostic()
                                    Toast.makeText(
                                        context,
                                        "Diagnostic export unlocked",
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            }
                        },
                    )
                }
                Surface(
                    color = if (isPackInstalled) StatusGreenTint else StudioAccentRedTint,
                    shape = RoundedCornerShape(999.dp),
                ) {
                    Text(
                        text = if (isPackInstalled) "Pack installed" else "Build required",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isPackInstalled) StatusGreen else StudioAccentRed,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                    )
                }
            }

            val targetScrollState = rememberScrollState()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .softHorizontalEdgeFade(scrollState = targetScrollState, fadeWidth = 10.dp)
                    .horizontalScroll(targetScrollState),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ApplyGuideTarget.entries.forEach { target ->
                    val isSelected = target == selectedTarget
                    val pillInteraction = remember(target) { MutableInteractionSource() }
                    val pillBg by animateColorAsState(
                        targetValue = if (isSelected) InkPrimary else SurfaceContainer,
                        animationSpec = StudioMotion.ColorSpec,
                        label = "guide_target_bg",
                    )
                    val pillFg by animateColorAsState(
                        targetValue = if (isSelected) AmoledBlack else InkSecondary,
                        animationSpec = StudioMotion.ColorSpec,
                        label = "guide_target_fg",
                    )
                    Box(
                        modifier = Modifier
                            .height(36.dp)
                            .bouncyPress(pillInteraction, pressedScale = 0.93f)
                            .clip(RoundedCornerShape(999.dp))
                            .background(pillBg)
                            .clickable(
                                interactionSource = pillInteraction,
                                indication = LocalIndication.current,
                                onClick = { selectedTarget = target },
                            )
                            .padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = target.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = pillFg,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }

            AnimatedContent(
                targetState = selectedTarget,
                transitionSpec = {
                    val dir = if (targetState.ordinal >= initialState.ordinal) 1 else -1
                    (fadeIn(tween(190, easing = FastOutSlowInEasing)) +
                        slideInHorizontally { dir * (it / 8) }) togetherWith
                        (fadeOut(tween(120)) +
                            slideOutHorizontally { -dir * (it / 10) })
                },
                label = "guide_steps_transition",
            ) { target ->
                val targetSteps = remember(distributor.supportsDirectApkInstall, target) {
                    buildGuideSteps(
                        supportsDirectApkInstall = distributor.supportsDirectApkInstall,
                        target = target,
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    targetSteps.forEach { step ->
                        Surface(
                            color = SurfaceContainer,
                            shape = RoundedCornerShape(18.dp),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.06f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Surface(
                                    color = SurfaceHigh,
                                    shape = CircleShape,
                                    modifier = Modifier.size(28.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = step.number,
                                            style = TabularValueStyle,
                                            color = InkPrimary,
                                        )
                                    }
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(
                                        text = step.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = InkPrimary,
                                    )
                                    Text(
                                        text = step.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = InkSecondary,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = selectedTarget == ApplyGuideTarget.SAMSUNG,
                enter = expandVertically(StudioMotion.SpatialSizeSpring) + fadeIn(tween(180)),
                exit = shrinkVertically(StudioMotion.SpatialSizeSpring) + fadeOut(tween(130)),
            ) {
                MaterialSwitchRow(
                    title = "Samsung Theme Park preset",
                    subtitle = "Full bleed without double borders",
                    checked = isThemeParkPresetActive,
                    onCheckedChange = { enabled -> if (enabled) onApplyThemeParkPreset() },
                    accentRed = true,
                )
            }

            if (unlocked) {
                Surface(
                    color = SurfaceContainer,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.06f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Diagnostic icon export",
                            style = MaterialTheme.typography.titleSmall,
                            color = InkPrimary,
                        )
                        Text(
                            text = "Exports Original, Classic, Dot Matrix, and Glyph Line side by side into a shareable ZIP — for just the icons you pick or all apps.",
                            style = MaterialTheme.typography.bodySmall,
                            color = InkSecondary,
                        )
                        Button(
                            onClick = onSelectAppsForDiagnostic,
                            enabled = canExportDiagnostic,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                            shape = RoundedCornerShape(999.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = StudioAccentRed,
                                contentColor = InkPrimary,
                                disabledContainerColor = SurfaceHigh,
                                disabledContentColor = InkMuted,
                            ),
                        ) {
                            Text(
                                text = "Pick apps to export",
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                        OutlinedButton(
                            onClick = onExportDiagnosticPack,
                            enabled = canExportDiagnostic,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                            shape = RoundedCornerShape(999.dp),
                            border = BorderStroke(1.dp, HairlineDivider),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = InkPrimary,
                                disabledContentColor = InkMuted,
                            ),
                        ) {
                            Text(
                                text = if (totalAppCount > 0) "Export all ($totalAppCount)" else "Export all apps",
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
            }

            val githubInteraction = remember { MutableInteractionSource() }
            Surface(
                color = SurfaceContainer,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.06f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .bouncyPress(githubInteraction, pressedScale = 0.97f)
                    .clip(RoundedCornerShape(18.dp))
                    .clickable(
                        interactionSource = githubInteraction,
                        indication = LocalIndication.current,
                        onClick = { openExternalUrl(context, ICONSMITH_GITHUB_URL) },
                    ),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Surface(
                        color = SurfaceHigh,
                        shape = CircleShape,
                        modifier = Modifier.size(34.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = StudioIcons.GitHub,
                                contentDescription = null,
                                tint = InkPrimary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(1.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.github_card_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = InkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = stringResource(R.string.github_card_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = InkSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Icon(
                        imageVector = StudioIcons.OpenInNew,
                        contentDescription = stringResource(R.string.open_github_cd),
                        tint = InkSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(2.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (selectedTarget == ApplyGuideTarget.SAMSUNG) {
                    val themeParkInteraction = remember { MutableInteractionSource() }
                    OutlinedButton(
                        onClick = { launchThemeParkOrStore(context, hasThemePark, hasGoodLock) },
                        interactionSource = themeParkInteraction,
                        modifier = Modifier
                            .weight(1f)
                            .height(56.dp)
                            .bouncyPress(themeParkInteraction, pressedScale = 0.95f),
                        shape = RoundedCornerShape(999.dp),
                    ) {
                        Icon(
                            imageVector = StudioIcons.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(19.dp),
                        )
                        Spacer(modifier = Modifier.size(7.dp))
                        Text(
                            text = if (hasThemePark) "Theme Park" else if (hasGoodLock) "Good Lock" else "Get Theme Park",
                            style = MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp),
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }

                val doneInteraction = remember { MutableInteractionSource() }
                Button(
                    onClick = onDismiss,
                    interactionSource = doneInteraction,
                    modifier = Modifier
                        .weight(1f)
                        .height(56.dp)
                        .bouncyPress(doneInteraction, pressedScale = 0.95f),
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = InkPrimary,
                        contentColor = AmoledBlack,
                    ),
                ) {
                    Text(
                        text = "Done",
                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp),
                    )
                }
            }
        }
    }
}

internal fun buildGuideSteps(supportsDirectApkInstall: Boolean, target: ApplyGuideTarget): List<GuideStep> {
    if (!supportsDirectApkInstall) {
        return when (target) {
            ApplyGuideTarget.SAMSUNG -> listOf(
                GuideStep("1", "Export pack or PNGs", "Tap Export ZIP, or open any app card and tap Save PNG."),
                GuideStep("2", "Open Good Lock → Theme Park", "Go to Icon → Create New → 3-dot menu to swap individual icons with saved PNGs."),
                GuideStep("3", "Avoid double frames", "Turn on the Theme Park preset below for clean full-bleed tiles."),
            )
            ApplyGuideTarget.LAUNCHERS -> listOf(
                GuideStep("1", "Export icon pack ZIP", "Tap Export to package all rendered icons and appfilter.xml."),
                GuideStep("2", "Use in compatible launchers", "Import the exported icons in Nova, Niagara, Lawnchair, or Smart Launcher, or tap Pin icon on any card."),
            )
            else -> listOf(
                GuideStep("1", "Export ZIP or single PNGs", "Tap Export to save the full ZIP, or open any app card to save a PNG."),
                GuideStep("2", "Pin or use a custom launcher", "On stock ${target.label} home screens, tap Pin icon on any card or apply icons in Lawnchair, Nova, or Niagara."),
            )
        }
    }

    return when (target) {
        ApplyGuideTarget.SAMSUNG -> listOf(
            GuideStep("1", "Build & install pack", "Tap Build in the bottom bar to install IconSmith Auto Pack on your phone."),
            GuideStep("2", "Open Good Lock → Theme Park", "Choose Icon → Create New → Iconpack → select IconSmith Auto Pack."),
            GuideStep("3", "Avoid double frames", "Set Shape to None in Theme Park or turn on the Theme Park preset below."),
            GuideStep("4", "Save & apply", "Tap Save in Theme Park and Apply to update your Samsung home screen."),
        )
        ApplyGuideTarget.NOTHING -> listOf(
            GuideStep("1", "Build & install pack", "Tap Build in the bottom bar to install IconSmith Auto Pack."),
            GuideStep("2", "Nothing Home customization", "Long-press the home screen → Customization → Icon pack → select IconSmith Auto Pack if your Nothing OS build supports third-party packs."),
            GuideStep("3", "Or use a custom launcher", "If stock Nothing Launcher hides custom packs, apply IconSmith Auto Pack in Lawnchair, Niagara, or Nova."),
        )
        ApplyGuideTarget.PIXEL -> listOf(
            GuideStep("1", "Build & install pack", "Tap Build in the bottom bar to install IconSmith Auto Pack."),
            GuideStep("2", "Use a compatible launcher", "Stock Pixel Launcher only uses system Monet icons; open Lawnchair, Nova, or Niagara → Icon Pack → IconSmith Auto Pack."),
            GuideStep("3", "Stock Pixel shortcut option", "To keep stock Pixel Launcher, tap any app card here → Pin icon to place styled shortcuts."),
        )
        ApplyGuideTarget.XIAOMI -> listOf(
            GuideStep("1", "Build & install pack", "Tap Build in the bottom bar to install IconSmith Auto Pack."),
            GuideStep("2", "POCO or custom launchers", "On POCO Launcher go to Settings → More → Icon pack. Stock HyperOS/MIUI launcher blocks APK packs—use Lawnchair, Nova, or Smart Launcher instead."),
            GuideStep("3", "Pin individual shortcuts", "On stock Xiaomi Home you can also tap any app card → Pin icon for direct styled shortcuts."),
        )
        ApplyGuideTarget.MOTOROLA -> listOf(
            GuideStep("1", "Build & install pack", "Tap Build in the bottom bar to install IconSmith Auto Pack."),
            GuideStep("2", "Apply with a custom launcher", "Stock Moto App Launcher has limited APK icon-pack support; apply IconSmith Auto Pack inside Nova, Lawnchair, or Niagara Launcher."),
            GuideStep("3", "Stock Moto shortcut option", "Or open any app card in IconSmith → Pin icon to add styled shortcuts on Hello UI / My UX."),
        )
        ApplyGuideTarget.HUAWEI -> listOf(
            GuideStep("1", "Build & install pack", "Tap Build in the bottom bar to install IconSmith Auto Pack."),
            GuideStep("2", "Use a custom launcher", "Stock EMUI / HarmonyOS Themes uses .hwt bundles rather than Android APK icon packs. Open Nova, Niagara, or Lawnchair Launcher to select IconSmith Auto Pack."),
            GuideStep("3", "Shortcuts & PNGs", "On stock EMUI/HarmonyOS, open any app card → Pin icon or Save PNG."),
        )
        ApplyGuideTarget.LAUNCHERS -> listOf(
            GuideStep("1", "Build & install pack", "Tap Build in the bottom bar to install IconSmith Auto Pack on your phone."),
            GuideStep("2", "Open launcher Icon Pack settings", "In Nova, Niagara, Lawnchair, Smart, Action, or Microsoft Launcher, choose Icon Pack → IconSmith Auto Pack."),
            GuideStep("3", "Per-app manual swap", "Long-press any icon on your home screen → Edit icon → pick an alternative from IconSmith Auto Pack anytime."),
        )
    }
}

private fun isPackageInstalled(context: Context, packageName: String): Boolean =
    try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(packageName, 0)
        }
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

private fun getAppVersionLabel(context: Context): String =
    try {
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(0L),
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0)
        }
        val name = info.versionName ?: "1.1.0"
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            info.versionCode.toLong()
        }
        "v$name (build $code)"
    } catch (_: Exception) {
        "v1.1.0"
    }

private fun launchThemeParkOrStore(
    context: Context,
    hasThemePark: Boolean,
    hasGoodLock: Boolean,
) {
    val pm = context.packageManager
    val targetIntent = when {
        hasThemePark -> pm.getLaunchIntentForPackage(THEME_PARK_PACKAGE)
        hasGoodLock -> pm.getLaunchIntentForPackage(GOOD_LOCK_PACKAGE)
        else -> null
    }
    try {
        if (targetIntent != null) {
            context.startActivity(targetIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        }
        val galaxyUri = "samsungapps://ProductDetail/$THEME_PARK_PACKAGE".toUri()
        context.startActivity(Intent(Intent.ACTION_VIEW, galaxyUri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) {
        try {
            val webUri = "https://apps.samsung.com/appquery/appDetail.as?appId=$THEME_PARK_PACKAGE".toUri()
            context.startActivity(Intent(Intent.ACTION_VIEW, webUri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            Toast.makeText(context, "Open Good Lock → Theme Park to apply", Toast.LENGTH_SHORT).show()
        }
    }
}
