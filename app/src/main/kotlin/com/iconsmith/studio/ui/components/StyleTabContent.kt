package com.iconsmith.studio.ui.components

import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.iconsmith.studio.R
import com.iconsmith.studio.data.InstalledAppInfo
import com.iconsmith.studio.data.PackSlot
import com.iconsmith.studio.data.StylePreset
import com.iconsmith.studio.engine.IconShape
import com.iconsmith.studio.engine.IconStyleConfig
import com.iconsmith.studio.engine.IconStyleMode
import com.iconsmith.studio.engine.SceneShape
import com.iconsmith.studio.ui.theme.AmoledBlack
import com.iconsmith.studio.ui.theme.InkMuted
import com.iconsmith.studio.ui.theme.InkPrimary
import com.iconsmith.studio.ui.theme.InkSecondary
import com.iconsmith.studio.ui.theme.StudioAccentRed
import com.iconsmith.studio.ui.theme.PaperPreviewInk
import com.iconsmith.studio.ui.theme.PaperPreviewSurface
import com.iconsmith.studio.ui.theme.SurfaceContainer
import com.iconsmith.studio.ui.theme.SurfaceLow
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StyleTabContent(
    sampleApps: List<InstalledAppInfo>,
    config: IconStyleConfig,
    savedPresets: List<StylePreset> = emptyList(),
    compareOriginal: Boolean,
    isFiltered: Boolean,
    onToggleCompare: () -> Unit,
    onClearFilter: () -> Unit,
    onInspectApp: (InstalledAppInfo) -> Unit,
    onSelectMode: (IconStyleMode) -> Unit,
    onSelectBgColor: (Int) -> Unit,
    onSelectGlyphColor: (Int) -> Unit,
    onSwapColors: () -> Unit,
    onSelectShape: (IconShape) -> Unit,
    onSelectSceneShape: (SceneShape) -> Unit,
    onIconScaleChange: (Float) -> Unit,
    onGlyphScaleChange: (Float) -> Unit,
    onContrastChange: (Float) -> Unit,
    onDotGridChange: (Int) -> Unit,
    onRedAccentChange: (Boolean) -> Unit,
    onBorderChange: (Boolean) -> Unit,
    onInvertGlyphChange: (Boolean) -> Unit,
    onDepthEffectChange: (Boolean) -> Unit,
    onFallbackBwChange: (Boolean) -> Unit,
    onFallbackTintChange: (Boolean) -> Unit,
    onGlyphLineClassicFallbackChange: (Boolean) -> Unit,
    onApplyThemeParkPreset: () -> Unit,
    onResetStyle: () -> Unit,
    onApplyMonetPalette: (Boolean) -> Unit = {},
    supportsDirectApkInstall: Boolean = false,
    activePackSlot: PackSlot = PackSlot.PRIMARY,
    slotLabels: Map<Int, String> = emptyMap(),
    onSelectPackSlot: (PackSlot) -> Unit = {},
    onUpdateSlotLabel: (String) -> Unit = {},
    onSavePreset: (String) -> Unit = {},
    onApplyPreset: (StylePreset) -> Unit = {},
    onDeletePreset: (String) -> Unit = {},
    onExportBackup: () -> Unit = {},
    onImportBackup: () -> Unit = {},
    peekPreview: (InstalledAppInfo, IconStyleConfig) -> Bitmap?,
    loadPreview: suspend (InstalledAppInfo, IconStyleConfig) -> Bitmap?,
    loadOriginalDrawable: (InstalledAppInfo) -> Drawable?,
    bottomClearance: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
    scrollState: ScrollState = rememberScrollState(),
    scrollEnabled: Boolean = true,
) {
    var useLightPreviewSurface by rememberSaveable { mutableStateOf(false) }
    var showSavePresetDialog by rememberSaveable { mutableStateOf(false) }
    var presetNameInput by rememberSaveable { mutableStateOf("") }

    Column(modifier = modifier.fillMaxSize()) {
        // Open pinned 4-app preview directly over AMOLED (or clean light surface preview)
        Box(modifier = Modifier.padding(horizontal = 16.dp)) {
            StyleLivePreviewRow(
                sampleApps = sampleApps,
                config = config,
                compareOriginal = compareOriginal,
                useLightBackground = useLightPreviewSurface,
                isFiltered = isFiltered,
                onToggleLightBackground = { useLightPreviewSurface = !useLightPreviewSurface },
                onToggleCompare = onToggleCompare,
                onClearFilter = onClearFilter,
                onInspectApp = onInspectApp,
                peekPreview = peekPreview,
                loadPreview = loadPreview,
                loadOriginalDrawable = loadOriginalDrawable,
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .softVerticalEdgeFade(topFade = 8.dp, bottomFade = 12.dp)
                .verticalScroll(scrollState, enabled = scrollEnabled)
                .padding(horizontal = 16.dp)
                .padding(top = 2.dp, bottom = bottomClearance),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AmoledSectionCard(title = "Look") {
                ConnectedSegmentBar(
                    options = IconStyleMode.entries,
                    selected = config.mode,
                    onSelect = onSelectMode,
                    labelProvider = { it.displayName },
                    accentRed = true,
                )

                Spacer(modifier = Modifier.height(12.dp))

                ColorCustomizationSection(
                    bgColor = config.bgColor,
                    glyphColor = config.glyphColor,
                    onSelectBgColor = onSelectBgColor,
                    onSelectGlyphColor = onSelectGlyphColor,
                    onSwapColors = onSwapColors,
                )

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = { onApplyMonetPalette(true) },
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp),
                            shape = RoundedCornerShape(999.dp),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.06f)),
                            contentPadding = PaddingValues(horizontal = 12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = SurfaceContainer,
                                contentColor = InkPrimary,
                            ),
                        ) {
                            Text(
                                text = stringResource(R.string.monet_dark),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                            )
                        }
                        Button(
                            onClick = { onApplyMonetPalette(false) },
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp),
                            shape = RoundedCornerShape(999.dp),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.06f)),
                            contentPadding = PaddingValues(horizontal = 12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = SurfaceContainer,
                                contentColor = InkPrimary,
                            ),
                        ) {
                            Text(
                                text = stringResource(R.string.monet_light),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                MaterialSwitchRow(
                    title = "3D depth",
                    subtitle = "Beveled rim, tonal shading, and glyph shadow",
                    checked = config.depthEffect,
                    onCheckedChange = onDepthEffectChange,
                    accentRed = true,
                )

                AnimatedVisibility(
                    visible = config.mode == IconStyleMode.GLYPH_OUTLINE,
                    enter = expandVertically(StudioMotion.SpatialSizeSpring) + fadeIn(tween(180)),
                    exit = shrinkVertically(StudioMotion.SpatialSizeSpring) + fadeOut(tween(130)),
                ) {
                    Column {
                        Spacer(modifier = Modifier.height(10.dp))
                        MaterialSwitchRow(
                            title = "Classic style for non-SVG",
                            subtitle = "Show complex & game icons like Classic instead of outlines",
                            checked = config.glyphLineClassicFallback,
                            onCheckedChange = onGlyphLineClassicFallbackChange,
                            accentRed = true,
                        )
                    }
                }

                AnimatedVisibility(
                    visible = config.mode == IconStyleMode.MONOCHROME ||
                        (config.mode == IconStyleMode.GLYPH_OUTLINE && config.glyphLineClassicFallback),
                    enter = expandVertically(StudioMotion.SpatialSizeSpring) + fadeIn(tween(180)),
                    exit = shrinkVertically(StudioMotion.SpatialSizeSpring) + fadeOut(tween(130)),
                ) {
                    Column {
                        Spacer(modifier = Modifier.height(10.dp))
                        MaterialSwitchRow(
                            title = "Non-SVG B&W",
                            subtitle = "Monochrome grayscale vs original colors",
                            checked = config.fallbackBw,
                            onCheckedChange = onFallbackBwChange,
                            accentRed = true,
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        MaterialSwitchRow(
                            title = "Transparent color tint",
                            subtitle = "Translucent theme tint over non-SVG icons",
                            checked = config.fallbackTint,
                            onCheckedChange = onFallbackTintChange,
                            accentRed = true,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                MaterialSwitchRow(
                    title = "Samsung Theme Park preset",
                    subtitle = "Full bleed without a double edge ring",
                    checked = config.isOneUiThemeParkPreset(),
                    onCheckedChange = { enabled ->
                        if (enabled) {
                            onApplyThemeParkPreset()
                        } else {
                            onSelectShape(IconShape.CIRCLE)
                            onBorderChange(true)
                        }
                    },
                )
            }

            AmoledSectionCard(title = "Shape") {
                Text(
                    text = "Icon frame",
                    style = MaterialTheme.typography.labelMedium,
                    color = InkSecondary,
                )
                Spacer(modifier = Modifier.height(8.dp))
                MorphShapeRow(
                    options = IconShape.entries,
                    selected = config.shape,
                    onSelect = onSelectShape,
                    labelProvider = { it.displayName },
                    iconContent = { shape, tint -> ShapeGlyphIcon(shape = shape, tint = tint) },
                )

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = "Inner glyph shape",
                    style = MaterialTheme.typography.labelMedium,
                    color = InkSecondary,
                )
                Spacer(modifier = Modifier.height(8.dp))
                MorphShapeRow(
                    options = SceneShape.entries,
                    selected = config.sceneShape,
                    onSelect = onSelectSceneShape,
                    labelProvider = { it.displayName },
                    iconContent = { sceneShape, tint -> ShapeGlyphIcon(sceneShape = sceneShape, tint = tint) },
                )
            }

            AmoledSectionCard(
                title = "Adjustments",
                trailing = {
                    AnimatedVisibility(
                        visible = config != IconStyleConfig(),
                        enter = scaleIn(StudioMotion.ExpressiveSpring) + fadeIn(tween(160)),
                        exit = scaleOut(tween(110)) + fadeOut(tween(110)),
                    ) {
                        val resetInteraction = remember { MutableInteractionSource() }
                        Surface(
                            color = SurfaceContainer,
                            shape = RoundedCornerShape(999.dp),
                            border = BorderStroke(1.dp, StudioAccentRed.copy(alpha = 0.30f)),
                            modifier = Modifier
                                .height(38.dp)
                                .bouncyPress(resetInteraction, pressedScale = 0.92f)
                                .clip(RoundedCornerShape(999.dp))
                                .clickable(
                                    interactionSource = resetInteraction,
                                    indication = LocalIndication.current,
                                    onClick = onResetStyle,
                                ),
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "Reset",
                                    style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.5.sp),
                                    color = StudioAccentRed,
                                )
                            }
                        }
                    }
                },
            ) {
                StyleAdjustmentControls(
                    config = config,
                    onIconScaleChange = onIconScaleChange,
                    onGlyphScaleChange = onGlyphScaleChange,
                    onContrastChange = onContrastChange,
                    onDotGridChange = onDotGridChange,
                    onRedAccentChange = onRedAccentChange,
                    onBorderChange = onBorderChange,
                    onInvertGlyphChange = onInvertGlyphChange,
                )
            }

            if (supportsDirectApkInstall) {
                AmoledSectionCard(title = stringResource(R.string.pack_slot_section)) {
                    Text(
                        text = stringResource(R.string.pack_slot_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = InkSecondary,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    ConnectedSegmentBar(
                        options = PackSlot.entries,
                        selected = activePackSlot,
                        onSelect = onSelectPackSlot,
                        labelProvider = { "Slot ${it.index + 1}" },
                        accentRed = true,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = slotLabels[activePackSlot.index].orEmpty(),
                        onValueChange = onUpdateSlotLabel,
                        singleLine = true,
                        label = { Text(stringResource(R.string.pack_slot_name_label)) },
                        placeholder = { Text(activePackSlot.defaultLabel, color = InkMuted) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            AmoledSectionCard(
                title = stringResource(R.string.presets_backup_title),
                trailing = {
                    val saveInteraction = remember { MutableInteractionSource() }
                    Surface(
                        color = SurfaceContainer,
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier
                            .height(38.dp)
                            .bouncyPress(saveInteraction, pressedScale = 0.92f)
                            .clip(RoundedCornerShape(999.dp))
                            .clickable(
                                interactionSource = saveInteraction,
                                indication = LocalIndication.current,
                                onClick = {
                                    presetNameInput = "${config.mode.displayName} ${savedPresets.size + 1}"
                                    showSavePresetDialog = true
                                },
                            ),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = StudioIcons.BookmarkAdd,
                                contentDescription = null,
                                tint = StudioAccentRed,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = "Save preset",
                                style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.5.sp),
                                color = InkPrimary,
                            )
                        }
                    }
                },
            ) {
                if (savedPresets.isEmpty()) {
                    Text(
                        text = "Save your favorite themes as reusable presets, or export your style and app overrides to JSON.",
                        style = MaterialTheme.typography.bodySmall,
                        color = InkSecondary,
                    )
                } else {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        savedPresets.forEach { preset ->
                            Surface(
                                color = SurfaceContainer,
                                shape = RoundedCornerShape(999.dp),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.06f)),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable { onApplyPreset(preset) },
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(12.dp)
                                            .clip(CircleShape)
                                            .background(Color(preset.config.bgColor))
                                            .border(1.dp, Color(preset.config.glyphColor), CircleShape),
                                    )
                                    Text(
                                        text = preset.name,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = InkPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    IconButton(
                                        onClick = { onDeletePreset(preset.id) },
                                        modifier = Modifier.size(22.dp),
                                    ) {
                                        Icon(
                                            imageVector = StudioIcons.Close,
                                            contentDescription = "Delete ${preset.name}",
                                            tint = InkMuted,
                                            modifier = Modifier.size(14.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = onExportBackup,
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp),
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.06f)),
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SurfaceContainer,
                            contentColor = InkPrimary,
                        ),
                    ) {
                        Icon(
                            imageVector = StudioIcons.Upload,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.export_backup),
                            style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
                            maxLines = 1,
                        )
                    }
                    Button(
                        onClick = onImportBackup,
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp),
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.06f)),
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SurfaceContainer,
                            contentColor = InkPrimary,
                        ),
                    ) {
                        Icon(
                            imageVector = StudioIcons.Download,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.import_backup),
                            style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }

    if (showSavePresetDialog) {
        AlertDialog(
            onDismissRequest = { showSavePresetDialog = false },
            containerColor = SurfaceContainer,
            titleContentColor = InkPrimary,
            textContentColor = InkSecondary,
            shape = RoundedCornerShape(24.dp),
            title = { Text(stringResource(R.string.save_preset_title)) },
            text = {
                OutlinedTextField(
                    value = presetNameInput,
                    onValueChange = { presetNameInput = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.preset_name_label)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSavePreset(presetNameInput)
                        showSavePresetDialog = false
                    },
                    enabled = presetNameInput.trim().isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = StudioAccentRed,
                        contentColor = Color.White,
                    ),
                    shape = RoundedCornerShape(999.dp),
                ) {
                    Text(stringResource(R.string.action_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { showSavePresetDialog = false }) {
                    Text(stringResource(R.string.action_cancel), color = InkSecondary)
                }
            },
        )
    }
}

