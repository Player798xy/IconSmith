package com.iconsmith.studio.data

import com.iconsmith.studio.engine.IconShape
import com.iconsmith.studio.engine.IconStyleConfig
import com.iconsmith.studio.engine.IconStyleMode
import com.iconsmith.studio.engine.StudioGlyphLibrary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class InstalledAppsRepositoryCacheTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun sampleApp(lastUpdateTime: Long = 1_700_000_000_000L): InstalledAppInfo =
        InstalledAppInfo(
            label = "Sample",
            packageName = "com.example.sample",
            activityName = "com.example.sample.MainActivity",
            componentInfo = "ComponentInfo{com.example.sample/com.example.sample.MainActivity}",
            drawableName = "ic_com_example_sample_12345678",
            lastUpdateTime = lastUpdateTime,
        )

    @Test
    fun renderedIconCacheKey_isDeterministicAndSensitiveToUpdatesAndConfig() {
        val baseApp = sampleApp(1_700_000_000_000L)
        val baseConfig = IconStyleConfig()

        val key1 = InstalledAppsRepository.renderedIconCacheKey(baseApp, baseConfig, 512)
        val key2 = InstalledAppsRepository.renderedIconCacheKey(baseApp, baseConfig, 512)
        assertEquals(24, key1.length)
        assertEquals(key1, key2)

        assertNotEquals(
            key1,
            InstalledAppsRepository.renderedIconCacheKey(
                sampleApp(1_700_000_005_000L),
                baseConfig,
                512,
            ),
        )
        assertNotEquals(
            key1,
            InstalledAppsRepository.renderedIconCacheKey(
                baseApp,
                baseConfig.copy(mode = IconStyleMode.DOT_MATRIX),
                512,
            ),
        )
        assertNotEquals(
            key1,
            InstalledAppsRepository.renderedIconCacheKey(
                baseApp,
                baseConfig.copy(shape = IconShape.SQUIRCLE),
                512,
            ),
        )
        assertNotEquals(
            key1,
            InstalledAppsRepository.renderedIconCacheKey(
                baseApp,
                baseConfig.copy(redAccent = true),
                512,
            ),
        )
        assertNotEquals(
            key1,
            InstalledAppsRepository.renderedIconCacheKey(
                baseApp,
                baseConfig,
                192,
            ),
        )
        assertNotEquals(
            key1,
            InstalledAppsRepository.renderedIconCacheKey(
                baseApp,
                baseConfig.copy(customGlyphId = "builtin:game"),
                512,
            ),
        )
    }

    @Test
    fun builtinGlyphLibraryAndPackSlots_haveUniqueIdentifiersAndResolvedLabels() {
        val ids = StudioGlyphLibrary.ALL.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(ids.contains("game"))
        assertEquals("IconSmith Pack 2", PackSlot.SLOT_2.resolvedLabel(emptyMap()))
        assertEquals("AMOLED Light", PackSlot.SLOT_2.resolvedLabel(mapOf(PackSlot.SLOT_2.index to "  AMOLED Light  ")))
    }

    @Test
    fun pruneRenderedDiskCacheDir_evictsOldestFilesToTargetBudget() {
        val dir = tempFolder.newFolder("rendered_cache")
        val f1 = File(dir, "a.png").apply {
            writeBytes(ByteArray(100))
            setLastModified(1_000L)
        }
        val f2 = File(dir, "b.png").apply {
            writeBytes(ByteArray(100))
            setLastModified(2_000L)
        }
        val f3 = File(dir, "c.png").apply {
            writeBytes(ByteArray(100))
            setLastModified(3_000L)
        }
        val f4 = File(dir, "d.png").apply {
            writeBytes(ByteArray(100))
            setLastModified(4_000L)
        }

        // Total = 400 bytes > maxBytes (350); should prune oldest until <= targetBytes (200)
        InstalledAppsRepository.pruneRenderedDiskCacheDir(
            cacheDir = dir,
            maxBytes = 350L,
            targetBytes = 200L,
        )

        assertFalse("Oldest file f1 should be pruned", f1.exists())
        assertFalse("Second oldest file f2 should be pruned", f2.exists())
        assertTrue("Newer file f3 should remain", f3.exists())
        assertTrue("Newest file f4 should remain", f4.exists())
    }
}
