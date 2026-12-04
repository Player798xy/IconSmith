package com.iconsmith.studio.apk

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Writes compiled Android Binary XML (`ResXMLTree`) payloads such as
 * `AndroidManifest.xml`, `res/xml/appfilter.xml`, and `res/xml/drawable.xml`.
 */
object BinaryXmlWriter {

    private const val RES_STRING_POOL_TYPE: Short = 0x0001
    private const val RES_XML_TYPE: Short = 0x0003
    private const val RES_XML_START_NAMESPACE_TYPE: Short = 0x0100
    private const val RES_XML_END_NAMESPACE_TYPE: Short = 0x0101
    private const val RES_XML_START_ELEMENT_TYPE: Short = 0x0102
    private const val RES_XML_END_ELEMENT_TYPE: Short = 0x0103
    private const val RES_XML_RESOURCE_MAP_TYPE: Short = 0x0180

    const val TYPE_REFERENCE: Byte = 0x01
    const val TYPE_STRING: Byte = 0x03
    const val TYPE_INT_DEC: Byte = 0x10
    private const val TYPE_INT_BOOLEAN: Byte = 0x12

    data class XmlAttribute(
        val namespace: String?,
        val name: String,
        val value: Value,
        val androidResId: Int? = null,
    ) {
        sealed class Value {
            data class Str(val text: String) : Value()
            data class Ref(val resId: Int) : Value()
            data class IntDec(val number: Int) : Value()
            data class Bool(val flag: Boolean) : Value()
        }
    }

    data class XmlNode(
        val name: String,
        val attributes: List<XmlAttribute> = emptyList(),
        val children: List<XmlNode> = emptyList(),
    )

