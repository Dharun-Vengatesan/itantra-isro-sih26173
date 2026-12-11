package com.isro.itantra.transport

import com.isro.itantra.codec.EmergencyPhrasebook
import com.isro.itantra.codec.IndicCompressor
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream

enum class FrameType(val code: Int) {
    DATA(1),
    ACK(2),
    NACK(3),
    EMERGENCY(4),
    PING(5);

    companion object {
        fun fromCode(code: Int): FrameType =
            entries.firstOrNull { it.code == code }
                ?: throw IllegalArgumentException("Unknown FrameType code: $code")
    }
}

data class Frame(
    val frameType: FrameType,
    val seq: Int,
    val langId: Int,
    val payload: ByteArray,
    val flags: Int = 0,
    val version: Int = PROTOCOL_VERSION
) {
    fun serialize(): ByteArray {
        require(seq in 0..255) { "seq out of range: $seq" }
        require(langId in 0..255) { "langId out of range: $langId" }
        require(payload.size <= 65535) { "Payload exceeds 65535 bytes" }

        val meta = ((version and 0x03) shl 6) or ((frameType.code and 0x07) shl 3) or (flags and 0x07)
        val out = ByteArrayOutputStream(HEADER_SIZE + payload.size + CRC_SIZE)
        out.write(MAGIC[0].toInt())
        out.write(MAGIC[1].toInt())
        out.write(meta)
        out.write(seq)
        out.write(langId)
        out.write((payload.size shr 8) and 0xFF)
        out.write(payload.size and 0xFF)
        out.write(payload)

        val body = out.toByteArray()
        val crc = IndicCompressor.crc16Ccitt(body)
        out.write((crc shr 8) and 0xFF)
        out.write(crc and 0xFF)
        return out.toByteArray()
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Frame) return false
        return frameType == other.frameType &&
            seq == other.seq &&
            langId == other.langId &&
            flags == other.flags &&
            version == other.version &&
            payload.contentEquals(other.payload)
    }

    override fun hashCode(): Int {
        var result = frameType.hashCode()
        result = 31 * result + seq
        result = 31 * result + langId
        result = 31 * result + payload.contentHashCode()
        return result
    }

    companion object {
        val MAGIC = byteArrayOf(0x49, 0x54) // "IT"
        const val PROTOCOL_VERSION = 1
        const val HEADER_SIZE = 7
        const val CRC_SIZE = 2
        const val FRAME_OVERHEAD = HEADER_SIZE + CRC_SIZE

        fun deserialize(raw: ByteArray): Frame {
            require(raw.size >= FRAME_OVERHEAD) { "Frame too short (${raw.size} bytes)" }
            require(raw[0] == MAGIC[0] && raw[1] == MAGIC[1]) { "Invalid magic header" }

            val meta = raw[2].toInt() and 0xFF
            val seq = raw[3].toInt() and 0xFF
            val langId = raw[4].toInt() and 0xFF
            val payloadLen = ((raw[5].toInt() and 0xFF) shl 8) or (raw[6].toInt() and 0xFF)
            val expectedTotal = HEADER_SIZE + payloadLen + CRC_SIZE
            require(raw.size == expectedTotal) {
                "Frame length mismatch: expected $expectedTotal, got ${raw.size}"
            }

            val payload = raw.copyOfRange(HEADER_SIZE, HEADER_SIZE + payloadLen)
            val recvCrc = ((raw[HEADER_SIZE + payloadLen].toInt() and 0xFF) shl 8) or
                (raw[HEADER_SIZE + payloadLen + 1].toInt() and 0xFF)
            val calcCrc = IndicCompressor.crc16Ccitt(raw.copyOfRange(0, HEADER_SIZE + payloadLen))
            require(recvCrc == calcCrc) {
                "CRC-16 mismatch: expected 0x${calcCrc.toString(16)}, got 0x${recvCrc.toString(16)}"
            }

            val version = (meta shr 6) and 0x03
            val frameType = FrameType.fromCode((meta shr 3) and 0x07)
            val flags = meta and 0x07
            return Frame(frameType, seq, langId, payload, flags, version)
        }
    }
}

data class ArqSendReport(
    val delivered: Boolean,
    val wireBytes: Int,
    val compressedPayloadBytes: Int,
    val attempts: Int,
    val nacksReceived: Int,
    val linkLatencyMs: Long
)

