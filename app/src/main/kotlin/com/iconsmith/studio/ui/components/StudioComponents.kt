package com.iconsmith.studio.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.createBitmap
import com.iconsmith.studio.data.InstalledAppInfo
import com.iconsmith.studio.engine.IconShape
import com.iconsmith.studio.engine.IconColorMath
import com.iconsmith.studio.engine.IconStyleConfig
import com.iconsmith.studio.engine.IconStyleRenderer
import com.iconsmith.studio.engine.SceneShape
import com.iconsmith.studio.engine.SolidColorSwatches
import com.iconsmith.studio.ui.main.StudioTab
import com.iconsmith.studio.ui.theme.AmoledBlack
import com.iconsmith.studio.ui.theme.HairlineDivider
import com.iconsmith.studio.ui.theme.InkMuted
import com.iconsmith.studio.ui.theme.InkPrimary
import com.iconsmith.studio.ui.theme.InkSecondary
import com.iconsmith.studio.ui.theme.StudioAccentRed
import com.iconsmith.studio.ui.theme.StudioAccentRedTint
import com.iconsmith.studio.ui.theme.SurfaceContainer
import com.iconsmith.studio.ui.theme.SurfaceHigh
import com.iconsmith.studio.ui.theme.SurfaceLow
import com.iconsmith.studio.ui.theme.TabularValueStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

internal object StudioMotion {
    val PressSpring = spring<Float>(dampingRatio = 0.72f, stiffness = 980f)
    val PillSlideSpring = spring<Float>(dampingRatio = 0.82f, stiffness = 620f)
    val ColorSpec = tween<Color>(durationMillis = 140, easing = FastOutSlowInEasing)
    val ShapeMorphSpring = spring<Dp>(dampingRatio = 0.80f, stiffness = 580f)
    val CrossfadeSpec = tween<Float>(durationMillis = 120, easing = FastOutSlowInEasing)
}

val LocalDragLockSetter = staticCompositionLocalOf<(Boolean) -> Unit> { {} }

fun Modifier.bouncyPress(
    interactionSource: MutableInteractionSource,
    enabled: Boolean = true,
    pressedScale: Float = 0.94f,
): Modifier = composed {
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (enabled && isPressed) pressedScale else 1f,
        animationSpec = StudioMotion.PressSpring,
        label = "bounce_press",
    )
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Draws lightweight AMOLED edge scrims over scroll views without forcing a full-screen
 * offscreen compositing FBO on every scroll frame.
 */
fun Modifier.softVerticalEdgeFade(
    topFade: Dp = 8.dp,
    bottomFade: Dp = 12.dp,
): Modifier = drawWithContent {
    drawContent()
    val topPx = topFade.toPx()
    val bottomPx = bottomFade.toPx()
    if (size.height > (topPx + bottomPx) * 1.4f) {
        if (topPx > 0f) {
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(AmoledBlack.copy(alpha = 0.85f), Color.Transparent),
                    startY = 0f,
                    endY = topPx,
                ),
                topLeft = Offset.Zero,
                size = Size(size.width, topPx),
            )
        }
        if (bottomPx > 0f) {
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color.Transparent, AmoledBlack.copy(alpha = 0.92f)),
                    startY = size.height - bottomPx,
                    endY = size.height,
                ),
                topLeft = Offset(0f, size.height - bottomPx),
                size = Size(size.width, bottomPx),
            )
        }
    }
}

fun Modifier.softHorizontalEdgeFade(
    scrollState: ScrollState,
    fadeWidth: Dp = 12.dp,
): Modifier = softHorizontalEdgeFade(
    fadeWidth = fadeWidth,
    fadeLeft = scrollState.canScrollBackward,
    fadeRight = scrollState.canScrollForward,
)

fun Modifier.softHorizontalEdgeFade(
    fadeWidth: Dp = 12.dp,
    fadeLeft: Boolean = true,
    fadeRight: Boolean = true,
): Modifier =
    if (!fadeLeft && !fadeRight) {
        this
    } else {
        graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen).drawWithContent {
            drawContent()
            val fadePx = fadeWidth.toPx()
            if (size.width > fadePx * 2.5f && fadePx > 0f) {
                val frac = (fadePx / size.width).coerceIn(0f, 0.20f)
                val leftColor = if (fadeLeft) Color.Transparent else Color.Black
                val rightColor = if (fadeRight) Color.Transparent else Color.Black
                drawRect(
                    brush = Brush.horizontalGradient(
                        0f to leftColor,
                        frac to Color.Black,
                        1f - frac to Color.Black,
                        1f to rightColor,
                    ),
                    blendMode = BlendMode.DstIn,
                )
            }
        }
    }

@Composable
fun RenderedIconStage(
    bitmap: Bitmap?,
    contentDescription: String?,
    placeholderSize: Dp,
    modifier: Modifier = Modifier,
) {
    val safeBitmap = bitmap?.takeUnless { it.isRecycled }
    Crossfade(
        targetState = safeBitmap,
        animationSpec = StudioMotion.CrossfadeSpec,
        label = "icon_stage_fade",
        modifier = modifier,
    ) { current ->
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            if (current != null && !current.isRecycled) {
                Image(
                    bitmap = current.asImageBitmap(),
                    contentDescription = contentDescription,
                    filterQuality = FilterQuality.High,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(placeholderSize)
                        .clip(CircleShape)
                        .background(SurfaceContainer),
                )
            }
        }
    }
}

