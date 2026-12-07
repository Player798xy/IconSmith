package com.iconsmith.studio.data

import android.content.Context
import androidx.core.content.edit
import com.iconsmith.studio.engine.IconColorMath
import com.iconsmith.studio.engine.IconShape
import com.iconsmith.studio.engine.IconStyleConfig
import com.iconsmith.studio.engine.IconStyleMode
import com.iconsmith.studio.engine.SceneShape
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

data class StylePreset(
    val id: String,
    val name: String,
    val config: IconStyleConfig,
    val createdAtMs: Long,
)

data class PersistedStudioState(
    val globalConfig: IconStyleConfig = IconStyleConfig(),
    val perAppOverrides: Map<String, IconStyleConfig> = emptyMap(),
    val presets: List<StylePreset> = emptyList(),
    val activePackSlot: PackSlot = PackSlot.PRIMARY,
    val slotLabels: Map<Int, String> = emptyMap(),
    val lastBuiltComponentsBySlot: Map<Int, Set<String>> = emptyMap(),
)

/**
 * Persists user style configurations, per-app overrides, saved presets, pending sideload APK
 * install paths, and update-check timestamps in app-private [SharedPreferences], plus JSON
 * backup serialization for export/import.
 */
class StudioPreferencesRepository(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadState(): PersistedStudioState {
        val globalConfig = prefs.getString(KEY_GLOBAL_CONFIG, null)?.let { raw ->
            runCatching { decodeIconStyleConfig(JSONObject(raw)) }.getOrNull()
        } ?: IconStyleConfig()

        val perAppOverrides = prefs.getString(KEY_PER_APP_OVERRIDES, null)?.let { raw ->
            runCatching { decodeOverridesObject(JSONObject(raw)) }.getOrNull()
        } ?: emptyMap()

        val presets = prefs.getString(KEY_PRESETS, null)?.let { raw ->
            runCatching { decodePresetsArray(JSONArray(raw)) }.getOrNull()
        } ?: emptyList()

        val activePackSlot = PackSlot.fromIndex(prefs.getInt(KEY_ACTIVE_PACK_SLOT, PackSlot.PRIMARY.index))
        val slotLabels = prefs.getString(KEY_SLOT_LABELS, null)?.let { raw ->
            runCatching { decodeSlotLabelsObject(JSONObject(raw)) }.getOrNull()
        } ?: emptyMap()
        val lastBuiltComponentsBySlot = prefs.getString(KEY_BUILT_COMPONENTS_BY_SLOT, null)?.let { raw ->
            runCatching { decodeBuiltComponentsBySlotObject(JSONObject(raw)) }.getOrNull()
        } ?: emptyMap()

        return PersistedStudioState(
            globalConfig = globalConfig,
            perAppOverrides = perAppOverrides,
            presets = presets,
            activePackSlot = activePackSlot,
            slotLabels = slotLabels,
            lastBuiltComponentsBySlot = lastBuiltComponentsBySlot,
        )
    }

    fun saveGlobalConfig(config: IconStyleConfig) {
        prefs.edit {
            putString(KEY_GLOBAL_CONFIG, encodeIconStyleConfig(config).toString())
        }
    }

    fun savePerAppOverrides(overrides: Map<String, IconStyleConfig>) {
        val obj = encodeOverridesObject(overrides)
        prefs.edit {
            putString(KEY_PER_APP_OVERRIDES, obj.toString())
        }
    }

    fun savePresets(presets: List<StylePreset>) {
        val arr = encodePresetsArray(presets)
        prefs.edit {
            putString(KEY_PRESETS, arr.toString())
        }
    }

    fun savePendingApkPath(path: String?) {
        prefs.edit {
            if (path.isNullOrBlank()) {
                remove(KEY_PENDING_APK_PATH)
            } else {
                putString(KEY_PENDING_APK_PATH, path)
            }
        }
    }

    fun loadPendingApkPath(): String? =
        prefs.getString(KEY_PENDING_APK_PATH, null)?.takeIf { it.isNotBlank() }

    fun loadLastUpdateCheckMs(): Long = prefs.getLong(KEY_LAST_UPDATE_CHECK_MS, 0L)

    fun saveLastUpdateCheckMs(nowMs: Long) {
        prefs.edit {
            putLong(KEY_LAST_UPDATE_CHECK_MS, nowMs)
        }
    }

    fun saveActivePackSlot(slot: PackSlot) {
        prefs.edit {
            putInt(KEY_ACTIVE_PACK_SLOT, slot.index)
        }
    }

    fun saveSlotLabels(labels: Map<Int, String>) {
        prefs.edit {
            putString(KEY_SLOT_LABELS, encodeSlotLabelsObject(labels).toString())
        }
    }

    fun saveBuiltComponentsBySlot(builtBySlot: Map<Int, Set<String>>) {
        prefs.edit {
            putString(
                KEY_BUILT_COMPONENTS_BY_SLOT,
                encodeBuiltComponentsBySlotObject(builtBySlot).toString(),
            )
        }
    }

    companion object {
        private const val PREFS_NAME = "iconsmith_studio_prefs"
        private const val KEY_GLOBAL_CONFIG = "global_config"
        private const val KEY_PER_APP_OVERRIDES = "per_app_overrides"
        private const val KEY_PRESETS = "saved_presets"
        private const val KEY_PENDING_APK_PATH = "pending_apk_path"
        private const val KEY_LAST_UPDATE_CHECK_MS = "last_update_check_ms"
        private const val KEY_ACTIVE_PACK_SLOT = "active_pack_slot"
        private const val KEY_SLOT_LABELS = "slot_labels"
        private const val KEY_BUILT_COMPONENTS_BY_SLOT = "built_components_by_slot"

        private const val BACKUP_FORMAT = "iconsmith_backup"
        private const val BACKUP_VERSION = 1
        const val DEFAULT_UPDATE_CHECK_INTERVAL_MS: Long = 24L * 60L * 60L * 1000L

        fun shouldCheckForUpdate(
            lastCheckMs: Long,
            nowMs: Long,
            intervalMs: Long = DEFAULT_UPDATE_CHECK_INTERVAL_MS,
        ): Boolean {
            if (lastCheckMs <= 0L) return true
            if (nowMs < lastCheckMs) return true
            return (nowMs - lastCheckMs) >= intervalMs
        }

        fun encodeIconStyleConfig(config: IconStyleConfig): JSONObject = JSONObject().apply {
            put("mode", config.mode.name)
            put("bgColor", IconColorMath.opaque(config.bgColor))
            put("glyphColor", IconColorMath.opaque(config.glyphColor))
            put("shape", config.shape.name)
            put("sceneShape", config.sceneShape.name)
            put("dotGridSize", config.dotGridSize.coerceIn(15, 33))
            put("glyphScale", config.glyphScale.toDouble())
            put("iconScale", config.iconScale.toDouble())
            put("contrast", config.contrast.toDouble())
            put("redAccent", config.redAccent)
            put("subtleBorder", config.subtleBorder)
            put("invertGlyph", config.invertGlyph)
            put("depthEffect", config.depthEffect)
            put("fallbackBw", config.fallbackBw)
            put("fallbackTint", config.fallbackTint)
            put("glyphLineClassicFallback", config.glyphLineClassicFallback)
            val customGlyph = config.customGlyphId?.trim()
            if (!customGlyph.isNullOrEmpty()) {
                put("customGlyphId", customGlyph)
            }
        }

        fun decodeIconStyleConfig(
            obj: JSONObject,
            defaults: IconStyleConfig = IconStyleConfig(),
        ): IconStyleConfig {
            val mode = obj.optString("mode", "").let { raw ->
                IconStyleMode.entries.firstOrNull { it.name == raw } ?: defaults.mode
            }
            val shape = obj.optString("shape", "").let { raw ->
                IconShape.entries.firstOrNull { it.name == raw } ?: defaults.shape
            }
            val sceneShape = obj.optString("sceneShape", "").let { raw ->
                SceneShape.entries.firstOrNull { it.name == raw } ?: defaults.sceneShape
            }
            val bgColor = if (obj.has("bgColor")) {
                IconColorMath.opaque(obj.optInt("bgColor", defaults.bgColor))
            } else {
                defaults.bgColor
            }
            val glyphColor = if (obj.has("glyphColor")) {
                IconColorMath.opaque(obj.optInt("glyphColor", defaults.glyphColor))
            } else {
                defaults.glyphColor
            }
            val dotGridSize = obj.optInt("dotGridSize", defaults.dotGridSize).coerceIn(15, 33)
            val glyphScaleRaw = obj.optDouble("glyphScale", defaults.glyphScale.toDouble()).toFloat()
            val glyphScale = if (glyphScaleRaw.isFinite()) {
                ((glyphScaleRaw.coerceIn(
                    IconStyleConfig.MIN_GLYPH_SCALE,
                    IconStyleConfig.MAX_GLYPH_SCALE,
                ) * 100f).roundToInt() / 100f)
            } else {
                defaults.glyphScale
            }
            val iconScaleRaw = obj.optDouble("iconScale", defaults.iconScale.toDouble()).toFloat()
            val iconScale = if (iconScaleRaw.isFinite()) {
                ((iconScaleRaw.coerceIn(
                    IconStyleConfig.MIN_ICON_SCALE,
                    IconStyleConfig.MAX_ICON_SCALE,
                ) * 100f).roundToInt() / 100f)
            } else {
                defaults.iconScale
            }
            val contrastRaw = obj.optDouble("contrast", defaults.contrast.toDouble()).toFloat()
            val contrast = if (contrastRaw.isFinite()) {
                ((contrastRaw.coerceIn(0.80f, 2.10f) * 20f).roundToInt() / 20f)
            } else {
                defaults.contrast
            }

            return IconStyleConfig(
                mode = mode,
                bgColor = bgColor,
                glyphColor = glyphColor,
                shape = shape,
                sceneShape = sceneShape,
                dotGridSize = dotGridSize,
                glyphScale = glyphScale,
                iconScale = iconScale,
                contrast = contrast,
                redAccent = obj.optBoolean("redAccent", defaults.redAccent),
                subtleBorder = obj.optBoolean("subtleBorder", defaults.subtleBorder),
                invertGlyph = obj.optBoolean("invertGlyph", defaults.invertGlyph),
                depthEffect = obj.optBoolean("depthEffect", defaults.depthEffect),
                fallbackBw = obj.optBoolean("fallbackBw", defaults.fallbackBw),
                fallbackTint = obj.optBoolean("fallbackTint", defaults.fallbackTint),
                glyphLineClassicFallback = obj.optBoolean(
                    "glyphLineClassicFallback",
                    defaults.glyphLineClassicFallback,
                ),
                customGlyphId = obj.optString("customGlyphId", "").trim().ifEmpty { null },
            )
        }

        fun encodeBackupJson(state: PersistedStudioState): String = JSONObject().apply {
            put("format", BACKUP_FORMAT)
            put("version", BACKUP_VERSION)
            put("globalConfig", encodeIconStyleConfig(state.globalConfig))
            put("perAppOverrides", encodeOverridesObject(state.perAppOverrides))
            put("presets", encodePresetsArray(state.presets))
            put("activePackSlot", state.activePackSlot.index)
            if (state.slotLabels.isNotEmpty()) {
                put("slotLabels", encodeSlotLabelsObject(state.slotLabels))
            }
        }.toString(2)

        fun decodeBackupJson(json: String): PersistedStudioState? =
            runCatching {
                val root = JSONObject(json.trim())
                val format = root.optString("format", "")
                if (format.isNotEmpty() && format != BACKUP_FORMAT) return null
                if (!root.has("globalConfig") && !root.has("perAppOverrides") && !root.has("presets")) {
                    return null
                }
                val globalConfig = root.optJSONObject("globalConfig")?.let {
                    decodeIconStyleConfig(it)
                } ?: IconStyleConfig()
                val perAppOverrides = root.optJSONObject("perAppOverrides")?.let {
                    decodeOverridesObject(it)
                } ?: emptyMap()
                val presets = root.optJSONArray("presets")?.let {
                    decodePresetsArray(it)
                } ?: emptyList()
                val activeSlot = PackSlot.fromIndex(root.optInt("activePackSlot", PackSlot.PRIMARY.index))
                val slotLabels = root.optJSONObject("slotLabels")?.let {
                    decodeSlotLabelsObject(it)
                } ?: emptyMap()

                PersistedStudioState(
                    globalConfig = globalConfig,
                    perAppOverrides = perAppOverrides,
                    presets = presets,
                    activePackSlot = activeSlot,
                    slotLabels = slotLabels,
                )
            }.getOrNull()

        private fun encodeOverridesObject(overrides: Map<String, IconStyleConfig>): JSONObject =
            JSONObject().apply {
                for ((component, cfg) in overrides) {
                    if (component.isNotBlank()) {
                        put(component, encodeIconStyleConfig(cfg))
                    }
                }
            }

        private fun decodeOverridesObject(obj: JSONObject): Map<String, IconStyleConfig> {
            val out = LinkedHashMap<String, IconStyleConfig>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                if (key.isBlank()) continue
                val cfgObj = obj.optJSONObject(key) ?: continue
                out[key] = decodeIconStyleConfig(cfgObj)
            }
            return out
        }

        private fun encodePresetsArray(presets: List<StylePreset>): JSONArray =
            JSONArray().apply {
                for (preset in presets) {
                    put(
                        JSONObject().apply {
                            put("id", preset.id)
                            put("name", preset.name)
                            put("createdAtMs", preset.createdAtMs)
                            put("config", encodeIconStyleConfig(preset.config))
                        },
                    )
                }
            }

        private fun decodePresetsArray(arr: JSONArray): List<StylePreset> {
            val out = ArrayList<StylePreset>(arr.length())
            val seenIds = HashSet<String>()
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val name = item.optString("name", "").trim()
                if (name.isEmpty()) continue
                val rawId = item.optString("id", "").trim().ifEmpty { "preset_${i + 1}" }
                if (!seenIds.add(rawId)) continue
                val cfgObj = item.optJSONObject("config") ?: continue
                val createdAtMs = item.optLong("createdAtMs", 0L)
                out.add(
                    StylePreset(
                        id = rawId,
                        name = name,
                        config = decodeIconStyleConfig(cfgObj),
                        createdAtMs = createdAtMs,
                    ),
                )
            }
            return out
        }

        private fun encodeSlotLabelsObject(labels: Map<Int, String>): JSONObject =
            JSONObject().apply {
                for ((slotIdx, label) in labels) {
                    val trimmed = label.trim()
                    if (trimmed.isNotEmpty()) {
                        put(slotIdx.toString(), trimmed)
                    }
                }
            }

        private fun decodeSlotLabelsObject(obj: JSONObject): Map<Int, String> {
            val out = LinkedHashMap<Int, String>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val idx = key.toIntOrNull() ?: continue
                val label = obj.optString(key, "").trim()
                if (label.isNotEmpty()) {
                    out[idx] = label
                }
            }
            return out
        }

        private fun encodeBuiltComponentsBySlotObject(built: Map<Int, Set<String>>): JSONObject =
            JSONObject().apply {
                for ((slotIdx, components) in built) {
                    if (components.isNotEmpty()) {
                        val arr = JSONArray()
                        for (c in components) arr.put(c)
                        put(slotIdx.toString(), arr)
                    }
                }
            }

        private fun decodeBuiltComponentsBySlotObject(obj: JSONObject): Map<Int, Set<String>> {
            val out = LinkedHashMap<Int, Set<String>>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val idx = key.toIntOrNull() ?: continue
                val arr = obj.optJSONArray(key) ?: continue
                val set = HashSet<String>(arr.length())
                for (i in 0 until arr.length()) {
                    val value = arr.optString(i, "")
                    if (value.isNotEmpty()) set.add(value)
                }
                if (set.isNotEmpty()) {
                    out[idx] = set
                }
            }
            return out
        }
    }
}