@Composable
internal fun StyleAdjustmentControls(
    config: IconStyleConfig,
    onIconScaleChange: (Float) -> Unit,
    onGlyphScaleChange: (Float) -> Unit,
    onContrastChange: (Float) -> Unit,
    onDotGridChange: (Int) -> Unit,
    onRedAccentChange: (Boolean) -> Unit,
    onBorderChange: (Boolean) -> Unit,
    onInvertGlyphChange: (Boolean) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        MaterialSliderRow(
            label = "Icon size",
            valueText = "${(config.iconScale * 100).roundToInt()}%",
            value = config.iconScale,
            valueRange = IconStyleConfig.MIN_ICON_SCALE..IconStyleConfig.MAX_ICON_SCALE,
            onValueChange = onIconScaleChange,
            accentRed = true,
        )

        MaterialSliderRow(
            label = "Glyph size",
            valueText = "${(config.glyphScale * 100).roundToInt()}%",
            value = config.glyphScale,
            valueRange = IconStyleConfig.MIN_GLYPH_SCALE..IconStyleConfig.MAX_GLYPH_SCALE,
            onValueChange = onGlyphScaleChange,
        )

        MaterialSliderRow(
            label = "Contrast",
            valueText = "%.2fx".format(Locale.US, config.contrast),
            value = config.contrast,
            valueRange = 0.80f..2.10f,
            onValueChange = onContrastChange,
        )

        AnimatedVisibility(
            visible = config.mode == IconStyleMode.DOT_MATRIX,
            enter = expandVertically(
                animationSpec = spring(dampingRatio = 0.84f, stiffness = 520f),
            ) + fadeIn(tween(180)),
            exit = shrinkVertically(
                animationSpec = spring(dampingRatio = 0.95f, stiffness = 520f),
            ) + fadeOut(tween(130)),
        ) {
            MaterialSliderRow(
                label = "Dot matrix density",
                valueText = "${config.dotGridSize}×${config.dotGridSize}",
                value = config.dotGridSize.toFloat(),
                valueRange = 15f..33f,
                steps = 17,
                onValueChange = { onDotGridChange(it.roundToInt().coerceIn(15, 33)) },
                accentRed = true,
            )
        }

        Spacer(modifier = Modifier.height(4.dp))

        MaterialSwitchRow(
            title = "Red accent dot",
            subtitle = "Signature Nothing-style red corner dot",
            checked = config.redAccent,
            onCheckedChange = onRedAccentChange,
            accentRed = true,
        )

        MaterialSwitchRow(
            title = "Edge ring",
            subtitle = "Subtle outline around icon container",
            checked = config.subtleBorder,
            onCheckedChange = onBorderChange,
        )

        MaterialSwitchRow(
            title = "Invert colors",
            subtitle = "Swap light and dark tones",
            checked = config.invertGlyph,
            onCheckedChange = onInvertGlyphChange,
            accentRed = true,
        )
    }
}

