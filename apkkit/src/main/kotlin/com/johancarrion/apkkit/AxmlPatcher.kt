package com.johancarrion.apkkit

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Parcha el AndroidManifest binario (AXML) de la plantilla:
 *  - cambia el nombre de paquete (y todo texto que empiece por "<paquete>.", p. ej. permisos y providers de AndroidX)
 *  - cambia android:label de <application> por un texto literal.
 * Solo usa java.*, así que corre igual en la JVM (pruebas) y en Android.
 */
object AxmlPatcher {
    private const val CHUNK_XML = 0x0003
    private const val CHUNK_STRING_POOL = 0x0001
    private const val CHUNK_RESOURCE_MAP = 0x0180
    private const val CHUNK_START_TAG = 0x0102
    private const val UTF8_FLAG = 0x100
    private const val ATTR_LABEL = 0x01010001
    private const val TYPE_STRING = 0x03

    fun readStrings(manifest: ByteArray): List<String> {
        val buf = le(manifest)
        check(u16(buf, 0) == CHUNK_XML) { "No es un AndroidManifest binario" }
        return readPool(buf, u16(buf, 2))
    }

    fun patch(manifest: ByteArray, oldPackage: String, newPackage: String, label: String): ByteArray {
        val work = manifest.copyOf()
        val buf = le(work)
        check(u16(buf, 0) == CHUNK_XML) { "No es un AndroidManifest binario" }
        val poolStart = u16(buf, 2)
        val poolEnd = poolStart + buf.getInt(poolStart + 4)

        val strings = readPool(buf, poolStart).toMutableList()
        for (i in strings.indices) {
            val s = strings[i]
            strings[i] = when {
                s == oldPackage -> newPackage
                s.startsWith("$oldPackage.") -> newPackage + s.substring(oldPackage.length)
                else -> s
            }
        }
        val labelIdx = strings.size
        strings.add(label)

        // Mapa de ids de recursos (indica qué string es "android:label", etc.)
        var ids = IntArray(0)
        var pos = poolEnd
        if (pos + 8 <= work.size && u16(buf, pos) == CHUNK_RESOURCE_MAP) {
            val size = buf.getInt(pos + 4)
            ids = IntArray((size - 8) / 4) { buf.getInt(pos + 8 + it * 4) }
            pos += size
        }

        var patchedLabel = false
        while (pos + 8 <= work.size) {
            val type = u16(buf, pos)
            val size = buf.getInt(pos + 4)
            if (size <= 0) break
            if (type == CHUNK_START_TAG && strings[buf.getInt(pos + 20)] == "application") {
                val attrBase = pos + 16 + u16(buf, pos + 24)
                val attrSize = u16(buf, pos + 26)
                val attrCount = u16(buf, pos + 28)
                for (k in 0 until attrCount) {
                    val a = attrBase + k * attrSize
                    val nameIdx = buf.getInt(a + 4)
                    if (nameIdx in ids.indices && ids[nameIdx] == ATTR_LABEL) {
                        buf.putInt(a + 8, labelIdx)                 // rawValue
                        buf.put(a + 15, TYPE_STRING.toByte())       // dataType = string
                        buf.putInt(a + 16, labelIdx)                // data = índice en el pool
                        patchedLabel = true
                    }
                }
            }
            pos += size
        }
        check(patchedLabel) { "La plantilla no tiene android:label en <application>" }

        val pool = writePool(strings)
        val rest = work.copyOfRange(poolEnd, work.size)
        val total = poolStart + pool.size + rest.size
        val out = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN)
        out.putShort(CHUNK_XML.toShort()).putShort(poolStart.toShort()).putInt(total)
        out.put(pool).put(rest)
        return out.array()
    }

    // ---------- string pool ----------

    private fun readPool(buf: ByteBuffer, start: Int): List<String> {
        check(u16(buf, start) == CHUNK_STRING_POOL) { "Falta el string pool" }
        val headerSize = u16(buf, start + 2)
        val count = buf.getInt(start + 8)
        val flags = buf.getInt(start + 16)
        val stringsStart = buf.getInt(start + 20)
        val utf8 = flags and UTF8_FLAG != 0
        val out = ArrayList<String>(count)
        for (i in 0 until count) {
            var p = start + stringsStart + buf.getInt(start + headerSize + 4 * i)
            if (utf8) {
                var chars = u8(buf, p); p++
                if (chars and 0x80 != 0) { chars = ((chars and 0x7F) shl 8) or u8(buf, p); p++ }
                var len = u8(buf, p); p++
                if (len and 0x80 != 0) { len = ((len and 0x7F) shl 8) or u8(buf, p); p++ }
                val bytes = ByteArray(len) { buf.get(p + it) }
                out.add(String(bytes, Charsets.UTF_8))
            } else {
                var len = u16(buf, p); p += 2
                if (len and 0x8000 != 0) { len = ((len and 0x7FFF) shl 16) or u16(buf, p); p += 2 }
                val chars = CharArray(len) { buf.getChar(p + it * 2) }
                out.add(String(chars))
            }
        }
        return out
    }

    /** Reescribe el pool en UTF-16, sin estilos (el manifest no usa). */
    private fun writePool(strings: List<String>): ByteArray {
        val data = ByteArrayOutputStream()
        val offsets = IntArray(strings.size)
        fun w16(v: Int) { data.write(v and 0xFF); data.write((v ushr 8) and 0xFF) }
        strings.forEachIndexed { i, s ->
            offsets[i] = data.size()
            if (s.length > 0x7FFF) { w16((s.length ushr 16) or 0x8000); w16(s.length and 0xFFFF) } else w16(s.length)
            for (c in s) w16(c.code)
            w16(0)
        }
        while (data.size() % 4 != 0) data.write(0)

        val headerSize = 28
        val stringsStart = headerSize + 4 * strings.size
        val total = stringsStart + data.size()
        val out = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN)
        out.putShort(CHUNK_STRING_POOL.toShort()).putShort(headerSize.toShort()).putInt(total)
        out.putInt(strings.size).putInt(0).putInt(0 /* flags: UTF-16, sin ordenar */)
        out.putInt(stringsStart).putInt(0)
        offsets.forEach { out.putInt(it) }
        out.put(data.toByteArray())
        return out.array()
    }

    private fun le(b: ByteArray): ByteBuffer = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
    private fun u16(b: ByteBuffer, o: Int) = b.getShort(o).toInt() and 0xFFFF
    private fun u8(b: ByteBuffer, o: Int) = b.get(o).toInt() and 0xFF
}
