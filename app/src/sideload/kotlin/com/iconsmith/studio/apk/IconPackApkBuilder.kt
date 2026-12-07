package com.iconsmith.studio.apk

import com.iconsmith.studio.apk.BinaryXmlWriter.XmlAttribute
import com.iconsmith.studio.apk.BinaryXmlWriter.XmlAttribute.Value
import com.iconsmith.studio.apk.BinaryXmlWriter.XmlNode
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FilterOutputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Builds and signs a standalone Android Icon Pack APK (`com.iconsmith.autopack`)
 * containing every auto-generated icon, `res/xml/appfilter.xml`, `res/xml/drawable.xml`,
 * `resources.arsc`, and launcher theme intent filters.
 */
object IconPackApkBuilder {

    const val DEFAULT_PACK_PACKAGE = "com.iconsmith.autopack"
    const val DEFAULT_PACK_LABEL = "IconSmith Auto Pack"

    private const val ANDROID_NS = "http://schemas.android.com/apk/res/android"

    // Standard android: attribute resource IDs (sorted order handled by BinaryXmlWriter)
    private const val ATTR_LABEL = 0x01010001
    private const val ATTR_ICON = 0x01010002
    private const val ATTR_NAME = 0x01010003
    private const val ATTR_HAS_CODE = 0x0101000c
    private const val ATTR_EXPORTED = 0x01010010
    private const val ATTR_MIN_SDK_VERSION = 0x0101020c
    private const val ATTR_VERSION_CODE = 0x0101021b
    private const val ATTR_VERSION_NAME = 0x0101021c
    private const val ATTR_TARGET_SDK_VERSION = 0x01010270
    private const val ATTR_ALLOW_BACKUP = 0x01010280

    private val LAUNCHER_THEME_ACTIONS = listOf(
        "org.adw.launcher.THEMES",
        "org.adw.launcher.icons.ACTION_PICK_ICON",
        "com.novalauncher.THEME",
        "com.anddoes.launcher.THEME",
        "com.teslacoilsw.launcher.THEME",
        "com.gau.go.launcherex.theme",
        "com.dlto.atom.launcher.THEME",
        "com.lge.launcher2.THEME",
        "net.oneplus.launcher.icons.ACTION_PICK_ICON",
    )

    internal val CALENDAR_COMPONENTS = listOf(
        "ComponentInfo{com.google.android.calendar/com.android.calendar.AllInOneActivity}",
        "ComponentInfo{com.samsung.android.calendar/com.samsung.android.calendar.activity.MainActivity}",
        "ComponentInfo{com.android.calendar/com.android.calendar.AllInOneActivity}",
        "ComponentInfo{org.fossify.calendar/org.fossify.calendar.activities.MainActivity}",
        "ComponentInfo{com.simplemobiletools.calendar.pro/com.simplemobiletools.calendar.pro.activities.MainActivity}",
    )

    data class AppIconEntry(
        val componentInfo: String, // e.g. "ComponentInfo{com.example.app/com.example.app.Main}"
        val drawableName: String,  // e.g. "ic_0000"
        val pngBytes: ByteArray? = null,
        val pngFile: File? = null,
    )

    data class BuildRequest(
        val packageName: String = DEFAULT_PACK_PACKAGE,
        val packLabel: String = DEFAULT_PACK_LABEL,
        val versionCode: Int,
        val versionName: String,
        val packIconPng: ByteArray,
        val iconBackPng: ByteArray,
        val iconMaskPng: ByteArray,
        val iconUponPng: ByteArray,
        val entries: List<AppIconEntry>,
        val fallbackScale: Float = 0.72f,
        val calendarPrefix: String = "ic_calendar_",
        val calendarDayPngs: List<ByteArray> = emptyList(),
    )

