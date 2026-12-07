package com.iconsmith.studio.data

import com.iconsmith.studio.engine.IconShape
import com.iconsmith.studio.engine.IconStyleConfig
import com.iconsmith.studio.engine.IconStyleMode
import com.iconsmith.studio.engine.SceneShape
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StudioPreferencesRepositoryTest {

    @Test
    fun backupJson_roundTripsGlobalConfigPerAppOverridesAndPresets() {
        val global = IconStyleConfig(
            mode = IconStyleMode.DOT_MATRIX,
            bgColor = 0xFF101820.toInt(),
            glyphColor = 0xFF00D4D4.toInt(),
            shape = IconShape.SQUIRCLE,
            sceneShape = SceneShape.ROUNDED_SQUARE,
            dotGridSize = 29,
            glyphScale = 0.62f,
            iconScale = 0.92f,
            contrast = 1.45f,
            redAccent = true,
            subtleBorder = false,
            invertGlyph = true,
            depthEffect = true,
            fallbackBw = false,
            fallbackTint = true,
            glyphLineClassicFallback = true,
        )
        val appOverride = IconStyleConfig(
            mode = IconStyleMode.GLYPH_OUTLINE,
            bgColor = 0xFF216FF3.toInt(),
            glyphColor = 0xFFFFFFFF.toInt(),
            redAccent = true,
            customGlyphId = "builtin:game",
        )
        val preset = StylePreset(
            id = "preset_amoled_red",
            name = "AMOLED Red",
            config = global,
            createdAtMs = 1_765_000_000_000L,
        )
        val original = PersistedStudioState(
            globalConfig = global,
            perAppOverrides = mapOf("ComponentInfo{com.example/MainActivity}" to appOverride),
            presets = listOf(preset),
            activePackSlot = PackSlot.SLOT_2,
            slotLabels = mapOf(1 to "Light Pack"),
        )

        val encoded = StudioPreferencesRepository.encodeBackupJson(original)
        val decoded = StudioPreferencesRepository.decodeBackupJson(encoded)

        assertEquals(original, decoded)
    }

    @Test
    fun decodeBackupJson_rejectsInvalidJsonAndFallsBackSafelyOnUnknownEnums() {
        assertNull(StudioPreferencesRepository.decodeBackupJson("not json"))
        assertNull(StudioPreferencesRepository.decodeBackupJson("""{"format":"other_app","version":1}"""))
        assertNull(StudioPreferencesRepository.decodeBackupJson("""{"format":"iconsmith_backup","version":1}"""))

        val fallbackJson = JSONObject().apply {
            put("format", "iconsmith_backup")
            put("version", 1)
            put(
                "globalConfig",
                JSONObject().apply {
                    put("mode", "FUTURE_MODE")
                    put("shape", "HEXAGON")
                    put("sceneShape", "STAR")
                    put("dotGridSize", 99)
                    put("redAccent", true)
                },
            )
        }.toString()

        val decoded = StudioPreferencesRepository.decodeBackupJson(fallbackJson)!!
        assertEquals(IconStyleMode.MONOCHROME, decoded.globalConfig.mode)
        assertEquals(IconShape.CIRCLE, decoded.globalConfig.shape)
        assertEquals(SceneShape.CIRCLE, decoded.globalConfig.sceneShape)
        assertEquals(33, decoded.globalConfig.dotGridSize)
        assertTrue(decoded.globalConfig.redAccent)
    }

    @Test
    fun deterministicDrawableName_isOrderIndependentAndUniquePerComponent() {
        val pkg = "com.Example-App.One"
        val compA = "ComponentInfo{com.Example-App.One/.MainActivity}"
        val compB = "ComponentInfo{com.Example-App.One/.SettingsActivity}"

        val firstA = InstalledAppsRepository.deterministicDrawableName(pkg, compA)
        val secondA = InstalledAppsRepository.deterministicDrawableName(pkg, compA)
        val firstB = InstalledAppsRepository.deterministicDrawableName(pkg, compB)

        assertEquals(firstA, secondA)
        assertNotEquals(firstA, firstB)
        assertTrue("Drawable name must match Android res identifier rules: $firstA", firstA.matches(Regex("^ic_[a-z0-9_]+_[0-9a-f]{8}$")))
        assertTrue(firstB.matches(Regex("^ic_[a-z0-9_]+_[0-9a-f]{8}$")))
        assertEquals("ic_app_6b86b273", InstalledAppsRepository.deterministicDrawableName("...", "1").take(15).let {
            InstalledAppsRepository.deterministicDrawableName("...", "1")
        })
    }

    @Test
    fun shouldCheckForUpdate_throttlesChecksToOncePer24Hours() {
        val dayMs = StudioPreferencesRepository.DEFAULT_UPDATE_CHECK_INTERVAL_MS
        val t0 = 1_796_500_000_000L

        assertTrue(StudioPreferencesRepository.shouldCheckForUpdate(lastCheckMs = 0L, nowMs = t0))
        assertFalse(StudioPreferencesRepository.shouldCheckForUpdate(lastCheckMs = t0, nowMs = t0 + 60_000L))
        assertFalse(StudioPreferencesRepository.shouldCheckForUpdate(lastCheckMs = t0, nowMs = t0 + dayMs - 1L))
        assertTrue(StudioPreferencesRepository.shouldCheckForUpdate(lastCheckMs = t0, nowMs = t0 + dayMs))
        assertTrue(StudioPreferencesRepository.shouldCheckForUpdate(lastCheckMs = t0, nowMs = t0 - 1_000L))
    }

    @Test
    fun repositoryPrefs_persistAndReloadStateOnDisk() {
        val context = RuntimeEnvironment.getApplication()
        val repo = StudioPreferencesRepository(context)
        val cfg = IconStyleConfig(mode = IconStyleMode.GLYPH_OUTLINE, redAccent = true, depthEffect = true)
        val preset = StylePreset("p1", "Red Wire", cfg, 1234L)
        val overrides = mapOf("ComponentInfo{a/b}" to cfg.copy(invertGlyph = true))

        repo.saveGlobalConfig(cfg)
        repo.savePerAppOverrides(overrides)
        repo.savePresets(listOf(preset))
        repo.saveActivePackSlot(PackSlot.SLOT_3)
        repo.saveSlotLabels(mapOf(2 to "Dark Pack"))
        repo.saveBuiltComponentsBySlot(mapOf(2 to setOf("ComponentInfo{a/b}")))
        repo.savePendingApkPath("/tmp/test-pack.apk")
        repo.saveLastUpdateCheckMs(987654321L)

        val reloaded = StudioPreferencesRepository(context)
        val loadedState = reloaded.loadState()
        assertEquals(cfg, loadedState.globalConfig)
        assertEquals(overrides, loadedState.perAppOverrides)
        assertEquals(listOf(preset), loadedState.presets)
        assertEquals(PackSlot.SLOT_3, loadedState.activePackSlot)
        assertEquals(mapOf(2 to "Dark Pack"), loadedState.slotLabels)
        assertEquals(mapOf(2 to setOf("ComponentInfo{a/b}")), loadedState.lastBuiltComponentsBySlot)
        assertEquals("/tmp/test-pack.apk", reloaded.loadPendingApkPath())
        assertEquals(987654321L, reloaded.loadLastUpdateCheckMs())
    }
}
