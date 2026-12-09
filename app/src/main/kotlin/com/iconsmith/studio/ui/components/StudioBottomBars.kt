package com.iconsmith.studio.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iconsmith.studio.R
import com.iconsmith.studio.ui.main.StudioTab
import com.iconsmith.studio.ui.theme.AmoledBlack
import com.iconsmith.studio.ui.theme.HairlineDivider
import com.iconsmith.studio.ui.theme.InkMuted
import com.iconsmith.studio.ui.theme.InkPrimary
import com.iconsmith.studio.ui.theme.InkSecondary
import com.iconsmith.studio.ui.theme.StudioAccentRed
import com.iconsmith.studio.ui.theme.SurfaceContainer
import com.iconsmith.studio.ui.theme.SurfaceHigh
import com.iconsmith.studio.ui.theme.SurfaceLow
import com.iconsmith.studio.ui.theme.TabularValueStyle
import kotlin.math.roundToInt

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
        !supportsDirectApkInstall -> stringResource(R.string.cta_export, appCount)
        isPackInstalled -> stringResource(R.string.cta_update, appCount)
        else -> stringResource(R.string.cta_build, appCount)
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
            AnimatedVisibility(
                visible = isBuilding,
                enter = expandVertically(StudioMotion.SpatialSizeSpring) + fadeIn(tween(180)),
                exit = shrinkVertically(StudioMotion.SpatialSizeSpring) + fadeOut(tween(130)),
            ) {
                Surface(
                    color = SurfaceContainer,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.06f)),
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
                                text = buildStatusText ?: stringResource(R.string.building_pack_fallback),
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
                Surface(
                    color = SurfaceContainer,
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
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
                                        imageVector = if (tab == StudioTab.ICONS) StudioIcons.Apps else StudioIcons.Tune,
                                        contentDescription = null,
                                        tint = pillFg,
                                        modifier = Modifier.size(19.dp),
                                    )
                                    Text(
                                        text = if (tab == StudioTab.ICONS) {
                                            stringResource(R.string.tab_icons)
                                        } else {
                                            stringResource(R.string.tab_style)
                                        },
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
                    AnimatedContent(
                        targetState = compactCtaLabel,
                        transitionSpec = {
                            (fadeIn(tween(150)) + slideInVertically { it / 3 }) togetherWith
                                (fadeOut(tween(110)) + slideOutVertically { -it / 3 })
                        },
                        label = "cta_label_transition",
                    ) { labelText ->
                        Text(
                            text = labelText,
                            style = MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                AnimatedVisibility(
                    visible = showApplyButton,
                    enter = scaleIn(StudioMotion.ExpressiveSpring) + fadeIn(tween(160)),
                    exit = scaleOut(tween(120)) + fadeOut(tween(120)),
                ) {
                    val applyCd = stringResource(R.string.apply_pack_cd)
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
                            imageVector = StudioIcons.Check,
                            contentDescription = applyCd,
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
    showDiagnosticExport: Boolean = true,
    onCancel: () -> Unit,
    onClearSelection: () -> Unit,
    onApplyStyleSelected: () -> Unit = {},
    onResetSelected: () -> Unit = {},
    onExportSelected: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cancelInteraction = remember { MutableInteractionSource() }
    val clearInteraction = remember { MutableInteractionSource() }
    val applyInteraction = remember { MutableInteractionSource() }
    val resetInteraction = remember { MutableInteractionSource() }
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
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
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
                            imageVector = StudioIcons.Close,
                            contentDescription = stringResource(R.string.cancel_selection_cd),
                            modifier = Modifier.size(20.dp),
                        )
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(1.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.selection_count, selectedCount),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = InkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = stringResource(R.string.selection_hint),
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
                                .height(38.dp)
                                .bouncyPress(clearInteraction, pressedScale = 0.93f)
                                .clip(RoundedCornerShape(999.dp))
                                .clickable(
                                    interactionSource = clearInteraction,
                                    indication = LocalIndication.current,
                                    onClick = onClearSelection,
                                ),
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 12.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = stringResource(R.string.action_clear),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = InkPrimary,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                }

                val canAct = selectedCount > 0 && !isBuilding
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(
                        onClick = onApplyStyleSelected,
                        enabled = canAct,
                        interactionSource = applyInteraction,
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .bouncyPress(applyInteraction, enabled = canAct, pressedScale = 0.95f),
                        shape = RoundedCornerShape(999.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = StudioAccentRed,
                            contentColor = InkPrimary,
                            disabledContainerColor = SurfaceContainer,
                            disabledContentColor = InkMuted,
                        ),
                    ) {
                        Text(
                            text = stringResource(R.string.bulk_apply_style),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }

                    Button(
                        onClick = onResetSelected,
                        enabled = canAct,
                        interactionSource = resetInteraction,
                        modifier = Modifier
                            .height(44.dp)
                            .bouncyPress(resetInteraction, enabled = canAct, pressedScale = 0.95f),
                        shape = RoundedCornerShape(999.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SurfaceHigh,
                            contentColor = InkPrimary,
                            disabledContainerColor = SurfaceContainer,
                            disabledContentColor = InkMuted,
                        ),
                    ) {
                        Text(
                            text = stringResource(R.string.bulk_reset),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }

                    if (showDiagnosticExport) {
                        Button(
                            onClick = onExportSelected,
                            enabled = canAct,
                            interactionSource = exportInteraction,
                            modifier = Modifier
                                .height(44.dp)
                                .bouncyPress(exportInteraction, enabled = canAct, pressedScale = 0.95f),
                            shape = RoundedCornerShape(999.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = SurfaceContainer,
                                contentColor = InkPrimary,
                                disabledContainerColor = SurfaceContainer,
                                disabledContentColor = InkMuted,
                            ),
                        ) {
                            Text(
                                text = stringResource(R.string.bulk_export, selectedCount),
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }
        }
    }
}