    fun buildSignedApk(
        request: BuildRequest,
        workDir: File,
        outputApk: File,
        keystoreFile: File,
    ): File {
        workDir.mkdirs()
        val unsignedApk = File(workDir, "unsigned_pack.apk")
        buildUnsignedApk(request, unsignedApk)

        val identity = ApkSignerHelper.getOrCreateIdentity(keystoreFile)
        outputApk.parentFile?.mkdirs()
        ApkSignerHelper.signApk(
            unsignedApk = unsignedApk,
            signedApk = outputApk,
            identity = identity,
            minSdkVersion = 24,
        )
        unsignedApk.delete()
        return outputApk
    }

    internal fun buildUnsignedApk(request: BuildRequest, unsignedApk: File) {
        val drawableInputs = ArrayList<ResourcesArscWriter.ResourceEntryInput>(request.entries.size + 4)
        drawableInputs.add(
            ResourcesArscWriter.ResourceEntryInput(
                name = "ic_launcher",
                filePathOrValue = "res/drawable-nodpi/ic_launcher.png",
            ),
        )
        drawableInputs.add(
            ResourcesArscWriter.ResourceEntryInput(
                name = "iconback",
                filePathOrValue = "res/drawable-nodpi/iconback.png",
            ),
        )
        drawableInputs.add(
            ResourcesArscWriter.ResourceEntryInput(
                name = "iconmask",
                filePathOrValue = "res/drawable-nodpi/iconmask.png",
            ),
        )
        drawableInputs.add(
            ResourcesArscWriter.ResourceEntryInput(
                name = "iconupon",
                filePathOrValue = "res/drawable-nodpi/iconupon.png",
            ),
        )

        val seenDrawables = HashSet<String>()
        val uniqueDrawables = ArrayList<AppIconEntry>(request.entries.size)
        for (entry in request.entries) {
            if (seenDrawables.add(entry.drawableName)) {
                uniqueDrawables.add(entry)
                drawableInputs.add(
                    ResourcesArscWriter.ResourceEntryInput(
                        name = entry.drawableName,
                        filePathOrValue = "res/drawable-nodpi/${entry.drawableName}.png",
                    ),
                )
            }
        }
        val hasDynamicCalendar = request.calendarDayPngs.size == 31
        val calendarEntries = if (hasDynamicCalendar) {
            request.calendarDayPngs.mapIndexed { idx, pngBytes ->
                val dayNum = String.format(Locale.US, "%02d", idx + 1)
                val resName = "${request.calendarPrefix}$dayNum"
                drawableInputs.add(
                    ResourcesArscWriter.ResourceEntryInput(
                        name = resName,
                        filePathOrValue = "res/drawable-nodpi/$resName.png",
                    ),
                )
                resName to pngBytes
            }
        } else {
            emptyList()
        }

        val xmlInputs = listOf(
            ResourcesArscWriter.ResourceEntryInput("appfilter", "res/xml/appfilter.xml"),
            ResourcesArscWriter.ResourceEntryInput("drawable", "res/xml/drawable.xml"),
        )

        val compiledResources = ResourcesArscWriter.compile(
            packageName = request.packageName,
            appName = request.packLabel,
            drawables = drawableInputs,
            xmlFiles = xmlInputs,
            iconPackArrayNames = uniqueDrawables.map { it.drawableName },
        )

        val manifestBytes = compileManifest(
            packageName = request.packageName,
            versionCode = request.versionCode,
            versionName = request.versionName,
            appIconResId = compiledResources.appIconResId,
            appNameResId = compiledResources.appNameResId,
        )
        val appfilterBytes = compileAppfilter(request)
        val drawableXmlBytes = compileDrawableXml(uniqueDrawables)

        unsignedApk.parentFile?.mkdirs()
        val tmpUnsigned = File(unsignedApk.parentFile, "${unsignedApk.name}.tmp")
        try {
            val countingOut = CountingOutputStream(tmpUnsigned.outputStream().buffered())
            ZipOutputStream(countingOut).use { zos ->
                writeStoredAligned(zos, countingOut, "resources.arsc", compiledResources.arscBytes, align = 4)
                writeDeflated(zos, "AndroidManifest.xml", manifestBytes)
                writeDeflated(zos, "res/xml/appfilter.xml", appfilterBytes)
                writeDeflated(zos, "res/xml/drawable.xml", drawableXmlBytes)
                // Theme Park and some launchers read appfilter.xml / drawable.xml from assets/ as well
                writeDeflated(zos, "assets/appfilter.xml", compileAppfilterPlainText(request))
                writeDeflated(zos, "assets/drawable.xml", compileDrawableXmlPlainText(uniqueDrawables))

                writeStoredAligned(zos, countingOut, "res/drawable-nodpi/ic_launcher.png", request.packIconPng, align = 4)
                writeStoredAligned(zos, countingOut, "res/drawable-nodpi/iconback.png", request.iconBackPng, align = 4)
                writeStoredAligned(zos, countingOut, "res/drawable-nodpi/iconmask.png", request.iconMaskPng, align = 4)
                writeStoredAligned(zos, countingOut, "res/drawable-nodpi/iconupon.png", request.iconUponPng, align = 4)
                val copyBuf = ByteArray(16 * 1024)
                for (entry in uniqueDrawables) {
                    val entryName = "res/drawable-nodpi/${entry.drawableName}.png"
                    val file = entry.pngFile
                    if (file != null) {
                        writeStoredAlignedFile(
                            zos = zos,
                            countingOut = countingOut,
                            name = entryName,
                            file = file,
                            align = 4,
                            buffer = copyBuf,
                        )
                    } else {
                        writeStoredAligned(
                            zos = zos,
                            countingOut = countingOut,
                            name = entryName,
                            data = requireNotNull(entry.pngBytes) {
                                "AppIconEntry(${entry.drawableName}) requires pngBytes or pngFile"
                            },
                            align = 4,
                        )
                    }
                }
                for ((calResName, calPngBytes) in calendarEntries) {
                    writeStoredAligned(
                        zos = zos,
                        countingOut = countingOut,
                        name = "res/drawable-nodpi/$calResName.png",
                        data = calPngBytes,
                        align = 4,
                    )
                }
            }
            if (unsignedApk.exists()) {
                unsignedApk.delete()
            }
            if (!tmpUnsigned.renameTo(unsignedApk)) {
                tmpUnsigned.copyTo(unsignedApk, overwrite = true)
                tmpUnsigned.delete()
            }
        } finally {
            tmpUnsigned.delete()
        }
    }

