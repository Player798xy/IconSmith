package com.iconsmith.studio.ui.components

import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iconsmith.studio.R
import com.iconsmith.studio.data.InstalledAppInfo
import com.iconsmith.studio.engine.IconShape
import com.iconsmith.studio.engine.IconColorMath
import com.iconsmith.studio.engine.IconStyleConfig
import com.iconsmith.studio.engine.IconStyleMode
import com.iconsmith.studio.engine.SceneShape
import com.iconsmith.studio.engine.StudioGlyphLibrary
import com.iconsmith.studio.ui.main.MainScreenViewModel
import com.iconsmith.studio.ui.theme.AmoledBlack
import com.iconsmith.studio.ui.theme.InkMuted
import com.iconsmith.studio.ui.theme.InkPrimary
import com.iconsmith.studio.ui.theme.InkSecondary
import com.iconsmith.studio.ui.theme.StudioAccentRed
import com.iconsmith.studio.ui.theme.StudioAccentRedTint
import com.iconsmith.studio.ui.theme.PaperPreviewInk
import com.iconsmith.studio.ui.theme.PaperPreviewSurface
import com.iconsmith.studio.ui.theme.SurfaceContainer
import com.iconsmith.studio.ui.theme.SurfaceHigh
import com.iconsmith.studio.ui.theme.SurfaceLow

private enum class InspectorScope(val label: String) {
    GLOBAL("Global style"),
    CUSTOM("Custom"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppInspectorSheet(
    app: InstalledAppInfo,
    globalConfig: IconStyleConfig,
    overrideConfig: IconStyleConfig?,
    peekPreview: (InstalledAppInfo, IconStyleConfig) -> Bitmap?,
    loadPreview: suspend (InstalledAppInfo, IconStyleConfig) -> Bitmap?,
    loadOriginalDrawable: (InstalledAppInfo) -> Drawable?,
    onDismiss: () -> Unit,
    onSetOverride: (IconStyleConfig?) -> Unit,
    onSavePng: () -> Unit,
    onSharePng: () -> Unit,
    onPinShortcut: () -> Unit,
    onPickCustomGlyph: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val effectiveConfig = overrideConfig ?: globalConfig
    val isOverridden = overrideConfig != null
    var useLightStageOverride by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val isPaper = useLightStageOverride ?: IconColorMath.isLightColor(effectiveConfig.bgColor)
    val stageInk = if (isPaper) PaperPreviewInk else InkSecondary

    val styledBitmap = rememberRenderedIconBitmap(
        app = app,
        config = effectiveConfig,
        peekPreview = peekPreview,
        loadPreview = loadPreview,
    )
    val origBitmap = rememberOriginalThumbBitmap(
        app = app,
        enabled = true,
        sizePx = 384,
        loadOriginalDrawable = loadOriginalDrawable,
    )

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var isDragLocked by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        sheetGesturesEnabled = !isDragLocked,
        containerColor = SurfaceLow,
        contentColor = InkPrimary,
        dragHandle = { BottomSheetDefaults.DragHandle(color = SurfaceHigh) },
        modifier = modifier,
    ) {
        CompositionLocalProvider(LocalDragLockSetter provides { locked -> isDragLocked = locked }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState(), enabled = !isDragLocked)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = app.label,
                        style = MaterialTheme.typography.headlineSmall,
                        color = InkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = app.packageName,
                        style = MaterialTheme.typography.bodySmall,
                        color = InkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Surface(
                    color = if (isOverridden) StudioAccentRedTint else SurfaceContainer,
                    shape = RoundedCornerShape(999.dp),
                ) {
                    Text(
                        text = if (isOverridden) "Custom" else "Global",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isOverridden) StudioAccentRed else InkSecondary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                    )
                }
            }