data class ArqReceiveEvent(
    val frame: Frame,
    val decodedText: String,
    val isDuplicate: Boolean,
    val isEmergency: Boolean
)

/**
 * Stop-and-Wait ARQ controller with CRC-16 validation, ACK/NACK signaling,
 * duplicate suppression, and configurable retries.
 */
class PacketFramingArq(
    private val maxRetries: Int = 6,
    private val ackTimeoutMs: Long = 1200L
) {
    private var txSeq = 0
    private var lastRxSeq: Int? = null

    @Volatile
    private var pendingAckSeq: Int? = null
    private var pendingAckSignal: CompletableDeferred<FrameType>? = null

    fun buildDataFrame(text: String, srcLangId: Int): Frame {
        val emergencyId = EmergencyPhrasebook.matchPhraseId(text)
        if (emergencyId != null) {
            return buildEmergencyFrame(emergencyId, srcLangId)
        }
        val payload = IndicCompressor.compress(text, srcLangId)
        val seq = txSeq
        txSeq = (txSeq + 1) % 256
        return Frame(FrameType.DATA, seq, srcLangId, payload)
    }

    fun buildEmergencyFrame(phraseId: Int, srcLangId: Int): Frame {
        val payload = EmergencyPhrasebook.encodeId(phraseId)
        val seq = txSeq
        txSeq = (txSeq + 1) % 256
        return Frame(FrameType.EMERGENCY, seq, srcLangId, payload)
    }

    suspend fun sendWithArq(
        transceiver: LinkTransceiver,
        frame: Frame
    ): ArqSendReport {
        val raw = frame.serialize()
        val t0 = System.nanoTime()
        var attempts = 0
        var nacks = 0
        var delivered = false

        for (attempt in 0..maxRetries) {
            attempts += 1
            val ackWait = CompletableDeferred<FrameType>()
            pendingAckSeq = frame.seq
            pendingAckSignal = ackWait

            val sentOk = transceiver.sendBytes(raw)
            if (!sentOk) break

            val reply = withTimeoutOrNull(ackTimeoutMs) { ackWait.await() }
            if (reply == FrameType.ACK) {
                delivered = true
                break
            } else if (reply == FrameType.NACK) {
                nacks += 1
            }
        }

        pendingAckSignal = null
        pendingAckSeq = null
        val elapsedMs = (System.nanoTime() - t0) / 1_000_000L
        return ArqSendReport(
            delivered = delivered,
            wireBytes = raw.size,
            compressedPayloadBytes = frame.payload.size,
            attempts = attempts,
            nacksReceived = nacks,
            linkLatencyMs = elapsedMs
        )
    }

    suspend fun handleIncomingBytes(
        raw: ByteArray,
        transceiver: LinkTransceiver,
        targetLangId: Int
    ): ArqReceiveEvent? {
        val frame = try {
            Frame.deserialize(raw)
        } catch (_: Throwable) {
            // CRC-16 failure -> transmit NACK so sender retransmits immediately
            val nack = Frame(FrameType.NACK, seq = 0, langId = 0, payload = ByteArray(0))
            transceiver.sendBytes(nack.serialize())
            return null
        }

        if (frame.frameType == FrameType.ACK || frame.frameType == FrameType.NACK) {
            if (frame.frameType == FrameType.NACK || frame.seq == pendingAckSeq) {
                pendingAckSignal?.complete(frame.frameType)
            }
            return null
        }
        if (frame.frameType == FrameType.PING) {
            return null
        }

        val isDup = lastRxSeq == frame.seq
        lastRxSeq = frame.seq

        val decodedText = when (frame.frameType) {
            FrameType.EMERGENCY -> {
                val pid = ((frame.payload[0].toInt() and 0xFF) shl 8) or (frame.payload[1].toInt() and 0xFF)
                EmergencyPhrasebook.decode(pid, targetLangId)
            }
            FrameType.DATA -> IndicCompressor.decompress(frame.payload, frame.langId)
            else -> ""
        }

        val ack = Frame(FrameType.ACK, seq = frame.seq, langId = frame.langId, payload = ByteArray(0))
        transceiver.sendBytes(ack.serialize())

        return ArqReceiveEvent(
            frame = frame,
            decodedText = decodedText,
            isDuplicate = isDup,
            isEmergency = frame.frameType == FrameType.EMERGENCY
        )
    }
}
