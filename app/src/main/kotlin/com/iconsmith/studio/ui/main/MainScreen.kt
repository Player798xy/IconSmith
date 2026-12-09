package com.iconsmith.studio.ui.main

import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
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
import androidx.compose.foundation.ScrollState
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.iconsmith.studio.R
import com.iconsmith.studio.distribution.AppUpdateInfo
import com.iconsmith.studio.engine.IconStyleMode
import com.iconsmith.studio.ui.components.AppInspectorSheet
import com.iconsmith.studio.ui.components.ApplyGuideSheet
import com.iconsmith.studio.ui.components.DiagnosticSelectionBottomBar
import com.iconsmith.studio.ui.components.FloatingAppIconTile
import com.iconsmith.studio.ui.components.FloatingBottomActionBar
import com.iconsmith.studio.ui.components.ICONSMITH_GITHUB_URL
import com.iconsmith.studio.ui.components.LocalDragLockSetter
import com.iconsmith.studio.ui.components.StudioIcons
import com.iconsmith.studio.ui.components.StudioMotion
import com.iconsmith.studio.ui.components.StyleTabContent
import com.iconsmith.studio.ui.components.bouncyPress
import com.iconsmith.studio.ui.components.openExternalUrl
import com.iconsmith.studio.ui.components.softHorizontalEdgeFade
import com.iconsmith.studio.ui.components.softVerticalEdgeFade
import com.iconsmith.studio.ui.theme.AmoledBlack
import com.iconsmith.studio.ui.theme.BrandWordmarkStyle
import com.iconsmith.studio.ui.theme.InkMuted
import com.iconsmith.studio.ui.theme.InkPrimary
import com.iconsmith.studio.ui.theme.InkSecondary
import com.iconsmith.studio.ui.theme.StudioAccentRed
import com.iconsmith.studio.ui.theme.StudioAccentRedTint
import com.iconsmith.studio.ui.theme.StatusGreen
import com.iconsmith.studio.ui.theme.SurfaceContainer
import com.iconsmith.studio.ui.theme.SurfaceHigh
import com.iconsmith.studio.ui.theme.SurfaceLow
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.abs

