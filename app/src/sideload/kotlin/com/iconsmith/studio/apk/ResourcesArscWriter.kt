package com.iconsmith.studio.apk

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Writes a compiled Android `resources.arsc` (`ResTable`) containing:
 * - Type 1 (`0x7f01xxxx`): `drawable` entries (file path strings)
 * - Type 2 (`0x7f02xxxx`): `xml` entries (`appfilter`, `drawable`)
 * - Type 3 (`0x7f03xxxx`): `string` entries (`app_name`)
 * - Type 4 (`0x7f04xxxx`): `array` entries (`icon_pack` string-array)
 */
object ResourcesArscWriter {

    private const val RES_TABLE_TYPE: Short = 0x0002
    private const val RES_TABLE_PACKAGE_TYPE: Short = 0x0200
    private const val RES_TABLE_TYPE_TYPE: Short = 0x0201
    private const val RES_TABLE_TYPE_SPEC_TYPE: Short = 0x0202

    private const val TYPE_STRING: Byte = 0x03
    private const val FLAG_COMPLEX: Short = 0x0001
    private const val NO_ENTRY = -1
    private const val CONFIG_SIZE = 64

    data class ResourceEntryInput(
        val name: String,
        val filePathOrValue: String,
    )

    data class CompiledResources(
        val arscBytes: ByteArray,
        val appIconResId: Int,
        val appNameResId: Int,
        val appfilterResId: Int,
        val drawableXmlResId: Int,
    )

