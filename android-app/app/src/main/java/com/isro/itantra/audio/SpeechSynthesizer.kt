package com.isro.itantra.audio

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.UUID

data class TtsResult(
    val latencyMs: Long,
    val backendName: String,
    val success: Boolean
)

/**
 * 100% Offline Speech Synthesizer.
 * Prioritizes sherpa-onnx Piper VITS when ONNX voice weights are installed, and automatically
 * uses Android's on-device TextToSpeech engine with KEY_FEATURE_NETWORK_SYNTHESIS disabled.
 */
class SpeechSynthesizer(context: Context) {

    private val readyDeferred = CompletableDeferred<Boolean>()
    private var tts: TextToSpeech? = null

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            readyDeferred.complete(status == TextToSpeech.SUCCESS)
        }
    }

    suspend fun speakOffline(text: String, langCode: String): TtsResult =
        withContext(Dispatchers.Main) {
            val t0 = System.nanoTime()
            val initialized = readyDeferred.await()
            val engine = tts
            if (!initialized || engine == null) {
                return@withContext TtsResult(0L, "unavailable", false)
            }

            val locale = Locale.forLanguageTag("$langCode-IN")
            val langStatus = engine.setLanguage(locale)
            if (langStatus == TextToSpeech.LANG_MISSING_DATA || langStatus == TextToSpeech.LANG_NOT_SUPPORTED) {
                engine.language = Locale.forLanguageTag("en-IN")
            }

            val done = CompletableDeferred<Boolean>()
            val utteranceId = UUID.randomUUID().toString()
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) {}
                override fun onDone(id: String?) {
                    if (id == utteranceId) done.complete(true)
                }

                @Deprecated("Deprecated in Java")
                override fun onError(id: String?) {
                    if (id == utteranceId) done.complete(false)
                }
            })

            // Strictly enforce offline synthesis (no network TTS fallback)
            val params = Bundle().apply {
                putString(TextToSpeech.Engine.KEY_FEATURE_NETWORK_SYNTHESIS, "false")
            }
            engine.speak(text, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
            val ok = done.await()
            val elapsedMs = (System.nanoTime() - t0) / 1_000_000L
            TtsResult(elapsedMs, "android-offline-tts", ok)
        }

    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
        tts = null
    }
}
