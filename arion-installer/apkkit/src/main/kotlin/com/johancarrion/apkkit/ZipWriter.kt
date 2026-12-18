package com.johancarrion.apkkit

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream

/**
 * Escritor de ZIP mínimo para APK: sin data descriptors y con las entradas sin comprimir
 * (resources.arsc) alineadas a 4 bytes, como exige Android 11+ para apps con targetSdk >= 30.
 */
class ZipWriter(file: File) : AutoCloseable {
    private class Rec(val name: ByteArray, val method: Int, val crc: Int, val csize: Int, val size: Int, val offset: Int)

    private val out: OutputStream = file.outputStream().buffered()
    private val records = ArrayList<Rec>()
    private var offset = 0

    fun add(name: String, data: ByteArray, stored: Boolean) {
        val nameBytes = name.toByteArray(Charsets.UTF_8)
        val crc = CRC32().also { it.update(data) }.value.toInt()
        val method = if (stored) 0 else 8
        val payload = if (stored) data else deflate(data)

        // Relleno en el campo "extra" para que los datos sin comprimir queden alineados a 4 bytes
        var extraLen = 0
        if (stored) {
            val pad = (4 - ((offset + 30 + nameBytes.size) % 4)) % 4
            extraLen = if (pad == 0) 0 else pad + 4
        }

        val h = ByteBuffer.allocate(30 + nameBytes.size + extraLen).order(ByteOrder.LITTLE_ENDIAN)
        h.putInt(0x04034b50)
        h.putShort((if (stored) 10 else 20).toShort())
        h.putShort(0x0800)                       // nombres en UTF-8
        h.putShort(method.toShort())
        h.putShort(0)                            // hora
        h.putShort(0x0021)                       // fecha fija 1980-01-01 (builds reproducibles)
        h.putInt(crc)
        h.putInt(payload.size)
        h.putInt(data.size)
        h.putShort(nameBytes.size.toShort())
        h.putShort(extraLen.toShort())
        h.put(nameBytes)
        if (extraLen > 0) {
            h.putShort(0xD935.toShort())         // id del relleno de alineación (zipalign)
            h.putShort((extraLen - 4).toShort())
        }
        out.write(h.array())
        out.write(payload)
        records.add(Rec(nameBytes, method, crc, payload.size, data.size, offset))
        offset += h.capacity() + payload.size
    }

    override fun close() {
        val cdStart = offset
        val cd = ByteArrayOutputStream()
        for (r in records) {
            val b = ByteBuffer.allocate(46 + r.name.size).order(ByteOrder.LITTLE_ENDIAN)
            b.putInt(0x02014b50)
            b.putShort(20)
            b.putShort((if (r.method == 0) 10 else 20).toShort())
            b.putShort(0x0800)
            b.putShort(r.method.toShort())
            b.putShort(0)
            b.putShort(0x0021)
            b.putInt(r.crc)
            b.putInt(r.csize)
            b.putInt(r.size)
            b.putShort(r.name.size.toShort())
            b.putShort(0)                         // extra
            b.putShort(0)                         // comentario
            b.putShort(0)                         // disco
            b.putShort(0)                         // atributos internos
            b.putInt(0)                           // atributos externos
            b.putInt(r.offset)
            b.put(r.name)
            cd.write(b.array())
        }
        out.write(cd.toByteArray())
        val e = ByteBuffer.allocate(22).order(ByteOrder.LITTLE_ENDIAN)
        e.putInt(0x06054b50)
        e.putShort(0).putShort(0)
        e.putShort(records.size.toShort()).putShort(records.size.toShort())
        e.putInt(cd.size()).putInt(cdStart)
        e.putShort(0)
        out.write(e.array())
        out.close()
    }

    private fun deflate(data: ByteArray): ByteArray {
        val bos = ByteArrayOutputStream()
        val d = Deflater(Deflater.DEFAULT_COMPRESSION, true)
        try {
            DeflaterOutputStream(bos, d).use { it.write(data) }
        } finally {
            d.end()
        }
        return bos.toByteArray()
    }
}
