package com.iconsmith.studio.distribution

import java.net.HttpURLConnection
import java.net.URL

object PlatformUpdateCheckerFactory {
    fun create(): AppUpdateChecker = GitHubUpdateChecker
}

private object GitHubUpdateChecker : AppUpdateChecker {
    private const val LATEST_RELEASE_API = "https://api.github.com/repos/Player798xy/IconSmith/releases/latest"
    private const val RELEASES_LIST_API = "https://api.github.com/repos/Player798xy/IconSmith/releases?per_page=1"
    private const val TIMEOUT_MS = 4000

    override fun checkForUpdate(currentVersionName: String): AppUpdateInfo? =
        try {
            val latestResult = fetchUrl(LATEST_RELEASE_API)
            val jsonBody = when {
                latestResult.first in 200..299 -> latestResult.second
                latestResult.first == 404 -> {
                    val listResult = fetchUrl(RELEASES_LIST_API)
                    if (listResult.first in 200..299) listResult.second else null
                }
                else -> null
            } ?: return null

            AppVersionComparator.parseGitHubReleaseJson(jsonBody, currentVersionName)
        } catch (_: Throwable) {
            null
        }

    private fun fetchUrl(urlString: String): Pair<Int, String?> {
        val conn = (URL(urlString).openConnection() as HttpURLConnection)
        try {
            conn.requestMethod = "GET"
            conn.connectTimeout = TIMEOUT_MS
            conn.readTimeout = TIMEOUT_MS
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            conn.setRequestProperty("User-Agent", "IconSmith-Android")
            val code = conn.responseCode
            val body = if (code in 200..299) {
                conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } else {
                null
            }
            return code to body
        } finally {
            conn.disconnect()
        }
    }
}