fun IconStyleConfig.isOneUiThemeParkPreset(): Boolean =
    shape == IconShape.NO_MASK && !subtleBorder

@Composable
fun AmoledSectionCard(
    title: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = SurfaceLow,
        shape = RoundedCornerShape(24.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = InkPrimary,
                )
                if (trailing != null) {
                    trailing()
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
            content()
        }
    }
}

@Composable
fun <T> ConnectedSegmentBar(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    labelProvider: (T) -> String,
    modifier: Modifier = Modifier,
    accentRed: Boolean = false,
) {
    val pillColor by animateColorAsState(
        targetValue = if (accentRed) StudioAccentRed else InkPrimary,
        animationSpec = StudioMotion.ColorSpec,
        label = "seg_active_pill",
    )
    val haptic = LocalHapticFeedback.current

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = SurfaceContainer,
        shape = RoundedCornerShape(999.dp),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(5.dp),
        ) {
            val count = options.size.coerceAtLeast(1)
            val gap = 4.dp
            val segmentWidth = ((maxWidth - gap * (count - 1)) / count).coerceAtLeast(0.dp)
            val selectedIndex = options.indexOf(selected).coerceAtLeast(0)
            val density = LocalDensity.current
            val targetOffsetPx = with(density) { ((segmentWidth + gap) * selectedIndex).toPx() }
            val animatedOffsetPx by animateFloatAsState(
                targetValue = targetOffsetPx,
                animationSpec = StudioMotion.PillSlideSpring,
                label = "seg_slide_px",
            )

            Box(
                modifier = Modifier
                    .width(segmentWidth)
                    .height(48.dp)
                    .graphicsLayer { translationX = animatedOffsetPx }
                    .clip(RoundedCornerShape(999.dp))
                    .background(pillColor),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(gap),
            ) {
                options.forEach { option ->
                    val isSelected = option == selected
                    val interactionSource = remember(option) { MutableInteractionSource() }
                    val fg by animateColorAsState(
                        targetValue = when {
                            isSelected && accentRed -> InkPrimary
                            isSelected -> AmoledBlack
                            else -> InkSecondary
                        },
                        animationSpec = StudioMotion.ColorSpec,
                        label = "seg_fg",
                    )

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .bouncyPress(interactionSource, pressedScale = 0.95f)
                            .clip(RoundedCornerShape(999.dp))
                            .clickable(
                                interactionSource = interactionSource,
                                indication = LocalIndication.current,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelect(option)
                                },
                            )
                            .padding(horizontal = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = labelProvider(option),
                            style = MaterialTheme.typography.labelLarge.copy(fontSize = 14.sp),
                            color = fg,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun <T> MorphShapeRow(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    labelProvider: (T) -> String,
    iconContent: @Composable (option: T, tint: Color) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { option ->
            val isSelected = option == selected
            val interactionSource = remember(option) { MutableInteractionSource() }
            val cornerRadius by animateDpAsState(
                targetValue = if (isSelected) 16.dp else 24.dp,
                animationSpec = StudioMotion.ShapeMorphSpring,
                label = "morph_radius",
            )
            val bg by animateColorAsState(
                targetValue = if (isSelected) InkPrimary else SurfaceContainer,
                animationSpec = StudioMotion.ColorSpec,
                label = "morph_bg",
            )
            val ink by animateColorAsState(
                targetValue = if (isSelected) AmoledBlack else InkSecondary,
                animationSpec = StudioMotion.ColorSpec,
                label = "morph_ink",
            )

            Surface(
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 68.dp)
                    .bouncyPress(interactionSource, pressedScale = 0.93f)
                    .clip(RoundedCornerShape(cornerRadius))
                    .clickable(
                        interactionSource = interactionSource,
                        indication = LocalIndication.current,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(option)
                        },
                    ),
                color = bg,
                shape = RoundedCornerShape(cornerRadius),
            ) {
                Column(
                    modifier = Modifier.padding(vertical = 14.dp, horizontal = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    iconContent(option, ink)
                    Text(
                        text = labelProvider(option),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp),
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        color = ink,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
fun MaterialSliderRow(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    steps: Int = 0,
    accentRed: Boolean = false,
) {
    val activeColor = if (accentRed) StudioAccentRed else InkPrimary
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = InkPrimary,
            )
            Surface(
                color = SurfaceContainer,
                shape = RoundedCornerShape(999.dp),
            ) {
                Text(
                    text = valueText,
                    style = TabularValueStyle,
                    color = InkSecondary,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                )
            }
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            steps = steps,
            colors = SliderDefaults.colors(
                thumbColor = activeColor,
                activeTrackColor = activeColor,
                inactiveTrackColor = SurfaceHigh,
                activeTickColor = AmoledBlack.copy(alpha = 0.45f),
                inactiveTickColor = InkMuted.copy(alpha = 0.45f),
            ),
        )
    }
}

@Composable
fun MaterialSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    accentRed: Boolean = false,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current
    val rowBg by animateColorAsState(
        targetValue = if (checked && accentRed) StudioAccentRedTint else SurfaceContainer,
        animationSpec = StudioMotion.ColorSpec,
        label = "switch_row_bg",
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .bouncyPress(interactionSource, pressedScale = 0.97f)
            .clip(RoundedCornerShape(20.dp))
            .toggleable(
                value = checked,
                role = Role.Switch,
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onValueChange = { next ->
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onCheckedChange(next)
                },
            ),
        color = rowBg,
        shape = RoundedCornerShape(20.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = InkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = InkMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Switch(
                checked = checked,
                onCheckedChange = null,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = if (accentRed) InkPrimary else AmoledBlack,
                    checkedTrackColor = if (accentRed) StudioAccentRed else InkPrimary,
                    uncheckedThumbColor = InkSecondary,
                    uncheckedTrackColor = SurfaceHigh,
                    uncheckedBorderColor = Color.Transparent,
                ),
            )
        }
    }
}

@Composable
fun FloatingAppIconTile(
    app: InstalledAppInfo,
    config: IconStyleConfig,
    isOverridden: Boolean,
    showOriginalBadge: Boolean,
    peekPreview: (InstalledAppInfo, IconStyleConfig) -> Bitmap?,
    loadPreview: suspend (InstalledAppInfo, IconStyleConfig) -> Bitmap?,
    loadOriginalDrawable: (InstalledAppInfo) -> Drawable?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selectionMode: Boolean = false,
    isSelectedForDiagnostic: Boolean = false,
) {
    val renderedBitmap = rememberRenderedIconBitmap(
        app = app,
        config = config,
        peekPreview = peekPreview,
        loadPreview = loadPreview,
    )
    val originalThumb = rememberOriginalThumbBitmap(
        app = app,
        enabled = showOriginalBadge && !selectionMode,
        sizePx = 96,
        loadOriginalDrawable = loadOriginalDrawable,
    )
    val interactionSource = remember { MutableInteractionSource() }
    val tileShape = RoundedCornerShape(20.dp)
    val tileBg by animateColorAsState(
        targetValue = if (selectionMode && isSelectedForDiagnostic) {
            StudioAccentRedTint.copy(alpha = 0.25f)
        } else {
            Color.Transparent
        },
        animationSpec = StudioMotion.ColorSpec,
        label = "tile_selection_bg",
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .bouncyPress(interactionSource, pressedScale = 0.92f)
            .clip(tileShape)
            .background(tileBg, tileShape)
            .then(
                if (selectionMode && isSelectedForDiagnostic) {
                    Modifier.border(1.5.dp, StudioAccentRed, tileShape)
                } else {
                    Modifier
                },
            )
            .then(
                if (selectionMode) {
                    Modifier.semantics { selected = isSelectedForDiagnostic }
                } else {
                    Modifier
                },
            )
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = onClick,
            )
            .padding(horizontal = 4.dp, vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier.size(62.dp),
            contentAlignment = Alignment.Center,
        ) {
            RenderedIconStage(
                bitmap = renderedBitmap,
                contentDescription = app.label,
                placeholderSize = 54.dp,
                modifier = Modifier.fillMaxSize(),
            )

            androidx.compose.animation.AnimatedVisibility(
                visible = !selectionMode && originalThumb != null,
                enter = scaleIn(animationSpec = spring(dampingRatio = 0.70f, stiffness = 700f)) + fadeIn(tween(120)),
                exit = scaleOut(animationSpec = tween(100)) + fadeOut(tween(100)),
                modifier = Modifier.align(Alignment.BottomEnd),
            ) {
                val thumb = originalThumb?.takeUnless { it.isRecycled }
                if (thumb != null) {
                    Image(
                        bitmap = thumb.asImageBitmap(),
                        contentDescription = null,
                        filterQuality = FilterQuality.High,
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .border(1.5.dp, AmoledBlack, CircleShape),
                    )
                }
            }

            if (selectionMode) {
                val indicatorBg by animateColorAsState(
                    targetValue = if (isSelectedForDiagnostic) {
                        StudioAccentRed
                    } else {
                        AmoledBlack.copy(alpha = 0.72f)
                    },
                    animationSpec = StudioMotion.ColorSpec,
                    label = "diag_check_bg",
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(indicatorBg)
                        .then(
                            if (!isSelectedForDiagnostic) {
                                Modifier.border(1.5.dp, InkMuted, CircleShape)
                            } else {
                                Modifier
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isSelectedForDiagnostic) {
                        Icon(
                            imageVector = Icons.Outlined.Check,
                            contentDescription = null,
                            tint = InkPrimary,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = app.label,
            style = MaterialTheme.typography.bodySmall,
            color = InkPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun FloatingBottomActionBar(
    activeTab: StudioTab,
    onSelectTab: (StudioTab) -> Unit,
    appCount: Int,
    isPackInstalled: Boolean,
    supportsDirectApkInstall: Boolean,
    fullActionDescription: String,
    isBuilding: Boolean,
    buildStatusText: String?,
    buildProgress: Float,
    showApplyButton: Boolean,
    onPrimaryClick: () -> Unit,
    onGuideClick: () -> Unit,
    modifier: Modifier = Modifier,
    pageProgress: Float? = null,
) {
    val animatedBuildProgress by animateFloatAsState(
        targetValue = buildProgress.coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.92f, stiffness = 380f),
        label = "build_progress_smooth",
    )
    val compactCtaLabel = when {
        isBuilding -> "${(buildProgress.coerceIn(0f, 1f) * 100).roundToInt()}%"
        !supportsDirectApkInstall -> "Export ($appCount)"
        isPackInstalled -> "Update ($appCount)"
        else -> "Build ($appCount)"
    }
    val ctaInteraction = remember { MutableInteractionSource() }
    val applyInteraction = remember { MutableInteractionSource() }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(AmoledBlack),
    ) {
        HorizontalDivider(thickness = 0.5.dp, color = HairlineDivider)

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(top = 10.dp, bottom = 12.dp),
        ) {
            if (isBuilding) {
                Surface(
                    color = SurfaceContainer,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp),
                ) {
                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = buildStatusText ?: "Building icon pack...",
                                style = MaterialTheme.typography.bodySmall,
                                color = InkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "${(animatedBuildProgress * 100).roundToInt()}%",
                                style = TabularValueStyle,
                                color = StudioAccentRed,
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = { animatedBuildProgress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(5.dp)
                                .clip(RoundedCornerShape(999.dp)),
                            color = StudioAccentRed,
                            trackColor = SurfaceHigh,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Material 3 Floating Tab Capsule synced live to horizontal pager offset
                Surface(
                    color = SurfaceContainer,
                    shape = RoundedCornerShape(999.dp),
                ) {
                    val tabBounds = remember { mutableStateMapOf<StudioTab, Pair<Float, Float>>() }
                    val iconsBounds = tabBounds[StudioTab.ICONS]
                    val styleBounds = tabBounds[StudioTab.STYLE]
                    val activeBounds = tabBounds[activeTab]

                    val livePair = if (pageProgress != null && iconsBounds != null && styleBounds != null) {
                        val t = pageProgress.coerceIn(0f, 1f)
                        val x = iconsBounds.first + (styleBounds.first - iconsBounds.first) * t
                        val w = iconsBounds.second + (styleBounds.second - iconsBounds.second) * t
                        x to w
                    } else {
                        null
                    }

                    val springX by animateFloatAsState(
                        targetValue = activeBounds?.first ?: 0f,
                        animationSpec = StudioMotion.PillSlideSpring,
                        label = "tab_pill_x",
                    )
                    val springW by animateFloatAsState(
                        targetValue = activeBounds?.second ?: 0f,
                        animationSpec = StudioMotion.PillSlideSpring,
                        label = "tab_pill_w",
                    )
                    val pillX = livePair?.first ?: springX
                    val pillW = livePair?.second ?: springW
                    val density = LocalDensity.current

                    Box(modifier = Modifier.padding(4.dp)) {
                        if (pillW > 0f) {
                            Box(
                                modifier = Modifier
                                    .width(with(density) { pillW.toDp() })
                                    .height(52.dp)
                                    .graphicsLayer { translationX = pillX }
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(InkPrimary),
                            )
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            StudioTab.entries.forEach { tab ->
                                val selected = tab == activeTab
                                val interactionSource = remember(tab) { MutableInteractionSource() }
                                val pillFg by animateColorAsState(
                                    targetValue = if (selected) AmoledBlack else InkSecondary,
                                    animationSpec = StudioMotion.ColorSpec,
                                    label = "nav_pill_fg",
                                )
                                Row(
                                    modifier = Modifier
                                        .height(52.dp)
                                        .onGloballyPositioned { coords ->
                                            tabBounds[tab] =
                                                coords.positionInParent().x to coords.size.width.toFloat()
                                        }
                                        .bouncyPress(interactionSource, pressedScale = 0.94f)
                                        .clip(RoundedCornerShape(999.dp))
                                        .clickable(
                                            interactionSource = interactionSource,
                                            indication = LocalIndication.current,
                                            onClick = { onSelectTab(tab) },
                                        )
                                        .padding(horizontal = 16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                                ) {
                                    Icon(
                                        imageVector = if (tab == StudioTab.ICONS) Icons.Outlined.Apps else Icons.Outlined.Tune,
                                        contentDescription = null,
                                        tint = pillFg,
                                        modifier = Modifier.size(19.dp),
                                    )
                                    Text(
                                        text = if (tab == StudioTab.ICONS) "Icons" else "Style",
                                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp),
                                        color = pillFg,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                            }
                        }
                    }
                }

                // Larger Primary Material 3 Pill CTA
                Button(
                    onClick = onPrimaryClick,
                    enabled = !isBuilding && appCount > 0,
                    interactionSource = ctaInteraction,
                    modifier = Modifier
                        .weight(1f)
                        .height(60.dp)
                        .bouncyPress(ctaInteraction, enabled = !isBuilding && appCount > 0, pressedScale = 0.95f)
                        .semantics { contentDescription = fullActionDescription },
                    shape = RoundedCornerShape(999.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = StudioAccentRed,
                        contentColor = InkPrimary,
                        disabledContainerColor = SurfaceContainer,
                        disabledContentColor = InkMuted,
                    ),
                ) {
                    Text(
                        text = compactCtaLabel,
                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (showApplyButton) {
                    FilledTonalIconButton(
                        onClick = onGuideClick,
                        interactionSource = applyInteraction,
                        modifier = Modifier
                            .size(60.dp)
                            .bouncyPress(applyInteraction, pressedScale = 0.90f),
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = SurfaceHigh,
                            contentColor = InkPrimary,
                        ),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Check,
                            contentDescription = "Apply pack",
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun DiagnosticSelectionBottomBar(
    selectedCount: Int,
    isBuilding: Boolean,
    onCancel: () -> Unit,
    onClearSelection: () -> Unit,
    onExportSelected: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cancelInteraction = remember { MutableInteractionSource() }
    val clearInteraction = remember { MutableInteractionSource() }
    val exportInteraction = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp)
            .padding(top = 10.dp, bottom = 12.dp),
    ) {
        Surface(
            color = SurfaceLow,
            shape = RoundedCornerShape(30.dp),
            border = BorderStroke(1.dp, HairlineDivider),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalIconButton(
                    onClick = onCancel,
                    interactionSource = cancelInteraction,
                    modifier = Modifier
                        .size(44.dp)
                        .bouncyPress(cancelInteraction, pressedScale = 0.90f),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = SurfaceContainer,
                        contentColor = InkPrimary,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Cancel selection",
                        modifier = Modifier.size(20.dp),
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    Text(
                        text = "$selectedCount selected",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = InkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "Tap icons to include",
                        style = MaterialTheme.typography.bodySmall,
                        color = InkSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (selectedCount > 0) {
                    Surface(
                        color = SurfaceContainer,
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier
                            .height(40.dp)
                            .bouncyPress(clearInteraction, pressedScale = 0.93f)
                            .clip(RoundedCornerShape(999.dp))
                            .clickable(
                                interactionSource = clearInteraction,
                                indication = LocalIndication.current,
                                onClick = onClearSelection,
                            ),
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "Clear",
                                style = MaterialTheme.typography.labelMedium,
                                color = InkPrimary,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }

                val canExport = selectedCount > 0 && !isBuilding
                Button(
                    onClick = onExportSelected,
                    enabled = canExport,
                    interactionSource = exportInteraction,
                    modifier = Modifier
                        .height(48.dp)
                        .bouncyPress(exportInteraction, enabled = canExport, pressedScale = 0.95f),
                    shape = RoundedCornerShape(999.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = StudioAccentRed,
                        contentColor = InkPrimary,
                        disabledContainerColor = SurfaceContainer,
                        disabledContentColor = InkMuted,
                    ),
                ) {
                    Text(
                        text = if (selectedCount > 0) "Export ($selectedCount)" else "Export",
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

@Composable
fun ShapeGlyphIcon(
    shape: IconShape,
    tint: Color,
    modifier: Modifier = Modifier.size(21.dp),
) {
    Canvas(modifier = modifier) {
        val strokePx = 1.6.dp.toPx()
        val inset = strokePx
        val side = (size.minDimension - inset * 2f).coerceAtLeast(2f)
        val stroke = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f

        when (shape) {
            IconShape.CIRCLE -> drawCircle(
                color = tint,
                radius = side * 0.5f,
                center = Offset(cx, cy),
                style = stroke,
            )
            IconShape.SQUIRCLE -> drawPath(
                path = buildSquirclePath(cx, cy, side * 0.5f),
                color = tint,
                style = stroke,
            )
            IconShape.ROUNDED_SQUARE -> {
                val r = side * 0.24f
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(cx - side * 0.5f, cy - side * 0.5f),
                    size = Size(side, side),
                    cornerRadius = CornerRadius(r, r),
                    style = stroke,
                )
            }
            IconShape.NO_MASK -> drawCornerReticle(cx, cy, side, tint, stroke)
        }
    }
}

@Composable
fun ShapeGlyphIcon(
    sceneShape: SceneShape,
    tint: Color,
    modifier: Modifier = Modifier.size(21.dp),
) {
    Canvas(modifier = modifier) {
        val strokePx = 1.6.dp.toPx()
        val inset = strokePx
        val side = (size.minDimension - inset * 2f).coerceAtLeast(2f)
        val stroke = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f

        when (sceneShape) {
            SceneShape.CIRCLE -> drawCircle(
                color = tint,
                radius = side * 0.45f,
                center = Offset(cx, cy),
                style = stroke,
            )
            SceneShape.SQUIRCLE -> drawPath(
                path = buildSquirclePath(cx, cy, side * 0.46f),
                color = tint,
                style = stroke,
            )
            SceneShape.ROUNDED_SQUARE -> {
                val half = side * 0.45f
                val r = side * 0.22f
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(cx - half, cy - half),
                    size = Size(half * 2f, half * 2f),
                    cornerRadius = CornerRadius(r, r),
                    style = stroke,
                )
            }
            SceneShape.SQUARE -> {
                val half = side * 0.44f
                drawRect(
                    color = tint,
                    topLeft = Offset(cx - half, cy - half),
                    size = Size(half * 2f, half * 2f),
                    style = stroke,
                )
            }
        }
    }
}

private fun DrawScope.drawCornerReticle(
    cx: Float,
    cy: Float,
    side: Float,
    tint: Color,
    stroke: Stroke,
) {
    val left = cx - side * 0.5f
    val top = cy - side * 0.5f
    val right = cx + side * 0.5f
    val bottom = cy + side * 0.5f
    val arm = side * 0.30f
    val corners = Path().apply {
        moveTo(left, top + arm)
        lineTo(left, top)
        lineTo(left + arm, top)

        moveTo(right - arm, top)
        lineTo(right, top)
        lineTo(right, top + arm)

        moveTo(right, bottom - arm)
        lineTo(right, bottom)
        lineTo(right - arm, bottom)

        moveTo(left + arm, bottom)
        lineTo(left, bottom)
        lineTo(left, bottom - arm)
    }
    drawPath(path = corners, color = tint, style = stroke)
}

private fun buildSquirclePath(cx: Float, cy: Float, radius: Float): Path {
    val handle = radius * 0.88f
    return Path().apply {
        moveTo(cx, cy - radius)
        cubicTo(cx + handle, cy - radius, cx + radius, cy - handle, cx + radius, cy)
        cubicTo(cx + radius, cy + handle, cx + handle, cy + radius, cx, cy + radius)
        cubicTo(cx - handle, cy + radius, cx - radius, cy + handle, cx - radius, cy)
        cubicTo(cx - radius, cy - handle, cx - handle, cy - radius, cx, cy - radius)
        close()
    }
}

fun drawableToThumb(drawable: Drawable, size: Int): Bitmap {
    val safeSize = size.coerceAtLeast(1)
    val bmp = createBitmap(safeSize, safeSize)
    val canvas = Canvas(bmp)
    IconStyleRenderer.drawDrawableSafely(drawable, canvas, 0, 0, safeSize, safeSize)
    bmp.setHasMipMap(true)
    return bmp
}

@Composable
fun rememberRenderedIconBitmap(
    app: InstalledAppInfo,
    config: IconStyleConfig,
    peekPreview: (InstalledAppInfo, IconStyleConfig) -> Bitmap?,
    loadPreview: suspend (InstalledAppInfo, IconStyleConfig) -> Bitmap?,
): Bitmap? {
    var renderedBitmap by remember(app.componentInfo) {
        mutableStateOf(peekPreview(app, config)?.takeUnless { it.isRecycled })
    }
    LaunchedEffect(app.componentInfo, config) {
        val cached = peekPreview(app, config)?.takeUnless { it.isRecycled }
        if (cached != null) {
            renderedBitmap = cached
        } else {
            // Brief coalesce delay avoids redundant full-icon re-renders while dragging color/size sliders.
            delay(40L)
            val next = loadPreview(app, config)?.takeUnless { it.isRecycled }
            if (next != null) {
                renderedBitmap = next
            }
        }
    }
    return renderedBitmap?.takeUnless { it.isRecycled }
}

@Composable
fun rememberOriginalThumbBitmap(
    app: InstalledAppInfo,
    enabled: Boolean,
    sizePx: Int,
    loadOriginalDrawable: (InstalledAppInfo) -> Drawable?,
): Bitmap? {
    val origBitmap by produceState<Bitmap?>(
        initialValue = null,
        app.componentInfo,
        enabled,
        sizePx,
    ) {
        value = if (enabled) {
            withContext(Dispatchers.Default) {
                loadOriginalDrawable(app)?.let { drawableToThumb(it, sizePx) }
            }
        } else {
            null
        }
    }
    return origBitmap?.takeUnless { it.isRecycled }
}

private enum class ColorTarget(val label: String) {
    BACKGROUND("Background"),
    ICON("Icon"),
}

@Composable
fun ColorCustomizationSection(
    bgColor: Int,
    glyphColor: Int,
    onSelectBgColor: (Int) -> Unit,
    onSelectGlyphColor: (Int) -> Unit,
    onSwapColors: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var target by rememberSaveable { mutableStateOf(ColorTarget.BACKGROUND) }
    var customExpanded by rememberSaveable { mutableStateOf(false) }

    val activeColor = if (target == ColorTarget.BACKGROUND) bgColor else glyphColor
    val onPickActive: (Int) -> Unit = { argb ->
        if (target == ColorTarget.BACKGROUND) {
            onSelectBgColor(argb)
        } else {
            onSelectGlyphColor(argb)
        }
    }

    val initialHsv = remember(target) { IconColorMath.argbToHsv(activeColor) }
    var hue by remember(target) { mutableFloatStateOf(initialHsv[0]) }
    var saturation by remember(target) { mutableFloatStateOf(initialHsv[1]) }
    var brightness by remember(target) { mutableFloatStateOf(initialHsv[2]) }

    LaunchedEffect(target, activeColor) {
        val hsv = IconColorMath.argbToHsv(activeColor)
        if (hsv[1] > 0.02f && hsv[2] > 0.02f) {
            hue = hsv[0]
        }
        saturation = hsv[1]
        brightness = hsv[2]
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Colors",
                    style = MaterialTheme.typography.labelMedium,
                    color = InkSecondary,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    SolidSwatchCircle(argb = bgColor, size = 14.dp)
                    SolidSwatchCircle(argb = glyphColor, size = 14.dp)
                }
            }

            val swapInteraction = remember { MutableInteractionSource() }
            Surface(
                color = SurfaceContainer,
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier
                    .height(34.dp)
                    .bouncyPress(swapInteraction, pressedScale = 0.92f)
                    .clip(RoundedCornerShape(999.dp))
                    .clickable(
                        interactionSource = swapInteraction,
                        indication = LocalIndication.current,
                        onClick = onSwapColors,
                    ),
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Swap",
                        style = MaterialTheme.typography.labelMedium,
                        color = InkPrimary,
                    )
                }
            }
        }

        ConnectedSegmentBar(
            options = ColorTarget.entries,
            selected = target,
            onSelect = { target = it },
            labelProvider = { it.label },
        )

        SolidColorSwatchGrid(
            selectedArgb = activeColor,
            onSelect = onPickActive,
        )

        val customInteraction = remember { MutableInteractionSource() }
        val customBorderColor by animateColorAsState(
            targetValue = if (customExpanded) StudioAccentRed else Color.White.copy(alpha = 0.10f),
            animationSpec = StudioMotion.ColorSpec,
            label = "custom_color_border",
        )
        val customBgColor by animateColorAsState(
            targetValue = if (customExpanded) SurfaceHigh else SurfaceContainer,
            animationSpec = StudioMotion.ColorSpec,
            label = "custom_color_bg",
        )

        Surface(
            color = customBgColor,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .bouncyPress(customInteraction, pressedScale = 0.96f)
                .clip(RoundedCornerShape(18.dp))
                .border(
                    width = if (customExpanded) 1.5.dp else 1.dp,
                    color = customBorderColor,
                    shape = RoundedCornerShape(18.dp),
                )
                .clickable(
                    interactionSource = customInteraction,
                    indication = LocalIndication.current,
                    onClick = { customExpanded = !customExpanded },
                ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SolidSwatchCircle(
                    argb = activeColor,
                    size = 28.dp,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Custom color",
                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 14.sp),
                        color = InkPrimary,
                        maxLines = 1,
                    )
                    Text(
                        text = IconColorMath.formatHexRgb(activeColor),
                        style = TabularValueStyle.copy(fontSize = 11.5.sp),
                        color = InkSecondary,
                        maxLines = 1,
                    )
                }
                Text(
                    text = if (customExpanded) "Done" else "Pick",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (customExpanded) StudioAccentRed else InkSecondary,
                )
            }
        }

        androidx.compose.animation.AnimatedVisibility(
            visible = customExpanded,
            enter = expandVertically(spring(dampingRatio = 0.86f, stiffness = 520f)) + fadeIn(tween(160)),
            exit = shrinkVertically(spring(dampingRatio = 0.94f, stiffness = 540f)) + fadeOut(tween(120)),
        ) {
            Surface(
                color = SurfaceContainer,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    SaturationValueSquare(
                        hue = hue,
                        saturation = saturation,
                        brightness = brightness,
                        onChange = { newSat, newVal ->
                            saturation = newSat
                            brightness = newVal
                            onPickActive(IconColorMath.hsvToArgb(hue, newSat, newVal))
                        },
                    )

                    SpectrumSliderBar(
                        label = "Hue",
                        valueText = "${hue.roundToInt()}°",
                        value = (hue / 360f).coerceIn(0f, 1f),
                        gradientColors = listOf(
                            Color(0xFFFF0000),
                            Color(0xFFFFFF00),
                            Color(0xFF00FF00),
                            Color(0xFF00FFFF),
                            Color(0xFF0000FF),
                            Color(0xFFFF00FF),
                            Color(0xFFFF0000),
                        ),
                        thumbColor = Color(IconColorMath.hsvToArgb(hue, 1f, 1f)),
                        onValueChange = { frac ->
                            val nextHue = (frac * 360f).coerceIn(0f, 360f)
                            hue = nextHue
                            val nextSat = if (saturation < 0.04f && brightness > 0.96f) 0.85f else saturation
                            val nextVal = if (brightness < 0.04f) 0.85f else brightness
                            saturation = nextSat
                            brightness = nextVal
                            onPickActive(IconColorMath.hsvToArgb(nextHue, nextSat, nextVal))
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun SaturationValueSquare(
    hue: Float,
    saturation: Float,
    brightness: Float,
    onChange: (saturation: Float, brightness: Float) -> Unit,
) {
    val pureHueColor = Color(IconColorMath.hsvToArgb(hue, 1f, 1f))
    val selectedColor = Color(IconColorMath.hsvToArgb(hue, saturation, brightness))
    val currentOnChange by rememberUpdatedState(onChange)
    val setDragLock = LocalDragLockSetter.current
    val haptic = LocalHapticFeedback.current

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(184.dp)
            .clip(RoundedCornerShape(18.dp))
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(
                        requireUnconsumed = false,
                        pass = PointerEventPass.Initial,
                    )
                    down.consume()
                    setDragLock(true)
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    fun emitAt(pos: Offset) {
                        val s = (pos.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        val v = (1f - pos.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                        currentOnChange(s, v)
                    }
                    try {
                        emitAt(down.position)
                        while (true) {
                            val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            event.changes.forEach { it.consume() }
                            if (!change.pressed) {
                                break
                            }
                            emitAt(change.position)
                        }
                    } finally {
                        setDragLock(false)
                    }
                }
            },
    ) {
        drawRect(
            brush = Brush.horizontalGradient(
                colors = listOf(Color.White, pureHueColor),
            ),
        )
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color.Transparent, Color.Black),
            ),
        )

        val thumbX = (saturation.coerceIn(0f, 1f) * size.width).coerceIn(0f, size.width)
        val thumbY = ((1f - brightness.coerceIn(0f, 1f)) * size.height).coerceIn(0f, size.height)
        val center = Offset(thumbX, thumbY)
        val thumbRadius = 12.5.dp.toPx()

        drawCircle(
            color = Color.Black.copy(alpha = 0.50f),
            radius = thumbRadius + 2.5.dp.toPx(),
            center = center,
        )
        drawCircle(
            color = selectedColor,
            radius = thumbRadius,
            center = center,
        )
        drawCircle(
            color = Color.White,
            radius = thumbRadius,
            center = center,
            style = Stroke(width = 2.8.dp.toPx()),
        )
    }
}

@Composable
private fun SpectrumSliderBar(
    label: String,
    valueText: String,
    value: Float,
    gradientColors: List<Color>,
    thumbColor: Color,
    onValueChange: (Float) -> Unit,
) {
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val setDragLock = LocalDragLockSetter.current
    val haptic = LocalHapticFeedback.current

    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = InkSecondary,
            )
            Text(
                text = valueText,
                style = TabularValueStyle,
                color = InkSecondary,
            )
        }

        val clamped = value.coerceIn(0f, 1f)
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .pointerInput(Unit) {
                    val thumbRadiusPx = 12.dp.toPx()
                    val trackWidthPx = (size.width - thumbRadiusPx * 2f).coerceAtLeast(1f)
                    awaitEachGesture {
                        val down = awaitFirstDown(
                            requireUnconsumed = false,
                            pass = PointerEventPass.Initial,
                        )
                        down.consume()
                        setDragLock(true)
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        fun emitAt(x: Float) {
                            val frac = ((x - thumbRadiusPx) / trackWidthPx).coerceIn(0f, 1f)
                            currentOnValueChange(frac)
                        }
                        try {
                            emitAt(down.position.x)
                            while (true) {
                                val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                event.changes.forEach { it.consume() }
                                if (!change.pressed) {
                                    break
                                }
                                emitAt(change.position.x)
                            }
                        } finally {
                            setDragLock(false)
                        }
                    }
                },
        ) {
            val thumbRadius = 12.dp.toPx()
            val trackHeight = 14.dp.toPx()
            val trackTop = (size.height - trackHeight) / 2f
            val trackLeft = thumbRadius
            val trackWidth = (size.width - thumbRadius * 2f).coerceAtLeast(1f)
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colors = gradientColors,
                    startX = trackLeft,
                    endX = trackLeft + trackWidth,
                ),
                topLeft = Offset(trackLeft, trackTop),
                size = Size(trackWidth, trackHeight),
                cornerRadius = CornerRadius(trackHeight / 2f, trackHeight / 2f),
            )
            val thumbCenterX = trackLeft + trackWidth * clamped
            val center = Offset(thumbCenterX, size.height / 2f)
            drawCircle(
                color = AmoledBlack,
                radius = thumbRadius + 2.dp.toPx(),
                center = center,
            )
            drawCircle(
                color = thumbColor,
                radius = thumbRadius,
                center = center,
            )
            drawCircle(
                color = InkPrimary,
                radius = thumbRadius - 1.dp.toPx(),
                center = center,
                style = Stroke(width = 2.2.dp.toPx()),
            )
        }
    }
}

@Composable
private fun SolidColorSwatchGrid(
    selectedArgb: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val rows = remember { SolidColorSwatches.ALL.chunked(6) }
    val selectedRgb = selectedArgb and 0x00FFFFFF
    val haptic = LocalHapticFeedback.current

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        rows.forEach { rowSwatches ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                rowSwatches.forEach { swatch ->
                    val isSelected = (swatch.argb and 0x00FFFFFF) == selectedRgb
                    val interactionSource = remember(swatch.name) { MutableInteractionSource() }
                    val scale by animateFloatAsState(
                        targetValue = if (isSelected) 1.08f else 1.0f,
                        animationSpec = StudioMotion.PressSpring,
                        label = "swatch_scale_${swatch.name}",
                    )
                    val ringColor by animateColorAsState(
                        targetValue = if (isSelected) InkPrimary else Color.Transparent,
                        animationSpec = StudioMotion.ColorSpec,
                        label = "swatch_ring_${swatch.name}",
                    )

                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                            }
                            .bouncyPress(interactionSource, pressedScale = 0.90f)
                            .clip(CircleShape)
                            .border(
                                width = if (isSelected) 2.5.dp else 0.dp,
                                color = ringColor,
                                shape = CircleShape,
                            )
                            .clickable(
                                interactionSource = interactionSource,
                                indication = LocalIndication.current,
                                role = Role.RadioButton,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelect(swatch.argb)
                                },
                            )
                            .semantics { contentDescription = swatch.name }
                            .padding(if (isSelected) 3.5.dp else 2.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        SolidSwatchCircle(
                            argb = swatch.argb,
                            size = 40.dp,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SolidSwatchCircle(
    argb: Int,
    size: Dp,
) {
    val isDark = IconColorMath.relativeLuminance(argb) < 0.14f
    val borderColor = if (isDark) Color.White.copy(alpha = 0.24f) else Color.Black.copy(alpha = 0.14f)
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(Color(IconColorMath.opaque(argb)))
            .border(1.dp, borderColor, CircleShape),
    )
}
