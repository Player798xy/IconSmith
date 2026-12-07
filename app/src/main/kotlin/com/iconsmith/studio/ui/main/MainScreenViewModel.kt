package com.iconsmith.studio.ui.main

import android.app.Application
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.LruCache
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.iconsmith.studio.data.InstalledAppInfo
import com.iconsmith.studio.data.InstalledAppsRepository
import com.iconsmith.studio.data.PersistedStudioState
import com.iconsmith.studio.data.StudioPreferencesRepository
import com.iconsmith.studio.data.StylePreset
import com.iconsmith.studio.distribution.AppUpdateChecker
import com.iconsmith.studio.distribution.AppUpdateInfo
import com.iconsmith.studio.distribution.PackDistributionResult
import com.iconsmith.studio.distribution.PackDistributor
import com.iconsmith.studio.distribution.PlatformDistributorFactory
import com.iconsmith.studio.distribution.PlatformUpdateCheckerFactory
import com.iconsmith.studio.engine.IconShape
import com.iconsmith.studio.engine.IconColorMath
import com.iconsmith.studio.engine.IconStyleConfig
import com.iconsmith.studio.engine.IconStyleMode
import com.iconsmith.studio.engine.SceneShape
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

enum class StudioTab {
    ICONS,
    STYLE,
}

data class IconStudioUiState(
    val isLoadingApps: Boolean = true,
    val apps: List<InstalledAppInfo> = emptyList(),
    val searchQuery: String = "",
    val config: IconStyleConfig = IconStyleConfig(),
    val perAppOverrides: Map<String, IconStyleConfig> = emptyMap(),
    val savedPresets: List<StylePreset> = emptyList(),
    val showFineTune: Boolean = false,
    val showOriginalBadge: Boolean = false,
    val selectedApp: InstalledAppInfo? = null,
    val isBuilding: Boolean = false,
    val buildStatusText: String? = null,
    val buildProgressFraction: Float = 0f,
    val lastBuiltApk: File? = null,
    val lastExportedZip: File? = null,
    val lastExportedPng: File? = null,
    val isPackInstalled: Boolean = false,
    val showApplyGuide: Boolean = false,
    val statusMessage: String? = null,
    val activeTab: StudioTab = StudioTab.ICONS,
    val showOverridesOnly: Boolean = false,
    val isDiagnosticUnlocked: Boolean = false,
    val isDiagnosticSelectionMode: Boolean = false,
    val selectedDiagnosticComponents: Set<String> = emptySet(),
    val availableUpdate: AppUpdateInfo? = null,
    val updateBannerDismissed: Boolean = false,
) {
    val visibleUpdate: AppUpdateInfo?
        get() = availableUpdate?.takeIf { !updateBannerDismissed }
    val filteredApps: List<InstalledAppInfo>
        get() = if (searchQuery.isBlank()) {
            apps
        } else {
            val q = searchQuery.trim()
            apps.filter {
                it.label.contains(q, ignoreCase = true) ||
                    it.packageName.contains(q, ignoreCase = true)
            }
        }

    val displayedApps: List<InstalledAppInfo>
        get() = if (showOverridesOnly) {
            filteredApps.filter { perAppOverrides.containsKey(it.componentInfo) }
        } else {
            filteredApps
        }

    val isThemeParkPresetActive: Boolean
        get() = config.shape == IconShape.NO_MASK && !config.subtleBorder

    val selectedDiagnosticApps: List<InstalledAppInfo>
        get() = apps.filter { it.componentInfo in selectedDiagnosticComponents }

    fun effectiveConfigFor(app: InstalledAppInfo): IconStyleConfig =
        perAppOverrides[app.componentInfo] ?: config

    internal fun withCustomOverrideEnabled(app: InstalledAppInfo, enabled: Boolean): IconStudioUiState {
        val updated = perAppOverrides.toMutableMap()
        if (enabled) {
            if (!updated.containsKey(app.componentInfo)) {
                updated[app.componentInfo] = config
            }
        } else {
            updated.remove(app.componentInfo)
        }
        return copy(perAppOverrides = updated)
    }

    internal fun withAppOverride(app: InstalledAppInfo, overrideConfig: IconStyleConfig?): IconStudioUiState {
        val updated = perAppOverrides.toMutableMap()
        if (overrideConfig == null) {
            updated.remove(app.componentInfo)
        } else {
            updated[app.componentInfo] = overrideConfig
        }
        return copy(perAppOverrides = updated)
    }

    internal fun withOneUiThemeParkPreset(): IconStudioUiState = copy(
        config = config.copy(
            shape = IconShape.NO_MASK,
            subtleBorder = false,
        ),
        statusMessage = "Applied One UI 9 Theme Park preset (Full Bleed, no double border)",
    )

    internal fun withDiagnosticSelectionMode(enabled: Boolean): IconStudioUiState =
        if (enabled) {
            copy(
                isDiagnosticSelectionMode = true,
                showApplyGuide = false,
                activeTab = StudioTab.ICONS,
            )
        } else {
            copy(
                isDiagnosticSelectionMode = false,
                selectedDiagnosticComponents = emptySet(),
            )
        }

    internal fun withToggledDiagnosticApp(app: InstalledAppInfo): IconStudioUiState {
        val updated = selectedDiagnosticComponents.toMutableSet()
        if (!updated.add(app.componentInfo)) {
            updated.remove(app.componentInfo)
        }
        return copy(selectedDiagnosticComponents = updated)
    }

    internal fun withClearedDiagnosticSelection(): IconStudioUiState =
        copy(selectedDiagnosticComponents = emptySet())

    internal fun withPrunedDiagnosticSelection(validApps: List<InstalledAppInfo>): IconStudioUiState {
        if (selectedDiagnosticComponents.isEmpty()) return this
        val validKeys = validApps.mapTo(HashSet()) { it.componentInfo }
        return copy(
            selectedDiagnosticComponents = selectedDiagnosticComponents.filterTo(LinkedHashSet()) { it in validKeys },
        )
    }
}

class MainScreenViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = InstalledAppsRepository(application)
    private val prefs = StudioPreferencesRepository(application)
    val distributor: PackDistributor = PlatformDistributorFactory.create()
    private val updateChecker: AppUpdateChecker = PlatformUpdateCheckerFactory.create()

    private val _uiState = MutableStateFlow(IconStudioUiState())
    val uiState: StateFlow<IconStudioUiState> = _uiState.asStateFlow()

    // Bound preview cache by memory (32 MB) rather than raw count.
    private val previewCache = object : LruCache<String, Bitmap>(32 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            (value.allocationByteCount / 1024).coerceAtLeast(1)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val previewDispatcher = Dispatchers.Default.limitedParallelism(2)

    private var refreshJob: Job? = null
    private var exportOrBuildJob: Job? = null

    init {
        val persisted = prefs.loadState()
        _uiState.update {
            it.copy(
                config = persisted.globalConfig,
                perAppOverrides = persisted.perAppOverrides,
                savedPresets = persisted.presets,
            )
        }
        refreshInstalledApps()
        checkForAppUpdate()
    }

    fun checkForAppUpdate(force: Boolean = false) {
        viewModelScope.launch {
            try {
                val info = withContext(Dispatchers.IO) {
                    val nowMs = System.currentTimeMillis()
                    val lastCheckMs = prefs.loadLastUpdateCheckMs()
                    if (!force && !StudioPreferencesRepository.shouldCheckForUpdate(lastCheckMs, nowMs)) {
                        return@withContext null
                    }
                    val currentVersion = resolveInstalledVersionName() ?: return@withContext null
                    prefs.saveLastUpdateCheckMs(nowMs)
                    updateChecker.checkForUpdate(currentVersion)
                }
                if (info != null) {
                    _uiState.update { it.copy(availableUpdate = info, updateBannerDismissed = false) }
                }
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
            }
        }
    }

    fun dismissUpdatePrompt() {
        _uiState.update { it.copy(updateBannerDismissed = true) }
    }

    private fun resolveInstalledVersionName(): String? {
        val app = getApplication<Application>()
        return try {
            val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                app.packageManager.getPackageInfo(
                    app.packageName,
                    PackageManager.PackageInfoFlags.of(0L),
                )
            } else {
                @Suppress("DEPRECATION")
                app.packageManager.getPackageInfo(app.packageName, 0)
            }
            pkgInfo.versionName
        } catch (_: Throwable) {
            null
        }
    }

    fun refreshInstalledApps() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingApps = true) }
            try {
                val (apps, packInstalled) = withContext(Dispatchers.IO) {
                    repository.loadLaunchableApps() to distributor.isGeneratedPackInstalled(getApplication())
                }
                previewCache.evictAll()
                _uiState.update {
                    it.copy(
                        isLoadingApps = false,
                        apps = apps,
                        isPackInstalled = packInstalled,
                    ).withPrunedDiagnosticSelection(apps)
                }
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                _uiState.update {
                    it.copy(
                        isLoadingApps = false,
                        statusMessage = "Failed to load apps: ${t.message ?: t.javaClass.simpleName}",
                    )
                }
            }
        }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun setActiveTab(tab: StudioTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun toggleOverridesOnly() {
        _uiState.update { it.copy(showOverridesOnly = !it.showOverridesOnly) }
    }

    fun setShowOverridesOnly(show: Boolean) {
        _uiState.update { it.copy(showOverridesOnly = show) }
    }

    fun toggleFineTune() {
        _uiState.update { it.copy(showFineTune = !it.showFineTune) }
    }

    fun toggleOriginalBadge() {
        _uiState.update { it.copy(showOriginalBadge = !it.showOriginalBadge) }
    }

    private inline fun mutateGlobalConfig(
        statusMessage: String? = null,
        crossinline transform: (IconStyleConfig) -> IconStyleConfig,
    ) {
        var nextCfg: IconStyleConfig? = null
        _uiState.update { state ->
            val updated = transform(state.config)
            nextCfg = updated
            if (statusMessage != null) {
                state.copy(config = updated, statusMessage = statusMessage)
            } else {
                state.copy(config = updated)
            }
        }
        nextCfg?.let(prefs::saveGlobalConfig)
    }

    private inline fun mutateOverridesState(crossinline transform: (IconStudioUiState) -> IconStudioUiState) {
        var nextOverrides: Map<String, IconStyleConfig>? = null
        _uiState.update { state ->
            val updated = transform(state)
            nextOverrides = updated.perAppOverrides
            updated
        }
        nextOverrides?.let(prefs::savePerAppOverrides)
    }

    fun setMode(mode: IconStyleMode) {
        mutateGlobalConfig { it.copy(mode = mode) }
    }

    fun setBgColor(argb: Int) {
        val solidBg = IconColorMath.opaque(argb)
        mutateGlobalConfig { cfg ->
            val nextGlyph = IconColorMath.autoContrastingGlyph(solidBg, cfg.glyphColor)
            cfg.copy(bgColor = solidBg, glyphColor = nextGlyph)
        }
    }

    fun setGlyphColor(argb: Int) {
        val solidGlyph = IconColorMath.opaque(argb)
        mutateGlobalConfig { it.copy(glyphColor = solidGlyph) }
    }

    fun swapColors() {
        mutateGlobalConfig { cfg ->
            cfg.copy(
                bgColor = cfg.glyphColor,
                glyphColor = cfg.bgColor,
            )
        }
    }

    fun setShape(shape: IconShape) {
        mutateGlobalConfig { it.withBadgeShape(shape) }
    }

    fun setSceneShape(sceneShape: SceneShape) {
        mutateGlobalConfig { it.copy(sceneShape = sceneShape) }
    }

    fun setIconScale(scale: Float) {
        val quantized = quantizeScale(scale, IconStyleConfig.MIN_ICON_SCALE, IconStyleConfig.MAX_ICON_SCALE)
        mutateGlobalConfig { it.copy(iconScale = quantized) }
    }

    fun setGlyphScale(scale: Float) {
        val quantized = quantizeScale(scale, IconStyleConfig.MIN_GLYPH_SCALE, IconStyleConfig.MAX_GLYPH_SCALE)
        mutateGlobalConfig { it.copy(glyphScale = quantized) }
    }

    fun setContrast(contrast: Float) {
        val quantized = quantizeContrast(contrast)
        mutateGlobalConfig { it.copy(contrast = quantized) }
    }

    companion object {
        internal fun quantizeContrast(contrast: Float): Float =
            (contrast.coerceIn(0.80f, 2.10f) * 20f).roundToInt() / 20f

        internal fun quantizeScale(scale: Float, minVal: Float, maxVal: Float): Float =
            (scale.coerceIn(minVal, maxVal) * 100f).roundToInt() / 100f
    }

    fun setDotGridSize(gridSize: Int) {
        mutateGlobalConfig { it.copy(dotGridSize = gridSize) }
    }

    fun setRedAccent(enabled: Boolean) {
        mutateGlobalConfig { it.copy(redAccent = enabled) }
    }

    fun setSubtleBorder(enabled: Boolean) {
        mutateGlobalConfig { it.copy(subtleBorder = enabled) }
    }

    fun setInvertGlyph(enabled: Boolean) {
        mutateGlobalConfig { it.copy(invertGlyph = enabled) }
    }

    fun setDepthEffect(enabled: Boolean) {
        mutateGlobalConfig { it.copy(depthEffect = enabled) }
    }

    fun setFallbackBw(enabled: Boolean) {
        mutateGlobalConfig { it.copy(fallbackBw = enabled) }
    }

    fun setFallbackTint(enabled: Boolean) {
        mutateGlobalConfig { it.copy(fallbackTint = enabled) }
    }

    fun setGlyphLineClassicFallback(enabled: Boolean) {
        mutateGlobalConfig { it.copy(glyphLineClassicFallback = enabled) }
    }

    fun applyOneUiThemeParkPreset() {
        var nextCfg: IconStyleConfig? = null
        _uiState.update { state ->
            val nextState = state.withOneUiThemeParkPreset()
            nextCfg = nextState.config
            nextState
        }
        nextCfg?.let(prefs::saveGlobalConfig)
    }

    fun applyStyleConfig(config: IconStyleConfig) {
        val normalized = config.copy(
            bgColor = IconColorMath.opaque(config.bgColor),
            glyphColor = IconColorMath.opaque(config.glyphColor),
        )
        mutateGlobalConfig { normalized }
    }

    fun resetGlobalConfig() {
        mutateGlobalConfig { IconStyleConfig() }
    }

    fun saveCurrentStyleAsPreset(rawName: String) {
        val name = rawName.trim()
        if (name.isEmpty()) return
        val now = System.currentTimeMillis()
        var nextPresets: List<StylePreset>? = null
        _uiState.update { state ->
            val preset = StylePreset(
                id = "preset_${now}_${state.savedPresets.size}",
                name = name,
                config = state.config,
                createdAtMs = now,
            )
            val updated = listOf(preset) + state.savedPresets
            nextPresets = updated
            state.copy(
                savedPresets = updated,
                statusMessage = "Saved preset '$name'",
            )
        }
        nextPresets?.let(prefs::savePresets)
    }

    fun applySavedPreset(preset: StylePreset) {
        mutateGlobalConfig(statusMessage = "Applied preset '${preset.name}'") {
            preset.config.copy(
                bgColor = IconColorMath.opaque(preset.config.bgColor),
                glyphColor = IconColorMath.opaque(preset.config.glyphColor),
            )
        }
    }

    fun deleteSavedPreset(presetId: String) {
        var nextPresets: List<StylePreset>? = null
        _uiState.update { state ->
            val updated = state.savedPresets.filterNot { it.id == presetId }
            nextPresets = updated
            state.copy(
                savedPresets = updated,
                statusMessage = "Removed preset",
            )
        }
        nextPresets?.let(prefs::savePresets)
    }

    fun buildBackupJson(): String {
        val state = _uiState.value
        return StudioPreferencesRepository.encodeBackupJson(
            PersistedStudioState(
                globalConfig = state.config,
                perAppOverrides = state.perAppOverrides,
                presets = state.savedPresets,
            ),
        )
    }

    fun importBackupJson(json: String): Boolean {
        val imported = StudioPreferencesRepository.decodeBackupJson(json)
        if (imported == null) {
            _uiState.update { it.copy(statusMessage = "Could not read IconSmith backup file") }
            return false
        }
        previewCache.evictAll()
        _uiState.update { state ->
            state.copy(
                config = imported.globalConfig,
                perAppOverrides = imported.perAppOverrides,
                savedPresets = imported.presets,
                statusMessage = "Restored ${imported.presets.size} presets & ${imported.perAppOverrides.size} app overrides",
            )
        }
        prefs.saveGlobalConfig(imported.globalConfig)
        prefs.savePerAppOverrides(imported.perAppOverrides)
        prefs.savePresets(imported.presets)
        return true
    }

    fun setPendingInstallApk(file: File?) {
        prefs.savePendingApkPath(file?.absolutePath)
    }

    fun peekPendingInstallApk(): File? {
        val path = prefs.loadPendingApkPath() ?: return null
        val file = File(path)
        return if (file.isFile) {
            file
        } else {
            prefs.savePendingApkPath(null)
            null
        }
    }

    fun consumePendingInstallApk(): File? =
        peekPendingInstallApk().also { prefs.savePendingApkPath(null) }

    fun selectApp(app: InstalledAppInfo?) {
        _uiState.update { it.copy(selectedApp = app) }
    }

    fun setCustomOverrideEnabled(app: InstalledAppInfo, enabled: Boolean) {
        mutateOverridesState { state -> state.withCustomOverrideEnabled(app, enabled) }
    }

    fun setAppOverride(app: InstalledAppInfo, overrideConfig: IconStyleConfig?) {
        mutateOverridesState { state -> state.withAppOverride(app, overrideConfig) }
    }

    fun resetAllOverrides() {
        mutateOverridesState { state -> state.copy(perAppOverrides = emptyMap(), showOverridesOnly = false) }
    }

    fun refreshPackInstallStatus() {
        viewModelScope.launch {
            val installed = withContext(Dispatchers.IO) {
                distributor.isGeneratedPackInstalled(getApplication())
            }
            _uiState.update { it.copy(isPackInstalled = installed) }
        }
    }

    fun setShowApplyGuide(show: Boolean) {
        _uiState.update { it.copy(showApplyGuide = show) }
    }

    fun unlockDiagnosticExport() {
        _uiState.update { it.copy(isDiagnosticUnlocked = true) }
    }

    fun startDiagnosticAppSelection() {
        _uiState.update { it.withDiagnosticSelectionMode(true) }
    }

    fun exitDiagnosticAppSelection() {
        _uiState.update { it.withDiagnosticSelectionMode(false) }
    }

    fun toggleDiagnosticAppSelection(app: InstalledAppInfo) {
        _uiState.update { it.withToggledDiagnosticApp(app) }
    }

    fun clearDiagnosticAppSelection() {
        _uiState.update { it.withClearedDiagnosticSelection() }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    fun clearBuiltApkTrigger() {
        _uiState.update { it.copy(lastBuiltApk = null) }
    }

    fun clearExportedZipTrigger() {
        _uiState.update { it.copy(lastExportedZip = null) }
    }

    fun clearExportedPngTrigger() {
        _uiState.update { it.copy(lastExportedPng = null) }
    }

    fun effectiveConfigFor(app: InstalledAppInfo): IconStyleConfig =
        _uiState.value.effectiveConfigFor(app)

    fun peekPreview(app: InstalledAppInfo, config: IconStyleConfig, size: Int = 288): Bitmap? {
        val key = previewCacheKey(app, config, size)
        return previewCache.get(key)?.takeUnless { it.isRecycled }
    }

    suspend fun loadPreview(app: InstalledAppInfo, config: IconStyleConfig, size: Int = 288): Bitmap? {
        val key = previewCacheKey(app, config, size)
        previewCache.get(key)?.takeUnless { it.isRecycled }?.let { return it }
        return withContext(previewDispatcher) {
            previewCache.get(key)?.takeUnless { it.isRecycled }?.let { return@withContext it }
            try {
                repository.renderPreview(app, config, size = size)?.also { bmp ->
                    previewCache.put(key, bmp)
                }
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                if (t is OutOfMemoryError) {
                    previewCache.evictAll()
                    repository.clearMemoryCaches()
                }
                null
            }
        }
    }

    fun loadOriginalDrawable(app: InstalledAppInfo): Drawable? =
        repository.getOriginalDrawable(app)

    fun peekCachedPreview(app: InstalledAppInfo, config: IconStyleConfig): Bitmap? =
        peekPreview(app, config)

    suspend fun getOrRenderPreview(app: InstalledAppInfo, config: IconStyleConfig): Bitmap? =
        loadPreview(app, config)

    fun getOriginalDrawable(app: InstalledAppInfo): Drawable? =
        repository.getOriginalDrawable(app)

    private fun previewCacheKey(app: InstalledAppInfo, config: IconStyleConfig, size: Int): String =
        "${app.componentInfo}|$config|$size"

    fun runPrimaryDistributionAction() {
        val state = _uiState.value
        if (exportOrBuildJob?.isActive == true || state.isBuilding || state.apps.isEmpty()) return

        exportOrBuildJob = viewModelScope.launch {
            repository.clearMemoryCaches()
            _uiState.update {
                it.copy(
                    isBuilding = true,
                    buildProgressFraction = 0f,
                    buildStatusText = "Starting...",
                    lastBuiltApk = null,
                    lastExportedZip = null,
                )
            }

            try {
                val result = withContext(Dispatchers.Default) {
                    distributor.executePrimaryAction(
                        context = getApplication(),
                        repository = repository,
                        apps = state.apps,
                        globalConfig = state.config,
                        perAppOverrides = state.perAppOverrides,
                    ) { progress ->
                        _uiState.update {
                            it.copy(
                                buildProgressFraction = progress.fraction,
                                buildStatusText = progress.statusText,
                            )
                        }
                    }
                }
                when (result) {
                    is PackDistributionResult.ApkReady -> _uiState.update {
                        it.copy(
                            isBuilding = false,
                            buildProgressFraction = 1f,
                            buildStatusText = null,
                            lastBuiltApk = result.file,
                            statusMessage = "Built ${result.appCount} icons into IconSmith Auto Pack APK",
                        )
                    }
                    is PackDistributionResult.ZipReady -> _uiState.update {
                        it.copy(
                            isBuilding = false,
                            buildProgressFraction = 1f,
                            buildStatusText = null,
                            lastExportedZip = result.file,
                            statusMessage = "Exported ${result.appCount} icons + appfilter.xml",
                        )
                    }
                }
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                _uiState.update {
                    it.copy(
                        isBuilding = false,
                        buildStatusText = null,
                        statusMessage = "Build failed: ${t.message ?: t.javaClass.simpleName}",
                    )
                }
            }
        }
    }

    fun saveSingleIconToGallery(app: InstalledAppInfo) {
        val cfg = effectiveConfigFor(app)
        viewModelScope.launch {
            try {
                val savedPath = withContext(Dispatchers.Default) {
                    repository.saveSingleIconPngToGallery(app, cfg)
                }
                _uiState.update {
                    it.copy(
                        statusMessage = if (savedPath != null) {
                            "Saved ${app.label} to $savedPath"
                        } else {
                            "Could not save PNG for ${app.label}"
                        },
                    )
                }
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                _uiState.update {
                    it.copy(statusMessage = "Save failed: ${t.message ?: t.javaClass.simpleName}")
                }
            }
        }
    }

    fun shareSingleIcon(app: InstalledAppInfo) {
        val cfg = effectiveConfigFor(app)
        viewModelScope.launch {
            try {
                val pngFile = withContext(Dispatchers.Default) {
                    repository.exportSingleIconPng(app, cfg)
                }
                if (pngFile != null) {
                    _uiState.update { it.copy(lastExportedPng = pngFile) }
                } else {
                    _uiState.update { it.copy(statusMessage = "Could not render ${app.label}") }
                }
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                _uiState.update {
                    it.copy(statusMessage = "Share failed: ${t.message ?: t.javaClass.simpleName}")
                }
            }
        }
    }

    fun exportIconsZip() {
        val state = _uiState.value
        if (exportOrBuildJob?.isActive == true || state.isBuilding || state.apps.isEmpty()) return

        exportOrBuildJob = viewModelScope.launch {
            repository.clearMemoryCaches()
            _uiState.update {
                it.copy(
                    isBuilding = true,
                    buildProgressFraction = 0f,
                    buildStatusText = "Exporting PNG bundle...",
                    lastExportedZip = null,
                )
            }
            try {
                val zipFile = withContext(Dispatchers.Default) {
                    repository.exportIconsZip(
                        apps = state.apps,
                        globalConfig = state.config,
                        perAppOverrides = state.perAppOverrides,
                    ) { cur, total ->
                        _uiState.update {
                            it.copy(
                                buildProgressFraction = cur.toFloat() / total.coerceAtLeast(1),
                                buildStatusText = "Packing PNG $cur/$total...",
                            )
                        }
                    }
                }
                _uiState.update {
                    it.copy(
                        isBuilding = false,
                        buildStatusText = null,
                        lastExportedZip = zipFile,
                        statusMessage = "Exported ${state.apps.size} icons + appfilter.xml",
                    )
                }
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                _uiState.update {
                    it.copy(
                        isBuilding = false,
                        buildStatusText = null,
                        statusMessage = "Export failed: ${t.message ?: t.javaClass.simpleName}",
                    )
                }
            }
        }
    }

    fun exportDiagnosticIconPack() {
        val state = _uiState.value
        if (exportOrBuildJob?.isActive == true || state.isBuilding || state.apps.isEmpty()) return
        exportDiagnosticApps(
            appsToExport = state.apps,
            totalInstalledCount = state.apps.size,
            isSubset = false,
        )
    }

    fun exportSelectedDiagnosticIconPack() {
        val state = _uiState.value
        if (exportOrBuildJob?.isActive == true || state.isBuilding) return
        val selected = state.selectedDiagnosticApps
        if (selected.isEmpty()) return
        exportDiagnosticApps(
            appsToExport = selected,
            totalInstalledCount = state.apps.size,
            isSubset = true,
        )
    }

    private fun exportDiagnosticApps(
        appsToExport: List<InstalledAppInfo>,
        totalInstalledCount: Int,
        isSubset: Boolean,
    ) {
        val state = _uiState.value
        if (appsToExport.isEmpty()) return

        exportOrBuildJob = viewModelScope.launch {
            repository.clearMemoryCaches()
            _uiState.update {
                it.copy(
                    showApplyGuide = false,
                    isDiagnosticSelectionMode = false,
                    selectedDiagnosticComponents = emptySet(),
                    isBuilding = true,
                    buildProgressFraction = 0f,
                    buildStatusText = if (isSubset) {
                        "Exporting ${appsToExport.size} selected diagnostic sheets..."
                    } else {
                        "Exporting diagnostic sheets..."
                    },
                    lastExportedZip = null,
                )
            }
            try {
                val zipFile = withContext(Dispatchers.Default) {
                    repository.exportDiagnosticIconPackZip(
                        apps = appsToExport,
                        globalConfig = state.config,
                        perAppOverrides = state.perAppOverrides,
                        totalInstalledCount = totalInstalledCount,
                    ) { cur, total ->
                        _uiState.update {
                            it.copy(
                                buildProgressFraction = cur.toFloat() / total.coerceAtLeast(1),
                                buildStatusText = "Diagnostic $cur/$total...",
                            )
                        }
                    }
                }
                _uiState.update {
                    it.copy(
                        isBuilding = false,
                        buildProgressFraction = 1f,
                        buildStatusText = null,
                        lastExportedZip = zipFile,
                        statusMessage = "Exported diagnostic sheets for ${
                            InstalledAppsRepository.formatDiagnosticScopeLabel(
                                exportedCount = appsToExport.size,
                                totalInstalledCount = totalInstalledCount,
                            )
                        }",
                    )
                }
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                _uiState.update {
                    it.copy(
                        isBuilding = false,
                        buildStatusText = null,
                        statusMessage = "Diagnostic export failed: ${t.message ?: t.javaClass.simpleName}",
                    )
                }
            }
        }
    }

    fun pinShortcut(app: InstalledAppInfo) {
        val cfg = effectiveConfigFor(app)
        viewModelScope.launch {
            val ok = withContext(Dispatchers.Default) {
                repository.pinShortcutToHomeScreen(app, cfg)
            }
            _uiState.update {
                it.copy(
                    statusMessage = if (ok) {
                        "Requested home-screen shortcut for ${app.label}"
                    } else {
                        "Your current launcher doesn't support pinning shortcuts"
                    },
                )
            }
        }
    }
}