            Surface(
                color = if (isPaper) PaperPreviewSurface else AmoledBlack,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .border(1.dp, stageInk.copy(alpha = 0.14f), RoundedCornerShape(24.dp))
                    .clickable { useLightStageOverride = !isPaper },
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 20.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PreviewIconColumn(bitmap = origBitmap, label = "Original", inkColor = stageInk)
                        Icon(
                            imageVector = StudioIcons.ArrowForward,
                            contentDescription = null,
                            tint = stageInk.copy(alpha = 0.6f),
                            modifier = Modifier.size(20.dp),
                        )
                        PreviewIconColumn(bitmap = styledBitmap, label = "IconSmith", inkColor = stageInk)
                    }
                    Surface(
                        color = stageInk.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 10.dp, end = 10.dp),
                    ) {
                        Text(
                            text = if (isPaper) "Light bg" else "Dark bg",
                            style = MaterialTheme.typography.labelSmall,
                            color = stageInk,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                TonalActionButton(
                    icon = StudioIcons.Image,
                    label = "Save",
                    onClick = onSavePng,
                    modifier = Modifier.weight(1f),
                )
                TonalActionButton(
                    icon = StudioIcons.Share,
                    label = "Share",
                    onClick = onSharePng,
                    modifier = Modifier.weight(1f),
                )
                TonalActionButton(
                    icon = StudioIcons.PushPin,
                    label = "Pin",
                    onClick = onPinShortcut,
                    modifier = Modifier.weight(1f),
                )
                TonalActionButton(
                    icon = StudioIcons.RestartAlt,
                    label = "Reset",
                    enabled = isOverridden,
                    accent = isOverridden,
                    onClick = { onSetOverride(null) },
                    modifier = Modifier.weight(1f),
                )
            }

            ConnectedSegmentBar(
                options = InspectorScope.entries,
                selected = if (isOverridden) InspectorScope.CUSTOM else InspectorScope.GLOBAL,
                onSelect = { scope ->
                    when (scope) {
                        InspectorScope.GLOBAL -> onSetOverride(null)
                        InspectorScope.CUSTOM -> if (!isOverridden) onSetOverride(globalConfig)
                    }
                },
                labelProvider = { it.label },
                accentRed = isOverridden,
            )

            Surface(
                color = SurfaceContainer.copy(alpha = 0.55f),
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ConnectedSegmentBar(
                        options = IconStyleMode.entries,
                        selected = effectiveConfig.mode,
                        onSelect = { onSetOverride(effectiveConfig.copy(mode = it)) },
                        labelProvider = { it.displayName },
                        accentRed = true,
                    )

                    ColorCustomizationSection(
                        bgColor = effectiveConfig.bgColor,
                        glyphColor = effectiveConfig.glyphColor,
                        onSelectBgColor = { bg ->
                            val solidBg = IconColorMath.opaque(bg)
                            val nextGlyph = IconColorMath.autoContrastingGlyph(solidBg, effectiveConfig.glyphColor)
                            onSetOverride(effectiveConfig.copy(bgColor = solidBg, glyphColor = nextGlyph))
                        },
                        onSelectGlyphColor = { glyph ->
                            onSetOverride(effectiveConfig.copy(glyphColor = IconColorMath.opaque(glyph)))
                        },
                        onSwapColors = {
                            onSetOverride(
                                effectiveConfig.copy(
                                    bgColor = effectiveConfig.glyphColor,
                                    glyphColor = effectiveConfig.bgColor,
                                ),
                            )
                        },
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = stringResource(R.string.source_glyph_title),
                            style = MaterialTheme.typography.labelMedium,
                            color = InkSecondary,
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            GlyphOptionChip(
                                label = stringResource(R.string.source_glyph_original),
                                selected = effectiveConfig.customGlyphId == null,
                                onClick = { onSetOverride(effectiveConfig.copy(customGlyphId = null)) },
                            )
                            GlyphOptionChip(
                                label = stringResource(R.string.source_glyph_pick_image),
                                selected = effectiveConfig.customGlyphId?.startsWith(StudioGlyphLibrary.PREFIX_FILE) == true,
                                onClick = onPickCustomGlyph,
                            )
                            StudioGlyphLibrary.ALL.forEach { glyph ->
                                val glyphKey = "${StudioGlyphLibrary.PREFIX_BUILTIN}${glyph.id}"
                                GlyphOptionChip(
                                    label = glyph.label,
                                    selected = effectiveConfig.customGlyphId == glyphKey,
                                    onClick = { onSetOverride(effectiveConfig.copy(customGlyphId = glyphKey)) },
                                )
                            }
                        }
                    }

                    MaterialSwitchRow(
                        title = "3D depth",
                        subtitle = "Beveled rim, tonal shading, and glyph shadow",
                        checked = effectiveConfig.depthEffect,
                        onCheckedChange = { onSetOverride(effectiveConfig.copy(depthEffect = it)) },
                        accentRed = true,
                    )

                    androidx.compose.animation.AnimatedVisibility(
                        visible = effectiveConfig.mode == IconStyleMode.GLYPH_OUTLINE,
                    ) {
                        Column {
                            Spacer(modifier = Modifier.height(10.dp))
                            MaterialSwitchRow(
                                title = "Classic style for non-SVG",
                                subtitle = "Show complex & game icons like Classic instead of outlines",
                                checked = effectiveConfig.glyphLineClassicFallback,
                                onCheckedChange = {
                                    onSetOverride(effectiveConfig.copy(glyphLineClassicFallback = it))
                                },
                                accentRed = true,
                            )
                        }
                    }

                    androidx.compose.animation.AnimatedVisibility(
                        visible = effectiveConfig.mode == IconStyleMode.MONOCHROME ||
                            (effectiveConfig.mode == IconStyleMode.GLYPH_OUTLINE && effectiveConfig.glyphLineClassicFallback),
                    ) {
                        Column {
                            Spacer(modifier = Modifier.height(10.dp))
                            MaterialSwitchRow(
                                title = "Non-SVG B&W",
                                subtitle = "Monochrome grayscale vs original colors",
                                checked = effectiveConfig.fallbackBw,
                                onCheckedChange = { onSetOverride(effectiveConfig.copy(fallbackBw = it)) },
                                accentRed = true,
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            MaterialSwitchRow(
                                title = "Transparent color tint",
                                subtitle = "Translucent theme tint over non-SVG icons",
                                checked = effectiveConfig.fallbackTint,
                                onCheckedChange = { onSetOverride(effectiveConfig.copy(fallbackTint = it)) },
                                accentRed = true,
                            )
                        }
                    }

                    Text(
                        text = "Icon frame",
                        style = MaterialTheme.typography.labelMedium,
                        color = InkSecondary,
                    )
                    MorphShapeRow(
                        options = IconShape.entries,
                        selected = effectiveConfig.shape,
                        onSelect = { onSetOverride(effectiveConfig.withBadgeShape(it)) },
                        labelProvider = { it.displayName },
                        iconContent = { shape, tint -> ShapeGlyphIcon(shape = shape, tint = tint) },
                    )

                    Text(
                        text = "Inner glyph shape",
                        style = MaterialTheme.typography.labelMedium,
                        color = InkSecondary,
                    )
                    MorphShapeRow(
                        options = SceneShape.entries,
                        selected = effectiveConfig.sceneShape,
                        onSelect = { onSetOverride(effectiveConfig.copy(sceneShape = it)) },
                        labelProvider = { it.displayName },
                        iconContent = { sceneShape, tint -> ShapeGlyphIcon(sceneShape = sceneShape, tint = tint) },
                    )

                    StyleAdjustmentControls(
                        config = effectiveConfig,
                        onIconScaleChange = {
                            onSetOverride(
                                effectiveConfig.copy(
                                    iconScale = MainScreenViewModel.quantizeScale(
                                        it,
                                        IconStyleConfig.MIN_ICON_SCALE,
                                        IconStyleConfig.MAX_ICON_SCALE,
                                    ),
                                ),
                            )
                        },
                        onGlyphScaleChange = {
                            onSetOverride(
                                effectiveConfig.copy(
                                    glyphScale = MainScreenViewModel.quantizeScale(
                                        it,
                                        IconStyleConfig.MIN_GLYPH_SCALE,
                                        IconStyleConfig.MAX_GLYPH_SCALE,
                                    ),
                                ),
                            )
                        },
                        onContrastChange = {
                            onSetOverride(
                                effectiveConfig.copy(
                                    contrast = MainScreenViewModel.quantizeContrast(it),
                                ),
                            )
                        },
                        onDotGridChange = { onSetOverride(effectiveConfig.copy(dotGridSize = it)) },
                        onRedAccentChange = { onSetOverride(effectiveConfig.copy(redAccent = it)) },
                        onBorderChange = { onSetOverride(effectiveConfig.copy(subtleBorder = it)) },
                        onInvertGlyphChange = { onSetOverride(effectiveConfig.copy(invertGlyph = it)) },
                    )
                }
            }
        }
        }
    }
}