    private fun compileManifest(
        packageName: String,
        versionCode: Int,
        versionName: String,
        appIconResId: Int,
        appNameResId: Int,
    ): ByteArray {
        val intentFilters = LAUNCHER_THEME_ACTIONS.map { actionName ->
            XmlNode(
                name = "intent-filter",
                children = listOf(
                    XmlNode(
                        name = "action",
                        attributes = listOf(
                            XmlAttribute(ANDROID_NS, "name", Value.Str(actionName), ATTR_NAME),
                        ),
                    ),
                    XmlNode(
                        name = "category",
                        attributes = listOf(
                            XmlAttribute(
                                ANDROID_NS,
                                "name",
                                Value.Str("android.intent.category.DEFAULT"),
                                ATTR_NAME,
                            ),
                        ),
                    ),
                ),
            )
        }

        val root = XmlNode(
            name = "manifest",
            attributes = listOf(
                XmlAttribute(ANDROID_NS, "versionCode", Value.IntDec(versionCode), ATTR_VERSION_CODE),
                XmlAttribute(ANDROID_NS, "versionName", Value.Str(versionName), ATTR_VERSION_NAME),
                XmlAttribute(null, "package", Value.Str(packageName)),
            ),
            children = listOf(
                XmlNode(
                    name = "uses-sdk",
                    attributes = listOf(
                        XmlAttribute(ANDROID_NS, "minSdkVersion", Value.IntDec(24), ATTR_MIN_SDK_VERSION),
                        XmlAttribute(ANDROID_NS, "targetSdkVersion", Value.IntDec(36), ATTR_TARGET_SDK_VERSION),
                    ),
                ),
                XmlNode(
                    name = "application",
                    attributes = listOf(
                        XmlAttribute(ANDROID_NS, "label", Value.Ref(appNameResId), ATTR_LABEL),
                        XmlAttribute(ANDROID_NS, "icon", Value.Ref(appIconResId), ATTR_ICON),
                        XmlAttribute(ANDROID_NS, "hasCode", Value.Bool(false), ATTR_HAS_CODE),
                        XmlAttribute(ANDROID_NS, "allowBackup", Value.Bool(false), ATTR_ALLOW_BACKUP),
                    ),
                    children = listOf(
                        XmlNode(
                            name = "activity",
                            attributes = listOf(
                                XmlAttribute(ANDROID_NS, "label", Value.Ref(appNameResId), ATTR_LABEL),
                                XmlAttribute(ANDROID_NS, "icon", Value.Ref(appIconResId), ATTR_ICON),
                                XmlAttribute(ANDROID_NS, "name", Value.Str("android.app.Activity"), ATTR_NAME),
                                XmlAttribute(ANDROID_NS, "exported", Value.Bool(true), ATTR_EXPORTED),
                            ),
                            children = intentFilters,
                        ),
                    ),
                ),
            ),
        )

        return BinaryXmlWriter.compile(
            root = root,
            namespaces = listOf("android" to ANDROID_NS),
        )
    }

