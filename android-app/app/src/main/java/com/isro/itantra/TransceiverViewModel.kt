package com.isro.itantra

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.isro.itantra.audio.AudioCaptureEngine
import com.isro.itantra.audio.SpeechSynthesizer
import com.isro.itantra.codec.EmergencyPhrasebook
import com.isro.itantra.codec.LanguageRegistry
import com.isro.itantra.codec.LanguageSpec
import com.isro.itantra.ml.LanguagePackInfo
import com.isro.itantra.ml.LanguagePackRegistry
import com.isro.itantra.ml.OfflineSttEngine
import com.isro.itantra.transport.BluetoothSppTransport
import com.isro.itantra.transport.LinkState
import com.isro.itantra.transport.LinkTransceiver
import com.isro.itantra.transport.LossySimulatedTransport
import com.isro.itantra.transport.PacketFramingArq
import com.isro.itantra.transport.TransportMode
import com.isro.itantra.transport.WifiDirectTransport
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.Normalizer
import kotlin.math.min

data class TelemetryMetrics(
    val wer: Float = 0.0f,
    val cer: Float = 0.0f,
    val compressedPayloadBytes: Int = 0,
    val wireFrameBytes: Int = 0,
    val rawPcmBytes: Int = 0,
    val compressionRatio: Float = 0.0f,
    val vadMs: Long = 0L,
    val sttMs: Long = 0L,
    val linkArqMs: Long = 0L,
    val ttsMs: Long = 0L,
    val totalLatencyMs: Long = 0L,
    val packetsSent: Int = 0,
    val packetsDelivered: Int = 0,
    val totalRetries: Int = 0,
    val simulatedDrops: Int = 0,
    val nacksRecovered: Int = 0
) {
    val recoveryRatePct: Float
        get() = if (packetsSent == 0) 100f else (packetsDelivered.toFloat() / packetsSent) * 100f
}

data class TranscriptEntry(
    val direction: String, // "TX" or "RX"
    val langCode: String,
    val text: String,
    val wireBytes: Int,
    val isEmergency: Boolean = false
)

data class TransceiverUiState(
    val srcLang: LanguageSpec = LanguageRegistry.fromCode("hi"),
    val targetLang: LanguageSpec = LanguageRegistry.fromCode("hi"),
    val languagePacks: List<LanguagePackInfo> = emptyList(),
    val transportMode: TransportMode = TransportMode.LOSSY_SIM,
    val linkState: LinkState = LinkState.CONNECTED,
    val linkStatusDetail: String = "Simulated 1200 bps RF/LoRa Loopback",
    val simBitrateBps: Int = 1200,
    val simDropRate: Float = 0.20f,
    val handsFreeVad: Boolean = false,
    val isRecording: Boolean = false,
    val micLevel: Float = 0f,
    val pairedBtDevices: List<Pair<String, String>> = emptyList(),
    val telemetry: TelemetryMetrics = TelemetryMetrics(),
    val logEntries: List<TranscriptEntry> = emptyList(),
    val sttBackend: String = "sherpa-onnx-int8"
)

class TransceiverViewModel(app: Application) : AndroidViewModel(app) {

    private val packRegistry = LanguagePackRegistry(app)
    private val audioEngine = AudioCaptureEngine()
    private val sttEngine = OfflineSttEngine(app, packRegistry)
    private val synthesizer = SpeechSynthesizer(app)
    private val arq = PacketFramingArq(maxRetries = 6, ackTimeoutMs = 1500L)

    private val lossySim = LossySimulatedTransport()
    private val bluetoothSpp = BluetoothSppTransport(app)
    private val wifiDirect = WifiDirectTransport(app)

    private var activeTransport: LinkTransceiver = lossySim
    private var transportCollectorJob: Job? = null
    private var captureJob: Job? = null