@Composable
fun MainScreen(
    modifier: Modifier = Modifier,
    viewModel: MainScreenViewModel = viewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val gridState = rememberLazyGridState()
    val styleScrollState = rememberScrollState()
    var isBottomBarVisible by remember { mutableStateOf(true) }
    val density = LocalDensity.current
    val bottomBarScrollConnection = remember(density) {
        val thresholdPx = with(density) { 18.dp.toPx() }
        var dragDelta = 0f
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (abs(consumed.y) > 0.5f) {
                    if ((consumed.y > 0f && dragDelta < 0f) || (consumed.y < 0f && dragDelta > 0f)) {
                        dragDelta = 0f
                    }
                    dragDelta += consumed.y
                    if (dragDelta <= -thresholdPx) {
                        isBottomBarVisible = false
                        dragDelta = 0f
                    } else if (dragDelta >= thresholdPx) {
                        isBottomBarVisible = true
                        dragDelta = 0f
                    }
                }
                return Offset.Zero
            }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshPackInstallStatus()
                val pendingApk = viewModel.peekPendingInstallApk()
                if (pendingApk != null && context.packageManager.canRequestPackageInstalls()) {
                    viewModel.consumePendingInstallApk()
                    viewModel.distributor.handleUnknownSourcesResult(
                        context = context,
                        pendingApk = pendingApk,
                        onFeedback = { message ->
                            coroutineScope.launch { snackbarHostState.showSnackbar(message) }
                        },
                    )
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val unknownSourcesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) {
        val apk = viewModel.consumePendingInstallApk()
        viewModel.distributor.handleUnknownSourcesResult(
            context = context,
            pendingApk = apk,
            onFeedback = { message ->
                coroutineScope.launch { snackbarHostState.showSnackbar(message) }
            },
        )
    }

    val backupExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        try {
            val payload = viewModel.buildBackupJson()
            val ok = context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(payload.toByteArray(Charsets.UTF_8))
                true
            } ?: false
            coroutineScope.launch {
                snackbarHostState.showSnackbar(
                    if (ok) "Exported IconSmith backup" else "Could not write backup file",
                )
            }
        } catch (t: Throwable) {
            coroutineScope.launch {
                snackbarHostState.showSnackbar("Backup export failed: ${t.message ?: t.javaClass.simpleName}")
            }
        }
    }

    val backupImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        try {
            val json = context.contentResolver.openInputStream(uri)?.use { input ->
                input.readBytes().toString(Charsets.UTF_8)
            }.orEmpty()
            viewModel.importBackupJson(json)
        } catch (t: Throwable) {
            coroutineScope.launch {
                snackbarHostState.showSnackbar("Backup import failed: ${t.message ?: t.javaClass.simpleName}")
            }
        }
    }

    val customGlyphPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        val targetApp = viewModel.uiState.value.selectedApp ?: return@rememberLauncherForActivityResult
        if (uri != null) {
            viewModel.importCustomGlyphForApp(targetApp, uri)
        }
    }

    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearStatusMessage()
    }

    LaunchedEffect(state.lastBuiltApk) {
        val apk = state.lastBuiltApk ?: return@LaunchedEffect
        viewModel.clearBuiltApkTrigger()
        if (state.signatureMismatchPackage != null) {
            return@LaunchedEffect
        }
        viewModel.distributor.requestApkInstall(
            context = context,
            apkFile = apk,
            unknownSourcesLauncher = unknownSourcesLauncher,
            onPendingInstall = { viewModel.setPendingInstallApk(it) },
            onFeedback = { message ->
                coroutineScope.launch { snackbarHostState.showSnackbar(message) }
            },
        )
    }

    LaunchedEffect(state.lastExportedZip) {
        val zip = state.lastExportedZip ?: return@LaunchedEffect
        viewModel.clearExportedZipTrigger()
        if (!shareFile(context, zip, "application/zip", "Share IconSmith Bundle")) {
            snackbarHostState.showSnackbar("No app available to share ${zip.name}")
        }
    }

    LaunchedEffect(state.lastExportedPng) {
        val png = state.lastExportedPng ?: return@LaunchedEffect
        viewModel.clearExportedPngTrigger()
        if (!shareFile(context, png, "image/png", "Share IconSmith PNG")) {
            snackbarHostState.showSnackbar("No app available to share ${png.name}")
        }
    }

    BackHandler(enabled = state.isDiagnosticSelectionMode) {
        viewModel.exitDiagnosticAppSelection()
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = AmoledBlack,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .navigationBarsPadding()
                    .padding(bottom = if (isBottomBarVisible || state.isBuilding || state.isDiagnosticSelectionMode) 92.dp else 16.dp),
            ) { data ->
                Snackbar(
                    snackbarData = data,
                    containerColor = SurfaceHigh,
                    contentColor = InkPrimary,
                    actionColor = StudioAccentRed,
                    shape = RoundedCornerShape(16.dp),
                )
            }
        },
    ) { innerPadding ->
        val contentBottomPad = innerPadding.calculateBottomPadding() +
            WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() +
            98.dp
        val pagerState = rememberPagerState(
            initialPage = state.activeTab.ordinal,
            pageCount = { StudioTab.entries.size },
        )

        LaunchedEffect(pagerState.currentPage, pagerState.isScrollInProgress) {
            if (!pagerState.isScrollInProgress) {
                val settled = StudioTab.entries[pagerState.currentPage]
                if (state.activeTab != settled) {
                    viewModel.setActiveTab(settled)
                }
            }
        }

        LaunchedEffect(state.activeTab) {
            focusManager.clearFocus()
            isBottomBarVisible = true
            if (pagerState.currentPage != state.activeTab.ordinal) {
                pagerState.animateScrollToPage(
                    page = state.activeTab.ordinal,
                    animationSpec = spring(dampingRatio = 0.86f, stiffness = 460f),
                )
            }
        }

        LaunchedEffect(
            state.activeTab,
            state.isBuilding,
            state.isDiagnosticSelectionMode,
            gridState.firstVisibleItemIndex,
            gridState.firstVisibleItemScrollOffset,
            styleScrollState.value,
        ) {
            val atTop = when (state.activeTab) {
                StudioTab.ICONS -> gridState.firstVisibleItemIndex == 0 && gridState.firstVisibleItemScrollOffset == 0
                StudioTab.STYLE -> styleScrollState.value == 0
            }
            if (state.isBuilding || state.isDiagnosticSelectionMode || atTop) {
                isBottomBarVisible = true
            }
        }

        LaunchedEffect(state.isDiagnosticSelectionMode) {
            if (state.isDiagnosticSelectionMode) {
                isBottomBarVisible = true
                if (state.activeTab != StudioTab.ICONS) {
                    viewModel.setActiveTab(StudioTab.ICONS)
                }
                if (pagerState.currentPage != StudioTab.ICONS.ordinal) {
                    pagerState.animateScrollToPage(
                        page = StudioTab.ICONS.ordinal,
                        animationSpec = spring(dampingRatio = 0.86f, stiffness = 460f),
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(AmoledBlack)
                .statusBarsPadding(),
        ) {
            Spacer(modifier = Modifier.height(2.dp))

            Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                StudioHeader(
                    appCount = state.apps.size,
                    overrideCount = state.perAppOverrides.size,
                    isLoadingApps = state.isLoadingApps,
                    isPackInstalled = state.isPackInstalled,
                    canExportZip = !state.isBuilding && state.apps.isNotEmpty(),
                    onRefresh = viewModel::refreshInstalledApps,
                    onExportZip = viewModel::exportIconsZip,
                    onOpenGitHub = { openExternalUrl(context, ICONSMITH_GITHUB_URL) },
                    onShowGuide = { viewModel.setShowApplyGuide(true) },
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            AnimatedVisibility(
                visible = state.activeTab == StudioTab.ICONS,
                enter = expandVertically(spring(dampingRatio = 0.88f, stiffness = 480f)) + fadeIn(tween(150)),
                exit = shrinkVertically(spring(dampingRatio = 0.88f, stiffness = 480f)) + fadeOut(tween(120)),
            ) {
                Column {
                    Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                        AmoledSearchPill(
                            query = state.searchQuery,
                            onQueryChange = viewModel::updateSearchQuery,
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                }
            }

            var isDragLocked by remember { mutableStateOf(false) }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .nestedScroll(bottomBarScrollConnection),
            ) {
                CompositionLocalProvider(
                    LocalDragLockSetter provides { locked -> isDragLocked = locked },
                ) {
                HorizontalPager(
                    state = pagerState,
                    beyondViewportPageCount = 1,
                    userScrollEnabled = !isDragLocked && !state.isDiagnosticSelectionMode,
                    modifier = Modifier
                        .fillMaxSize()
                        .clipToBounds(),
                ) { page ->
                    when (StudioTab.entries[page]) {
                        StudioTab.ICONS -> {
                            IconsTabView(
                                displayedApps = state.displayedApps,
                                allAppsCount = state.apps.size,
                                isLoadingApps = state.isLoadingApps,
                                searchQuery = state.searchQuery,
                                showOverridesOnly = state.showOverridesOnly,
                                overrideCount = state.perAppOverrides.size,
                                showOriginalBadge = state.showOriginalBadge,
                                activeMode = state.config.mode,
                                configProvider = { app -> state.effectiveConfigFor(app) },
                                isOverriddenProvider = { app ->
                                    state.perAppOverrides.containsKey(app.componentInfo)
                                },
                                gridState = gridState,
                                bottomClearance = contentBottomPad,
                                peekPreview = viewModel::peekPreview,
                                loadPreview = viewModel::loadPreview,
                                loadOriginalDrawable = viewModel::loadOriginalDrawable,
                                onToggleAll = { viewModel.setShowOverridesOnly(false) },
                                onToggleEdited = { viewModel.setShowOverridesOnly(true) },
                                onToggleCompare = viewModel::toggleOriginalBadge,
                                onSelectMode = viewModel::setMode,
                                onClearFilters = {
                                    viewModel.updateSearchQuery("")
                                    viewModel.setShowOverridesOnly(false)
                                },
                                onInspectApp = viewModel::selectApp,
                                onLongPressApp = viewModel::enterMultiSelectWithApp,
                                newAppsNotInPackCount = state.newAppsNotInPackCount,
                                newAppsBannerDismissed = state.newAppsBannerDismissed,
                                activePackLabel = state.activePackLabel,
                                onRebuildForNewApps = viewModel::runPrimaryDistributionAction,
                                onDismissNewAppsBanner = viewModel::dismissNewAppsBanner,
                                selectionMode = state.isDiagnosticSelectionMode,
                                selectedCount = state.selectedDiagnosticComponents.size,
                                isSelectedForDiagnostic = { app ->
                                    app.componentInfo in state.selectedDiagnosticComponents
                                },
                                onToggleDiagnosticApp = viewModel::toggleDiagnosticAppSelection,
                                onExitDiagnosticSelection = viewModel::exitDiagnosticAppSelection,
                            )
                        }

                        StudioTab.STYLE -> {
                            val sampleApps = remember(state.displayedApps, state.apps) {
                                state.displayedApps.ifEmpty { state.apps }
                            }
                            StyleTabContent(
                                sampleApps = sampleApps,
                                config = state.config,
                                savedPresets = state.savedPresets,
                                compareOriginal = state.showOriginalBadge,
                                isFiltered = state.searchQuery.isNotBlank() || state.showOverridesOnly,
                                onToggleCompare = viewModel::toggleOriginalBadge,
                                onClearFilter = {
                                    viewModel.updateSearchQuery("")
                                    viewModel.setShowOverridesOnly(false)
                                },
                                onInspectApp = viewModel::selectApp,
                                onSelectMode = viewModel::setMode,
                                onSelectBgColor = viewModel::setBgColor,
                                onSelectGlyphColor = viewModel::setGlyphColor,
                                onSwapColors = viewModel::swapColors,
                                onSelectShape = viewModel::setShape,
                                onSelectSceneShape = viewModel::setSceneShape,
                                onIconScaleChange = viewModel::setIconScale,
                                onGlyphScaleChange = viewModel::setGlyphScale,
                                onContrastChange = viewModel::setContrast,
                                onDotGridChange = viewModel::setDotGridSize,
                                onRedAccentChange = viewModel::setRedAccent,
                                onBorderChange = viewModel::setSubtleBorder,
                                onInvertGlyphChange = viewModel::setInvertGlyph,
                                onDepthEffectChange = viewModel::setDepthEffect,
                                onFallbackBwChange = viewModel::setFallbackBw,
                                onFallbackTintChange = viewModel::setFallbackTint,
                                onGlyphLineClassicFallbackChange = viewModel::setGlyphLineClassicFallback,
                                onApplyThemeParkPreset = viewModel::applyOneUiThemeParkPreset,
                                onResetStyle = viewModel::resetGlobalConfig,
                                onApplyMonetPalette = viewModel::applyMonetPalette,
                                supportsDirectApkInstall = viewModel.distributor.supportsDirectApkInstall,
                                activePackSlot = state.activePackSlot,
                                slotLabels = state.slotLabels,
                                onSelectPackSlot = viewModel::selectPackSlot,
                                onUpdateSlotLabel = viewModel::updateActiveSlotLabel,
                                onSavePreset = viewModel::saveCurrentStyleAsPreset,
                                onApplyPreset = viewModel::applySavedPreset,
                                onDeletePreset = viewModel::deleteSavedPreset,
                                onExportBackup = { backupExportLauncher.launch("iconsmith-backup.json") },
                                onImportBackup = {
                                    backupImportLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                                },
                                peekPreview = viewModel::peekPreview,
                                loadPreview = viewModel::loadPreview,
                                loadOriginalDrawable = viewModel::loadOriginalDrawable,
                                bottomClearance = contentBottomPad,
                                scrollState = styleScrollState,
                                scrollEnabled = !isDragLocked,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
                }

                val pageProgress = (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                    .coerceIn(0f, (StudioTab.entries.size - 1).toFloat())

                androidx.compose.animation.AnimatedVisibility(
                    visible = isBottomBarVisible || state.isBuilding || state.isDiagnosticSelectionMode,
                    enter = slideInVertically(spring(dampingRatio = 0.84f, stiffness = 460f)) { it } + fadeIn(tween(150)),
                    exit = slideOutVertically(spring(dampingRatio = 0.92f, stiffness = 420f)) { it } + fadeOut(tween(120)),
                    modifier = Modifier.align(Alignment.BottomCenter),
                ) {
                    val isSelectionBarActive = state.isDiagnosticSelectionMode && !state.isBuilding
                    AnimatedContent(
                        targetState = isSelectionBarActive,
                        transitionSpec = {
                            (fadeIn(tween(170)) + slideInVertically(spring(dampingRatio = 0.84f, stiffness = 460f)) { it / 3 }) togetherWith
                                (fadeOut(tween(110)) + slideOutVertically { it / 4 })
                        },
                        label = "bottom_bar_morph",
                    ) { showSelectionBar ->
                        if (showSelectionBar) {
                            DiagnosticSelectionBottomBar(
                                selectedCount = state.selectedDiagnosticComponents.size,
                                isBuilding = state.isBuilding,
                                showDiagnosticExport = state.isDiagnosticUnlocked,
                                onCancel = viewModel::exitDiagnosticAppSelection,
                                onClearSelection = viewModel::clearDiagnosticAppSelection,
                                onApplyStyleSelected = viewModel::applyGlobalStyleToSelectedApps,
                                onResetSelected = viewModel::resetSelectedAppsOverrides,
                                onExportSelected = viewModel::exportSelectedDiagnosticIconPack,
                            )
                        } else {
                            FloatingBottomActionBar(
                                activeTab = state.activeTab,
                                onSelectTab = { tab ->
                                    focusManager.clearFocus()
                                    when {
                                        tab == StudioTab.ICONS && state.activeTab == StudioTab.ICONS ->
                                            coroutineScope.launch { gridState.animateScrollToItem(0) }
                                        tab == StudioTab.STYLE && state.activeTab == StudioTab.STYLE ->
                                            coroutineScope.launch { styleScrollState.animateScrollTo(0) }
                                        else -> viewModel.setActiveTab(tab)
                                    }
                                },
                                pageProgress = pageProgress,
                                appCount = state.apps.size,
                                isPackInstalled = state.isPackInstalled,
                                supportsDirectApkInstall = viewModel.distributor.supportsDirectApkInstall,
                                fullActionDescription = viewModel.distributor.primaryButtonLabel(
                                    appCount = state.apps.size,
                                    isPackInstalled = state.isPackInstalled,
                                ),
                                isBuilding = state.isBuilding,
                                buildStatusText = state.buildStatusText ?: viewModel.distributor.buildTitleFallback(),
                                buildProgress = state.buildProgressFraction,
                                showApplyButton = viewModel.distributor.supportsDirectApkInstall && state.isPackInstalled,
                                onPrimaryClick = viewModel::runPrimaryDistributionAction,
                                onGuideClick = { viewModel.setShowApplyGuide(true) },
                            )
                        }
                    }
                }
            }
        }
    }

    val selectedApp = state.selectedApp
    if (selectedApp != null) {
        AppInspectorSheet(
            app = selectedApp,
            globalConfig = state.config,
            overrideConfig = state.perAppOverrides[selectedApp.componentInfo],
            peekPreview = { app, cfg -> viewModel.peekPreview(app, cfg, 384) },
            loadPreview = { app, cfg -> viewModel.loadPreview(app, cfg, 384) },
            loadOriginalDrawable = viewModel::loadOriginalDrawable,
            onDismiss = { viewModel.selectApp(null) },
            onSetOverride = { cfg -> viewModel.setAppOverride(selectedApp, cfg) },
            onSavePng = { viewModel.saveSingleIconToGallery(selectedApp) },
            onSharePng = { viewModel.shareSingleIcon(selectedApp) },
            onPinShortcut = { viewModel.pinShortcut(selectedApp) },
            onPickCustomGlyph = { customGlyphPickerLauncher.launch(arrayOf("image/*")) },
        )
    }

    if (state.showApplyGuide) {
        ApplyGuideSheet(
            distributor = viewModel.distributor,
            isPackInstalled = state.isPackInstalled,
            isThemeParkPresetActive = state.isThemeParkPresetActive,
            canExportDiagnostic = !state.isLoadingApps && !state.isBuilding && state.apps.isNotEmpty(),
            onExportDiagnosticPack = viewModel::exportDiagnosticIconPack,
            diagnosticUnlocked = state.isDiagnosticUnlocked,
            onUnlockDiagnostic = viewModel::unlockDiagnosticExport,
            totalAppCount = state.apps.size,
            onSelectAppsForDiagnostic = viewModel::startDiagnosticAppSelection,
            onApplyThemeParkPreset = viewModel::applyOneUiThemeParkPreset,
            onDismiss = { viewModel.setShowApplyGuide(false) },
        )
    }

    val visibleUpdate = state.visibleUpdate
    if (visibleUpdate != null) {
        UpdateAvailableDialog(
            update = visibleUpdate,
            onDownload = {
                viewModel.dismissUpdatePrompt()
                try {
                    val intent = Intent(Intent.ACTION_VIEW, visibleUpdate.downloadUrl.toUri()).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                } catch (_: Throwable) {
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar("Download update at ${visibleUpdate.downloadUrl}")
                    }
                }
            },
            onDismiss = viewModel::dismissUpdatePrompt,
        )
    }

    val mismatchPkg = state.signatureMismatchPackage
    if (mismatchPkg != null) {
        AlertDialog(
            onDismissRequest = viewModel::dismissSignatureMismatchPrompt,
            containerColor = SurfaceContainer,
            titleContentColor = InkPrimary,
            textContentColor = InkSecondary,
            shape = RoundedCornerShape(24.dp),
            title = {
                Text(
                    text = "Signature mismatch",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = InkPrimary,
                )
            },
            text = {
                Text(
                    text = "The already-installed pack ($mismatchPkg) was signed with a different local key, so Android will reject an update. Uninstall the old pack first, then install the newly built APK.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkSecondary,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.dismissSignatureMismatchPrompt()
                        try {
                            val uninstallIntent = Intent(Intent.ACTION_DELETE, "package:$mismatchPkg".toUri()).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            context.startActivity(uninstallIntent)
                        } catch (_: Throwable) {
                            coroutineScope.launch {
                                snackbarHostState.showSnackbar("Uninstall $mismatchPkg from Android Settings first")
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = StudioAccentRed,
                        contentColor = Color.White,
                    ),
                    shape = RoundedCornerShape(999.dp),
                ) {
                    Text("Uninstall old pack")
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissSignatureMismatchPrompt) {
                    Text("Later", color = InkSecondary)
                }
            },
        )
    }
}

@Composable
private fun UpdateAvailableDialog(
    update: AppUpdateInfo,
    onDownload: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceContainer,
        titleContentColor = InkPrimary,
        textContentColor = InkSecondary,
        shape = RoundedCornerShape(24.dp),
        title = {
            Text(
                text = stringResource(R.string.update_dialog_title, update.latestVersion),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = InkPrimary,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "A newer version of IconSmith is available on GitHub Releases.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkSecondary,
                )
                val notes = update.releaseNotes?.trim().orEmpty()
                if (notes.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 180.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(SurfaceLow)
                            .padding(10.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        Text(
                            text = notes,
                            style = MaterialTheme.typography.bodySmall,
                            color = InkPrimary,
                        )
                    }
                }
                Text(
                    text = update.downloadUrl,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = InkMuted,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onDownload,
                colors = ButtonDefaults.buttonColors(
                    containerColor = StudioAccentRed,
                    contentColor = Color.White,
                ),
                shape = RoundedCornerShape(999.dp),
            ) {
                Text(stringResource(R.string.update_dialog_download))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.update_dialog_later), color = InkSecondary)
            }
        },
    )
}

@Composable
private fun StudioHeader(
    appCount: Int,
    overrideCount: Int,
    isLoadingApps: Boolean,
    isPackInstalled: Boolean,
    canExportZip: Boolean,
    onRefresh: () -> Unit,
    onExportZip: () -> Unit,
    onOpenGitHub: () -> Unit,
    onShowGuide: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "ICONSMITH",
                    style = BrandWordmarkStyle,
                    color = InkPrimary,
                )
                Box(
                    modifier = Modifier
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(StudioAccentRed),
                )
            }

            val summaryText = when {
                isLoadingApps -> "Loading apps..."
                else -> buildString {
                    append("$appCount apps")
                    append(" · ")
                    append(if (isPackInstalled) "Pack installed" else "Ready to build")
                    if (overrideCount > 0) {
                        append(" · $overrideCount edited")
                    }
                }
            }
            val dotColor by animateColorAsState(
                targetValue = if (isPackInstalled) StatusGreen else InkMuted,
                animationSpec = StudioMotion.ColorSpec,
                label = "header_status_dot",
            )
            val textColor by animateColorAsState(
                targetValue = if (isPackInstalled) StatusGreen else InkSecondary,
                animationSpec = StudioMotion.ColorSpec,
                label = "header_status_text",
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(dotColor),
                )
                Text(
                    text = summaryText,
                    style = MaterialTheme.typography.bodySmall,
                    color = textColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HeaderTonalIconButton(
                icon = StudioIcons.Refresh,
                contentDescription = "Refresh apps",
                enabled = !isLoadingApps,
                spinning = isLoadingApps,
                onClick = onRefresh,
            )
            HeaderTonalIconButton(
                icon = StudioIcons.FolderZip,
                contentDescription = "Export ZIP bundle",
                enabled = canExportZip,
                onClick = onExportZip,
            )
            HeaderTonalIconButton(
                icon = StudioIcons.GitHub,
                contentDescription = stringResource(R.string.open_github_cd),
                enabled = true,
                onClick = onOpenGitHub,
            )
            HeaderTonalIconButton(
                icon = StudioIcons.HelpOutline,
                contentDescription = "How to apply",
                enabled = true,
                onClick = onShowGuide,
            )
        }
    }
}

@Composable
private fun HeaderTonalIconButton(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean,
    spinning: Boolean = false,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val spinDeg = if (spinning) {
        val transition = rememberInfiniteTransition(label = "header_refresh_spin")
        val value by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(900, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "header_refresh_angle",
        )
        value
    } else {
        0f
    }

    FilledTonalIconButton(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interactionSource,
        modifier = Modifier
            .size(38.dp)
            .bouncyPress(interactionSource, enabled = enabled, pressedScale = 0.88f),
        colors = IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = SurfaceContainer,
            contentColor = InkPrimary,
            disabledContainerColor = SurfaceLow,
            disabledContentColor = InkMuted,
        ),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = Modifier
                .size(18.dp)
                .graphicsLayer { rotationZ = spinDeg },
        )
    }
}

