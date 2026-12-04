package com.bluedesign.tvremote.atv

import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream

/**
 * Tiny protobuf encoder/decoder. The Android TV Remote v2 messages are small,
 * so a hand-written codec avoids the protoc build step and extra dependencies.
 */
class ProtoWriter {
    private val out = ByteArrayOutputStream()

    fun varint(field: Int, value: Long): ProtoWriter {
        tag(field, WIRE_VARINT); writeVarint(out, value); return this
    }

    fun int(field: Int, value: Int): ProtoWriter = varint(field, value.toLong())

    fun bool(field: Int, value: Boolean): ProtoWriter = varint(field, if (value) 1 else 0)

    fun bytes(field: Int, value: ByteArray): ProtoWriter {
        tag(field, WIRE_LEN); writeVarint(out, value.size.toLong()); out.write(value); return this
    }

    fun string(field: Int, value: String): ProtoWriter = bytes(field, value.toByteArray(Charsets.UTF_8))

    fun message(field: Int, build: ProtoWriter.() -> Unit): ProtoWriter =
        bytes(field, ProtoWriter().apply(build).toByteArray())

    fun toByteArray(): ByteArray = out.toByteArray()

    private fun tag(field: Int, wire: Int) = writeVarint(out, ((field shl 3) or wire).toLong())

    companion object {
        const val WIRE_VARINT = 0
        const val WIRE_64 = 1
        const val WIRE_LEN = 2
        const val WIRE_32 = 5

        fun writeVarint(out: OutputStream, value: Long) {
            var v = value
            while (true) {
                if (v and 0x7FL.inv() == 0L) {
                    out.write(v.toInt()); return
                }
                out.write(((v and 0x7F) or 0x80).toInt())
                v = v ushr 7
            }
        }
    }
}

/** A parsed protobuf message: field number -> values (Long for numbers, ByteArray for length-delimited). */
class ProtoMessage private constructor(private val fields: Map<Int, List<Any>>) {

    fun has(field: Int): Boolean = fields.containsKey(field)

    fun long(field: Int): Long = fields[field]?.lastOrNull() as? Long ?: 0L
    fun int(field: Int): Int = long(field).toInt()
    fun bool(field: Int): Boolean = long(field) != 0L
    fun bytes(field: Int): ByteArray? = fields[field]?.lastOrNull() as? ByteArray
    fun string(field: Int): String = bytes(field)?.toString(Charsets.UTF_8) ?: ""
    fun message(field: Int): ProtoMessage? = bytes(field)?.let { parse(it) }
    fun messages(field: Int): List<ProtoMessage> =
        fields[field].orEmpty().filterIsInstance<ByteArray>().map { parse(it) }

    /** Field numbers present, handy for logging unknown messages. */
    fun fieldNumbers(): Set<Int> = fields.keys

    companion object {
        fun parse(data: ByteArray): ProtoMessage {
            val map = LinkedHashMap<Int, MutableList<Any>>()
            var pos = 0
            fun readVarint(): Long {
                var result = 0L
                var shift = 0
                while (true) {
                    if (pos >= data.size) throw ProtoException("Truncated varint")
                    val b = data[pos++].toInt() and 0xFF
                    result = result or ((b and 0x7F).toLong() shl shift)
                    if (b and 0x80 == 0) return result
                    shift += 7
                    if (shift > 63) throw ProtoException("Varint too long")
                }
            }
            while (pos < data.size) {
                val key = readVarint()
                val field = (key ushr 3).toInt()
                val value: Any = when ((key and 7).toInt()) {
                    ProtoWriter.WIRE_VARINT -> readVarint()
                    ProtoWriter.WIRE_LEN -> {
                        val len = readVarint().toInt()
                        if (len < 0 || pos + len > data.size) throw ProtoException("Bad length")
                        data.copyOfRange(pos, pos + len).also { pos += len }
                    }
                    ProtoWriter.WIRE_64 -> {
                        if (pos + 8 > data.size) throw ProtoException("Truncated fixed64")
                        var v = 0L
                        for (i in 0 until 8) v = v or ((data[pos + i].toLong() and 0xFF) shl (8 * i))
                        pos += 8; v
                    }
                    ProtoWriter.WIRE_32 -> {
                        if (pos + 4 > data.size) throw ProtoException("Truncated fixed32")
                        var v = 0L
                        for (i in 0 until 4) v = v or ((data[pos + i].toLong() and 0xFF) shl (8 * i))
                        pos += 4; v
                    }
                    else -> throw ProtoException("Unsupported wire type ${key and 7}")
                }
                map.getOrPut(field) { mutableListOf() }.add(value)
            }
            return ProtoMessage(map)
        }
    }
}

class ProtoException(message: String) : Exception(message)

/** Messages on both ports are prefixed with their length as a varint. */
object Framing {
    fun write(out: OutputStream, payload: ByteArray) {
        val buf = ByteArrayOutputStream(payload.size + 5)
        ProtoWriter.writeVarint(buf, payload.size.toLong())
        buf.write(payload)
        out.write(buf.toByteArray())
        out.flush()
    }

    fun read(input: InputStream): ByteArray {
        var len = 0
        var shift = 0
        while (true) {
            val b = input.read()
            if (b < 0) throw EOFException("Connection closed by TV")
            len = len or ((b and 0x7F) shl shift)
            if (b and 0x80 == 0) break
            shift += 7
            if (shift > 28) throw ProtoException("Bad frame length")
        }
        val data = ByteArray(len)
        var read = 0
        while (read < len) {
            val n = input.read(data, read, len - read)
            if (n < 0) throw EOFException("Connection closed by TV")
            read += n
        }
        return data
    }
}
