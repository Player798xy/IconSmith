package com.iconsmith.studio.data

import android.content.ComponentName
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.content.res.Resources
import android.content.res.XmlResourceParser
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.DisplayMetrics
import android.util.LruCache
import android.util.TypedValue
import android.util.Xml
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.iconsmith.studio.engine.IconColorMath
import com.iconsmith.studio.engine.IconStyleConfig
import com.iconsmith.studio.engine.IconStyleRenderer
import com.iconsmith.studio.engine.IconStyleMode
import com.iconsmith.studio.engine.StudioGlyphLibrary
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.roundToInt

data class InstalledAppInfo(
    val label: String,
    val packageName: String,
    val activityName: String,
    val componentInfo: String,
    val drawableName: String,
    val lastUpdateTime: Long = 0L,
)

class InstalledAppsRepository(private val context: Context) {

    private class CachedGlyphExtraction(
        val maskBytes: ByteArray,
        val activeAreaBytes: ByteArray?,
        val isContinuousScene: Boolean,
        val isTonalSubject: Boolean,
    ) {
        val sizeKb: Int
            get() = ((maskBytes.size + (activeAreaBytes?.size ?: 0)) / 1024).coerceAtLeast(1)

        fun toResult(): IconStyleRenderer.GlyphExtractionResult =
            IconStyleRenderer.GlyphExtractionResult(
                mask = FloatArray(maskBytes.size) { i -> (maskBytes[i].toInt() and 0xFF) / 255f },
                isContinuousScene = isContinuousScene,
                activeAreaMask = activeAreaBytes?.let { b ->
                    FloatArray(b.size) { i -> (b[i].toInt() and 0xFF) / 255f }
                },
                isTonalSubject = isTonalSubject,
            )

        companion object {
            fun from(res: IconStyleRenderer.GlyphExtractionResult): CachedGlyphExtraction =
                CachedGlyphExtraction(
                    maskBytes = ByteArray(res.mask.size) { i ->
                        (res.mask[i] * 255f).roundToInt().coerceIn(0, 255).toByte()
                    },
                    activeAreaBytes = res.activeAreaMask?.let { area ->
                        ByteArray(area.size) { i ->
                            (area[i] * 255f).roundToInt().coerceIn(0, 255).toByte()
                        }
                    },
                    isContinuousScene = res.isContinuousScene,
                    isTonalSubject = res.isTonalSubject,
                )
        }
    }

    private val pm: PackageManager = context.packageManager
    private val drawableCache = LruCache<String, Drawable>(64)
    private val drawableSourceCache = ConcurrentHashMap<String, String>()
    private val cleanResourcesCache = LruCache<String, Resources>(24)
    private val renderedCacheDir: File by lazy {
        File(context.cacheDir, RenderedIconDiskCache.DIR_NAME).apply { mkdirs() }
    }
    private val customGlyphDir: File by lazy {
        File(context.filesDir, "custom_glyphs").apply { mkdirs() }
    }
    // Bound extraction cache by memory (12 MB) using compact 1-byte/px masks (~24-48 apps max).
    private val extractionCache = object : LruCache<String, CachedGlyphExtraction>(12 * 1024) {
        override fun sizeOf(key: String, value: CachedGlyphExtraction): Int = value.sizeKb
    }

    companion object {
        private const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
        private val GENERATED_PACK_PACKAGES = PackSlot.entries.mapTo(HashSet()) { it.packageName }
        private const val SHORTCUT_ICON_SIZE = 192
        internal const val DIAGNOSTIC_ROWS_PER_SHEET = 12
        internal const val DEFAULT_DISK_CACHE_MAX_BYTES = RenderedIconDiskCache.DEFAULT_MAX_BYTES
        internal const val DEFAULT_DISK_CACHE_TARGET_BYTES = RenderedIconDiskCache.DEFAULT_TARGET_BYTES
        private const val STREAM_BUFFER_SIZE = 16 * 1024
        private const val MAX_CUSTOM_GLYPH_SIZE = 512

        internal fun renderedIconCacheKey(
            app: InstalledAppInfo,
            config: IconStyleConfig,
            outputSize: Int,
        ): String = RenderedIconDiskCache.cacheKey(app, config, outputSize)

        internal fun pruneRenderedDiskCacheDir(
            cacheDir: File,
            maxBytes: Long = DEFAULT_DISK_CACHE_MAX_BYTES,
            targetBytes: Long = DEFAULT_DISK_CACHE_TARGET_BYTES,
        ) = RenderedIconDiskCache.pruneDir(cacheDir, maxBytes, targetBytes)

        internal fun isAndroidBinaryXmlHeader(header: ByteArray, length: Int): Boolean =
            length >= 4 &&
                header.size >= 4 &&
                header[0] == 0x03.toByte() &&
                header[1] == 0x00.toByte() &&
                header[2] == 0x08.toByte() &&
                header[3] == 0x00.toByte()

        internal fun diagnosticSheetCount(
            appCount: Int,
            rowsPerSheet: Int = DIAGNOSTIC_ROWS_PER_SHEET,
        ): Int {
            val safeRows = rowsPerSheet.coerceAtLeast(1)
            return if (appCount <= 0) 0 else (appCount + safeRows - 1) / safeRows
        }

        internal fun diagnosticZipFileName(isSubset: Boolean): String =
            if (isSubset) "iconsmith_diagnostic_selected.zip" else "iconsmith_diagnostic_pack.zip"

        internal fun formatDiagnosticScopeLabel(exportedCount: Int, totalInstalledCount: Int): String {
            val unit = if (exportedCount == 1) "app" else "apps"
            return if (exportedCount < totalInstalledCount) {
                "$exportedCount selected $unit"
            } else {
                "$exportedCount $unit"
            }
        }

        internal fun formatDiagnosticAppLine(
            index: Int,
            app: InstalledAppInfo,
            drawableSummary: String,
            isContinuousScene: Boolean,
            isTonalSubject: Boolean,
            hasActiveAreaMask: Boolean,
            activeRatio: Float,
            error: String? = null,
            loadSource: String = "",
        ): String {
            val activePct = (activeRatio * 100f).roundToInt().coerceIn(0, 100)
            val sourceTag = if (loadSource.isNotBlank()) " | src=$loadSource" else ""
            val base = "#%03d | %s | %s | %s%s | cont=%d tonal=%d activeArea=%d active=%d%%".format(
                Locale.US,
                index + 1,
                app.label.replace('\n', ' ').trim(),
                app.packageName,
                drawableSummary,
                sourceTag,
                if (isContinuousScene) 1 else 0,
                if (isTonalSubject) 1 else 0,
                if (hasActiveAreaMask) 1 else 0,
                activePct,
            )
            return if (error.isNullOrBlank()) base else "$base | ERROR=$error"
        }

        internal fun deterministicDrawableName(packageName: String, componentInfo: String): String {
            val rawSlug = packageName
                .lowercase(Locale.ROOT)
                .replace(Regex("[^a-z0-9]"), "_")
                .trim('_')
                .take(24)
                .trim('_')
                .ifEmpty { "app" }
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(componentInfo.toByteArray(StandardCharsets.UTF_8))
            val hex = buildString(8) {
                for (i in 0 until 4) {
                    val b = digest[i].toInt() and 0xFF
                    append(((b ushr 4) and 0xF).toString(16))
                    append((b and 0xF).toString(16))
                }
            }
            return "ic_${rawSlug}_$hex"
        }

        fun encodeBitmapToPngAndRecycle(bitmap: Bitmap): ByteArray =
            try {
                IconStyleRenderer.renderToPngBytes(bitmap)
            } finally {
                bitmap.recycle()
            }
    }