@Composable
private fun StyleLivePreviewRow(
    sampleApps: List<InstalledAppInfo>,
    config: IconStyleConfig,
    compareOriginal: Boolean,
    useLightBackground: Boolean,
    isFiltered: Boolean,
    onToggleLightBackground: () -> Unit,
    onToggleCompare: () -> Unit,
    onClearFilter: () -> Unit,
    onInspectApp: (InstalledAppInfo) -> Unit,
    peekPreview: (InstalledAppInfo, IconStyleConfig) -> Bitmap?,
    loadPreview: suspend (InstalledAppInfo, IconStyleConfig) -> Bitmap?,
    loadOriginalDrawable: (InstalledAppInfo) -> Drawable?,
) {
    var previewSeed by rememberSaveable { mutableIntStateOf(0) }
    val previewApps = remember(sampleApps, previewSeed) {
        when {
            sampleApps.size <= 4 || previewSeed == 0 -> sampleApps.take(4)
            else -> sampleApps.shuffled(kotlin.random.Random(previewSeed)).take(4)
        }
    }
    val surfaceBg by animateColorAsState(
        targetValue = if (useLightBackground) PaperPreviewSurface else SurfaceLow,
        animationSpec = tween(200),
        label = "preview_bg",
    )
    val ink = if (useLightBackground) PaperPreviewInk else InkPrimary
    val ringColor = if (useLightBackground) PaperPreviewSurface else AmoledBlack

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = if (useLightBackground) Color.Black.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.07f),
                shape = RoundedCornerShape(20.dp),
            ),
        color = surfaceBg,
        shape = RoundedCornerShape(20.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Preview",
                    style = MaterialTheme.typography.titleSmall,
                    color = ink,
                )

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (sampleApps.size > 4) {
                        PreviewTogglePill(
                            label = "Shuffle",
                            selected = false,
                            useLightSurface = useLightBackground,
                            selectedContainerColor = AmoledBlack,
                            onClick = { previewSeed++ },
                        )
                    }
                    PreviewTogglePill(
                        label = if (useLightBackground) "Light bg" else "Dark bg",
                        selected = useLightBackground,
                        useLightSurface = useLightBackground,
                        selectedContainerColor = AmoledBlack,
                        onClick = onToggleLightBackground,
                    )
                    PreviewTogglePill(
                        label = "Compare",
                        selected = compareOriginal,
                        useLightSurface = useLightBackground,
                        selectedContainerColor = StudioAccentRed,
                        onClick = onToggleCompare,
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            when {
                previewApps.isEmpty() && isFiltered -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 18.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "No matching apps to preview",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (useLightBackground) Color(0xFF4F525E) else InkMuted,
                        )
                        val clearInteraction = remember { MutableInteractionSource() }
                        Surface(
                            color = if (useLightBackground) Color.Black.copy(alpha = 0.08f) else SurfaceContainer,
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier
                                .height(38.dp)
                                .bouncyPress(clearInteraction, pressedScale = 0.92f)
                                .clip(RoundedCornerShape(999.dp))
                                .clickable(
                                    interactionSource = clearInteraction,
                                    indication = LocalIndication.current,
                                    onClick = onClearFilter,
                                ),
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "Clear",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = StudioAccentRed,
                                )
                            }
                        }
                    }
                }

                previewApps.isEmpty() -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        repeat(4) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(60.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(SurfaceContainer),
                            )
                        }
                    }
                }

                else -> {
                    AnimatedContent(
                        targetState = previewSeed,
                        transitionSpec = {
                            (fadeIn(tween(190, easing = FastOutSlowInEasing)) +
                                scaleIn(initialScale = 0.94f, animationSpec = StudioMotion.ExpressiveSpring)) togetherWith
                                (fadeOut(tween(110)) + scaleOut(targetScale = 0.96f))
                        },
                        label = "style_preview_shuffle",
                    ) { seed ->
                        val seededApps = remember(sampleApps, seed) {
                            when {
                                sampleApps.size <= 4 || seed == 0 -> sampleApps.take(4)
                                else -> sampleApps.shuffled(kotlin.random.Random(seed)).take(4)
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            seededApps.forEach { app ->
                                val interactionSource = remember(app.componentInfo) { MutableInteractionSource() }
                                val styledBitmap = rememberRenderedIconBitmap(
                                    app = app,
                                    config = config,
                                    peekPreview = peekPreview,
                                    loadPreview = loadPreview,
                                )
                                val origBitmap = rememberOriginalThumbBitmap(
                                    app = app,
                                    enabled = compareOriginal,
                                    sizePx = 96,
                                    loadOriginalDrawable = loadOriginalDrawable,
                                )

                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .bouncyPress(interactionSource, pressedScale = 0.92f)
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable(
                                            interactionSource = interactionSource,
                                            indication = LocalIndication.current,
                                            onClick = { onInspectApp(app) },
                                        )
                                        .padding(vertical = 2.dp, horizontal = 2.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Box(
                                        modifier = Modifier.size(50.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        RenderedIconStage(
                                            bitmap = styledBitmap,
                                            contentDescription = app.label,
                                            placeholderSize = 42.dp,
                                            modifier = Modifier.fillMaxSize(),
                                        )

                                        androidx.compose.animation.AnimatedVisibility(
                                            visible = origBitmap != null,
                                            enter = scaleIn(animationSpec = StudioMotion.ExpressiveSpring) + fadeIn(tween(140)),
                                            exit = scaleOut(animationSpec = tween(100)) + fadeOut(tween(100)),
                                            modifier = Modifier.align(Alignment.BottomEnd),
                                        ) {
                                            val thumb = origBitmap?.takeUnless { it.isRecycled }
                                            if (thumb != null) {
                                                Image(
                                                    bitmap = thumb.asImageBitmap(),
                                                    contentDescription = null,
                                                    filterQuality = FilterQuality.High,
                                                    modifier = Modifier
                                                        .size(18.dp)
                                                        .clip(CircleShape)
                                                        .border(1.5.dp, ringColor, CircleShape),
                                                )
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Text(
                                        text = app.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Medium,
                                        color = ink,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center,
                                    )
                                }
                            }
                            repeat(4 - seededApps.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewTogglePill(
    label: String,
    selected: Boolean,
    useLightSurface: Boolean,
    selectedContainerColor: Color,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val defaultBg = if (useLightSurface) Color.Black.copy(alpha = 0.08f) else SurfaceContainer
    val defaultInk = if (useLightSurface) PaperPreviewInk else InkSecondary
    val bg by animateColorAsState(
        targetValue = if (selected) selectedContainerColor else defaultBg,
        animationSpec = StudioMotion.ColorSpec,
        label = "preview_pill_bg",
    )
    val ink by animateColorAsState(
        targetValue = if (selected) InkPrimary else defaultInk,
        animationSpec = StudioMotion.ColorSpec,
        label = "preview_pill_ink",
    )

    Surface(
        color = bg,
        shape = RoundedCornerShape(999.dp),
        modifier = Modifier
            .height(32.dp)
            .bouncyPress(interactionSource, pressedScale = 0.92f)
            .clip(RoundedCornerShape(999.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = onClick,
            ),
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 11.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp),
                color = ink,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}
