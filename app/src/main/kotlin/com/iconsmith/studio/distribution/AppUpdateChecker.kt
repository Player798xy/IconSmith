package com.iconsmith.studio.distribution

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.max

data class AppUpdateInfo(
    val latestVersion: String,
    val downloadUrl: String,
    val releaseNotes: String? = null,
)

interface AppUpdateChecker {
    fun checkForUpdate(currentVersionName: String): AppUpdateInfo?
}

internal object AppVersionComparator {
    const val RELEASES_FALLBACK_URL = "https://github.com/Player798xy/IconSmith/releases/latest"
    const val ALLOWED_URL_PREFIX = "https://github.com/Player798xy/IconSmith/"
    private const val MAX_NOTES_LENGTH = 220

    private data class ParsedVersion(
        val numericParts: List<Int>,
        val isPreRelease: Boolean,
    )

    fun isNewerVersion(currentVersion: String, remoteVersion: String): Boolean {
        val current = parseVersion(currentVersion) ?: return false
        val remote = parseVersion(remoteVersion) ?: return false
        val len = max(current.numericParts.size, remote.numericParts.size)
        for (i in 0 until len) {
            val c = current.numericParts.getOrElse(i) { 0 }
            val r = remote.numericParts.getOrElse(i) { 0 }
            if (r != c) return r > c
        }
        // Same numeric triple: stable beats pre-release; pre-release never beats stable.
        return current.isPreRelease && !remote.isPreRelease
    }

    fun parseGitHubReleaseJson(jsonText: String, currentVersion: String): AppUpdateInfo? {
        val trimmed = jsonText.trim()
        if (trimmed.isEmpty()) return null

        val candidateObjects: List<JSONObject> = try {
            when {
                trimmed.startsWith("[") -> {
                    val arr = JSONArray(trimmed)
                    buildList(arr.length()) {
                        for (i in 0 until arr.length()) {
                            arr.optJSONObject(i)?.let(::add)
                        }
                    }
                }
                trimmed.startsWith("{") -> listOf(JSONObject(trimmed))
                else -> emptyList()
            }
        } catch (_: Throwable) {
            emptyList()
        }

        for (obj in candidateObjects) {
            if (obj.optBoolean("draft", false) || obj.optBoolean("prerelease", false)) continue
            val tagName = obj.optString("tag_name", "").trim()
            if (tagName.isEmpty()) continue
            val parsedRemote = parseVersion(tagName) ?: continue
            if (parsedRemote.isPreRelease) continue
            if (!isNewerVersion(currentVersion, tagName)) return null

            val rawHtmlUrl = obj.optString("html_url", "").trim()
            val safeUrl = if (rawHtmlUrl.startsWith(ALLOWED_URL_PREFIX)) {
                rawHtmlUrl
            } else {
                RELEASES_FALLBACK_URL
            }

            val strippedTag = tagName.removePrefix("v").removePrefix("V").trim()
            val displayVersion = if (strippedTag.isNotEmpty()) "v$strippedTag" else tagName
            val rawNotes = obj.optString("body", "").trim().takeIf { it.isNotEmpty() }
            val releaseNotes = rawNotes?.let { notes ->
                if (notes.length <= MAX_NOTES_LENGTH) {
                    notes
                } else {
                    notes.take(MAX_NOTES_LENGTH - 1).trimEnd() + "\u2026"
                }
            }
            return AppUpdateInfo(
                latestVersion = displayVersion,
                downloadUrl = safeUrl,
                releaseNotes = releaseNotes,
            )
        }
        return null
    }

    private fun parseVersion(version: String): ParsedVersion? {
        var cleaned = version.trim()
            .removePrefix("v")
            .removePrefix("V")
            .removeSuffix("-sideload")
            .removeSuffix("-play")
            .substringBefore('+')
            .trim()
        if (cleaned.isEmpty()) return null

        val dashIndex = cleaned.indexOf('-')
        val isPreRelease = dashIndex >= 0
        if (dashIndex >= 0) {
            cleaned = cleaned.substring(0, dashIndex).trim()
        }
        cleaned = cleaned.takeWhile { it.isDigit() || it == '.' }
        if (cleaned.isEmpty()) return null

        val parts = cleaned.split('.').mapNotNull { seg ->
            if (seg.isEmpty()) null else seg.toIntOrNull()
        }
        if (parts.isEmpty()) return null
        return ParsedVersion(numericParts = parts, isPreRelease = isPreRelease)
    }
}