    private fun compileAppfilter(request: BuildRequest): ByteArray {
        val children = ArrayList<XmlNode>(request.entries.size + 5)
        children.add(
            XmlNode(
                name = "iconback",
                attributes = listOf(XmlAttribute(null, "img1", Value.Str("iconback"))),
            ),
        )
        children.add(
            XmlNode(
                name = "iconmask",
                attributes = listOf(XmlAttribute(null, "img1", Value.Str("iconmask"))),
            ),
        )
        children.add(
            XmlNode(
                name = "iconupon",
                attributes = listOf(XmlAttribute(null, "img1", Value.Str("iconupon"))),
            ),
        )
        children.add(
            XmlNode(
                name = "scale",
                attributes = listOf(XmlAttribute(null, "factor", Value.Str(String.format(Locale.US, "%.2f", request.fallbackScale)))),
            ),
        )
        for (entry in request.entries) {
            children.add(
                XmlNode(
                    name = "item",
                    attributes = listOf(
                        XmlAttribute(null, "component", Value.Str(entry.componentInfo)),
                        XmlAttribute(null, "drawable", Value.Str(entry.drawableName)),
                    ),
                ),
            )
        }
        if (request.calendarDayPngs.size == 31) {
            for (calendarComponent in CALENDAR_COMPONENTS) {
                children.add(
                    XmlNode(
                        name = "calendar",
                        attributes = listOf(
                            XmlAttribute(null, "component", Value.Str(calendarComponent)),
                            XmlAttribute(null, "prefix", Value.Str(request.calendarPrefix)),
                        ),
                    ),
                )
            }
        }
        return BinaryXmlWriter.compile(XmlNode(name = "resources", children = children))
    }

    private fun compileAppfilterPlainText(request: BuildRequest): ByteArray {
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>\n")
        sb.append("  <iconback img1=\"iconback\" />\n")
        sb.append("  <iconmask img1=\"iconmask\" />\n")
        sb.append("  <iconupon img1=\"iconupon\" />\n")
        sb.append("  <scale factor=\"").append(String.format(Locale.US, "%.2f", request.fallbackScale)).append("\" />\n")
        for (entry in request.entries) {
            sb.append("  <item component=\"")
                .append(escapeXml(entry.componentInfo))
                .append("\" drawable=\"")
                .append(escapeXml(entry.drawableName))
                .append("\" />\n")
        }
        if (request.calendarDayPngs.size == 31) {
            for (calendarComponent in CALENDAR_COMPONENTS) {
                sb.append("  <calendar component=\"")
                    .append(escapeXml(calendarComponent))
                    .append("\" prefix=\"")
                    .append(escapeXml(request.calendarPrefix))
                    .append("\" />\n")
            }
        }
        sb.append("</resources>\n")
        return sb.toString().toByteArray(StandardCharsets.UTF_8)
    }

