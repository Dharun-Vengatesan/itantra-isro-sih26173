package com.isro.itantra.transport

import android.annotation.SuppressLint
import android.content.Context
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pManager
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
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket

/**
 * Offline Wi-Fi Direct (P2P) + local TCP socket link for medium-range phone-to-phone relay.
 */
class WifiDirectTransport(private val context: Context) : LinkTransceiver {

    override val mode = TransportMode.WIFI_DIRECT

    private val _linkState = MutableStateFlow(LinkState.DISCONNECTED)
    override val linkState: StateFlow<LinkState> = _linkState

    private val _statusDetail = MutableStateFlow("Wi-Fi Direct idle")
    override val statusDetail: StateFlow<String> = _statusDetail

    private val _incomingFrames = MutableSharedFlow<ByteArray>(extraBufferCapacity = 32)
    override val incomingFrames: Flow<ByteArray> = _incomingFrames

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var ioJob: Job? = null
    private var serverSocket: ServerSocket? = null
    private var clientSocket: Socket? = null
    private var outStream: DataOutputStream? = null

    private val p2pManager: WifiP2pManager? by lazy {
        context.getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager
    }

    @SuppressLint("MissingPermission")
    fun discoverPeers() {
        val mgr = p2pManager ?: return
        val channel = mgr.initialize(context, context.mainLooper, null)
        mgr.discoverPeers(channel, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                _statusDetail.value = "Wi-Fi P2P peer discovery active"
            }

            override fun onFailure(reason: Int) {
                _statusDetail.value = "Wi-Fi P2P discovery failed (code $reason)"
            }
        })
    }

    @SuppressLint("MissingPermission")
    fun connectP2pDevice(deviceAddress: String) {
        val mgr = p2pManager ?: return
        val channel = mgr.initialize(context, context.mainLooper, null)
        val config = WifiP2pConfig().apply { this.deviceAddress = deviceAddress }
        mgr.connect(channel, config, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                _statusDetail.value = "Wi-Fi P2P group negotiated with $deviceAddress"
            }

            override fun onFailure(reason: Int) {
                _statusDetail.value = "Wi-Fi P2P connect failed ($reason)"
            }
        })
    }

    override suspend fun startServer(): Boolean = withContext(Dispatchers.IO) {
        disconnect()
        return@withContext try {
            _linkState.value = LinkState.LISTENING
            _statusDetail.value = "Listening on Wi-Fi Direct port $PORT..."
            serverSocket = ServerSocket(PORT)
            ioJob = scope.launch {
                try {
                    val sock = serverSocket?.accept() ?: return@launch
                    attachSocket(sock, "Wi-Fi Direct peer connected")
                } catch (e: IOException) {
                    if (isActive) {
                        _linkState.value = LinkState.ERROR
                        _statusDetail.value = "Wi-Fi Direct server error: ${e.message}"
                    }
                }
            }
            true
        } catch (e: IOException) {
            _linkState.value = LinkState.ERROR
            _statusDetail.value = "Wi-Fi Direct bind failed: ${e.message}"
            false
        }
    }

    override suspend fun connectToPeer(address: String): Boolean = withContext(Dispatchers.IO) {
        disconnect()
        return@withContext try {
            _linkState.value = LinkState.CONNECTING
            _statusDetail.value = "Connecting to $address:$PORT..."
            val sock = Socket()
            sock.connect(InetSocketAddress(address, PORT), 5000)
            ioJob = scope.launch {
                attachSocket(sock, "Connected to $address")
            }
            true
        } catch (e: IOException) {
            _linkState.value = LinkState.ERROR
            _statusDetail.value = "Wi-Fi Direct connect failed: ${e.message}"
            false
        }
    }

    private suspend fun attachSocket(sock: Socket, msg: String) {
        clientSocket = sock
        outStream = DataOutputStream(sock.getOutputStream())
        val input = DataInputStream(sock.getInputStream())
        _linkState.value = LinkState.CONNECTED
        _statusDetail.value = msg

        try {
            while (!sock.isClosed) {
                val len = input.readUnsignedShort()
                if (len <= 0 || len > 65535) break
                val buf = ByteArray(len)
                input.readFully(buf)
                _incomingFrames.emit(buf)
            }
        } catch (_: IOException) {
            // Link closed
        } finally {
            _linkState.value = LinkState.DISCONNECTED
            _statusDetail.value = "Wi-Fi Direct disconnected"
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
            false
        }
    }

    override fun disconnect() {
        ioJob?.cancel()
        ioJob = null
        runCatching { outStream?.close() }
        runCatching { clientSocket?.close() }
        runCatching { serverSocket?.close() }
        outStream = null
        clientSocket = null
        serverSocket = null
        _linkState.value = LinkState.DISCONNECTED
        _statusDetail.value = "Wi-Fi Direct idle"
    }

    companion object {
        const val PORT = 8988
    }
}
