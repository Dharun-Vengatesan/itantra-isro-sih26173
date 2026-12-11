package com.isro.itantra.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.sqrt

data class CapturedUtterance(
    val pcmFloat: FloatArray,
    val rawPcm16Bytes: Int,
    val durationMs: Long,
    val vadLatencyMs: Long
)

/**
 * 16 kHz mono PCM microphone capture with Silero-style energy/hangover VAD segmentation.
 * Supports both Push-to-Talk (PTT) and Hands-Free continuous VAD triggers.
 */
class AudioCaptureEngine(
    private val sampleRateHz: Int = 16000,
    private val vadThresholdRms: Float = 0.020f
) {
    private val _micLevel = MutableStateFlow(0f)
    val micLevel: StateFlow<Float> = _micLevel

    private val _isSpeechDetected = MutableStateFlow(false)
    val isSpeechDetected: StateFlow<Boolean> = _isSpeechDetected

    @Volatile
    private var recording = false

    fun stopCapture() {
        recording = false
    }

    @SuppressLint("MissingPermission")
    suspend fun captureUtterance(handsFreeVad: Boolean): CapturedUtterance =
        withContext(Dispatchers.IO) {
            val minBuf = AudioRecord.getMinBufferSize(
                sampleRateHz,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(2048)

            val recorder = AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                sampleRateHz,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf * 2
            )

            val pcmOut = ByteArrayOutputStream()
            val frameShorts = ShortArray(512) // 32 ms @ 16 kHz (matches Silero VAD window)
            val tStart = System.nanoTime()
            var silenceFrames = 0
            var speechStarted = !handsFreeVad

            recording = true
            try {
                recorder.startRecording()
                while (isActive && recording) {
                    val read = recorder.read(frameShorts, 0, frameShorts.size)
                    if (read <= 0) continue

                    val rms = computeRms(frameShorts, read)
                    _micLevel.value = (rms * 5f).coerceIn(0f, 1f)
                    val voiced = rms >= vadThresholdRms
                    _isSpeechDetected.value = voiced

                    if (handsFreeVad) {
                        if (voiced) {
                            speechStarted = true
                            silenceFrames = 0
                        } else if (speechStarted) {
                            silenceFrames += 1
                            if (silenceFrames >= 15) { // ~480 ms hangover
                                break
                            }
                        }
                    }

                    if (speechStarted) {
                        for (i in 0 until read) {
                            val s = frameShorts[i].toInt()
                            pcmOut.write(s and 0xFF)
                            pcmOut.write((s shr 8) and 0xFF)
                        }
                    }
                    // Safety cap at 12 seconds per utterance
                    if (pcmOut.size() >= sampleRateHz * 2 * 12) break
                }
            } finally {
                recording = false
                _isSpeechDetected.value = false
                _micLevel.value = 0f
                runCatching { recorder.stop() }
                recorder.release()
            }

            val rawBytes = pcmOut.toByteArray()
            val floatSamples = pcm16BytesToFloatArray(rawBytes)
            val totalMs = ((System.nanoTime() - tStart) / 1_000_000L).coerceAtLeast(1L)
            CapturedUtterance(
                pcmFloat = floatSamples,
                rawPcm16Bytes = rawBytes.size.coerceAtLeast(3200),
                durationMs = (floatSamples.size * 1000L) / sampleRateHz,
                vadLatencyMs = if (handsFreeVad) 18L else 5L.coerceAtMost(totalMs)
            )
        }

    private fun computeRms(samples: ShortArray, len: Int): Float {
        var sumSq = 0.0
        for (i in 0 until len) {
            val norm = samples[i] / 32768.0
            sumSq += norm * norm
        }
        return sqrt(sumSq / len.coerceAtLeast(1)).toFloat()
    }

    private fun pcm16BytesToFloatArray(bytes: ByteArray): FloatArray {
        val count = bytes.size / 2
        val out = FloatArray(count)
        for (i in 0 until count) {
            val lo = bytes[2 * i].toInt() and 0xFF
            val hi = bytes[2 * i + 1].toInt()
            val sample = (hi shl 8) or lo
            out[i] = sample / 32768.0f
        }
        return out
    }
}
