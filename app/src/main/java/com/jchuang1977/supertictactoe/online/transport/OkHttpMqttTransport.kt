package com.jchuang1977.supertictactoe.online.transport

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

data class IncomingMessage(
    val topic: String,
    val payload: String,
    val retained: Boolean,
)

sealed interface ConnectionStatus {
    data object Idle : ConnectionStatus
    data class Connecting(val line: OnlineLine, val isFailover: Boolean = false) : ConnectionStatus
    data class Connected(val line: OnlineLine) : ConnectionStatus
    data class Disconnected(val reason: String? = null) : ConnectionStatus
    data object Failed : ConnectionStatus
}

interface RealtimeTransport {
    val connectionStatus: StateFlow<ConnectionStatus>
    val incomingMessages: SharedFlow<IncomingMessage>
    val activeLine: OnlineLine?

    suspend fun connectWithFailover(
        clientId: String,
        preferredLineId: String? = null,
        will: MqttWill? = null,
    ): OnlineLine?

    suspend fun subscribe(topics: List<String>, qos: Int = 1): Boolean
    suspend fun unsubscribe(topics: List<String>): Boolean
    fun publish(topic: String, payload: String, qos: Int = 1, retain: Boolean = false): Boolean
    fun disconnectGracefully()
}

/**
 * Native Kotlin MQTT 3.1.1 over WSS transport powered by OkHttp WebSocket.
 * Implements automatic failover across PUBLIC_LINES with a 6.2s per-line timeout.
 */
