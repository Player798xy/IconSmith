package com.iconsmith.studio.distribution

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

    fun isNewerVersion(currentVersion: String, remoteVersion: String): Boolean {
        val currentParts = parseNumericParts(currentVersion)
        val remoteParts = parseNumericParts(remoteVersion)
        if (currentParts.isEmpty() || remoteParts.isEmpty()) return false
        val len = max(currentParts.size, remoteParts.size)
        for (i in 0 until len) {
            val c = currentParts.getOrElse(i) { 0 }
            val r = remoteParts.getOrElse(i) { 0 }
            if (r != c) return r > c
        }
        return false
    }

    fun parseGitHubReleaseJson(jsonText: String, currentVersion: String): AppUpdateInfo? {
        val trimmed = jsonText.trim()
        if (trimmed.isEmpty()) return null

        val candidateObjects = when {
            trimmed.startsWith("[") -> extractTopLevelJsonObjects(trimmed)
            trimmed.startsWith("{") -> listOf(trimmed)
            else -> emptyList()
        }

        for (obj in candidateObjects) {
            if (extractJsonBooleanField(obj, "draft") == true) continue
            val tagName = extractJsonStringField(obj, "tag_name")?.trim().orEmpty()
            if (tagName.isEmpty()) continue
            if (!isNewerVersion(currentVersion, tagName)) return null

            val rawHtmlUrl = extractJsonStringField(obj, "html_url")?.trim()
            val safeUrl = if (rawHtmlUrl != null && rawHtmlUrl.startsWith(ALLOWED_URL_PREFIX)) {
                rawHtmlUrl
            } else {
                RELEASES_FALLBACK_URL
            }

            val strippedTag = tagName.removePrefix("v").removePrefix("V").trim()
            val displayVersion = if (strippedTag.isNotEmpty()) "v$strippedTag" else tagName
            val rawNotes = extractJsonStringField(obj, "body")?.trim()?.takeIf { it.isNotEmpty() }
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

    private fun parseNumericParts(version: String): List<Int> {
        val cleaned = version.trim()
            .removePrefix("v")
            .removePrefix("V")
            .substringBefore('-')
            .substringBefore('+')
            .trim()
            .takeWhile { it.isDigit() || it == '.' }
        if (cleaned.isEmpty()) return emptyList()
        return cleaned.split('.').mapNotNull { seg ->
            if (seg.isEmpty()) null else seg.toIntOrNull()
        }
    }

    private fun extractTopLevelJsonObjects(arrayJson: String): List<String> {
        val result = ArrayList<String>()
        var inString = false
        var escape = false
        var braceDepth = 0
        var objStart = -1

        for (i in arrayJson.indices) {
            val ch = arrayJson[i]
            if (inString) {
                if (escape) {
                    escape = false
                } else if (ch == '\\') {
                    escape = true
                } else if (ch == '"') {
                    inString = false
                }
                continue
            }
            when (ch) {
                '"' -> inString = true
                '{' -> {
                    if (braceDepth == 0) objStart = i
                    braceDepth++
                }
                '}' -> {
                    if (braceDepth > 0) {
                        braceDepth--
                        if (braceDepth == 0 && objStart >= 0) {
                            result.add(arrayJson.substring(objStart, i + 1))
                            objStart = -1
                        }
                    }
                }
            }
        }
        return result
    }

    private fun extractJsonStringField(objJson: String, fieldName: String): String? {
        val valueStart = findTopLevelFieldValueStart(objJson, fieldName) ?: return null
        if (valueStart >= objJson.length || objJson[valueStart] != '"') return null
        val sb = StringBuilder()
        var i = valueStart + 1
        while (i < objJson.length) {
            val ch = objJson[i]
            if (ch == '"') return sb.toString()
            if (ch == '\\' && i + 1 < objJson.length) {
                val next = objJson[i + 1]
                when (next) {
                    '"', '\\', '/' -> {
                        sb.append(next)
                        i += 2
                        continue
                    }
                    'n' -> {
                        sb.append('\n')
                        i += 2
                        continue
                    }
                    'r' -> {
                        i += 2
                        continue
                    }
                    't' -> {
                        sb.append(' ')
                        i += 2
                        continue
                    }
                }
            }
            sb.append(ch)
            i++
        }
        return null
    }

    private fun extractJsonBooleanField(objJson: String, fieldName: String): Boolean? {
        val valueStart = findTopLevelFieldValueStart(objJson, fieldName) ?: return null
        return when {
            objJson.startsWith("true", valueStart) -> true
            objJson.startsWith("false", valueStart) -> false
            else -> null
        }
    }

    /**
     * Locates the index of a top-level field's value inside a single JSON object,
     * ignoring nested objects (such as author/uploader metadata).
     */
    private fun findTopLevelFieldValueStart(objJson: String, fieldName: String): Int? {
        var inString = false
        var escape = false
        var braceDepth = 0
        var bracketDepth = 0
        var strStart = -1

        var i = 0
        while (i < objJson.length) {
            val ch = objJson[i]
            if (inString) {
                if (escape) {
                    escape = false
                } else if (ch == '\\') {
                    escape = true
                } else if (ch == '"') {
                    inString = false
                    if (braceDepth == 1 && bracketDepth == 0 && strStart >= 0) {
                        val key = objJson.substring(strStart + 1, i)
                        if (key == fieldName) {
                            var j = i + 1
                            while (j < objJson.length && objJson[j].isWhitespace()) j++
                            if (j < objJson.length && objJson[j] == ':') {
                                j++
                                while (j < objJson.length && objJson[j].isWhitespace()) j++
                                return j
                            }
                        }
                    }
                    strStart = -1
                }
                i++
                continue
            }

            when (ch) {
                '"' -> {
                    inString = true
                    strStart = i
                }
                '{' -> braceDepth++
                '}' -> if (braceDepth > 0) braceDepth--
                '[' -> bracketDepth++
                ']' -> if (bracketDepth > 0) bracketDepth--
            }
            i++
        }
        return null
    }
}