    fun compile(
        packageName: String,
        appName: String,
        drawables: List<ResourceEntryInput>,
        xmlFiles: List<ResourceEntryInput>,
        iconPackArrayNames: List<String>,
    ): CompiledResources {
        val globalStrings = ArrayList<String>()
        val globalMap = LinkedHashMap<String, Int>()
        fun internGlobal(s: String): Int =
            globalMap.getOrPut(s) {
                globalStrings.add(s)
                globalStrings.size - 1
            }

        val typeStrings = listOf("drawable", "xml", "string", "array")

        val keyStrings = ArrayList<String>()
        val keyMap = LinkedHashMap<String, Int>()
        fun internKey(s: String): Int =
            keyMap.getOrPut(s) {
                keyStrings.add(s)
                keyStrings.size - 1
            }

        for (d in drawables) {
            internKey(d.name)
            internGlobal(d.filePathOrValue)
        }
        for (x in xmlFiles) {
            internKey(x.name)
            internGlobal(x.filePathOrValue)
        }
        internKey("app_name")
        internGlobal(appName)

        internKey("icon_pack")
        for (item in iconPackArrayNames) {
            internGlobal(item)
        }

        val globalPoolBytes = BinaryXmlWriter.encodeStringPoolUtf16(globalStrings)
        val typePoolBytes = BinaryXmlWriter.encodeStringPoolUtf16(typeStrings)
        val keyPoolBytes = BinaryXmlWriter.encodeStringPoolUtf16(keyStrings)

        val drawableChunks = buildSimpleTypeChunks(
            typeId = 1,
            entries = drawables.map { internKey(it.name) to internGlobal(it.filePathOrValue) },
        )
        val xmlChunks = buildSimpleTypeChunks(
            typeId = 2,
            entries = xmlFiles.map { internKey(it.name) to internGlobal(it.filePathOrValue) },
        )
        val stringChunks = buildSimpleTypeChunks(
            typeId = 3,
            entries = listOf(internKey("app_name") to internGlobal(appName)),
        )
        val arrayChunks = buildStringArrayTypeChunks(
            typeId = 4,
            keyIndex = internKey("icon_pack"),
            itemGlobalIndices = iconPackArrayNames.map { internGlobal(it) },
        )

        val packageHeaderSize = 288
        val typeStringsOffset = packageHeaderSize
        val keyStringsOffset = typeStringsOffset + typePoolBytes.size
        val packageTotalSize =
            packageHeaderSize +
                typePoolBytes.size +
                keyPoolBytes.size +
                drawableChunks.size +
                xmlChunks.size +
                stringChunks.size +
                arrayChunks.size

        val pkgBuf = ByteBuffer.allocate(packageTotalSize).order(ByteOrder.LITTLE_ENDIAN)
        pkgBuf.putShort(RES_TABLE_PACKAGE_TYPE)
        pkgBuf.putShort(packageHeaderSize.toShort())
        pkgBuf.putInt(packageTotalSize)
        pkgBuf.putInt(0x0000007f) // package id
        // 128 UTF-16 chars (256 bytes) for package name
        val nameChars = CharArray(128)
        for (i in 0 until minOf(packageName.length, 127)) {
            nameChars[i] = packageName[i]
        }
        for (c in nameChars) {
            pkgBuf.putShort(c.code.toShort())
        }
        pkgBuf.putInt(typeStringsOffset)
        pkgBuf.putInt(typeStrings.size)
        pkgBuf.putInt(keyStringsOffset)
        pkgBuf.putInt(keyStrings.size)
        pkgBuf.putInt(0) // typeIdOffset

        pkgBuf.put(typePoolBytes)
        pkgBuf.put(keyPoolBytes)
        pkgBuf.put(drawableChunks)
        pkgBuf.put(xmlChunks)
        pkgBuf.put(stringChunks)
        pkgBuf.put(arrayChunks)

        val pkgBytes = pkgBuf.array()
        val tableHeaderSize = 12
        val totalTableSize = tableHeaderSize + globalPoolBytes.size + pkgBytes.size
        val tableBuf = ByteBuffer.allocate(totalTableSize).order(ByteOrder.LITTLE_ENDIAN)
        tableBuf.putShort(RES_TABLE_TYPE)
        tableBuf.putShort(tableHeaderSize.toShort())
        tableBuf.putInt(totalTableSize)
        tableBuf.putInt(1) // packageCount
        tableBuf.put(globalPoolBytes)
        tableBuf.put(pkgBytes)

        val appfilterIdx = xmlFiles.indexOfFirst { it.name == "appfilter" }.coerceAtLeast(0)
        val drawableIdx = xmlFiles.indexOfFirst { it.name == "drawable" }.coerceAtLeast(0)

        return CompiledResources(
            arscBytes = tableBuf.array(),
            appIconResId = 0x7f010000,
            appNameResId = 0x7f030000,
            appfilterResId = 0x7f020000 + appfilterIdx,
            drawableXmlResId = 0x7f020000 + drawableIdx,
        )
    }

    private fun buildSimpleTypeChunks(
        typeId: Int,
        entries: List<Pair<Int, Int>>,
    ): ByteArray {
        val entryCount = entries.size
        val specSize = 16 + 4 * entryCount
        val specBuf = ByteBuffer.allocate(specSize).order(ByteOrder.LITTLE_ENDIAN)
        specBuf.putShort(RES_TABLE_TYPE_SPEC_TYPE)
        specBuf.putShort(16)
        specBuf.putInt(specSize)
        specBuf.put(typeId.toByte())
        specBuf.put(0)
        specBuf.putShort(0)
        specBuf.putInt(entryCount)
        repeat(entryCount) { specBuf.putInt(0) }

        val typeHeaderSize = 20 + CONFIG_SIZE // 84
        val entriesStart = typeHeaderSize + 4 * entryCount
        val entryBytesPerItem = 16 // 8 (ResTable_entry) + 8 (Res_value)
        val typeSize = entriesStart + entryBytesPerItem * entryCount

        val typeBuf = ByteBuffer.allocate(typeSize).order(ByteOrder.LITTLE_ENDIAN)
        typeBuf.putShort(RES_TABLE_TYPE_TYPE)
        typeBuf.putShort(typeHeaderSize.toShort())
        typeBuf.putInt(typeSize)
        typeBuf.put(typeId.toByte())
        typeBuf.put(0) // flags
        typeBuf.putShort(0) // reserved
        typeBuf.putInt(entryCount)
        typeBuf.putInt(entriesStart)

        // ResTable_config (64 bytes, only size=64 set)
        typeBuf.putInt(CONFIG_SIZE)
        repeat(CONFIG_SIZE - 4) { typeBuf.put(0) }

        // Entry offset table
        for (i in 0 until entryCount) {
            typeBuf.putInt(i * entryBytesPerItem)
        }

        // Entries
        for ((keyIndex, globalStrIndex) in entries) {
            // ResTable_entry
            typeBuf.putShort(8) // size
            typeBuf.putShort(0) // flags
            typeBuf.putInt(keyIndex)
            // Res_value
            typeBuf.putShort(8) // size
            typeBuf.put(0) // res0
            typeBuf.put(TYPE_STRING)
            typeBuf.putInt(globalStrIndex)
        }

        val out = ByteArrayOutputStream()
        out.write(specBuf.array())
        out.write(typeBuf.array())
        return out.toByteArray()
    }