class OkHttpMqttTransport(
    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .writeTimeout(6, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build(),
) : RealtimeTransport {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val packetIdGen = AtomicInteger(1)

    private val _connectionStatus = MutableStateFlow<ConnectionStatus>(ConnectionStatus.Idle)
    override val connectionStatus: StateFlow<ConnectionStatus> = _connectionStatus.asStateFlow()

    private val _incomingMessages = MutableSharedFlow<IncomingMessage>(
        extraBufferCapacity = 128,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    override val incomingMessages: SharedFlow<IncomingMessage> = _incomingMessages.asSharedFlow()

    @Volatile
    override var activeLine: OnlineLine? = null
        private set

    @Volatile
    private var webSocket: WebSocket? = null

    @Volatile
    private var awaitingPingResp: Boolean = false

    private var pingJob: Job? = null
    private val rxLock = Any()
    private val rxBuffer = ByteArrayOutputStream()

    override suspend fun connectWithFailover(
        clientId: String,
        preferredLineId: String?,
        will: MqttWill?,
    ): OnlineLine? {
        disconnectInternal(sendDisconnect = false)
        val lines = OnlineLineConfig.orderedLines(preferredLineId)

        for ((index, line) in lines.withIndex()) {
            _connectionStatus.value = ConnectionStatus.Connecting(line = line, isFailover = index > 0)
            val connected = tryConnectSingleLine(line, clientId, will)
            if (connected) {
                activeLine = line
                _connectionStatus.value = ConnectionStatus.Connected(line)
                startPingLoop()
                return line
            }
        }

        activeLine = null
        _connectionStatus.value = ConnectionStatus.Failed
        return null
    }

    private suspend fun tryConnectSingleLine(
        line: OnlineLine,
        clientId: String,
        will: MqttWill?,
    ): Boolean {
        val connAckDeferred = CompletableDeferred<Boolean>()
        var localSocket: WebSocket? = null

        val request = Request.Builder()
            .url(line.url)
            .header("Sec-WebSocket-Protocol", "mqtt")
            .build()

        val listener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                val connectBytes = MqttPacketCodec.encodeConnect(
                    clientId = clientId,
                    keepAliveSeconds = OnlineLineConfig.KEEP_ALIVE_SECONDS,
                    cleanSession = true,
                    will = will,
                )
                webSocket.send(connectBytes.toByteString())
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                handleIncomingBytes(webSocket, bytes.toByteArray(), connAckDeferred)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (!connAckDeferred.isCompleted) {
                    connAckDeferred.complete(false)
                } else if (this@OkHttpMqttTransport.webSocket === webSocket) {
                    pingJob?.cancel()
                    this@OkHttpMqttTransport.webSocket = null
                    activeLine = null
                    _connectionStatus.value = ConnectionStatus.Disconnected(t.message)
                }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (!connAckDeferred.isCompleted) {
                    connAckDeferred.complete(false)
                } else if (this@OkHttpMqttTransport.webSocket === webSocket) {
                    pingJob?.cancel()
                    this@OkHttpMqttTransport.webSocket = null
                    activeLine = null
                    _connectionStatus.value = ConnectionStatus.Disconnected(reason)
                }
            }
        }

        return try {
            synchronized(rxLock) { rxBuffer.reset() }
            localSocket = okHttpClient.newWebSocket(request, listener)
            val accepted = withTimeout(OnlineLineConfig.CONNECT_TIMEOUT_MS) {
                connAckDeferred.await()
            }
            if (accepted) {
                webSocket = localSocket
                true
            } else {
                localSocket.cancel()
                false
            }
        } catch (e: CancellationException) {
            localSocket?.cancel()
            throw e
        } catch (_: Exception) {
            localSocket?.cancel()
            false
        }
    }

    private fun handleIncomingBytes(
        ws: WebSocket,
        chunk: ByteArray,
        connAckDeferred: CompletableDeferred<Boolean>,
    ) {
        val packets = mutableListOf<MqttPacket>()
        synchronized(rxLock) {
            rxBuffer.write(chunk)
            val data = rxBuffer.toByteArray()
            var offset = 0
            while (offset < data.size) {
                val frame = MqttPacketCodec.decodeNext(data, offset, data.size - offset) ?: break
                offset += frame.bytesConsumed
                frame.packet?.let { packets.add(it) }
            }
            if (offset > 0) {
                rxBuffer.reset()
                if (offset < data.size) {
                    rxBuffer.write(data, offset, data.size - offset)
                }
            }
        }

        for (packet in packets) {
            when (packet) {
                is MqttPacket.ConnAck -> {
                    connAckDeferred.complete(packet.returnCode == 0)
                }

                is MqttPacket.Publish -> {
                    if (packet.qos == 1 && packet.packetId != null) {
                        ws.send(MqttPacketCodec.encodePubAck(packet.packetId).toByteString())
                    }
                    _incomingMessages.tryEmit(
                        IncomingMessage(
                            topic = packet.topic,
                            payload = packet.payload,
                            retained = packet.retain,
                        ),
                    )
                }

                is MqttPacket.PubAck,
                is MqttPacket.SubAck,
                is MqttPacket.UnsubAck -> Unit

                MqttPacket.PingResp -> {
                    awaitingPingResp = false
                }
            }
        }
    }

    override suspend fun subscribe(topics: List<String>, qos: Int): Boolean {
        val ws = webSocket ?: return false
        if (topics.isEmpty()) return true
        val packetId = nextPacketId()
        val bytes = MqttPacketCodec.encodeSubscribe(packetId, topics.map { it to qos })
        return ws.send(bytes.toByteString())
    }

    override suspend fun unsubscribe(topics: List<String>): Boolean {
        val ws = webSocket ?: return false
        if (topics.isEmpty()) return true
        val packetId = nextPacketId()
        val bytes = MqttPacketCodec.encodeUnsubscribe(packetId, topics)
        return ws.send(bytes.toByteString())
    }

    override fun publish(topic: String, payload: String, qos: Int, retain: Boolean): Boolean {
        val ws = webSocket ?: return false
        val packetId = if (qos > 0) nextPacketId() else null
        val bytes = MqttPacketCodec.encodePublish(
            topic = topic,
            payload = payload,
            qos = qos,
            retain = retain,
            packetId = packetId,
        )
        return ws.send(bytes.toByteString())
    }

    override fun disconnectGracefully() {
        disconnectInternal(sendDisconnect = true)
        _connectionStatus.value = ConnectionStatus.Idle
    }

    private fun disconnectInternal(sendDisconnect: Boolean) {
        pingJob?.cancel()
        pingJob = null
        val ws = webSocket
        webSocket = null
        activeLine = null
        if (ws != null) {
            if (sendDisconnect) {
                runCatching { ws.send(MqttPacketCodec.encodeDisconnect().toByteString()) }
            }
            runCatching { ws.close(1000, "Client disconnect") }
        }
        synchronized(rxLock) { rxBuffer.reset() }
    }

    private fun startPingLoop() {
        pingJob?.cancel()
        awaitingPingResp = false
        pingJob = scope.launch {
            while (isActive) {
                delay(OnlineLineConfig.PING_INTERVAL_MS)
                val ws = webSocket ?: break
                awaitingPingResp = true
                val sent = ws.send(MqttPacketCodec.encodePingReq().toByteString())
                if (!sent) {
                    handleZombieDisconnect(ws, "Ping send failed")
                    break
                }
                // Wait up to 8s for PINGRESP to detect silent half-open TCP sockets
                var waitedMs = 0L
                while (awaitingPingResp && waitedMs < 8_000L && isActive) {
                    delay(500L)
                    waitedMs += 500L
                }
                if (awaitingPingResp && webSocket === ws) {
                    handleZombieDisconnect(ws, "Ping timeout")
                    break
                }
            }
        }
    }

    private fun handleZombieDisconnect(ws: WebSocket, reason: String) {
        if (webSocket === ws) {
            webSocket = null
            activeLine = null
            runCatching { ws.cancel() }
            _connectionStatus.value = ConnectionStatus.Disconnected(reason)
        }
    }

    private fun nextPacketId(): Int {
        val id = packetIdGen.getAndIncrement()
        return if (id and 0xFFFF == 0) packetIdGen.getAndIncrement() and 0xFFFF else id and 0xFFFF
    }
}