    private val _uiState = MutableStateFlow(
        TransceiverUiState(
            languagePacks = runCatching { packRegistry.listPacks() }.getOrDefault(emptyList())
        )
    )
    val uiState: StateFlow<TransceiverUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            packRegistry.ensureBundledAssetsExtracted()
            sttEngine.loadLanguage(_uiState.value.srcLang.code)
        }
        viewModelScope.launch {
            audioEngine.micLevel.collect { lvl ->
                _uiState.update { it.copy(micLevel = lvl) }
            }
        }
        attachTransport(lossySim)
    }

    fun selectSourceLanguage(spec: LanguageSpec) {
        _uiState.update { it.copy(srcLang = spec) }
        viewModelScope.launch { sttEngine.loadLanguage(spec.code) }
    }

    fun selectTargetLanguage(spec: LanguageSpec) {
        _uiState.update { it.copy(targetLang = spec) }
    }

    fun toggleHandsFreeVad(enabled: Boolean) {
        _uiState.update { it.copy(handsFreeVad = enabled) }
    }

    fun updateSimParams(bitrateBps: Int, dropRate: Float) {
        lossySim.bitrateBps = bitrateBps
        lossySim.dropRate = dropRate
        _uiState.update {
            it.copy(
                simBitrateBps = bitrateBps,
                simDropRate = dropRate,
                linkStatusDetail = "Simulated $bitrateBps bps (${(dropRate * 100).toInt()}% drop)"
            )
        }
    }

    fun selectTransport(mode: TransportMode) {
        activeTransport.disconnect()
        val next = when (mode) {
            TransportMode.LOSSY_SIM -> lossySim
            TransportMode.BLUETOOTH_SPP -> bluetoothSpp
            TransportMode.WIFI_DIRECT -> wifiDirect
        }
        _uiState.update {
            it.copy(
                transportMode = mode,
                pairedBtDevices = if (mode == TransportMode.BLUETOOTH_SPP) bluetoothSpp.listPairedDevices() else emptyList()
            )
        }
        attachTransport(next)
    }

    fun startTransportServer() {
        viewModelScope.launch { activeTransport.startServer() }
    }

    fun connectTransportPeer(address: String) {
        viewModelScope.launch { activeTransport.connectToPeer(address) }
    }

    fun refreshBluetoothDevices() {
        _uiState.update { it.copy(pairedBtDevices = bluetoothSpp.listPairedDevices()) }
    }

    private fun attachTransport(transceiver: LinkTransceiver) {
        activeTransport = transceiver
        transportCollectorJob?.cancel()
        transportCollectorJob = viewModelScope.launch {
            launch {
                transceiver.linkState.collect { st ->
                    _uiState.update { it.copy(linkState = st) }
                }
            }
            launch {
                transceiver.statusDetail.collect { msg ->
                    _uiState.update { it.copy(linkStatusDetail = msg) }
                }
            }
            launch {
                transceiver.incomingFrames.collect { rawBytes ->
                    val targetLang = _uiState.value.targetLang
                    val event = arq.handleIncomingBytes(rawBytes, transceiver, targetLang.langId)
                        ?: return@collect

                    if (!event.isDuplicate) {
                        val ttsRes = synthesizer.speakOffline(event.decodedText, targetLang.code)
                        val prevTx = _uiState.value.logEntries.firstOrNull { it.direction == "TX" }
                        val refText = if (event.isEmergency) event.decodedText else (prevTx?.text ?: event.decodedText)
                        val wer = computeWer(refText, event.decodedText)
                        val cer = computeCer(refText, event.decodedText)

                        _uiState.update { state ->
                            val prev = state.telemetry
                            val totalMs = prev.vadMs + prev.sttMs + prev.linkArqMs + ttsRes.latencyMs
                            state.copy(
                                telemetry = prev.copy(
                                    wer = wer,
                                    cer = cer,
                                    ttsMs = ttsRes.latencyMs,
                                    totalLatencyMs = totalMs,
                                    simulatedDrops = lossySim.totalDrops
                                ),
                                logEntries = listOf(
                                    TranscriptEntry(
                                        direction = "RX",
                                        langCode = targetLang.code,
                                        text = event.decodedText,
                                        wireBytes = rawBytes.size,
                                        isEmergency = event.isEmergency
                                    )
                                ) + state.logEntries.take(24)
                            )
                        }
                    }
                }
            }
        }
        viewModelScope.launch { transceiver.startServer() }
    }

    fun startTalk() {
        if (_uiState.value.isRecording) return
        _uiState.update { it.copy(isRecording = true) }
        captureJob = viewModelScope.launch {
            val captured = audioEngine.captureUtterance(_uiState.value.handsFreeVad)
            _uiState.update { it.copy(isRecording = false) }
            val sttRes = sttEngine.transcribe(captured.pcmFloat)
            transmitUtterance(
                text = sttRes.text,
                rawPcmBytes = captured.rawPcm16Bytes,
                vadMs = captured.vadLatencyMs,
                sttMs = sttRes.latencyMs,
                sttBackend = sttRes.backendName
            )
        }
    }

    fun stopTalk() {
        audioEngine.stopCapture()
    }

    fun sendEmergencyPhrase(phraseId: Int) {
        viewModelScope.launch {
            val src = _uiState.value.srcLang
            val frame = arq.buildEmergencyFrame(phraseId, src.langId)
            val text = EmergencyPhrasebook.decode(phraseId, src.langId)
            val report = arq.sendWithArq(activeTransport, frame)
            recordTxTelemetry(
                text = text,
                langCode = src.code,
                rawPcmBytes = 64000, // ~2.0s spoken distress equivalent
                vadMs = 2L,
                sttMs = 0L,
                report = report,
                isEmergency = true
            )
        }
    }

    private suspend fun transmitUtterance(
        text: String,
        rawPcmBytes: Int,
        vadMs: Long,
        sttMs: Long,
        sttBackend: String
    ) {
        val src = _uiState.value.srcLang
        val frame = arq.buildDataFrame(text, src.langId)
        val report = arq.sendWithArq(activeTransport, frame)
        _uiState.update { it.copy(sttBackend = sttBackend) }
        recordTxTelemetry(text, src.code, rawPcmBytes, vadMs, sttMs, report, isEmergency = false)
    }

    private fun recordTxTelemetry(
        text: String,
        langCode: String,
        rawPcmBytes: Int,
        vadMs: Long,
        sttMs: Long,
        report: com.isro.itantra.transport.ArqSendReport,
        isEmergency: Boolean
    ) {
        val ratio = rawPcmBytes.toFloat() / report.wireBytes.coerceAtLeast(1).toFloat()
        _uiState.update { state ->
            val prev = state.telemetry
            state.copy(
                telemetry = prev.copy(
                    compressedPayloadBytes = report.compressedPayloadBytes,
                    wireFrameBytes = report.wireBytes,
                    rawPcmBytes = rawPcmBytes,
                    compressionRatio = ratio,
                    vadMs = vadMs,
                    sttMs = sttMs,
                    linkArqMs = report.linkLatencyMs,
                    totalLatencyMs = vadMs + sttMs + report.linkLatencyMs + prev.ttsMs,
                    packetsSent = prev.packetsSent + 1,
                    packetsDelivered = prev.packetsDelivered + if (report.delivered) 1 else 0,
                    totalRetries = prev.totalRetries + (report.attempts - 1).coerceAtLeast(0),
                    simulatedDrops = lossySim.totalDrops,
                    nacksRecovered = prev.nacksRecovered + report.nacksReceived
                ),
                logEntries = listOf(
                    TranscriptEntry(
                        direction = "TX",
                        langCode = langCode,
                        text = text,
                        wireBytes = report.wireBytes,
                        isEmergency = isEmergency
                    )
                ) + state.logEntries.take(24)
            )
        }
    }

    private fun computeWer(reference: String, hypothesis: String): Float {
        val refWords = normalize(reference).split(" ").filter { it.isNotEmpty() }
        val hypWords = normalize(hypothesis).split(" ").filter { it.isNotEmpty() }
        if (refWords.isEmpty()) return if (hypWords.isEmpty()) 0f else 1f
        return levenshtein(refWords, hypWords).toFloat() / refWords.size
    }

    private fun computeCer(reference: String, hypothesis: String): Float {
        val refChars = normalize(reference).replace(" ", "").toList()
        val hypChars = normalize(hypothesis).replace(" ", "").toList()
        if (refChars.isEmpty()) return if (hypChars.isEmpty()) 0f else 1f
        return levenshtein(refChars, hypChars).toFloat() / refChars.size
    }

    private fun normalize(input: String): String =
        Normalizer.normalize(input, Normalizer.Form.NFC)
            .trim()
            .lowercase()
            .replace(Regex("[.,!?;:\"'()\\-\\u0964\\u0965]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun <T> levenshtein(a: List<T>, b: List<T>): Int {
        var prev = IntArray(b.size + 1) { it }
        for (i in 1..a.size) {
            val curr = IntArray(b.size + 1)
            curr[0] = i
            for (j in 1..b.size) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = min(min(prev[j] + 1, curr[j - 1] + 1), prev[j - 1] + cost)
            }
            prev = curr
        }
        return prev[b.size]
    }

    override fun onCleared() {
        super.onCleared()
        captureJob?.cancel()
        activeTransport.disconnect()
        synthesizer.shutdown()
    }
}
