package com.isro.itantra.transport

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.random.Random

/**
 * In-device simulated narrowband RF/LoRa channel (300-2400 bps) with configurable
 * packet drop rate and byte corruption for single-device demos & judging telemetry.
 */
class LossySimulatedTransport(
    @Volatile var bitrateBps: Int = 1200,
    @Volatile var dropRate: Float = 0.20f,
    @Volatile var corruptRate: Float = 0.05f,
    private val rng: Random = Random(26173)
) : LinkTransceiver {

    override val mode = TransportMode.LOSSY_SIM

    private val _linkState = MutableStateFlow(LinkState.CONNECTED)
    override val linkState: StateFlow<LinkState> = _linkState

    private val _statusDetail = MutableStateFlow("Simulated 1200 bps RF/LoRa Loopback")
    override val statusDetail: StateFlow<String> = _statusDetail

    private val _incomingFrames = MutableSharedFlow<ByteArray>(extraBufferCapacity = 64)
    override val incomingFrames: Flow<ByteArray> = _incomingFrames

    @Volatile
    var totalDrops: Int = 0
        private set

    @Volatile
    var totalCorruptions: Int = 0
        private set

    override suspend fun startServer(): Boolean {
        _linkState.value = LinkState.CONNECTED
        _statusDetail.value = "Simulated ${bitrateBps} bps RF/LoRa Loopback"
        return true
    }

    override suspend fun connectToPeer(address: String): Boolean = startServer()

    override suspend fun sendBytes(data: ByteArray): Boolean {
        val airTimeMs = ((data.size * 8.0) / bitrateBps.coerceAtLeast(150)) * 1000.0
        delay(airTimeMs.toLong().coerceIn(5L, 2500L))

        if (rng.nextFloat() < dropRate) {
            totalDrops += 1
            return true // Dropped silently on the air link -> ARQ must recover via timeout
        }

        val wireBytes = if (rng.nextFloat() < corruptRate && data.isNotEmpty()) {
            totalCorruptions += 1
            data.copyOf().also { copy ->
                val idx = rng.nextInt(copy.size)
                copy[idx] = (copy[idx].toInt() xor 0x5A).toByte()
            }
        } else {
            data
        }
        _incomingFrames.emit(wireBytes)
        return true
    }

    override fun disconnect() {
        _linkState.value = LinkState.DISCONNECTED
        _statusDetail.value = "Simulated link stopped"
    }

    fun resetCounters() {
        totalDrops = 0
        totalCorruptions = 0
    }
}
