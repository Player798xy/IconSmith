package com.iconsmith.studio.apk

import com.android.apksig.ApkVerifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipFile

class IconPackApkBuilderTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    // Valid minimal 1x1 transparent PNG
    private val samplePng = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
        0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52,
        0x00, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x01,
        0x08, 0x06, 0x00, 0x00, 0x00, 0x1F, 0x15, 0xC4.toByte(),
        0x89.toByte(), 0x00, 0x00, 0x00, 0x0A, 0x49, 0x44, 0x41,
        0x54, 0x78, 0x9C.toByte(), 0x63, 0x00, 0x01, 0x00, 0x00,
        0x05, 0x00, 0x01, 0x0D, 0x0A, 0x2D, 0xB4.toByte(), 0x00,
        0x00, 0x00, 0x00, 0x49, 0x45, 0x4E, 0x44, 0xAE.toByte(),
        0x42, 0x60, 0x82.toByte(),
    )

    @Test
    fun buildSignedApk_producesValidSignedAndAapt2ParseableApk() {
        val workDir = tempFolder.newFolder("work")
        val outApk = File(tempFolder.root, "auto_icon_pack.apk")
        val keystoreFile = File(tempFolder.root, "test_keystore.p12")

        val entries = listOf(
            IconPackApkBuilder.AppIconEntry(
                componentInfo = "ComponentInfo{com.example.one/com.example.one.MainActivity}",
                drawableName = "ic_0000_com_example_one",
                pngBytes = samplePng,
            ),
            IconPackApkBuilder.AppIconEntry(
                componentInfo = "ComponentInfo{com.example.two/com.example.two.MainActivity}",
                drawableName = "ic_0001_com_example_two",
                pngBytes = samplePng,
            ),
        )

        IconPackApkBuilder.buildSignedApk(
            request = IconPackApkBuilder.BuildRequest(
                versionCode = 42,
                versionName = "2026.11.22",
                packIconPng = samplePng,
                iconBackPng = samplePng,
                iconMaskPng = samplePng,
                iconUponPng = samplePng,
                entries = entries,
            ),
            workDir = workDir,
            outputApk = outApk,
            keystoreFile = keystoreFile,
        )

        assertTrue("Signed APK should exist", outApk.exists())

        // Verify v2/v3 signatures using Google's official ApkVerifier (v1 disabled for minSdk >= 24)
        val verifierResult = ApkVerifier.Builder(outApk).build().verify()
        assertTrue(
            "APK signature verification failed: ${verifierResult.allErrors}",
            verifierResult.isVerified,
        )
        assertTrue(verifierResult.isVerifiedUsingV2Scheme)
        assertTrue(verifierResult.isVerifiedUsingV3Scheme)
        assertEquals(false, verifierResult.isVerifiedUsingV1Scheme)

        // Verify ZIP entries and uncompressed resources.arsc
        ZipFile(outApk).use { zip ->
            val arscEntry = zip.getEntry("resources.arsc")
            assertEquals(java.util.zip.ZipEntry.STORED, arscEntry.method)
            assertTrue(zip.getEntry("AndroidManifest.xml") != null)
            assertTrue(zip.getEntry("res/xml/appfilter.xml") != null)
            assertTrue(zip.getEntry("res/xml/drawable.xml") != null)
            assertTrue(zip.getEntry("assets/appfilter.xml") != null)
            assertTrue(zip.getEntry("assets/drawable.xml") != null)
            assertTrue(zip.getEntry("res/drawable-nodpi/iconupon.png") != null)
            assertTrue(zip.getEntry("res/drawable-nodpi/ic_0000_com_example_one.png") != null)
            assertTrue(zip.getEntry("res/drawable-nodpi/ic_0001_com_example_two.png") != null)
        }

        // If aapt2 is installed in the local Android SDK, verify it parses manifest, xml, and resources cleanly
        val localSdk = System.getenv("ANDROID_HOME")
            ?: System.getenv("ANDROID_SDK_ROOT")
            ?: "${System.getProperty("user.home")}${File.separator}AppData${File.separator}Local${File.separator}Android${File.separator}Sdk"
        val aapt2 = File(localSdk, "build-tools")
            .listFiles()
            ?.sortedByDescending { it.name }
            ?.map { File(it, if (System.getProperty("os.name").lowercase().contains("win")) "aapt2.exe" else "aapt2") }
            ?.firstOrNull { it.exists() }

        if (aapt2 != null) {
            val badging = runCmd(aapt2.absolutePath, "dump", "badging", outApk.absolutePath)
            assertTrue("aapt2 badging should contain package name:\n$badging", badging.contains("name='com.iconsmith.autopack'"))
            assertTrue("aapt2 badging should contain app label:\n$badging", badging.contains("application-label:'IconSmith Auto Pack'"))

            val appfilterDump = runCmd(aapt2.absolutePath, "dump", "xmltree", outApk.absolutePath, "--file", "res/xml/appfilter.xml")
            assertTrue("appfilter should contain ComponentInfo:\n$appfilterDump", appfilterDump.contains("ComponentInfo{com.example.one/com.example.one.MainActivity}"))

            val resDump = runCmd(aapt2.absolutePath, "dump", "resources", outApk.absolutePath)
            assertTrue("resources.arsc should contain iconupon:\n$resDump", resDump.contains("drawable/iconupon"))
            assertTrue("resources.arsc should contain ic_0000:\n$resDump", resDump.contains("drawable/ic_0000_com_example_one"))
            assertTrue("resources.arsc should contain array/icon_pack:\n$resDump", resDump.contains("array/icon_pack"))
        }
    }

    @Test
    fun buildSignedApk_withEmptyEntries_producesValidSignedAndAapt2ParseableApk() {
        val workDir = tempFolder.newFolder("work_empty")
        val outApk = File(tempFolder.root, "empty_pack.apk")
        val keystoreFile = File(tempFolder.root, "empty_keystore.p12")

        IconPackApkBuilder.buildSignedApk(
            request = IconPackApkBuilder.BuildRequest(
                versionCode = 1,
                versionName = "1.0",
                packIconPng = samplePng,
                iconBackPng = samplePng,
                iconMaskPng = samplePng,
                iconUponPng = samplePng,
                entries = emptyList(),
            ),
            workDir = workDir,
            outputApk = outApk,
            keystoreFile = keystoreFile,
        )

        val verifierResult = ApkVerifier.Builder(outApk).build().verify()
        assertTrue(
            "Empty-entry APK signature verification failed: ${verifierResult.allErrors}",
            verifierResult.isVerified,
        )
    }

    @Test
    fun apkSignerHelper_corruptedKeystore_recoversAndSignsCleanly() {
        val workDir = tempFolder.newFolder("work_corrupt")
        val outApk = File(tempFolder.root, "recovered_pack.apk")
        val keystoreFile = File(tempFolder.root, "corrupt_keystore.p12")
        keystoreFile.writeBytes(byteArrayOf(0x01, 0x02, 0x03, 0x04))

        val identity = ApkSignerHelper.getOrCreateIdentity(keystoreFile)
        val reloaded = ApkSignerHelper.getOrCreateIdentity(keystoreFile)
        assertEquals(identity.certificate, reloaded.certificate)

        IconPackApkBuilder.buildSignedApk(
            request = IconPackApkBuilder.BuildRequest(
                versionCode = 2,
                versionName = "1.1",
                packIconPng = samplePng,
                iconBackPng = samplePng,
                iconMaskPng = samplePng,
                iconUponPng = samplePng,
                entries = emptyList(),
            ),
            workDir = workDir,
            outputApk = outApk,
            keystoreFile = keystoreFile,
        )

        val corruptBackup = File(keystoreFile.parentFile, "${keystoreFile.name}.corrupt")
        assertTrue("Corrupt keystore should be preserved as .corrupt backup", corruptBackup.exists())
        val verifierResult = ApkVerifier.Builder(outApk).build().verify()
        assertTrue("Recovered keystore APK failed verification", verifierResult.isVerified)
    }

    @Test
    fun buildSignedApk_withPngFileEntries_producesValidAlignedSignedApk() {
        val workDir = tempFolder.newFolder("work_files")
        val pngDir = tempFolder.newFolder("png_inputs")
        val outApk = File(tempFolder.root, "streamed_pack.apk")
        val keystoreFile = File(tempFolder.root, "stream_keystore.p12")

        val pngFile1 = File(pngDir, "one.png").apply { writeBytes(samplePng) }
        val pngFile2 = File(pngDir, "two.png").apply { writeBytes(samplePng) }

        val entries = listOf(
            IconPackApkBuilder.AppIconEntry(
                componentInfo = "ComponentInfo{com.example.one/com.example.one.MainActivity}",
                drawableName = "ic_stream_one",
                pngFile = pngFile1,
            ),
            IconPackApkBuilder.AppIconEntry(
                componentInfo = "ComponentInfo{com.example.two/com.example.two.MainActivity}",
                drawableName = "ic_stream_two",
                pngFile = pngFile2,
            ),
        )

        IconPackApkBuilder.buildSignedApk(
            request = IconPackApkBuilder.BuildRequest(
                versionCode = 24,
                versionName = "1.6.0",
                packIconPng = samplePng,
                iconBackPng = samplePng,
                iconMaskPng = samplePng,
                iconUponPng = samplePng,
                entries = entries,
            ),
            workDir = workDir,
            outputApk = outApk,
            keystoreFile = keystoreFile,
        )

        val verifierResult = ApkVerifier.Builder(outApk).build().verify()
        assertTrue(
            "Streamed APK signature verification failed: ${verifierResult.allErrors}",
            verifierResult.isVerified,
        )
        assertTrue(verifierResult.isVerifiedUsingV2Scheme)
        assertTrue(verifierResult.isVerifiedUsingV3Scheme)

        ZipFile(outApk).use { zip ->
            val entry1 = zip.getEntry("res/drawable-nodpi/ic_stream_one.png")
            val entry2 = zip.getEntry("res/drawable-nodpi/ic_stream_two.png")
            assertEquals(java.util.zip.ZipEntry.STORED, entry1.method)
            assertEquals(java.util.zip.ZipEntry.STORED, entry2.method)
            assertEquals(samplePng.toList(), zip.getInputStream(entry1).readBytes().toList())
            assertEquals(samplePng.toList(), zip.getInputStream(entry2).readBytes().toList())
        }
    }

    @Test
    fun buildSignedApk_withDynamicCalendarAndCustomSlotPackage_verifiesCleanly() {
        val workDir = tempFolder.newFolder("work_cal")
        val outApk = File(tempFolder.root, "slot2_cal_pack.apk")
        val keystoreFile = File(tempFolder.root, "slot2_keystore.p12")
        val calendarPngs = List(31) { samplePng }

        IconPackApkBuilder.buildSignedApk(
            request = IconPackApkBuilder.BuildRequest(
                packageName = "com.iconsmith.autopack.slot2",
                packLabel = "IconSmith Light Pack",
                versionCode = 25,
                versionName = "1.7.0",
                packIconPng = samplePng,
                iconBackPng = samplePng,
                iconMaskPng = samplePng,
                iconUponPng = samplePng,
                entries = emptyList(),
                calendarDayPngs = calendarPngs,
            ),
            workDir = workDir,
            outputApk = outApk,
            keystoreFile = keystoreFile,
        )

        val verifierResult = ApkVerifier.Builder(outApk).build().verify()
        assertTrue("Slot 2 APK signature failed: ${verifierResult.allErrors}", verifierResult.isVerified)

        ZipFile(outApk).use { zip ->
            assertTrue(zip.getEntry("res/drawable-nodpi/ic_calendar_01.png") != null)
            assertTrue(zip.getEntry("res/drawable-nodpi/ic_calendar_31.png") != null)
            val appfilterText = zip.getInputStream(zip.getEntry("assets/appfilter.xml")).bufferedReader().readText()
            assertTrue(appfilterText.contains("prefix=\"ic_calendar_\""))
        }
    }

    private fun runCmd(vararg cmd: String): String {
        val process = ProcessBuilder(*cmd).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().readText()
        val code = process.waitFor()
        assertEquals("Command ${cmd.joinToString(" ")} failed ($code):\n$output", 0, code)
        return output
    }
}
