package com.isro.itantra.transport

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

enum class TransportMode(val label: String) {
    LOSSY_SIM("Lossy RF/LoRa Sim"),
    BLUETOOTH_SPP("Bluetooth SPP"),
    WIFI_DIRECT("Wi-Fi Direct")
}

enum class LinkState {
    DISCONNECTED,
    LISTENING,
    CONNECTING,
    CONNECTED,
    ERROR
}

/**
 * Unified offline physical/link-layer transceiver abstraction for
 * Bluetooth Classic SPP, Wi-Fi Direct P2P, and Lossy Low-Bitrate RF Simulation.
 */
interface LinkTransceiver {
    val mode: TransportMode
    val linkState: StateFlow<LinkState>
    val statusDetail: StateFlow<String>
    val incomingFrames: Flow<ByteArray>

    suspend fun startServer(): Boolean
    suspend fun connectToPeer(address: String): Boolean
    suspend fun sendBytes(data: ByteArray): Boolean
    fun disconnect()
}