    private fun buildStringArrayTypeChunks(
        typeId: Int,
        keyIndex: Int,
        itemGlobalIndices: List<Int>,
    ): ByteArray {
        val entryCount = 1
        val specSize = 16 + 4
        val specBuf = ByteBuffer.allocate(specSize).order(ByteOrder.LITTLE_ENDIAN)
        specBuf.putShort(RES_TABLE_TYPE_SPEC_TYPE)
        specBuf.putShort(16)
        specBuf.putInt(specSize)
        specBuf.put(typeId.toByte())
        specBuf.put(0)
        specBuf.putShort(0)
        specBuf.putInt(entryCount)
        specBuf.putInt(0)

        val typeHeaderSize = 20 + CONFIG_SIZE // 84
        val entriesStart = typeHeaderSize + 4
        val mapEntryHeaderSize = 16 // ResTable_map_entry
        val mapItemSize = 12 // 4 (name) + 8 (Res_value)
        val entryPayloadSize = if (itemGlobalIndices.isEmpty()) 0 else mapEntryHeaderSize + mapItemSize * itemGlobalIndices.size
        val typeSize = entriesStart + entryPayloadSize

        val typeBuf = ByteBuffer.allocate(typeSize).order(ByteOrder.LITTLE_ENDIAN)
        typeBuf.putShort(RES_TABLE_TYPE_TYPE)
        typeBuf.putShort(typeHeaderSize.toShort())
        typeBuf.putInt(typeSize)
        typeBuf.put(typeId.toByte())
        typeBuf.put(0)
        typeBuf.putShort(0)
        typeBuf.putInt(entryCount)
        typeBuf.putInt(entriesStart)

        typeBuf.putInt(CONFIG_SIZE)
        repeat(CONFIG_SIZE - 4) { typeBuf.put(0) }

        typeBuf.putInt(if (itemGlobalIndices.isEmpty()) NO_ENTRY else 0)

        if (itemGlobalIndices.isNotEmpty()) {
            // ResTable_map_entry
            typeBuf.putShort(16) // size
            typeBuf.putShort(FLAG_COMPLEX)
            typeBuf.putInt(keyIndex)
            typeBuf.putInt(0) // parent
            typeBuf.putInt(itemGlobalIndices.size) // count

            for (i in itemGlobalIndices.indices) {
                // ResTable_map: internal array item id (0x02000000 | i)
                typeBuf.putInt(0x02000000 or i)
                typeBuf.putShort(8)
                typeBuf.put(0)
                typeBuf.put(TYPE_STRING)
                typeBuf.putInt(itemGlobalIndices[i])
            }
        }

        val out = ByteArrayOutputStream()
        out.write(specBuf.array())
        out.write(typeBuf.array())
        return out.toByteArray()
    }
}
