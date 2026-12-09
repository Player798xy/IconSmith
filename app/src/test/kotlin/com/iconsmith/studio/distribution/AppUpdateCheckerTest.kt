package com.iconsmith.studio.distribution

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppUpdateCheckerTest {

    @Test
    fun isNewerVersion_handlesSemVerAndPreReleasesProperly() {
        assertTrue(AppVersionComparator.isNewerVersion("1.7.0", "v1.8.0"))
        assertTrue(AppVersionComparator.isNewerVersion("1.7.0-sideload", "v1.8.0"))
        assertTrue(AppVersionComparator.isNewerVersion("1.8.0-rc1", "1.8.0"))
        assertFalse(AppVersionComparator.isNewerVersion("1.8.0", "1.8.0-rc1"))
        assertFalse(AppVersionComparator.isNewerVersion("1.8.0", "1.8.0"))
        assertFalse(AppVersionComparator.isNewerVersion("1.9.0", "1.8.0"))
    }

    @Test
    fun parseGitHubReleaseJson_skipsDraftAndPrereleaseAndDecodesUnicode() {
        val json = """
            [
              {
                "draft": true,
                "prerelease": false,
                "tag_name": "v2.0.0",
                "html_url": "https://github.com/Player798xy/IconSmith/releases/tag/v2.0.0",
                "body": "Draft build"
              },
              {
                "draft": false,
                "prerelease": true,
                "tag_name": "v1.9.0-beta1",
                "html_url": "https://github.com/Player798xy/IconSmith/releases/tag/v1.9.0-beta1",
                "body": "Beta build"
              },
              {
                "draft": false,
                "prerelease": false,
                "tag_name": "v1.8.0-rc1",
                "html_url": "https://github.com/Player798xy/IconSmith/releases/tag/v1.8.0-rc1",
                "body": "Tagged RC even without prerelease boolean"
              },
              {
                "draft": false,
                "prerelease": false,
                "tag_name": "v1.8.0",
                "html_url": "https://github.com/Player798xy/IconSmith/releases/tag/v1.8.0",
                "body": "Faster engine \u2014 modularized \uD83D\uDE80"
              }
            ]
        """.trimIndent()

        val update = AppVersionComparator.parseGitHubReleaseJson(json, "1.7.0-sideload")
        assertNotNull(update)
        assertEquals("v1.8.0", update!!.latestVersion)
        assertEquals("https://github.com/Player798xy/IconSmith/releases/tag/v1.8.0", update.downloadUrl)
        assertEquals("Faster engine — modularized \uD83D\uDE80", update.releaseNotes)

        assertNull(AppVersionComparator.parseGitHubReleaseJson(json, "1.8.0"))

        val untrustedUrlJson = """
            {
              "draft": false,
              "prerelease": false,
              "tag_name": "v1.9.0",
              "html_url": "https://evil.example/fake.apk",
              "body": "Notes"
            }
        """.trimIndent()
        val sanitized = AppVersionComparator.parseGitHubReleaseJson(untrustedUrlJson, "1.8.0")
        assertNotNull(sanitized)
        assertEquals(AppVersionComparator.RELEASES_FALLBACK_URL, sanitized!!.downloadUrl)
    }
}