    fun compile(
        root: XmlNode,
        namespaces: List<Pair<String, String>> = emptyList(),
    ): ByteArray {
        val resourceMappedNames = LinkedHashMap<String, Int>()
        collectMappedAttributes(root, resourceMappedNames)

        val stringIndices = LinkedHashMap<String, Int>()
        val strings = ArrayList<String>()

        fun intern(s: String): Int =
            stringIndices.getOrPut(s) {
                strings.add(s)
                strings.size - 1
            }

        // Mapped attribute names MUST occupy indices 0 until resourceMappedNames.size
        // to align 1:1 with RES_XML_RESOURCE_MAP_TYPE.
        val resIds = IntArray(resourceMappedNames.size)
        var idx = 0
        for ((attrName, resId) in resourceMappedNames) {
            intern(attrName)
            resIds[idx++] = resId
        }

        for ((prefix, uri) in namespaces) {
            intern(prefix)
            intern(uri)
        }
        collectStrings(root, ::intern)

        val stringPoolChunk = encodeStringPoolUtf16(strings)
        val resourceMapChunk = if (resIds.isNotEmpty()) encodeResourceMap(resIds) else ByteArray(0)

        val body = ByteArrayOutputStream()
        for ((prefix, uri) in namespaces) {
            body.write(encodeNamespace(RES_XML_START_NAMESPACE_TYPE, intern(prefix), intern(uri)))
        }
        writeNode(root, body, ::intern)
        for ((prefix, uri) in namespaces.asReversed()) {
            body.write(encodeNamespace(RES_XML_END_NAMESPACE_TYPE, intern(prefix), intern(uri)))
        }

        val bodyBytes = body.toByteArray()
        val totalSize = 8 + stringPoolChunk.size + resourceMapChunk.size + bodyBytes.size
        val out = ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN)
        out.putShort(RES_XML_TYPE)
        out.putShort(8)
        out.putInt(totalSize)
        out.put(stringPoolChunk)
        out.put(resourceMapChunk)
        out.put(bodyBytes)
        return out.array()
    }

    private fun collectMappedAttributes(node: XmlNode, out: LinkedHashMap<String, Int>) {
        for (attr in node.attributes.sortedWith(compareBy({ it.androidResId == null }, { it.androidResId ?: Int.MAX_VALUE }))) {
            if (attr.androidResId != null) {
                out.putIfAbsent(attr.name, attr.androidResId)
            }
        }
        for (child in node.children) {
            collectMappedAttributes(child, out)
        }
    }

    private fun collectStrings(node: XmlNode, intern: (String) -> Int) {
        intern(node.name)
        for (attr in node.attributes.sortedWith(compareBy({ it.androidResId == null }, { it.androidResId ?: Int.MAX_VALUE }))) {
            if (attr.namespace != null) intern(attr.namespace)
            intern(attr.name)
            if (attr.value is XmlAttribute.Value.Str) {
                intern(attr.value.text)
            }
        }
        for (child in node.children) {
            collectStrings(child, intern)
        }
    }

    private fun writeNode(
        node: XmlNode,
        out: ByteArrayOutputStream,
        intern: (String) -> Int,
    ) {
        val attrCount = node.attributes.size
        val startSize = 36 + 20 * attrCount
        val startBuf = ByteBuffer.allocate(startSize).order(ByteOrder.LITTLE_ENDIAN)
        startBuf.putShort(RES_XML_START_ELEMENT_TYPE)
        startBuf.putShort(16)
        startBuf.putInt(startSize)
        startBuf.putInt(0) // lineNumber
        startBuf.putInt(-1) // comment
        startBuf.putInt(-1) // ns
        startBuf.putInt(intern(node.name))
        startBuf.putShort(20) // attributeStart
        startBuf.putShort(20) // attributeSize
        startBuf.putShort(attrCount.toShort())
        startBuf.putShort(0) // idIndex
        startBuf.putShort(0) // classIndex
        startBuf.putShort(0) // styleIndex

        for (attr in node.attributes.sortedWith(compareBy({ it.androidResId == null }, { it.androidResId ?: Int.MAX_VALUE }))) {
            startBuf.putInt(if (attr.namespace != null) intern(attr.namespace) else -1)
            startBuf.putInt(intern(attr.name))
            when (val v = attr.value) {
                is XmlAttribute.Value.Str -> {
                    val strIdx = intern(v.text)
                    startBuf.putInt(strIdx) // rawValue
                    startBuf.putShort(8)
                    startBuf.put(0)
                    startBuf.put(TYPE_STRING)
                    startBuf.putInt(strIdx)
                }
                is XmlAttribute.Value.Ref -> {
                    startBuf.putInt(-1)
                    startBuf.putShort(8)
                    startBuf.put(0)
                    startBuf.put(TYPE_REFERENCE)
                    startBuf.putInt(v.resId)
                }
                is XmlAttribute.Value.IntDec -> {
                    startBuf.putInt(-1)
                    startBuf.putShort(8)
                    startBuf.put(0)
                    startBuf.put(TYPE_INT_DEC)
                    startBuf.putInt(v.number)
                }
                is XmlAttribute.Value.Bool -> {
                    startBuf.putInt(-1)
                    startBuf.putShort(8)
                    startBuf.put(0)
                    startBuf.put(TYPE_INT_BOOLEAN)
                    startBuf.putInt(if (v.flag) -1 else 0)
                }
            }
        }
        out.write(startBuf.array())

        for (child in node.children) {
            writeNode(child, out, intern)
        }

        val endBuf = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
        endBuf.putShort(RES_XML_END_ELEMENT_TYPE)
        endBuf.putShort(16)
        endBuf.putInt(24)
        endBuf.putInt(0) // lineNumber
        endBuf.putInt(-1) // comment
        endBuf.putInt(-1) // ns
        endBuf.putInt(intern(node.name))
        out.write(endBuf.array())
    }

    private fun encodeNamespace(chunkType: Short, prefixIdx: Int, uriIdx: Int): ByteArray {
        val buf = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(chunkType)
        buf.putShort(16)
        buf.putInt(24)
        buf.putInt(0) // lineNumber
        buf.putInt(-1) // comment
        buf.putInt(prefixIdx)
        buf.putInt(uriIdx)
        return buf.array()
    }

    private fun encodeResourceMap(resIds: IntArray): ByteArray {
        val size = 8 + 4 * resIds.size
        val buf = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(RES_XML_RESOURCE_MAP_TYPE)
        buf.putShort(8)
        buf.putInt(size)
        for (id in resIds) {
            buf.putInt(id)
        }
        return buf.array()
    }

    internal fun encodeStringPoolUtf16(strings: List<String>): ByteArray {
        val offsets = IntArray(strings.size)
        val dataOut = ByteArrayOutputStream()
        for (i in strings.indices) {
            offsets[i] = dataOut.size()
            val s = strings[i]
            val len = s.length
            if (len >= 0x8000) {
                val hi = 0x8000 or (len ushr 16)
                val lo = len and 0xFFFF
                writeShortLE(dataOut, hi)
                writeShortLE(dataOut, lo)
            } else {
                writeShortLE(dataOut, len)
            }
            for (c in s) {
                writeShortLE(dataOut, c.code)
            }
            writeShortLE(dataOut, 0) // null terminator
        }
        while (dataOut.size() % 4 != 0) {
            dataOut.write(0)
        }

        val strData = dataOut.toByteArray()
        val headerSize = 28
        val stringsStart = headerSize + 4 * strings.size
        val totalSize = stringsStart + strData.size

        val buf = ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(RES_STRING_POOL_TYPE)
        buf.putShort(headerSize.toShort())
        buf.putInt(totalSize)
        buf.putInt(strings.size)
        buf.putInt(0) // styleCount
        buf.putInt(0) // flags = UTF-16
        buf.putInt(stringsStart)
        buf.putInt(0) // stylesStart
        for (off in offsets) {
            buf.putInt(off)
        }
        buf.put(strData)
        return buf.array()
    }

    private fun writeShortLE(out: ByteArrayOutputStream, value: Int) {
        out.write(value and 0xFF)
        out.write((value ushr 8) and 0xFF)
    }
}
