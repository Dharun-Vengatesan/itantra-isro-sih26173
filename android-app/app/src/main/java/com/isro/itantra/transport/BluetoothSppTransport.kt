package com.isro.itantra.transport

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.util.UUID

/**
 * Two-phone offline Bluetooth Classic RFCOMM Serial Port Profile (SPP) link.
 * Operates completely offline in Airplane Mode once Bluetooth is toggled on.
 */
class BluetoothSppTransport(private val context: Context) : LinkTransceiver {

    override val mode = TransportMode.BLUETOOTH_SPP

    private val _linkState = MutableStateFlow(LinkState.DISCONNECTED)
    override val linkState: StateFlow<LinkState> = _linkState

    private val _statusDetail = MutableStateFlow("Bluetooth SPP idle")
    override val statusDetail: StateFlow<String> = _statusDetail

    private val _incomingFrames = MutableSharedFlow<ByteArray>(extraBufferCapacity = 32)
    override val incomingFrames: Flow<ByteArray> = _incomingFrames

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var ioJob: Job? = null
    private var serverSocket: BluetoothServerSocket? = null
    private var activeSocket: BluetoothSocket? = null
    private var outStream: DataOutputStream? = null

    private fun adapter(): BluetoothAdapter? {
        val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        return manager?.adapter
    }

    @SuppressLint("MissingPermission")
    fun listPairedDevices(): List<Pair<String, String>> {
        val bt = adapter() ?: return emptyList()
        return bt.bondedDevices?.map { (it.name ?: "Unknown") to it.address } ?: emptyList()
    }

    @SuppressLint("MissingPermission")
    override suspend fun startServer(): Boolean = withContext(Dispatchers.IO) {
        val bt = adapter()
        if (bt == null || !bt.isEnabled) {
            _linkState.value = LinkState.ERROR
            _statusDetail.value = "Enable Bluetooth first"
            return@withContext false
        }
        disconnect()
        return@withContext try {
            _linkState.value = LinkState.LISTENING
            _statusDetail.value = "Listening on SPP RFCOMM..."
            serverSocket = bt.listenUsingRfcommWithServiceRecord(SERVICE_NAME, SPP_UUID)
            ioJob = scope.launch {
                try {
                    val sock = serverSocket?.accept() ?: return@launch
                    serverSocket?.close()
                    attachSocket(sock, "Peer connected (Server)")
                } catch (e: IOException) {
                    if (isActive) {
                        _linkState.value = LinkState.ERROR
                        _statusDetail.value = "SPP accept failed: ${e.message}"
                    }
                }
            }
            true
        } catch (e: IOException) {
            _linkState.value = LinkState.ERROR
            _statusDetail.value = "SPP server error: ${e.message}"
            false
        }
    }

    @SuppressLint("MissingPermission")
    override suspend fun connectToPeer(address: String): Boolean = withContext(Dispatchers.IO) {
        val bt = adapter()
        if (bt == null || !bt.isEnabled) {
            _linkState.value = LinkState.ERROR
            _statusDetail.value = "Enable Bluetooth first"
            return@withContext false
        }
        disconnect()
        return@withContext try {
            _linkState.value = LinkState.CONNECTING
            _statusDetail.value = "Connecting to $address..."
            bt.cancelDiscovery()
            val device: BluetoothDevice = bt.getRemoteDevice(address)
            val sock = device.createRfcommSocketToServiceRecord(SPP_UUID)
            sock.connect()
            ioJob = scope.launch {
                attachSocket(sock, "Connected to ${device.name ?: address}")
            }
            true
        } catch (e: IOException) {
            _linkState.value = LinkState.ERROR
            _statusDetail.value = "SPP connect failed: ${e.message}"
            false
        }
    }

    private suspend fun attachSocket(socket: BluetoothSocket, connectedMsg: String) {
        activeSocket = socket
        outStream = DataOutputStream(socket.outputStream)
        val input = DataInputStream(socket.inputStream)
        _linkState.value = LinkState.CONNECTED
        _statusDetail.value = connectedMsg

        try {
            while (socket.isConnected) {
                val len = input.readUnsignedShort()
                if (len <= 0 || len > 65535) break
                val buf = ByteArray(len)
                input.readFully(buf)
                _incomingFrames.emit(buf)
            }
        } catch (_: IOException) {
            // Peer closed or link dropped
        } finally {
            _linkState.value = LinkState.DISCONNECTED
            _statusDetail.value = "Bluetooth SPP disconnected"
        }
    }

    override suspend fun sendBytes(data: ByteArray): Boolean = withContext(Dispatchers.IO) {
        val out = outStream ?: return@withContext false
        return@withContext try {
            synchronized(out) {
                out.writeShort(data.size)
                out.write(data)
                out.flush()
            }
            true
        } catch (_: IOException) {
            _linkState.value = LinkState.DISCONNECTED
            false
        }
    }

    override fun disconnect() {
        ioJob?.cancel()
        ioJob = null
        runCatching { outStream?.close() }
        runCatching { activeSocket?.close() }
        runCatching { serverSocket?.close() }
        outStream = null
        activeSocket = null
        serverSocket = null
        _linkState.value = LinkState.DISCONNECTED
        _statusDetail.value = "Bluetooth SPP idle"
    }

    companion object {
        private const val SERVICE_NAME = "iTantraSPP"
        private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    }
}