@Composable
private fun PreviewIconColumn(
    bitmap: Bitmap?,
    label: String,
    inkColor: Color,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier.size(82.dp),
            contentAlignment = Alignment.Center,
        ) {
            RenderedIconStage(
                bitmap = bitmap,
                contentDescription = label,
                placeholderSize = 70.dp,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = inkColor,
        )
    }
}

@Composable
private fun TonalActionButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    accent: Boolean = false,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Button(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interactionSource,
        modifier = modifier
            .height(52.dp)
            .bouncyPress(interactionSource, enabled = enabled, pressedScale = 0.93f),
        shape = RoundedCornerShape(999.dp),
        contentPadding = PaddingValues(horizontal = 8.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (accent) StudioAccentRed else SurfaceContainer,
            contentColor = InkPrimary,
            disabledContainerColor = SurfaceContainer.copy(alpha = 0.5f),
            disabledContentColor = InkMuted,
        ),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
        )
        Spacer(modifier = Modifier.size(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.5.sp),
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun GlyphOptionChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        color = if (selected) StudioAccentRed.copy(alpha = 0.22f) else SurfaceHigh,
        shape = RoundedCornerShape(999.dp),
        modifier = Modifier
            .height(34.dp)
            .border(
                width = 1.dp,
                color = if (selected) StudioAccentRed else Color.Transparent,
                shape = RoundedCornerShape(999.dp),
            )
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) InkPrimary else InkSecondary,
                maxLines = 1,
            )
        }
    }
}