@Composable
private fun AmoledSearchPill(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var isFocused by remember { mutableStateOf(false) }
    val pillColor by animateColorAsState(
        targetValue = if (isFocused) SurfaceContainer else SurfaceLow,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "SearchPillSurface",
    )
    val pillBorder by animateColorAsState(
        targetValue = if (isFocused) StudioAccentRed.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.07f),
        animationSpec = StudioMotion.ColorSpec,
        label = "SearchPillBorder",
    )

    Surface(
        color = pillColor,
        shape = RoundedCornerShape(999.dp),
        border = BorderStroke(1.dp, pillBorder),
        modifier = modifier
            .fillMaxWidth()
            .height(46.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = StudioIcons.Search,
                contentDescription = null,
                tint = if (isFocused) InkPrimary else InkMuted,
                modifier = Modifier.size(19.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (query.isEmpty()) {
                    Text(
                        text = stringResource(R.string.search_apps_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkMuted,
                        maxLines = 1,
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = InkPrimary),
                    cursorBrush = SolidColor(StudioAccentRed),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { isFocused = it.isFocused },
                )
            }
            AnimatedVisibility(
                visible = query.isNotEmpty(),
                enter = scaleIn(StudioMotion.ExpressiveSpring) + fadeIn(tween(140)),
                exit = scaleOut(tween(100)) + fadeOut(tween(100)),
            ) {
                val clearInteraction = remember { MutableInteractionSource() }
                IconButton(
                    onClick = { onQueryChange("") },
                    interactionSource = clearInteraction,
                    modifier = Modifier
                        .size(40.dp)
                        .bouncyPress(clearInteraction, pressedScale = 0.88f),
                ) {
                    Icon(
                        imageVector = StudioIcons.Close,
                        contentDescription = "Clear search",
                        tint = InkSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

private enum class IconsContentState {
    LOADING,
    EMPTY,
    GRID,
}

@Composable
private fun IconsTabView(
    displayedApps: List<com.iconsmith.studio.data.InstalledAppInfo>,
    allAppsCount: Int,
    isLoadingApps: Boolean,
    searchQuery: String,
    showOverridesOnly: Boolean,
    overrideCount: Int,
    showOriginalBadge: Boolean,
    activeMode: IconStyleMode,
    configProvider: (com.iconsmith.studio.data.InstalledAppInfo) -> com.iconsmith.studio.engine.IconStyleConfig,
    isOverriddenProvider: (com.iconsmith.studio.data.InstalledAppInfo) -> Boolean,
    gridState: androidx.compose.foundation.lazy.grid.LazyGridState,
    bottomClearance: androidx.compose.ui.unit.Dp,
    peekPreview: (com.iconsmith.studio.data.InstalledAppInfo, com.iconsmith.studio.engine.IconStyleConfig) -> android.graphics.Bitmap?,
    loadPreview: suspend (com.iconsmith.studio.data.InstalledAppInfo, com.iconsmith.studio.engine.IconStyleConfig) -> android.graphics.Bitmap?,
    loadOriginalDrawable: (com.iconsmith.studio.data.InstalledAppInfo) -> android.graphics.drawable.Drawable?,
    onToggleAll: () -> Unit,
    onToggleEdited: () -> Unit,
    onToggleCompare: () -> Unit,
    onSelectMode: (IconStyleMode) -> Unit,
    onClearFilters: () -> Unit,
    onInspectApp: (com.iconsmith.studio.data.InstalledAppInfo) -> Unit,
    onLongPressApp: (com.iconsmith.studio.data.InstalledAppInfo) -> Unit = {},
    newAppsNotInPackCount: Int = 0,
    newAppsBannerDismissed: Boolean = false,
    activePackLabel: String = "",
    onRebuildForNewApps: () -> Unit = {},
    onDismissNewAppsBanner: () -> Unit = {},
    selectionMode: Boolean = false,
    selectedCount: Int = 0,
    isSelectedForDiagnostic: (com.iconsmith.studio.data.InstalledAppInfo) -> Boolean = { false },
    onToggleDiagnosticApp: (com.iconsmith.studio.data.InstalledAppInfo) -> Unit = {},
    onExitDiagnosticSelection: () -> Unit = {},
) {
    val filterScrollState = rememberScrollState()
    Column(modifier = Modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = selectionMode,
            transitionSpec = {
                (fadeIn(tween(170)) + expandVertically(StudioMotion.SpatialSizeSpring)) togetherWith
                    (fadeOut(tween(120)) + shrinkVertically(StudioMotion.SpatialSizeSpring))
            },
            label = "icons_header_mode",
        ) { isSelecting ->
            if (isSelecting) {
                Surface(
                    color = StudioAccentRedTint,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, StudioAccentRed.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Pick icons to inspect — $selectedCount selected",
                            style = MaterialTheme.typography.labelLarge,
                            color = InkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = onExitDiagnosticSelection,
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(
                                imageVector = StudioIcons.Close,
                                contentDescription = "Exit selection",
                                tint = InkPrimary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .softHorizontalEdgeFade(scrollState = filterScrollState, fadeWidth = 10.dp)
                        .horizontalScroll(filterScrollState)
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StudioFilterChip(
                        label = stringResource(R.string.filter_all),
                        selected = !showOverridesOnly,
                        useRedAccent = false,
                        onClick = onToggleAll,
                    )
                    StudioFilterChip(
                        label = stringResource(R.string.filter_edited, overrideCount),
                        selected = showOverridesOnly,
                        useRedAccent = false,
                        onClick = onToggleEdited,
                    )
                    StudioFilterChip(
                        label = stringResource(R.string.filter_compare),
                        selected = showOriginalBadge,
                        useRedAccent = true,
                        leadingIcon = StudioIcons.Compare,
                        onClick = onToggleCompare,
                    )
                    IconStyleMode.entries.forEach { mode ->
                        StudioFilterChip(
                            label = mode.displayName,
                            selected = activeMode == mode,
                            useRedAccent = true,
                            onClick = { onSelectMode(mode) },
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        AnimatedVisibility(
            visible = newAppsNotInPackCount > 0 && !newAppsBannerDismissed && !selectionMode,
            enter = expandVertically(StudioMotion.SpatialSizeSpring) + fadeIn(tween(180)),
            exit = shrinkVertically(StudioMotion.SpatialSizeSpring) + fadeOut(tween(130)),
        ) {
            Surface(
                color = StudioAccentRedTint,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, StudioAccentRed.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 8.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.new_apps_banner, newAppsNotInPackCount, activePackLabel),
                        style = MaterialTheme.typography.labelMedium,
                        color = InkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = onRebuildForNewApps,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.action_rebuild),
                            color = StudioAccentRed,
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                    IconButton(
                        onClick = onDismissNewAppsBanner,
                        modifier = Modifier.size(28.dp),
                    ) {
                        Icon(
                            imageVector = StudioIcons.Close,
                            contentDescription = "Dismiss",
                            tint = InkSecondary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }

        val contentState = when {
            isLoadingApps -> IconsContentState.LOADING
            displayedApps.isEmpty() -> IconsContentState.EMPTY
            else -> IconsContentState.GRID
        }

        AnimatedContent(
            targetState = contentState,
            transitionSpec = {
                fadeIn(tween(190, easing = FastOutSlowInEasing)) togetherWith fadeOut(tween(120))
            },
            label = "icons_content_state",
        ) { stateKind ->
            when (stateKind) {
                IconsContentState.LOADING -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = bottomClearance),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            CircularProgressIndicator(
                                color = StudioAccentRed,
                                trackColor = SurfaceContainer,
                                strokeWidth = 3.dp,
                            )
                            Text(
                                text = stringResource(R.string.loading_apps),
                                style = MaterialTheme.typography.bodyMedium,
                                color = InkSecondary,
                            )
                        }
                    }
                }

                IconsContentState.EMPTY -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp)
                            .padding(bottom = bottomClearance),
                        contentAlignment = Alignment.Center,
                    ) {
                        Surface(
                            color = SurfaceLow,
                            shape = RoundedCornerShape(24.dp),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.06f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp, vertical = 24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                val showingEmptyOverrides = showOverridesOnly && overrideCount == 0
                                Text(
                                    text = when {
                                        showingEmptyOverrides -> stringResource(R.string.empty_edited_title)
                                        allAppsCount == 0 -> stringResource(R.string.empty_no_apps_title)
                                        else -> stringResource(R.string.empty_no_match_title)
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = InkPrimary,
                                    textAlign = TextAlign.Center,
                                )
                                Text(
                                    text = when {
                                        showingEmptyOverrides -> stringResource(R.string.empty_edited_body)
                                        searchQuery.isNotBlank() -> stringResource(R.string.empty_search_body)
                                        else -> stringResource(R.string.empty_refresh_body)
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = InkSecondary,
                                    textAlign = TextAlign.Center,
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                val clearInteraction = remember { MutableInteractionSource() }
                                FilledTonalButton(
                                    onClick = onClearFilters,
                                    interactionSource = clearInteraction,
                                    shape = RoundedCornerShape(999.dp),
                                    contentPadding = PaddingValues(horizontal = 24.dp),
                                    modifier = Modifier
                                        .height(52.dp)
                                        .bouncyPress(clearInteraction, pressedScale = 0.94f),
                                ) {
                                    Text(
                                        text = if (showingEmptyOverrides) {
                                            stringResource(R.string.action_show_all_apps)
                                        } else {
                                            stringResource(R.string.action_clear_filters)
                                        },
                                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp),
                                    )
                                }
                            }
                        }
                    }
                }

                IconsContentState.GRID -> {
                    LazyVerticalGrid(
                        state = gridState,
                        columns = AdaptiveMinColumns(minSize = 88.dp, minColumns = 4),
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 4.dp,
                            bottom = bottomClearance,
                        ),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .softVerticalEdgeFade(topFade = 6.dp, bottomFade = 12.dp),
                    ) {
                        items(
                            items = displayedApps,
                            key = { it.componentInfo },
                        ) { app ->
                            FloatingAppIconTile(
                                app = app,
                                config = configProvider(app),
                                isOverridden = isOverriddenProvider(app),
                                showOriginalBadge = showOriginalBadge,
                                peekPreview = peekPreview,
                                loadPreview = loadPreview,
                                loadOriginalDrawable = loadOriginalDrawable,
                                onClick = {
                                    if (selectionMode) {
                                        onToggleDiagnosticApp(app)
                                    } else {
                                        onInspectApp(app)
                                    }
                                },
                                onLongPress = {
                                    if (!selectionMode) {
                                        onLongPressApp(app)
                                    }
                                },
                                selectionMode = selectionMode,
                                isSelectedForDiagnostic = isSelectedForDiagnostic(app),
                                modifier = Modifier.animateItem(
                                    fadeInSpec = tween(170, easing = FastOutSlowInEasing),
                                    placementSpec = StudioMotion.SpatialOffsetSpring,
                                    fadeOutSpec = tween(120),
                                ),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StudioFilterChip(
    label: String,
    selected: Boolean,
    useRedAccent: Boolean,
    onClick: () -> Unit,
    leadingIcon: ImageVector? = null,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val selectedContainer = if (useRedAccent) StudioAccentRedTint else SurfaceHigh
    val bg by animateColorAsState(
        targetValue = if (selected) selectedContainer else SurfaceLow,
        animationSpec = StudioMotion.ColorSpec,
        label = "chip_bg",
    )
    val ink by animateColorAsState(
        targetValue = if (selected) InkPrimary else InkSecondary,
        animationSpec = StudioMotion.ColorSpec,
        label = "chip_ink",
    )
    val iconInk by animateColorAsState(
        targetValue = when {
            selected && useRedAccent -> StudioAccentRed
            selected -> InkPrimary
            else -> InkSecondary
        },
        animationSpec = StudioMotion.ColorSpec,
        label = "chip_icon_ink",
    )

    val chipBorder by animateColorAsState(
        targetValue = when {
            selected && useRedAccent -> StudioAccentRed.copy(alpha = 0.55f)
            selected -> InkPrimary.copy(alpha = 0.25f)
            else -> Color.White.copy(alpha = 0.06f)
        },
        animationSpec = StudioMotion.ColorSpec,
        label = "chip_border",
    )
    val chipScale by animateFloatAsState(
        targetValue = if (selected) 1.03f else 1f,
        animationSpec = StudioMotion.ExpressiveSpring,
        label = "chip_scale",
    )

    Surface(
        color = bg,
        shape = RoundedCornerShape(999.dp),
        border = BorderStroke(1.dp, chipBorder),
        modifier = Modifier
            .height(42.dp)
            .graphicsLayer {
                scaleX = chipScale
                scaleY = chipScale
            }
            .bouncyPress(interactionSource, pressedScale = 0.93f)
            .clip(RoundedCornerShape(999.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = onClick,
            ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = iconInk,
                    modifier = Modifier.size(18.dp),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(fontSize = 14.sp),
                color = ink,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

private class AdaptiveMinColumns(
    private val minSize: Dp,
    private val minColumns: Int = 4,
) : GridCells {
    override fun Density.calculateCrossAxisCellSizes(
        availableSize: Int,
        spacing: Int,
    ): List<Int> {
        val minSizePx = minSize.roundToPx().coerceAtLeast(1)
        val adaptiveCount = ((availableSize + spacing) / (minSizePx + spacing)).coerceAtLeast(minColumns)
        val gridSizeWithoutSpacing = (availableSize - spacing * (adaptiveCount - 1)).coerceAtLeast(0)
        val slotSize = gridSizeWithoutSpacing / adaptiveCount
        val remainingPixels = gridSizeWithoutSpacing % adaptiveCount
        return List(adaptiveCount) { index ->
            slotSize + if (index < remainingPixels) 1 else 0
        }
    }

    override fun equals(other: Any?): Boolean =
        other is AdaptiveMinColumns && minSize == other.minSize && minColumns == other.minColumns

    override fun hashCode(): Int = 31 * minSize.hashCode() + minColumns
}

private fun shareFile(context: Context, file: File, mimeType: String, title: String): Boolean =
    try {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: Exception) {
        false
    }
