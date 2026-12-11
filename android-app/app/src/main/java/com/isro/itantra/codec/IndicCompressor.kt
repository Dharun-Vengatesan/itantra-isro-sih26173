package com.isro.itantra.codec

import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.text.Normalizer
import java.util.zip.Deflater
import java.util.zip.Inflater

data class LanguageSpec(
    val langId: Int,
    val code: String,
    val name: String,
    val unicodeBase: Int,
    val bundledDefault: Boolean
)

object LanguageRegistry {
    val ALL: List<LanguageSpec> = listOf(
        LanguageSpec(0x00, "en", "English", 0x0000, true),
        LanguageSpec(0x01, "hi", "Hindi", 0x0900, true),
        LanguageSpec(0x02, "ta", "Tamil", 0x0B80, true),
        LanguageSpec(0x03, "te", "Telugu", 0x0C00, false),
        LanguageSpec(0x04, "bn", "Bengali", 0x0980, false),
        LanguageSpec(0x05, "mr", "Marathi", 0x0900, false),
        LanguageSpec(0x06, "gu", "Gujarati", 0x0A80, false),
        LanguageSpec(0x07, "kn", "Kannada", 0x0C80, false),
        LanguageSpec(0x08, "ml", "Malayalam", 0x0D00, false),
        LanguageSpec(0x09, "or", "Odia", 0x0B00, false),
        LanguageSpec(0x0A, "pa", "Punjabi", 0x0A00, false)
    )

    private val byId = ALL.associateBy { it.langId }
    private val byCode = ALL.associateBy { it.code }

    fun fromId(langId: Int): LanguageSpec =
        byId[langId] ?: throw IllegalArgumentException("Unsupported langId: 0x${langId.toString(16)}")

    fun fromCode(code: String): LanguageSpec =
        byCode[code] ?: throw IllegalArgumentException("Unsupported language code: $code")
}

enum class CodecMode(val id: Int) {
    RAW_UTF8(0x00),
    INDIC_BLOCK(0x01),
    INDIC_DEFLATE(0x02),
    EMERGENCY_ID(0x03);

    companion object {
        fun fromId(id: Int): CodecMode =
            entries.firstOrNull { it.id == id }
                ?: throw IllegalArgumentException("Unsupported CodecMode: $id")
    }
}

/**
 * Custom Indic UTF-8 entropy/block packer wire-compatible with python-harness/codec.py.
 * Maps 3-byte Indic UTF-8 codepoints within [unicodeBase .. unicodeBase + 0x7F] to 1 byte.
 */
object IndicCompressor {
    private const val ESCAPE_BYTE = 0x7F

    fun crc16Ccitt(data: ByteArray, init: Int = 0xFFFF): Int {
        var crc = init and 0xFFFF
        for (b in data) {
            crc = crc xor ((b.toInt() and 0xFF) shl 8)
            repeat(8) {
                crc = if ((crc and 0x8000) != 0) {
                    ((crc shl 1) xor 0x1021) and 0xFFFF
                } else {
                    (crc shl 1) and 0xFFFF
                }
            }
        }
        return crc
    }

    fun encodeIndicBlock(text: String, langId: Int): ByteArray {
        val spec = LanguageRegistry.fromId(langId)
        val normalized = Normalizer.normalize(text, Normalizer.Form.NFC)
        val base = spec.unicodeBase
        val out = ByteArrayOutputStream(normalized.length)

        var idx = 0
        while (idx < normalized.length) {
            val cp = normalized.codePointAt(idx)
            val charCount = Character.charCount(cp)
            if (cp in 0x00..0x7E) {
                out.write(cp)
            } else if (base != 0 && cp in base..(base + 0x7F)) {
                out.write(0x80 or (cp - base))
            } else {
                val utf8 = normalized.substring(idx, idx + charCount).toByteArray(StandardCharsets.UTF_8)
                out.write(ESCAPE_BYTE)
                out.write(utf8.size)
                out.write(utf8)
            }
            idx += charCount
        }
        return out.toByteArray()
    }

    fun decodeIndicBlock(data: ByteArray, langId: Int): String {
        val spec = LanguageRegistry.fromId(langId)
        val base = spec.unicodeBase
        val sb = StringBuilder()

        var i = 0
        val n = data.size
        while (i < n) {
            val b = data[i].toInt() and 0xFF
            if (b == ESCAPE_BYTE) {
                require(i + 1 < n) { "Truncated escape length in Indic block stream" }
                val utf8Len = data[i + 1].toInt() and 0xFF
                val end = i + 2 + utf8Len
                require(end <= n) { "Truncated escape UTF-8 sequence in Indic block stream" }
                sb.append(String(data, i + 2, utf8Len, StandardCharsets.UTF_8))
                i = end
            } else if ((b and 0x80) != 0) {
                require(base != 0) { "High-bit Indic byte encountered for ASCII-only language" }
                sb.appendCodePoint(base + (b and 0x7F))
                i += 1
            } else {
                sb.appendCodePoint(b)
                i += 1
            }
        }
        return sb.toString()
    }

    private fun rawDeflate(input: ByteArray): ByteArray {
        val deflater = Deflater(Deflater.BEST_COMPRESSION, true)
        deflater.setInput(input)
        deflater.finish()
        val out = ByteArrayOutputStream(input.size)
        val buf = ByteArray(256)
        while (!deflater.finished()) {
            val count = deflater.deflate(buf)
            if (count > 0) out.write(buf, 0, count)
        }
        deflater.end()
        return out.toByteArray()
    }

    private fun rawInflate(input: ByteArray): ByteArray {
        val inflater = Inflater(true)
        inflater.setInput(input)
        val out = ByteArrayOutputStream(input.size * 2)
        val buf = ByteArray(256)
        while (!inflater.finished()) {
            val count = inflater.inflate(buf)
            if (count > 0) {
                out.write(buf, 0, count)
            } else if (inflater.needsInput()) {
                break
            }
        }
        inflater.end()
        return out.toByteArray()
    }

    fun compress(text: String, langId: Int): ByteArray {
        val normalized = Normalizer.normalize(text, Normalizer.Form.NFC)
        val rawUtf8 = normalized.toByteArray(StandardCharsets.UTF_8)
        val block = encodeIndicBlock(normalized, langId)
        val deflated = rawDeflate(block)

        val candidates = listOf(
            CodecMode.RAW_UTF8 to rawUtf8,
            CodecMode.INDIC_BLOCK to block,
            CodecMode.INDIC_DEFLATE to deflated
        )
        val best = candidates.minBy { it.second.size }
        return byteArrayOf(best.first.id.toByte()) + best.second
    }

    fun decompress(payload: ByteArray, langId: Int): String {
        require(payload.isNotEmpty()) { "Empty compressed payload" }
        val mode = CodecMode.fromId(payload[0].toInt() and 0xFF)
        val body = payload.copyOfRange(1, payload.size)
        return when (mode) {
            CodecMode.RAW_UTF8 -> String(body, StandardCharsets.UTF_8)
            CodecMode.INDIC_BLOCK -> decodeIndicBlock(body, langId)
            CodecMode.INDIC_DEFLATE -> decodeIndicBlock(rawInflate(body), langId)
            CodecMode.EMERGENCY_ID -> {
                require(body.size == 2) { "Emergency payload must be 2 bytes" }
                val id = ((body[0].toInt() and 0xFF) shl 8) or (body[1].toInt() and 0xFF)
                EmergencyPhrasebook.decode(id, langId)
            }
        }
    }
}
