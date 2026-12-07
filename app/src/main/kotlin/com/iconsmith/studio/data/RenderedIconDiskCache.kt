package com.iconsmith.studio.data

import com.iconsmith.studio.engine.IconStyleConfig
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

internal object RenderedIconDiskCache {
    const val DIR_NAME = "rendered_icon_cache_v1"
    const val DEFAULT_MAX_BYTES = 48L * 1024L * 1024L
    const val DEFAULT_TARGET_BYTES = 32L * 1024L * 1024L

    fun cacheKey(
        app: InstalledAppInfo,
        config: IconStyleConfig,
        outputSize: Int,
    ): String {
        val signature = buildString(256) {
            append("v2|")
            append(app.componentInfo).append('|')
            append(app.lastUpdateTime).append('|')
            append(outputSize).append('|')
            append(config.mode.name).append('|')
            append(config.shape.name).append('|')
            append(config.sceneShape.name).append('|')
            append(config.bgColor).append('|')
            append(config.glyphColor).append('|')
            append(config.contrast).append('|')
            append(config.dotGridSize).append('|')
            append(config.iconScale).append('|')
            append(config.glyphScale).append('|')
            append(config.invertGlyph).append('|')
            append(config.depthEffect).append('|')
            append(config.redAccent).append('|')
            append(config.subtleBorder).append('|')
            append(config.glyphLineClassicFallback).append('|')
            append(config.customGlyphId.orEmpty())
        }
        return sha256Hex(signature.toByteArray(StandardCharsets.UTF_8), hexChars = 24)
    }

    fun sha256Hex(bytes: ByteArray, hexChars: Int = 24): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val byteCount = ((hexChars + 1) / 2).coerceIn(1, digest.size)
        return buildString(hexChars) {
            for (i in 0 until byteCount) {
                val b = digest[i].toInt() and 0xFF
                append(((b ushr 4) and 0xF).toString(16))
                if (length < hexChars) {
                    append((b and 0xF).toString(16))
                }
            }
        }
    }

    fun pruneDir(
        cacheDir: File,
        maxBytes: Long = DEFAULT_MAX_BYTES,
        targetBytes: Long = DEFAULT_TARGET_BYTES,
    ) {
        if (!cacheDir.isDirectory) return
        val files = cacheDir.listFiles()?.filter { it.isFile } ?: return
        var totalBytes = 0L
        for (file in files) {
            totalBytes += file.length()
        }
        if (totalBytes <= maxBytes) return
        val sortedOldestFirst = files.sortedBy { it.lastModified() }
        for (file in sortedOldestFirst) {
            if (totalBytes <= targetBytes) break
            val len = file.length()
            if (file.delete()) {
                totalBytes -= len
            }
        }
    }

    inline fun writeAtomically(target: File, uniqueSuffix: String = "", writer: (File) -> Unit): File {
        target.parentFile?.mkdirs()
        val tmpName = if (uniqueSuffix.isEmpty()) "${target.name}.tmp" else "${target.name}.$uniqueSuffix.tmp"
        val tmp = File(target.parentFile, tmpName)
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
}
