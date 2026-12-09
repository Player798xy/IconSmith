package com.iconsmith.studio.ui.components

import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iconsmith.studio.R
import com.iconsmith.studio.data.InstalledAppInfo
import com.iconsmith.studio.engine.BuiltinGlyph
import com.iconsmith.studio.engine.GlyphCategory
import com.iconsmith.studio.engine.IconColorMath
import com.iconsmith.studio.engine.IconShape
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
    val stageBg by animateColorAsState(
        targetValue = if (isPaper) PaperPreviewSurface else AmoledBlack,
        animationSpec = StudioMotion.ColorSpec,
        label = "inspector_stage_bg",
    )
    val stageInk by animateColorAsState(
        targetValue = if (isPaper) PaperPreviewInk else InkSecondary,
        animationSpec = StudioMotion.ColorSpec,
        label = "inspector_stage_ink",
    )
    val scopeBadgeBg by animateColorAsState(
        targetValue = if (isOverridden) StudioAccentRedTint else SurfaceContainer,
        animationSpec = StudioMotion.ColorSpec,
        label = "inspector_scope_bg",
    )
    val scopeBadgeFg by animateColorAsState(
        targetValue = if (isOverridden) StudioAccentRed else InkSecondary,
        animationSpec = StudioMotion.ColorSpec,
        label = "inspector_scope_fg",
    )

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
                    color = scopeBadgeBg,
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(
                        1.dp,
                        if (isOverridden) StudioAccentRed.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.06f),
                    ),
                ) {
                    AnimatedContent(
                        targetState = isOverridden,
                        transitionSpec = {
                            (fadeIn(tween(150)) + scaleIn(initialScale = 0.92f, animationSpec = StudioMotion.ExpressiveSpring)) togetherWith
                                fadeOut(tween(110))
                        },
                        label = "scope_badge_text",
                    ) { custom ->
                        Text(
                            text = if (custom) "Custom" else "Global",
                            style = MaterialTheme.typography.labelMedium,
                            color = scopeBadgeFg,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        )
                    }
                }
            }

            Surface(
                color = stageBg,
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
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.06f)),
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

                    SourceGlyphPickerSection(
                        customGlyphId = effectiveConfig.customGlyphId,
                        onSelectOriginal = { onSetOverride(effectiveConfig.copy(customGlyphId = null)) },
                        onSelectBuiltin = { glyphKey ->
                            onSetOverride(effectiveConfig.copy(customGlyphId = glyphKey))
                        },
                        onPickCustomGlyph = onPickCustomGlyph,
                    )

                    MaterialSwitchRow(
                        title = "3D depth",
                        subtitle = "Beveled rim, tonal shading, and glyph shadow",
                        checked = effectiveConfig.depthEffect,
                        onCheckedChange = { onSetOverride(effectiveConfig.copy(depthEffect = it)) },
                        accentRed = true,
                    )

                    AnimatedVisibility(
                        visible = effectiveConfig.mode == IconStyleMode.GLYPH_OUTLINE,
                        enter = expandVertically(StudioMotion.SpatialSizeSpring) + fadeIn(tween(180)),
                        exit = shrinkVertically(StudioMotion.SpatialSizeSpring) + fadeOut(tween(130)),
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

                    AnimatedVisibility(
                        visible = effectiveConfig.mode == IconStyleMode.MONOCHROME ||
                            (effectiveConfig.mode == IconStyleMode.GLYPH_OUTLINE && effectiveConfig.glyphLineClassicFallback),
                        enter = expandVertically(StudioMotion.SpatialSizeSpring) + fadeIn(tween(180)),
                        exit = shrinkVertically(StudioMotion.SpatialSizeSpring) + fadeOut(tween(130)),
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
        border = if (accent) null else BorderStroke(1.dp, Color.White.copy(alpha = 0.06f)),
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
private fun SourceGlyphPickerSection(
    customGlyphId: String?,
    onSelectOriginal: () -> Unit,
    onSelectBuiltin: (String) -> Unit,
    onPickCustomGlyph: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val initialCategory = remember(customGlyphId) {
        if (customGlyphId?.startsWith(StudioGlyphLibrary.PREFIX_BUILTIN) == true) {
            StudioGlyphLibrary.findBuiltin(customGlyphId)?.category ?: GlyphCategory.ALL
        } else {
            GlyphCategory.ALL
        }
    }
    var selectedCategory by rememberSaveable { mutableStateOf(initialCategory) }

    val activeLabel = when {
        customGlyphId == null -> stringResource(R.string.source_glyph_original)
        customGlyphId.startsWith(StudioGlyphLibrary.PREFIX_FILE) -> stringResource(R.string.source_glyph_custom_image)
        else -> StudioGlyphLibrary.findBuiltin(customGlyphId)?.label ?: stringResource(R.string.source_glyph_original)
    }
    val hasCustom = customGlyphId != null

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.source_glyph_title),
                style = MaterialTheme.typography.labelMedium,
                color = InkSecondary,
            )
            val badgeBg by animateColorAsState(
                targetValue = if (hasCustom) StudioAccentRedTint else SurfaceHigh,
                animationSpec = StudioMotion.ColorSpec,
                label = "glyph_active_badge_bg",
            )
            val badgeFg by animateColorAsState(
                targetValue = if (hasCustom) StudioAccentRed else InkSecondary,
                animationSpec = StudioMotion.ColorSpec,
                label = "glyph_active_badge_fg",
            )
            Surface(
                color = badgeBg,
                shape = RoundedCornerShape(999.dp),
            ) {
                Text(
                    text = activeLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = badgeFg,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                    maxLines = 1,
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            GlyphActionPill(
                label = stringResource(R.string.source_glyph_original),
                icon = StudioIcons.Apps,
                selected = customGlyphId == null,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSelectOriginal()
                },
                modifier = Modifier.weight(1f),
            )
            GlyphActionPill(
                label = stringResource(R.string.source_glyph_pick_image),
                icon = StudioIcons.Image,
                selected = customGlyphId?.startsWith(StudioGlyphLibrary.PREFIX_FILE) == true,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onPickCustomGlyph()
                },
                modifier = Modifier.weight(1f),
            )
        }

        val catScrollState = rememberScrollState()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .softHorizontalEdgeFade(scrollState = catScrollState, fadeWidth = 10.dp)
                .horizontalScroll(catScrollState),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            GlyphCategory.entries.forEach { category ->
                val isCatSelected = category == selectedCategory
                val interaction = remember(category) { MutableInteractionSource() }
                val bg by animateColorAsState(
                    targetValue = if (isCatSelected) InkPrimary else SurfaceHigh,
                    animationSpec = StudioMotion.ColorSpec,
                    label = "glyph_cat_bg",
                )
                val fg by animateColorAsState(
                    targetValue = if (isCatSelected) AmoledBlack else InkSecondary,
                    animationSpec = StudioMotion.ColorSpec,
                    label = "glyph_cat_fg",
                )
                Box(
                    modifier = Modifier
                        .height(30.dp)
                        .bouncyPress(interaction, pressedScale = 0.92f)
                        .clip(RoundedCornerShape(999.dp))
                        .background(bg)
                        .clickable(
                            interactionSource = interaction,
                            indication = LocalIndication.current,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                selectedCategory = category
                            },
                        )
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = category.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (isCatSelected) FontWeight.SemiBold else FontWeight.Medium,
                        color = fg,
                        maxLines = 1,
                    )
                }
            }
        }

        AnimatedContent(
            targetState = selectedCategory,
            transitionSpec = {
                fadeIn(tween(170, easing = FastOutSlowInEasing)) togetherWith fadeOut(tween(110))
            },
            label = "glyph_category_grid",
        ) { category ->
            val glyphs = remember(category) { StudioGlyphLibrary.byCategory(category) }
            val columns = remember(glyphs) { glyphs.chunked(2) }
            val gridScrollState = rememberScrollState()

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .softHorizontalEdgeFade(scrollState = gridScrollState, fadeWidth = 12.dp)
                    .horizontalScroll(gridScrollState),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                columns.forEach { pair ->
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        pair.forEach { glyph ->
                            val glyphKey = "${StudioGlyphLibrary.PREFIX_BUILTIN}${glyph.id}"
                            BuiltinGlyphTile(
                                glyph = glyph,
                                selected = customGlyphId == glyphKey,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelectBuiltin(glyphKey)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GlyphActionPill(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val bg by animateColorAsState(
        targetValue = if (selected) StudioAccentRedTint else SurfaceHigh,
        animationSpec = StudioMotion.ColorSpec,
        label = "glyph_action_bg",
    )
    val border by animateColorAsState(
        targetValue = if (selected) StudioAccentRed else Color.White.copy(alpha = 0.07f),
        animationSpec = StudioMotion.ColorSpec,
        label = "glyph_action_border",
    )
    Surface(
        color = bg,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(if (selected) 1.25.dp else 1.dp, border),
        modifier = modifier
            .height(40.dp)
            .bouncyPress(interaction, pressedScale = 0.94f)
            .clip(RoundedCornerShape(14.dp))
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClick = onClick,
            ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) StudioAccentRed else InkSecondary,
                modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) InkPrimary else InkSecondary,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
private fun BuiltinGlyphTile(
    glyph: BuiltinGlyph,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val interaction = remember(glyph.id) { MutableInteractionSource() }
    val vector = remember(glyph.id) { StudioGlyphLibrary.toImageVector(glyph) }
    val bg by animateColorAsState(
        targetValue = if (selected) StudioAccentRed.copy(alpha = 0.20f) else SurfaceHigh,
        animationSpec = StudioMotion.ColorSpec,
        label = "glyph_tile_bg",
    )
    val border by animateColorAsState(
        targetValue = if (selected) StudioAccentRed else Color.White.copy(alpha = 0.05f),
        animationSpec = StudioMotion.ColorSpec,
        label = "glyph_tile_border",
    )
    val iconTint by animateColorAsState(
        targetValue = if (selected) InkPrimary else InkSecondary,
        animationSpec = StudioMotion.ColorSpec,
        label = "glyph_tile_tint",
    )
    val tileScale by animateFloatAsState(
        targetValue = if (selected) 1.04f else 1f,
        animationSpec = StudioMotion.ExpressiveSpring,
        label = "glyph_tile_scale",
    )

    Surface(
        color = bg,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, border),
        modifier = Modifier
            .width(66.dp)
            .height(62.dp)
            .graphicsLayer {
                scaleX = tileScale
                scaleY = tileScale
            }
            .bouncyPress(interaction, pressedScale = 0.90f)
            .clip(RoundedCornerShape(16.dp))
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClick = onClick,
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 4.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = vector,
                contentDescription = glyph.label,
                tint = iconTint,
                modifier = Modifier.size(22.dp),
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = glyph.label,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                color = if (selected) InkPrimary else InkSecondary,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