    private fun compileDrawableXml(uniqueDrawables: List<AppIconEntry>): ByteArray {
        val children = ArrayList<XmlNode>(uniqueDrawables.size + 2)
        children.add(
            XmlNode(
                name = "version",
                attributes = listOf(XmlAttribute(null, "number", Value.Str("1"))),
            ),
        )
        children.add(
            XmlNode(
                name = "category",
                attributes = listOf(XmlAttribute(null, "title", Value.Str("IconSmith Auto Generated"))),
            ),
        )
        for (entry in uniqueDrawables) {
            children.add(
                XmlNode(
                    name = "item",
                    attributes = listOf(XmlAttribute(null, "drawable", Value.Str(entry.drawableName))),
                ),
            )
        }
        return BinaryXmlWriter.compile(XmlNode(name = "resources", children = children))
    }

    private fun compileDrawableXmlPlainText(uniqueDrawables: List<AppIconEntry>): ByteArray {
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>\n")
        sb.append("  <version number=\"1\" />\n")
        sb.append("  <category title=\"IconSmith Auto Generated\" />\n")
        for (entry in uniqueDrawables) {
            sb.append("  <item drawable=\"")
                .append(escapeXml(entry.drawableName))
                .append("\" />\n")
        }
        sb.append("</resources>\n")
        return sb.toString().toByteArray(StandardCharsets.UTF_8)
    }

    private fun writeDeflated(zos: ZipOutputStream, name: String, data: ByteArray) {
        val entry = ZipEntry(name)
        entry.method = ZipEntry.DEFLATED
        zos.putNextEntry(entry)
        zos.write(data)
        zos.closeEntry()
    }

    private fun writeStoredAligned(
        zos: ZipOutputStream,
        countingOut: CountingOutputStream,
        name: String,
        data: ByteArray,
        align: Int,
    ) {
        val entry = ZipEntry(name)
        entry.method = ZipEntry.STORED
        entry.size = data.size.toLong()
        entry.compressedSize = data.size.toLong()
        val crc = CRC32().apply { update(data) }
        entry.crc = crc.value

        // Local file header size = 30 + nameBytes.size + extra.size
        val nameLen = name.toByteArray(StandardCharsets.UTF_8).size
        val headerBaseOffset = countingOut.bytesWritten + 30 + nameLen
        val mod = (headerBaseOffset % align).toInt()
        if (mod != 0) {
            val pad = align - mod
            entry.extra = ByteArray(pad)
        }
        zos.putNextEntry(entry)
        zos.write(data)
        zos.closeEntry()
    }

    private fun writeStoredAlignedFile(
        zos: ZipOutputStream,
        countingOut: CountingOutputStream,
        name: String,
        file: File,
        align: Int,
        buffer: ByteArray,
    ) {
        val crc = CRC32()
        var totalSize = 0L
        file.inputStream().use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                crc.update(buffer, 0, read)
                totalSize += read
            }
        }

        val entry = ZipEntry(name)
        entry.method = ZipEntry.STORED
        entry.size = totalSize
        entry.compressedSize = totalSize
        entry.crc = crc.value

        val nameLen = name.toByteArray(StandardCharsets.UTF_8).size
        val headerBaseOffset = countingOut.bytesWritten + 30 + nameLen
        val mod = (headerBaseOffset % align).toInt()
        if (mod != 0) {
            entry.extra = ByteArray(align - mod)
        }
        zos.putNextEntry(entry)
        file.inputStream().use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                zos.write(buffer, 0, read)
            }
        }
        zos.closeEntry()
    }

    private fun escapeXml(s: String): String =
        s.replace("&", "&amp;")
            .replace("\"", "&quot;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")

    private class CountingOutputStream(out: OutputStream) : FilterOutputStream(out) {
        var bytesWritten: Long = 0L
            private set

        override fun write(b: Int) {
            out.write(b)
            bytesWritten++
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            out.write(b, off, len)
            bytesWritten += len
        }
    }
}