    fun loadLaunchableApps(): List<InstalledAppInfo> {
        drawableCache.evictAll()
        drawableSourceCache.clear()
        cleanResourcesCache.evictAll()
        extractionCache.evictAll()

        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }

        val seenComponents = HashSet<String>()
        val usedDrawableNames = HashSet<String>()
        val packageUpdateTimes = HashMap<String, Long>(resolveInfos.size)
        val result = ArrayList<InstalledAppInfo>(resolveInfos.size)

        val sorted = resolveInfos.sortedBy {
            it.loadLabel(pm).toString().lowercase(Locale.ROOT)
        }

        for (ri in sorted) {
            val act = ri.activityInfo ?: continue
            val pkg = act.packageName
            if (pkg in GENERATED_PACK_PACKAGES) continue

            val cls = act.name
            val componentKey = "ComponentInfo{$pkg/$cls}"
            if (!seenComponents.add(componentKey)) continue

            val label = ri.loadLabel(pm).toString().takeIf { it.isNotBlank() } ?: pkg
            val baseName = deterministicDrawableName(pkg, componentKey)
            var drawableName = baseName
            var suffix = 2
            while (!usedDrawableNames.add(drawableName)) {
                drawableName = "${baseName}_$suffix"
                suffix++
            }
            val lastUpdateTime = packageUpdateTimes.getOrPut(pkg) {
                try {
                    val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0L))
                    } else {
                        @Suppress("DEPRECATION")
                        pm.getPackageInfo(pkg, 0)
                    }
                    pkgInfo.lastUpdateTime
                } catch (_: Exception) {
                    0L
                }
            }

            result.add(
                InstalledAppInfo(
                    label = label,
                    packageName = pkg,
                    activityName = cls,
                    componentInfo = componentKey,
                    drawableName = drawableName,
                    lastUpdateTime = lastUpdateTime,
                ),
            )
        }
        return result
    }

    fun getOriginalDrawable(app: InstalledAppInfo): Drawable? {
        drawableCache.get(app.componentInfo)?.let { return cloneDrawable(it) }
        val component = ComponentName(app.packageName, app.activityName)
        val rawResolved = try {
            val act = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getActivityInfo(component, PackageManager.ComponentInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getActivityInfo(component, 0)
            }
            loadRawUnframedDrawableWithSource(act)
        } catch (_: Exception) {
            null
        }
        if (rawResolved != null) {
            val (loaded, source) = rawResolved
            drawableCache.put(app.componentInfo, loaded)
            drawableSourceCache[app.componentInfo] = source
            return cloneDrawable(loaded)
        }
        return try {
            val fallback = pm.getActivityIcon(component)
            drawableCache.put(app.componentInfo, fallback)
            drawableSourceCache[app.componentInfo] = "pm-activity-fallback"
            cloneDrawable(fallback)
        } catch (_: Exception) {
            null
        }
    }

    private fun cloneDrawable(drawable: Drawable): Drawable =
        drawable.constantState?.newDrawable()?.mutate() ?: drawable

    /**
     * Loads the target app's resources at xxxhdpi density via public package context / [PackageManager]
     * APIs so split APKs and shared libraries (e.g. Trichrome) resolve cleanly without OEM icon frames.
     */
    private fun getCleanApkResources(appInfo: ApplicationInfo): Resources? {
        cleanResourcesCache.get(appInfo.packageName)?.let { return it }

        val dayXxxhdpiConfig = Configuration(context.resources.configuration).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or Configuration.UI_MODE_NIGHT_NO
            densityDpi = DisplayMetrics.DENSITY_XXXHIGH
        }

        val cleanRes = try {
            context.createPackageContext(appInfo.packageName, 0)
                .createConfigurationContext(dayXxxhdpiConfig)
                .resources
        } catch (_: Throwable) {
            null
        } ?: try {
            val xxxhdpiMetrics = DisplayMetrics().apply {
                setTo(context.resources.displayMetrics)
                densityDpi = DisplayMetrics.DENSITY_XXXHIGH
            }
            val pmRes = pm.getResourcesForApplication(appInfo)
            @Suppress("DEPRECATION")
            Resources(pmRes.assets, xxxhdpiMetrics, dayXxxhdpiConfig)
        } catch (_: Exception) {
            null
        }

        if (cleanRes != null) {
            cleanResourcesCache.put(appInfo.packageName, cleanRes)
            return cleanRes
        }
        return null
    }

    /**
     * Loads the target app's raw icon drawable directly from its APK resources without calling
     * [PackageManager] icon resolution, bypassing OEM launcher icon overlays and theme-pack icon replacements.
     */
    private fun loadRawUnframedDrawableWithSource(act: ActivityInfo): Pair<Drawable, String>? {
        try {
            val cleanRes = getCleanApkResources(act.applicationInfo)
            val pmRes = try {
                pm.getResourcesForApplication(act.applicationInfo)
            } catch (_: Exception) {
                null
            }

            fun resolveFromResourceSet(res: Resources, resId: Int, prefix: String): Pair<Drawable, String>? {
                val appTheme = buildAppTheme(res, act.applicationInfo)
                loadCleanDrawableFromValue(res, resId, appTheme, depth = 0)?.let {
                    return it to "$prefix-clean"
                }
                val directDrawable = try {
                    res.getDrawableForDensity(resId, DisplayMetrics.DENSITY_XXXHIGH, appTheme)
                } catch (_: Throwable) {
                    null
                }
                if (directDrawable != null) {
                    return directDrawable to "$prefix-density"
                }
                decodeDensityBitmapFallback(res, resId)?.let {
                    return it to "$prefix-bmp"
                }
                return null
            }

            fun resolveFrom(resId: Int): Pair<Drawable, String>? {
                if (resId == 0) return null
                if (cleanRes != null) {
                    resolveFromResourceSet(cleanRes, resId, "apk")?.let { return it }
                }
                if (pmRes != null) {
                    resolveFromResourceSet(pmRes, resId, "pmres")?.let { return it }
                }
                return null
            }

            val primaryIconRes = if (act.icon != 0) act.icon else act.applicationInfo.icon
            val primary = resolveFrom(primaryIconRes)
            if (primary != null) {
                if (primary.first !is AdaptiveIconDrawable &&
                    act.icon != 0 &&
                    act.applicationInfo.icon != 0 &&
                    act.icon != act.applicationInfo.icon
                ) {
                    val appIcon = resolveFrom(act.applicationInfo.icon)
                    if (appIcon != null && appIcon.first is AdaptiveIconDrawable) return appIcon
                }
                return primary
            }
            if (act.icon != 0 && act.applicationInfo.icon != 0 && act.icon != act.applicationInfo.icon) {
                resolveFrom(act.applicationInfo.icon)?.let { return it }
            }
        } catch (_: Throwable) {
            // Fall through to PackageManager's default loader
        }
        return try {
            act.loadIcon(pm)?.let { it to "pm-fallback" }
        } catch (_: Exception) {
            null
        }
    }

    private fun decodeDensityBitmapFallback(res: Resources, resId: Int): Drawable? {
        val densities = intArrayOf(
            DisplayMetrics.DENSITY_XXXHIGH,
            DisplayMetrics.DENSITY_XXHIGH,
            DisplayMetrics.DENSITY_XHIGH,
            DisplayMetrics.DENSITY_HIGH,
        )
        val opts = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inScaled = false
        }
        for (density in densities) {
            val tv = TypedValue()
            val resolved = try {
                res.getValueForDensity(resId, density, tv, true)
                true
            } catch (_: Throwable) {
                false
            }
            if (!resolved) continue
            val bmp = try {
                if (tv.resourceId != 0 && !isCompiledXmlResource(res, tv.resourceId)) {
                    res.openRawResource(tv.resourceId).use { BitmapFactory.decodeStream(it, null, opts) }
                } else {
                    val assetPath = tv.string?.toString()
                    if (assetPath != null && !assetPath.endsWith(".xml", ignoreCase = true)) {
                        res.assets.openNonAssetFd(tv.assetCookie, assetPath).createInputStream().use {
                            BitmapFactory.decodeStream(it, null, opts)
                        }
                    } else {
                        null
                    }
                }
            } catch (_: Throwable) {
                null
            } ?: try {
                BitmapFactory.decodeResource(res, resId, opts)
            } catch (_: Throwable) {
                null
            }
            if (bmp != null) {
                return BitmapDrawable(res, bmp)
            }
        }
        return null
    }

    private fun buildAppTheme(res: Resources, appInfo: ApplicationInfo): Resources.Theme =
        res.newTheme().apply {
            val themeRes = appInfo.theme
            if (themeRes != 0) {
                try {
                    applyStyle(themeRes, true)
                } catch (_: Throwable) {
                }
            }
        }

    private fun loadCleanDrawableFromValue(
        cleanRes: Resources,
        resId: Int,
        appTheme: Resources.Theme?,
        depth: Int,
    ): Drawable? {
        if (resId == 0 || depth > 5) return null
        val tv = TypedValue()
        val resolved = try {
            cleanRes.getValue(resId, tv, true)
            true
        } catch (_: Resources.NotFoundException) {
            try {
                cleanRes.getValueForDensity(resId, DisplayMetrics.DENSITY_XXXHIGH, tv, true)
                true
            } catch (_: Resources.NotFoundException) {
                false
            }
        }
        if (!resolved) return null

        if (tv.type == TypedValue.TYPE_ATTRIBUTE && tv.data != 0 && appTheme != null) {
            val resolvedAttr = TypedValue()
            if (appTheme.resolveAttribute(tv.data, resolvedAttr, true)) {
                if (resolvedAttr.resourceId != 0 && resolvedAttr.resourceId != resId) {
                    loadCleanDrawableFromValue(cleanRes, resolvedAttr.resourceId, appTheme, depth + 1)?.let { return it }
                }
                if (resolvedAttr.type in TypedValue.TYPE_FIRST_COLOR_INT..TypedValue.TYPE_LAST_COLOR_INT) {
                    return ColorDrawable(resolvedAttr.data)
                }
            }
        }
        if (tv.type == TypedValue.TYPE_REFERENCE && tv.data != 0 && tv.data != resId) {
            loadCleanDrawableFromValue(cleanRes, tv.data, appTheme, depth + 1)?.let { return it }
        }
        if (tv.type in TypedValue.TYPE_FIRST_COLOR_INT..TypedValue.TYPE_LAST_COLOR_INT) {
            return ColorDrawable(tv.data)
        }

        val assetPath = tv.string?.toString()
        if ((assetPath != null && assetPath.endsWith(".xml", ignoreCase = true)) ||
            isCompiledXmlResource(cleanRes, resId)
        ) {
            loadCleanXmlDrawable(cleanRes, resId, appTheme, depth)?.let { return it }
            decodeDensityBitmapFallback(cleanRes, resId)?.let { return it }
            return try {
                cleanRes.getDrawableForDensity(resId, DisplayMetrics.DENSITY_XXXHIGH, appTheme)
            } catch (_: Throwable) {
                null
            }
        }

        val decodedStream = try {
            val opts = BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inScaled = false
            }
            cleanRes.openRawResource(resId).use { stream ->
                BitmapFactory.decodeStream(stream, null, opts)
            }?.let { BitmapDrawable(cleanRes, it) }
        } catch (_: Throwable) {
            null
        }
        return decodedStream ?: decodeDensityBitmapFallback(cleanRes, resId) ?: try {
            cleanRes.getDrawableForDensity(resId, DisplayMetrics.DENSITY_XXXHIGH, appTheme)
        } catch (_: Throwable) {
            null
        }
    }

    private fun isCompiledXmlResource(cleanRes: Resources, resId: Int): Boolean {
        return try {
            cleanRes.openRawResource(resId).use { stream ->
                val header = ByteArray(4)
                val read = stream.read(header)
                isAndroidBinaryXmlHeader(header, read)
            }
        } catch (_: Throwable) {
            false
        }
    }

    private fun loadCleanXmlDrawable(
        cleanRes: Resources,
        resId: Int,
        appTheme: Resources.Theme?,
        depth: Int,
    ): Drawable? {
        try {
            cleanRes.getXml(resId).use { parser ->
                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT && event != XmlPullParser.START_TAG) {
                    event = parser.next()
                }
                if (event == XmlPullParser.START_TAG && parser.name == "adaptive-icon") {
                    parseAdaptiveIconXml(cleanRes, parser, appTheme, depth)?.let { return it }
                }
            }
        } catch (_: Throwable) {
        }

        return try {
            cleanRes.getXml(resId).use { parser ->
                @Suppress("DEPRECATION")
                Drawable.createFromXml(cleanRes, parser, appTheme)
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun parseAdaptiveIconXml(
        cleanRes: Resources,
        parser: XmlResourceParser,
        appTheme: Resources.Theme?,
        depth: Int,
    ): Drawable? {
        var bg: Drawable? = null
        var fg: Drawable? = null
        var mono: Drawable? = null

        var event = parser.next()
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.depth == 2) {
                when (parser.name) {
                    "background" -> bg = parseAdaptiveLayerTag(cleanRes, parser, appTheme, depth)
                    "foreground" -> fg = parseAdaptiveLayerTag(cleanRes, parser, appTheme, depth)
                    "monochrome" -> mono = parseAdaptiveLayerTag(cleanRes, parser, appTheme, depth)
                }
            }
            event = parser.next()
        }

        if (bg == null && fg == null && mono == null) return null
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            AdaptiveIconDrawable(bg, fg, mono)
        } else {
            AdaptiveIconDrawable(bg, fg)
        }
    }

    private fun parseAdaptiveLayerTag(
        cleanRes: Resources,
        parser: XmlResourceParser,
        appTheme: Resources.Theme?,
        depth: Int,
    ): Drawable? {
        val startDepth = parser.depth
        var result: Drawable? = null

        val attrResId = parser.getAttributeResourceValue(ANDROID_NS, "drawable", 0)
        if (attrResId != 0) {
            result = loadCleanDrawableFromValue(cleanRes, attrResId, appTheme, depth + 1)
                ?: try {
                    cleanRes.getDrawableForDensity(attrResId, DisplayMetrics.DENSITY_XXXHIGH, appTheme)
                } catch (_: Throwable) {
                    null
                }
                ?: try {
                    ColorDrawable(cleanRes.getColor(attrResId, appTheme))
                } catch (_: Throwable) {
                    null
                }
        } else {
            val attrVal = parser.getAttributeValue(ANDROID_NS, "drawable")?.trim()
            if (!attrVal.isNullOrEmpty() && attrVal.startsWith("#")) {
                try {
                    result = ColorDrawable(Color.parseColor(attrVal))
                } catch (_: IllegalArgumentException) {
                }
            } else if (!attrVal.isNullOrEmpty() && attrVal.startsWith("?") && appTheme != null) {
                val attrId = attrVal.removePrefix("?").toIntOrNull()
                if (attrId != null) {
                    val resolvedTv = TypedValue()
                    if (appTheme.resolveAttribute(attrId, resolvedTv, true)) {
                        result = if (resolvedTv.resourceId != 0) {
                            loadCleanDrawableFromValue(cleanRes, resolvedTv.resourceId, appTheme, depth + 1)
                        } else if (resolvedTv.type in TypedValue.TYPE_FIRST_COLOR_INT..TypedValue.TYPE_LAST_COLOR_INT) {
                            ColorDrawable(resolvedTv.data)
                        } else {
                            null
                        }
                    }
                }
            }
        }

        while (true) {
            val next = parser.next()
            if (next == XmlPullParser.END_DOCUMENT) break
            if (next == XmlPullParser.END_TAG && parser.depth == startDepth) break
            if (next == XmlPullParser.START_TAG && parser.depth == startDepth + 1 && result == null) {
                result = try {
                    Drawable.createFromXmlInner(cleanRes, parser, Xml.asAttributeSet(parser), appTheme)
                } catch (_: Throwable) {
                    null
                }
            }
        }
        return result
    }

    fun clearMemoryCaches() {
        extractionCache.evictAll()
        drawableCache.evictAll()
        cleanResourcesCache.evictAll()
    }

    fun importCustomGlyphImage(uri: Uri): String? =
        try {
            val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream)
            } ?: return null
            val maxDim = maxOf(decoded.width, decoded.height)
            val scaled = if (maxDim > MAX_CUSTOM_GLYPH_SIZE && maxDim > 0) {
                val scale = MAX_CUSTOM_GLYPH_SIZE.toFloat() / maxDim.toFloat()
                val w = (decoded.width * scale).roundToInt().coerceAtLeast(1)
                val h = (decoded.height * scale).roundToInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(decoded, w, h, true).also {
                    if (it !== decoded) decoded.recycle()
                }
            } else {
                decoded
            }
            val pngBytes = encodeBitmapToPngAndRecycle(scaled)
            val hash = RenderedIconDiskCache.sha256Hex(pngBytes, hexChars = 12)
            val fileName = "custom_$hash.png"
            val target = File(customGlyphDir, fileName)
            RenderedIconDiskCache.writeAtomically(target) { tmp ->
                tmp.writeBytes(pngBytes)
            }
            "${StudioGlyphLibrary.PREFIX_FILE}$fileName"
        } catch (_: Throwable) {
            null
        }

    private fun resolveSourceDrawable(
        app: InstalledAppInfo,
        config: IconStyleConfig,
    ): Drawable? {
        val customId = config.customGlyphId?.trim()
        if (!customId.isNullOrEmpty()) {
            if (customId.startsWith(StudioGlyphLibrary.PREFIX_BUILTIN)) {
                StudioGlyphLibrary.renderBuiltinGlyphDrawable(customId, context.resources)?.let {
                    return it
                }
            } else if (customId.startsWith(StudioGlyphLibrary.PREFIX_FILE)) {
                val fileName = customId.removePrefix(StudioGlyphLibrary.PREFIX_FILE)
                val file = File(customGlyphDir, fileName)
                if (file.isFile) {
                    val bmp = BitmapFactory.decodeFile(file.absolutePath)
                    if (bmp != null) {
                        return BitmapDrawable(context.resources, bmp)
                    }
                }
            }
        }
        return getOriginalDrawable(app)
    }

    private fun extractGlyphForConfig(
        drawable: Drawable,
        config: IconStyleConfig,
    ): IconStyleRenderer.GlyphExtractionResult {
        val customId = config.customGlyphId?.trim()
        return when {
            customId?.startsWith(StudioGlyphLibrary.PREFIX_BUILTIN) == true ->
                IconStyleRenderer.extractMonochromeAlphaResult(
                    drawable = drawable,
                    contrast = config.contrast,
                    invertGlyph = config.invertGlyph,
                )
            customId?.startsWith(StudioGlyphLibrary.PREFIX_FILE) == true ->
                IconStyleRenderer.extractCustomImageGlyphResult(
                    drawable = drawable,
                    contrast = config.contrast,
                    invertGlyph = config.invertGlyph,
                )
            else ->
                IconStyleRenderer.extractGlyphResult(
                    drawable = drawable,
                    contrast = config.contrast,
                    invertGlyph = config.invertGlyph,
                )
        }
    }

    private fun renderWithCachedExtraction(
        app: InstalledAppInfo,
        config: IconStyleConfig,
        size: Int,
    ): Bitmap? {
        val drawable = resolveSourceDrawable(app, config) ?: return null
        val key = "${app.componentInfo}|${config.contrast}|${config.invertGlyph}|${config.customGlyphId.orEmpty()}"
        val extraction = extractionCache.get(key)?.toResult() ?: extractGlyphForConfig(
            drawable = drawable,
            config = config,
        ).also { extractionCache.put(key, CachedGlyphExtraction.from(it)) }
        return IconStyleRenderer.composeIconBitmap(drawable, extraction, config, outputSize = size)
    }

    fun renderPreview(
        app: InstalledAppInfo,
        config: IconStyleConfig,
        size: Int = IconStyleRenderer.OUTPUT_SIZE,
    ): Bitmap? = renderWithCachedExtraction(app, config, size)

    fun renderForExport(
        app: InstalledAppInfo,
        config: IconStyleConfig,
        size: Int = IconStyleRenderer.OUTPUT_SIZE,
    ): Bitmap? {
        val drawable = resolveSourceDrawable(app, config) ?: return null
        val key = "${app.componentInfo}|${config.contrast}|${config.invertGlyph}|${config.customGlyphId.orEmpty()}"
        val extraction = extractionCache.get(key)?.toResult() ?: extractGlyphForConfig(
            drawable = drawable,
            config = config,
        )
        return IconStyleRenderer.composeIconBitmap(drawable, extraction, config, outputSize = size)
    }

    fun getOrRenderExportPngFile(
        app: InstalledAppInfo,
        config: IconStyleConfig,
        size: Int = IconStyleRenderer.OUTPUT_SIZE,
    ): File? {
        val cacheKey = renderedIconCacheKey(app, config, size)
        val cacheFile = File(renderedCacheDir, "$cacheKey.png")
        if (cacheFile.isFile && cacheFile.length() > 0L) {
            cacheFile.setLastModified(System.currentTimeMillis())
            return cacheFile
        }
        val bmp = renderForExport(app, config, size) ?: return null
        val pngBytes = encodeBitmapToPngAndRecycle(bmp)
        @Suppress("DEPRECATION")
        RenderedIconDiskCache.writeAtomically(
            target = cacheFile,
            uniqueSuffix = Thread.currentThread().id.toString(),
        ) { tmp ->
            tmp.writeBytes(pngBytes)
        }
        return cacheFile
    }

    fun pruneRenderedDiskCache(
        maxBytes: Long = DEFAULT_DISK_CACHE_MAX_BYTES,
        targetBytes: Long = DEFAULT_DISK_CACHE_TARGET_BYTES,
    ) {
        pruneRenderedDiskCacheDir(renderedCacheDir, maxBytes = maxBytes, targetBytes = targetBytes)
    }

    fun renderPackEntriesInParallel(
        apps: List<InstalledAppInfo>,
        globalConfig: IconStyleConfig,
        perAppOverrides: Map<String, IconStyleConfig>,
        size: Int = IconStyleRenderer.OUTPUT_SIZE,
        onProgress: (completed: Int, total: Int, app: InstalledAppInfo) -> Unit,
    ): List<Pair<InstalledAppInfo, File>> {
        if (apps.isEmpty()) return emptyList()
        val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
        val executor = Executors.newFixedThreadPool(threads)
        val completed = AtomicInteger(0)
        return try {
            val futures = apps.map { app ->
                executor.submit(
                    Callable<Pair<InstalledAppInfo, File>?> {
                        val result = try {
                            val cfg = perAppOverrides[app.componentInfo] ?: globalConfig
                            getOrRenderExportPngFile(app, cfg, size)?.let { app to it }
                        } catch (_: Throwable) {
                            null
                        }
                        val done = completed.incrementAndGet()
                        onProgress(done, apps.size, app)
                        result
                    },
                )
            }
            futures.mapNotNull { it.get() }
        } finally {
            executor.shutdownNow()
        }
    }

    fun exportSingleIconPng(
        app: InstalledAppInfo,
        config: IconStyleConfig,
    ): File? {
        val bmp = renderWithCachedExtraction(app, config, IconStyleRenderer.OUTPUT_SIZE) ?: return null
        val pngBytes = encodeBitmapToPngAndRecycle(bmp)
        val outputDir = File(context.filesDir, "generated_packs").apply { mkdirs() }
        val pngFile = File(outputDir, "iconsmith_${app.drawableName}.png")
        return writeFileAtomically(pngFile) { tmp ->
            tmp.writeBytes(pngBytes)
        }
    }

    /**
     * Saves the rendered 512px PNG directly into the device gallery (`Pictures/IconSmith` on Android 10+
     * via MediaStore, or the app's external Pictures directory + MediaScanner on Android 8-9).
     */
    fun saveSingleIconPngToGallery(
        app: InstalledAppInfo,
        config: IconStyleConfig,
    ): String? {
        val bmp = renderWithCachedExtraction(app, config, IconStyleRenderer.OUTPUT_SIZE) ?: return null
        val pngBytes = encodeBitmapToPngAndRecycle(bmp)
        val fileName = "IconSmith_${app.drawableName}.png"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val relativePath = "${Environment.DIRECTORY_PICTURES}/IconSmith"
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, relativePath)
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
            return try {
                val written = resolver.openOutputStream(uri)?.use { out ->
                    out.write(pngBytes)
                    true
                } ?: false
                if (!written) {
                    resolver.delete(uri, null, null)
                    null
                } else {
                    values.clear()
                    values.put(MediaStore.Images.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                    "Pictures/IconSmith/$fileName"
                }
            } catch (_: Throwable) {
                runCatching { resolver.delete(uri, null, null) }
                null
            }
        }

        val picturesRoot = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: return null
        val targetDir = File(picturesRoot, "IconSmith").apply { mkdirs() }
        val targetFile = File(targetDir, fileName)
        writeFileAtomically(targetFile) { tmp ->
            tmp.writeBytes(pngBytes)
        }
        MediaScannerConnection.scanFile(
            context,
            arrayOf(targetFile.absolutePath),
            arrayOf("image/png"),
            null,
        )
        return "Pictures/IconSmith/$fileName"
    }

    fun exportIconsZip(
        apps: List<InstalledAppInfo>,
        globalConfig: IconStyleConfig,
        perAppOverrides: Map<String, IconStyleConfig>,
        onProgress: (Int, Int) -> Unit,
    ): File {
        clearMemoryCaches()
        val renderedEntries = renderPackEntriesInParallel(
            apps = apps,
            globalConfig = globalConfig,
            perAppOverrides = perAppOverrides,
            size = IconStyleRenderer.OUTPUT_SIZE,
        ) { done, total, _ ->
            onProgress(done, total)
        }
        val outputDir = File(context.filesDir, "generated_packs").apply { mkdirs() }
        val zipFile = File(outputDir, "iconsmith_pack.zip")
        val appfilter = StringBuilder("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>\n")
        val buffer = ByteArray(STREAM_BUFFER_SIZE)

        return try {
            writeFileAtomically(zipFile) { tmpZip ->
                ZipOutputStream(tmpZip.outputStream().buffered()).use { zos ->
                    for ((app, pngFile) in renderedEntries) {
                        zos.putNextEntry(ZipEntry("icons/${app.drawableName}.png"))
                        pngFile.inputStream().use { input ->
                            while (true) {
                                val read = input.read(buffer)
                                if (read <= 0) break
                                zos.write(buffer, 0, read)
                            }
                        }
                        zos.closeEntry()

                        appfilter.append("  <item component=\"")
                            .append(escapeXml(app.componentInfo))
                            .append("\" drawable=\"")
                            .append(escapeXml(app.drawableName))
                            .append("\" />\n")
                    }
                    appfilter.append("</resources>\n")
                    zos.putNextEntry(ZipEntry("appfilter.xml"))
                    zos.write(appfilter.toString().toByteArray(StandardCharsets.UTF_8))
                    zos.closeEntry()
                }
            }
        } finally {
            pruneRenderedDiskCache()
        }
    }

    fun exportDiagnosticIconPackZip(
        apps: List<InstalledAppInfo>,
        globalConfig: IconStyleConfig,
        perAppOverrides: Map<String, IconStyleConfig>,
        totalInstalledCount: Int = apps.size,
        onProgress: (Int, Int) -> Unit,
    ): File {
        val isSubset = apps.size < totalInstalledCount
        val outputDir = File(context.filesDir, "generated_packs").apply { mkdirs() }
        val zipFile = File(outputDir, diagnosticZipFileName(isSubset))
        val appsSummary = if (isSubset) {
            "Apps: ${apps.size} selected (of $totalInstalledCount installed)"
        } else {
            "Apps: ${apps.size}"
        }
        val reportBuilder = StringBuilder().apply {
            appendLine("IconSmith Diagnostic Report")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (SDK ${Build.VERSION.SDK_INT})")
            appendLine("$appsSummary | Overrides: ${perAppOverrides.size}")
            appendLine(
                "GlobalConfig: mode=${globalConfig.mode.name} shape=${globalConfig.shape.name} " +
                    "scene=${globalConfig.sceneShape.name} bg=${IconColorMath.formatHexRgb(globalConfig.bgColor)} " +
                    "glyph=${IconColorMath.formatHexRgb(globalConfig.glyphColor)} contrast=${globalConfig.contrast} " +
                    "dotGrid=${globalConfig.dotGridSize} iconScale=${globalConfig.iconScale} " +
                    "glyphScale=${globalConfig.glyphScale} invert=${globalConfig.invertGlyph} " +
                    "depth=${globalConfig.depthEffect} redAccent=${globalConfig.redAccent} " +
                    "border=${globalConfig.subtleBorder} glyphLineClassic=${globalConfig.glyphLineClassicFallback}",
            )
            appendLine()
        }

        val cellSize = 224
        val cols = 4
        val colGap = 24
        val outerPad = 24
        val rowLabelHeight = 32
        val rowBottomPad = 18
        val rowHeight = rowLabelHeight + cellSize + rowBottomPad
        val headerHeight = 60
        val sheetWidth = outerPad * 2 + cols * cellSize + (cols - 1) * colGap
        val colTitles = listOf("Original", "Classic", "Dot Matrix", "Glyph Line")
        val totalSheets = diagnosticSheetCount(apps.size, DIAGNOSTIC_ROWS_PER_SHEET)

        val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 20f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val colHeaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFA1A1AA.toInt()
            textSize = 14f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val rowTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFE4E4E7.toInt()
            textSize = 13f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        }
        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF16161B.toInt()
        }
        val origStagePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF24242C.toInt()
        }
        val errPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFF5252.toInt()
            textSize = 13f
        }
        val modes = listOf(
            IconStyleMode.MONOCHROME,
            IconStyleMode.DOT_MATRIX,
            IconStyleMode.GLYPH_OUTLINE,
        )

        return writeFileAtomically(zipFile) { tmpZip ->
            ZipOutputStream(tmpZip.outputStream().buffered()).use { zos ->
                val chunks = apps.chunked(DIAGNOSTIC_ROWS_PER_SHEET)
                chunks.forEachIndexed { chunkIdx, chunk ->
                    val pageNum = chunkIdx + 1
                    val sheetHeight = headerHeight + chunk.size * rowHeight + 16
                    val sheetBmp = Bitmap.createBitmap(sheetWidth, sheetHeight, Bitmap.Config.ARGB_8888)
                    try {
                        val canvas = Canvas(sheetBmp)
                        canvas.drawColor(0xFF0E0E12.toInt())
                        canvas.drawText(
                            "IconSmith Diagnostic Sheet $pageNum/$totalSheets (${formatDiagnosticScopeLabel(apps.size, totalInstalledCount)})",
                            outerPad.toFloat(),
                            28f,
                            headerPaint,
                        )
                        for (c in 0 until cols) {
                            val colX = outerPad + c * (cellSize + colGap)
                            canvas.drawText(colTitles[c], colX.toFloat(), 50f, colHeaderPaint)
                        }

                        chunk.forEachIndexed { localIdx, app ->
                            val globalIdx = chunkIdx * DIAGNOSTIC_ROWS_PER_SHEET + localIdx
                            onProgress(globalIdx + 1, apps.size)

                            val rowTop = headerHeight + localIdx * rowHeight
                            val cardRect = RectF(
                                (outerPad - 8).toFloat(),
                                rowTop.toFloat(),
                                (sheetWidth - outerPad + 8).toFloat(),
                                (rowTop + rowLabelHeight + cellSize + 8).toFloat(),
                            )
                            canvas.drawRoundRect(cardRect, 14f, 14f, cardPaint)

                            val cfg = perAppOverrides[app.componentInfo] ?: globalConfig
                            val drawable = try {
                                resolveSourceDrawable(app, cfg)
                            } catch (t: Throwable) {
                                val line = formatDiagnosticAppLine(
                                    index = globalIdx,
                                    app = app,
                                    drawableSummary = "LoadError",
                                    isContinuousScene = false,
                                    isTonalSubject = false,
                                    hasActiveAreaMask = false,
                                    activeRatio = 0f,
                                    error = t.message ?: t.javaClass.simpleName,
                                )
                                reportBuilder.appendLine(line)
                                canvas.drawText(line.take(92), outerPad.toFloat(), rowTop + 21f, errPaint)
                                return@forEachIndexed
                            }

                            if (drawable == null) {
                                val line = formatDiagnosticAppLine(
                                    index = globalIdx,
                                    app = app,
                                    drawableSummary = "NullDrawable",
                                    isContinuousScene = false,
                                    isTonalSubject = false,
                                    hasActiveAreaMask = false,
                                    activeRatio = 0f,
                                    error = "Drawable unavailable",
                                )
                                reportBuilder.appendLine(line)
                                canvas.drawText(line.take(92), outerPad.toFloat(), rowTop + 21f, errPaint)
                                return@forEachIndexed
                            }

                            val drawableSummary = describeDrawable(drawable)
                            try {
                                val extraction = extractGlyphForConfig(
                                    drawable = drawable,
                                    config = cfg,
                                )
                                val activeCount = extraction.mask.count { it > 0.15f }
                                val activeRatio = activeCount.toFloat() / extraction.mask.size.coerceAtLeast(1)
                                val reportLine = formatDiagnosticAppLine(
                                    index = globalIdx,
                                    app = app,
                                    drawableSummary = drawableSummary,
                                    isContinuousScene = extraction.isContinuousScene,
                                    isTonalSubject = extraction.isTonalSubject,
                                    hasActiveAreaMask = extraction.activeAreaMask != null,
                                    activeRatio = activeRatio,
                                    loadSource = drawableSourceCache[app.componentInfo].orEmpty(),
                                )
                                reportBuilder.appendLine(reportLine)

                                val rowTitle = "#${globalIdx + 1} ${app.label} (${app.packageName}) [$drawableSummary] " +
                                    "c=${if (extraction.isContinuousScene) 1 else 0} t=${if (extraction.isTonalSubject) 1 else 0}"
                                canvas.drawText(rowTitle.take(86), outerPad.toFloat(), rowTop + 21f, rowTitlePaint)

                                val cellTop = rowTop + rowLabelHeight
                                val origRect = RectF(
                                    outerPad.toFloat(),
                                    cellTop.toFloat(),
                                    (outerPad + cellSize).toFloat(),
                                    (cellTop + cellSize).toFloat(),
                                )
                                canvas.drawRoundRect(origRect, 20f, 20f, origStagePaint)

                                val origBmp = Bitmap.createBitmap(cellSize, cellSize, Bitmap.Config.ARGB_8888)
                                try {
                                    val origCanvas = Canvas(origBmp)
                                    IconStyleRenderer.drawDrawableSafely(drawable, origCanvas, 0, 0, cellSize, cellSize)
                                    canvas.drawBitmap(origBmp, outerPad.toFloat(), cellTop.toFloat(), null)
                                } finally {
                                    origBmp.recycle()
                                }

                                modes.forEachIndexed { modeIdx, mode ->
                                    val cellLeft = outerPad + (modeIdx + 1) * (cellSize + colGap)
                                    val modeBmp = IconStyleRenderer.composeIconBitmap(
                                        drawable = drawable,
                                        extraction = extraction,
                                        config = cfg.copy(mode = mode),
                                        outputSize = cellSize,
                                    )
                                    try {
                                        canvas.drawBitmap(modeBmp, cellLeft.toFloat(), cellTop.toFloat(), null)
                                    } finally {
                                        modeBmp.recycle()
                                    }
                                }
                            } catch (t: Throwable) {
                                val errLine = formatDiagnosticAppLine(
                                    index = globalIdx,
                                    app = app,
                                    drawableSummary = drawableSummary,
                                    isContinuousScene = false,
                                    isTonalSubject = false,
                                    hasActiveAreaMask = false,
                                    activeRatio = 0f,
                                    error = t.message ?: t.javaClass.simpleName,
                                )
                                reportBuilder.appendLine(errLine)
                                canvas.drawText(errLine.take(86), outerPad.toFloat(), rowTop + 21f, errPaint)
                            }
                        }

                        zos.putNextEntry(ZipEntry(String.format(Locale.US, "sheets/sheet_%02d.png", pageNum)))
                        sheetBmp.compress(Bitmap.CompressFormat.PNG, 100, zos)
                        zos.closeEntry()
                    } finally {
                        sheetBmp.recycle()
                    }
                }

                zos.putNextEntry(ZipEntry("diagnostic_report.txt"))
                zos.write(reportBuilder.toString().toByteArray(StandardCharsets.UTF_8))
                zos.closeEntry()
            }
        }
    }

    private fun describeDrawable(drawable: Drawable): String {
        val base = drawable.javaClass.simpleName.ifBlank { "Drawable" }
        if (drawable !is AdaptiveIconDrawable) return base
        val layers = ArrayList<String>(3)
        if (drawable.background != null) layers.add("bg")
        if (drawable.foreground != null) layers.add("fg")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && drawable.monochrome != null) {
            layers.add("mono")
        }
        return if (layers.isEmpty()) base else "$base[${layers.joinToString(",")}]"
    }

    private inline fun writeFileAtomically(target: File, writer: (File) -> Unit): File {
        val tmp = File(target.parentFile, "${target.name}.tmp")
        try {
            writer(tmp)
            if (target.exists()) {
                target.delete()
            }
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        } finally {
            tmp.delete()
        }
        return target
    }

    fun pinShortcutToHomeScreen(
        app: InstalledAppInfo,
        config: IconStyleConfig,
    ): Boolean {
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) {
            return false
        }
        val drawable = resolveSourceDrawable(app, config) ?: return false
        val extraction = extractGlyphForConfig(drawable, config)
        // Cap shortcut icon at 192px (~147 KB raw) to stay well below Binder's 1 MB IPC limit.
        val bmp = IconStyleRenderer.composeIconBitmap(drawable, extraction, config, outputSize = SHORTCUT_ICON_SIZE)
        val launchIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
            component = ComponentName(app.packageName, app.activityName)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
        }
        val shortcut = ShortcutInfoCompat.Builder(context, "iconsmith_${app.packageName}_${app.activityName}")
            .setShortLabel(app.label)
            .setLongLabel(app.label)
            .setIcon(IconCompat.createWithBitmap(bmp))
            .setIntent(launchIntent)
            .build()
        return try {
            ShortcutManagerCompat.requestPinShortcut(context, shortcut, null)
        } catch (_: Exception) {
            false
        }
    }

    private fun escapeXml(s: String): String =
        s.replace("&", "&amp;")
            .replace("\"", "&quot;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
}
