package com.iconsmith.studio.ui.main

import com.iconsmith.studio.data.InstalledAppInfo
import com.iconsmith.studio.data.InstalledAppsRepository
import com.iconsmith.studio.distribution.AppUpdateInfo
import com.iconsmith.studio.distribution.AppVersionComparator
import com.iconsmith.studio.ui.components.ApplyGuideTarget
import com.iconsmith.studio.ui.components.buildGuideSteps
import com.iconsmith.studio.ui.components.detectDefaultGuideTarget
import com.iconsmith.studio.engine.IconShape
import com.iconsmith.studio.engine.IconColorMath
import com.iconsmith.studio.engine.IconStyleConfig
import com.iconsmith.studio.engine.IconStyleMode
import com.iconsmith.studio.engine.SceneShape
import com.iconsmith.studio.engine.SolidColorSwatches
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MainScreenViewModelTest {
    @Test
    fun filteredApps_filtersByLabelAndPackage() {
        val apps = listOf(
            InstalledAppInfo("Camera", "com.android.camera", "Main", "ComponentInfo{a/b}", "ic_0"),
            InstalledAppInfo("Music", "com.example.music", "Main", "ComponentInfo{c/d}", "ic_1"),
        )
        val state = IconStudioUiState(isLoadingApps = false, apps = apps, searchQuery = "music")
        assertEquals(1, state.filteredApps.size)
        assertEquals("Music", state.filteredApps.first().label)
    }

    @Test
    fun configDefaults_areSolidBlackBackgroundWhiteIconFlat() {
        val cfg = IconStyleConfig()
        assertEquals(IconStyleMode.MONOCHROME, cfg.mode)
        assertEquals(IconStyleConfig.DEFAULT_BG_COLOR, cfg.bgColor)
        assertEquals(IconStyleConfig.DEFAULT_GLYPH_COLOR, cfg.glyphColor)
        assertEquals(IconShape.CIRCLE, cfg.shape)
        assertEquals(SceneShape.CIRCLE, cfg.sceneShape)
        assertEquals(IconStyleConfig.DEFAULT_ICON_SCALE, cfg.iconScale, 0.0001f)
        assertEquals(IconStyleConfig.DEFAULT_GLYPH_SCALE, cfg.glyphScale, 0.0001f)
        assertFalse(cfg.invertGlyph)
        assertFalse(cfg.depthEffect)
        assertTrue(cfg.fallbackBw)
        assertFalse(cfg.fallbackTint)
    }

    @Test
    fun fallbackTintColor_prefersSaturatedBgOrGlyphColor() {
        assertEquals(
            0xFF8B0000.toInt(),
            IconColorMath.resolveFallbackTintColor(0xFF8B0000.toInt(), 0xFFFFFFFF.toInt()),
        )
        assertEquals(
            0xFF00D4D4.toInt(),
            IconColorMath.resolveFallbackTintColor(0xFF000000.toInt(), 0xFF00D4D4.toInt()),
        )
        assertEquals(
            0xFF000000.toInt(),
            IconColorMath.resolveFallbackTintColor(0xFF000000.toInt(), 0xFFFFFFFF.toInt()),
        )
    }

    @Test
    fun solidSwatches_andAutoContrastBehaveCleanly() {
        assertEquals(12, SolidColorSwatches.ALL.size)
        assertEquals(
            IconStyleConfig.DEFAULT_DARK_GLYPH,
            IconColorMath.autoContrastingGlyph(0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt()),
        )
        assertEquals(
            IconStyleConfig.DEFAULT_GLYPH_COLOR,
            IconColorMath.autoContrastingGlyph(0xFF00D4D4.toInt(), 0xFFFFFFFF.toInt()),
        )
        assertEquals(
            IconStyleConfig.DEFAULT_DARK_GLYPH,
            IconColorMath.autoContrastingGlyph(0xFF0D3D8F.toInt(), IconStyleConfig.DEFAULT_DARK_GLYPH),
        )
    }

    @Test
    fun perAppOverride_preservesCustomIconScale() {
        val app = InstalledAppInfo("Drive", "com.pixelbite.drive", "Main", "ComponentInfo{drive/m}", "ic_0")
        val global = IconStyleConfig(iconScale = 0.88f)
        val override = global.copy(iconScale = 0.72f)
        val state = IconStudioUiState(
            isLoadingApps = false,
            apps = listOf(app),
            config = global,
            perAppOverrides = mapOf(app.componentInfo to override),
        )
        assertEquals(0.72f, state.effectiveConfigFor(app).iconScale, 0.0001f)
    }

    @Test
    fun effectiveConfigFor_mergesPerAppOverridesOverGlobal() {
        val app1 = InstalledAppInfo("Camera", "com.sec.android.app.camera", "Camera", "ComponentInfo{cam/a}", "ic_0")
        val app2 = InstalledAppInfo("Clock", "com.sec.android.app.clockpackage", "Clock", "ComponentInfo{clk/b}", "ic_1")
        val global = IconStyleConfig(mode = IconStyleMode.MONOCHROME, invertGlyph = false)
        val override = global.copy(mode = IconStyleMode.DOT_MATRIX, invertGlyph = true, dotGridSize = 20)

        val state = IconStudioUiState(
            isLoadingApps = false,
            apps = listOf(app1, app2),
            config = global,
            perAppOverrides = mapOf(app1.componentInfo to override),
        )

        val camCfg = state.effectiveConfigFor(app1)
        assertEquals(IconStyleMode.DOT_MATRIX, camCfg.mode)
        assertTrue(camCfg.invertGlyph)
        assertEquals(20, camCfg.dotGridSize)

        val clkCfg = state.effectiveConfigFor(app2)
        assertEquals(IconStyleMode.MONOCHROME, clkCfg.mode)
        assertFalse(clkCfg.invertGlyph)
    }

    @Test
    fun withBadgeShape_syncsSceneShapeExceptFullBleedAndAllowsIndependentSceneShape() {
        val initial = IconStyleConfig()
        val squircle = initial.withBadgeShape(IconShape.SQUIRCLE)
        assertEquals(IconShape.SQUIRCLE, squircle.shape)
        assertEquals(SceneShape.SQUIRCLE, squircle.sceneShape)

        val circleFirst = initial.withBadgeShape(IconShape.CIRCLE)
        val themeParkFullBleed = circleFirst.withBadgeShape(IconShape.NO_MASK)
        assertEquals(IconShape.NO_MASK, themeParkFullBleed.shape)
        assertEquals(SceneShape.CIRCLE, themeParkFullBleed.sceneShape)

        val customSceneOnFullBleed = themeParkFullBleed.copy(sceneShape = SceneShape.ROUNDED_SQUARE)
        assertEquals(IconShape.NO_MASK, customSceneOnFullBleed.shape)
        assertEquals(SceneShape.ROUNDED_SQUARE, customSceneOnFullBleed.sceneShape)
    }

    @Test
    fun uiStateDefaults_startOnIconsTabWithOverridesFilterOff() {
        val state = IconStudioUiState()
        assertEquals(StudioTab.ICONS, state.activeTab)
        assertFalse(state.showOverridesOnly)
        assertFalse(state.showOriginalBadge)
    }

    @Test
    fun displayedApps_respectsShowOverridesOnlyAndSearchQuery() {
        val cam = InstalledAppInfo("Camera", "com.android.camera", "Main", "ComponentInfo{a/b}", "ic_0")
        val music = InstalledAppInfo("Music", "com.example.music", "Main", "ComponentInfo{c/d}", "ic_1")
        val clock = InstalledAppInfo("Clock", "com.android.clock", "Main", "ComponentInfo{e/f}", "ic_2")
        val apps = listOf(cam, music, clock)
        val overrides = mapOf(
            cam.componentInfo to IconStyleConfig(redAccent = true),
            clock.componentInfo to IconStyleConfig(invertGlyph = true),
        )

        val allState = IconStudioUiState(
            isLoadingApps = false,
            apps = apps,
            perAppOverrides = overrides,
            showOverridesOnly = false,
        )
        assertEquals(3, allState.displayedApps.size)

        val overridesOnly = allState.copy(showOverridesOnly = true)
        assertEquals(listOf(cam, clock), overridesOnly.displayedApps)

        val searchedOverrides = overridesOnly.copy(searchQuery = "cam")
        assertEquals(listOf(cam), searchedOverrides.displayedApps)
        assertEquals(listOf(cam), searchedOverrides.filteredApps)
    }

    @Test
    fun withCustomOverrideEnabled_togglesPerAppOverridePreservingExistingConfig() {
        val cam = InstalledAppInfo("Camera", "com.android.camera", "Main", "ComponentInfo{a/b}", "ic_0")
        val global = IconStyleConfig(mode = IconStyleMode.MONOCHROME, iconScale = 0.84f)
        val baseState = IconStudioUiState(isLoadingApps = false, apps = listOf(cam), config = global)

        val enabledState = baseState.withCustomOverrideEnabled(cam, true)
        assertEquals(global, enabledState.perAppOverrides[cam.componentInfo])

        val customized = enabledState.withAppOverride(cam, global.copy(mode = IconStyleMode.DOT_MATRIX))
        val reEnabled = customized.withCustomOverrideEnabled(cam, true)
        assertEquals(IconStyleMode.DOT_MATRIX, reEnabled.effectiveConfigFor(cam).mode)

        val disabled = reEnabled.withCustomOverrideEnabled(cam, false)
        assertFalse(disabled.perAppOverrides.containsKey(cam.componentInfo))
        assertEquals(global, disabled.effectiveConfigFor(cam))
    }

    @Test
    fun withOneUiThemeParkPreset_setsFullBleedNoRimAndPreservesColors() {
        val initial = IconStudioUiState(
            config = IconStyleConfig(
                mode = IconStyleMode.DOT_MATRIX,
                bgColor = 0xFF0D3D8F.toInt(),
                glyphColor = 0xFFFFFFFF.toInt(),
                shape = IconShape.CIRCLE,
                subtleBorder = true,
            ),
        )
        assertFalse(initial.isThemeParkPresetActive)

        val preset = initial.withOneUiThemeParkPreset()
        assertTrue(preset.isThemeParkPresetActive)
        assertEquals(IconStyleMode.DOT_MATRIX, preset.config.mode)
        assertEquals(0xFF0D3D8F.toInt(), preset.config.bgColor)
        assertEquals(0xFFFFFFFF.toInt(), preset.config.glyphColor)
        assertEquals(IconShape.NO_MASK, preset.config.shape)
        assertFalse(preset.config.subtleBorder)
        assertTrue(preset.statusMessage?.contains("One UI 9 Theme Park") == true)
    }

    @Test
    fun resetAndPresetConfigs_restoreDefaultsCleanly() {
        val modified = IconStudioUiState(
            config = IconStyleConfig(
                mode = IconStyleMode.GLYPH_OUTLINE,
                bgColor = 0xFF00D4D4.toInt(),
                glyphColor = 0xFF141518.toInt(),
                shape = IconShape.SQUIRCLE,
                depthEffect = true,
                invertGlyph = true,
            ),
        )
        val reset = modified.copy(config = IconStyleConfig())
        assertEquals(IconStyleConfig(), reset.config)
        assertEquals(IconStyleConfig.DEFAULT_BG_COLOR, reset.config.bgColor)
        assertEquals(IconStyleConfig.DEFAULT_GLYPH_COLOR, reset.config.glyphColor)
        assertFalse(reset.config.depthEffect)
    }

    @Test
    fun diagnosticExportHelpers_computeSheetCountsAndFormatLinesCleanly() {
        assertEquals(0, InstalledAppsRepository.diagnosticSheetCount(0))
        assertEquals(1, InstalledAppsRepository.diagnosticSheetCount(1))
        assertEquals(1, InstalledAppsRepository.diagnosticSheetCount(InstalledAppsRepository.DIAGNOSTIC_ROWS_PER_SHEET))
        assertEquals(2, InstalledAppsRepository.diagnosticSheetCount(InstalledAppsRepository.DIAGNOSTIC_ROWS_PER_SHEET + 1))

        val app = InstalledAppInfo("Contacts", "com.example.contacts", "Main", "ComponentInfo{a/b}", "ic_0")
        val line = InstalledAppsRepository.formatDiagnosticAppLine(
            index = 4,
            app = app,
            drawableSummary = "AdaptiveIconDrawable[bg,fg,mono]",
            isContinuousScene = false,
            isTonalSubject = true,
            hasActiveAreaMask = true,
            activeRatio = 0.244f,
        )
        assertTrue(line.startsWith("#005 | Contacts | com.example.contacts |"))
        assertTrue(line.contains("AdaptiveIconDrawable[bg,fg,mono]"))
        assertTrue(line.contains("cont=0 tonal=1 activeArea=1 active=24%"))
    }

    @Test
    fun phase2Defaults_quantization_and_multiOemGuideTargets_behaveCleanly() {
        assertEquals(25, IconStyleConfig().dotGridSize)

        assertEquals(1.25f, MainScreenViewModel.quantizeContrast(1.242f), 0.0001f)
        assertEquals(0.80f, MainScreenViewModel.quantizeContrast(0.20f), 0.0001f)
        assertEquals(2.10f, MainScreenViewModel.quantizeContrast(3.00f), 0.0001f)
        assertEquals(0.88f, MainScreenViewModel.quantizeScale(0.876f, 0.56f, 1.00f), 0.0001f)

        assertEquals(ApplyGuideTarget.SAMSUNG, detectDefaultGuideTarget("samsung", "samsung"))
        assertEquals(ApplyGuideTarget.NOTHING, detectDefaultGuideTarget("Nothing", "Nothing"))
        assertEquals(ApplyGuideTarget.PIXEL, detectDefaultGuideTarget("Google", "google"))
        assertEquals(ApplyGuideTarget.XIAOMI, detectDefaultGuideTarget("Xiaomi", "Redmi"))
        assertEquals(ApplyGuideTarget.MOTOROLA, detectDefaultGuideTarget("motorola", "motorola"))
        assertEquals(ApplyGuideTarget.HUAWEI, detectDefaultGuideTarget("HUAWEI", "HONOR"))
        assertEquals(ApplyGuideTarget.LAUNCHERS, detectDefaultGuideTarget("UnknownOEM", "Generic"))

        for (target in ApplyGuideTarget.entries) {
            assertTrue(buildGuideSteps(supportsDirectApkInstall = true, target = target).isNotEmpty())
            assertTrue(buildGuideSteps(supportsDirectApkInstall = false, target = target).isNotEmpty())
        }

        val defaultCfg = IconStyleConfig()
        assertFalse(defaultCfg.glyphLineClassicFallback)
        val toggledCfg = defaultCfg.copy(
            mode = IconStyleMode.GLYPH_OUTLINE,
            glyphLineClassicFallback = true,
        )
        assertTrue(toggledCfg.glyphLineClassicFallback)
        assertEquals(IconStyleMode.GLYPH_OUTLINE, toggledCfg.mode)
        assertEquals(defaultCfg.bgColor, toggledCfg.bgColor)
        assertEquals(defaultCfg.glyphColor, toggledCfg.glyphColor)
        assertEquals(defaultCfg.fallbackBw, toggledCfg.fallbackBw)
    }

    @Test
    fun diagnosticSelectionMode_togglesSelectionPreservesOrderAcrossSearchAndClearsOnExit() {
        val cam = InstalledAppInfo("Camera", "com.example.camera", "Main", "ComponentInfo{a/b}", "ic_0")
        val music = InstalledAppInfo("Music", "com.example.music", "Main", "ComponentInfo{c/d}", "ic_1")
        val clock = InstalledAppInfo("Clock", "com.example.clock", "Main", "ComponentInfo{e/f}", "ic_2")

        val initial = IconStudioUiState(
            isLoadingApps = false,
            apps = listOf(cam, music, clock),
            showApplyGuide = true,
            activeTab = StudioTab.STYLE,
        )

        val entered = initial.withDiagnosticSelectionMode(true)
        assertTrue(entered.isDiagnosticSelectionMode)
        assertFalse(entered.showApplyGuide)
        assertEquals(StudioTab.ICONS, entered.activeTab)

        // Select Clock first while searching for "clock", then Camera while searching for "cam".
        val searchedClock = entered.copy(searchQuery = "clock")
        assertEquals(listOf(clock), searchedClock.filteredApps)
        val pickedClock = searchedClock.withToggledDiagnosticApp(clock)

        val searchedCam = pickedClock.copy(searchQuery = "cam")
        assertEquals(listOf(cam), searchedCam.filteredApps)
        val pickedBoth = searchedCam.withToggledDiagnosticApp(cam)

        // Selection persists across search changes and preserves canonical apps order (Camera, Clock).
        assertEquals(setOf(clock.componentInfo, cam.componentInfo), pickedBoth.selectedDiagnosticComponents)
        assertEquals(listOf(cam, clock), pickedBoth.copy(searchQuery = "").selectedDiagnosticApps)

        // Toggling Clock again deselects it without affecting Camera.
        val toggledOff = pickedBoth.withToggledDiagnosticApp(clock)
        assertEquals(listOf(cam), toggledOff.selectedDiagnosticApps)

        // Clearing keeps selection mode active but empties selection.
        val cleared = toggledOff.withClearedDiagnosticSelection()
        assertTrue(cleared.isDiagnosticSelectionMode)
        assertTrue(cleared.selectedDiagnosticComponents.isEmpty())
        assertTrue(cleared.selectedDiagnosticApps.isEmpty())

        // Exiting clears selection and leaves selection mode.
        val exited = pickedBoth.withDiagnosticSelectionMode(false)
        assertFalse(exited.isDiagnosticSelectionMode)
        assertTrue(exited.selectedDiagnosticComponents.isEmpty())
        assertTrue(exited.selectedDiagnosticApps.isEmpty())
    }

    @Test
    fun diagnosticSelectionMode_prunesRemovedAppsOnRefresh() {
        val cam = InstalledAppInfo("Camera", "com.example.camera", "Main", "ComponentInfo{a/b}", "ic_0")
        val music = InstalledAppInfo("Music", "com.example.music", "Main", "ComponentInfo{c/d}", "ic_1")
        val clock = InstalledAppInfo("Clock", "com.example.clock", "Main", "ComponentInfo{e/f}", "ic_2")

        val state = IconStudioUiState(
            isLoadingApps = false,
            apps = listOf(cam, music, clock),
            isDiagnosticSelectionMode = true,
            selectedDiagnosticComponents = setOf(cam.componentInfo, music.componentInfo),
        )

        val refreshedApps = listOf(cam, clock)
        val pruned = state.copy(apps = refreshedApps).withPrunedDiagnosticSelection(refreshedApps)
        assertEquals(setOf(cam.componentInfo), pruned.selectedDiagnosticComponents)
        assertEquals(listOf(cam), pruned.selectedDiagnosticApps)
    }

    @Test
    fun diagnosticExportHelpers_subsetFileNameAndScopeLabel() {
        assertEquals("iconsmith_diagnostic_pack.zip", InstalledAppsRepository.diagnosticZipFileName(isSubset = false))
        assertEquals("iconsmith_diagnostic_selected.zip", InstalledAppsRepository.diagnosticZipFileName(isSubset = true))

        assertEquals("1 selected app", InstalledAppsRepository.formatDiagnosticScopeLabel(1, 50))
        assertEquals("5 selected apps", InstalledAppsRepository.formatDiagnosticScopeLabel(5, 50))
        assertEquals("1 app", InstalledAppsRepository.formatDiagnosticScopeLabel(1, 1))
        assertEquals("50 apps", InstalledAppsRepository.formatDiagnosticScopeLabel(50, 50))
    }

    @Test
    fun appVersionComparator_detectsNewerReleaseAndRejectsEqualOrOlder() {
        assertTrue(AppVersionComparator.isNewerVersion("1.4.2-sideload", "v1.4.3"))
        assertTrue(AppVersionComparator.isNewerVersion("1.4.2-sideload", "v1.4.10"))
        assertTrue(AppVersionComparator.isNewerVersion("1.4.2", "v2.0.0 (beta)"))
        assertFalse(AppVersionComparator.isNewerVersion("1.4.2-sideload", "v1.4.2"))
        assertFalse(AppVersionComparator.isNewerVersion("1.4.2", "v1.4.1"))
    }

    @Test
    fun parseGitHubReleaseJson_parsesLatestReleaseAndPreReleaseArrayAndSanitizesUrls() {
        val latestJson = """
            {
              "tag_name": "v1.4.3",
              "draft": false,
              "html_url": "https://github.com/Player798xy/IconSmith/releases/tag/v1.4.3",
              "body": "Cleaner 3D flattening"
            }
        """.trimIndent()
        val parsedLatest = AppVersionComparator.parseGitHubReleaseJson(latestJson, "1.4.2-sideload")
        assertEquals("v1.4.3", parsedLatest?.latestVersion)
        assertEquals("https://github.com/Player798xy/IconSmith/releases/tag/v1.4.3", parsedLatest?.downloadUrl)

        val arrayWithDraftJson = """
            [
              {
                "tag_name": "v9.9.9",
                "draft": true,
                "html_url": "https://github.com/Player798xy/IconSmith/releases/tag/v9.9.9"
              },
              {
                "tag_name": "1.5.0-beta",
                "draft": false,
                "prerelease": true,
                "html_url": "https://evil.example/fake.apk"
              }
            ]
        """.trimIndent()
        val parsedPre = AppVersionComparator.parseGitHubReleaseJson(arrayWithDraftJson, "1.4.2")
        assertEquals("v1.5.0-beta", parsedPre?.latestVersion)
        assertEquals(AppVersionComparator.RELEASES_FALLBACK_URL, parsedPre?.downloadUrl)

        val olderJson = """{"tag_name": "v1.4.2", "draft": false}"""
        assertEquals(null, AppVersionComparator.parseGitHubReleaseJson(olderJson, "1.4.2-sideload"))
    }

    @Test
    fun uiStateVisibleUpdate_respectsDismissalFlag() {
        val info = AppUpdateInfo(
            latestVersion = "v1.4.3",
            downloadUrl = "https://github.com/Player798xy/IconSmith/releases/tag/v1.4.3",
        )
        val initial = IconStudioUiState(availableUpdate = info)
        assertEquals(info, initial.visibleUpdate)

        val dismissed = initial.copy(updateBannerDismissed = true)
        assertEquals(null, dismissed.visibleUpdate)
    }
}
