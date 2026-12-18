package com.velvetaudio.app.social

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.EOFException
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.nio.charset.StandardCharsets
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import kotlin.math.abs

/**
 * Lightweight pure-Kotlin MQTT 3.1.1 over TLS client for global Listen Together rooms.
 * Uses public MQTT brokers (EMQX -> HiveMQ fallback) with retained state topics so
 * users anywhere in the world can host and join a synchronized party using a 6-character code.
 */
class MqttGlobalRelayClient(
    private val scope: CoroutineScope
) {
    private val writeMutex = Mutex()
    private var socket: Socket? = null
    private var outStream: BufferedOutputStream? = null
    private var readerJob: Job? = null
    private var pingJob: Job? = null
    private var packetIdCounter = 1

    @Volatile
    var activeBroker: String = ""
        private set

    val isConnected: Boolean
        get() = socket?.let { !it.isClosed && it.isConnected } == true

    suspend fun connect(
        clientId: String,
        onMessage: (topic: String, payload: String) -> Unit,
        onDisconnected: (Throwable?) -> Unit
    ): Result<String> = withContext(Dispatchers.IO) {
        disconnect()
        var lastError: Throwable? = null
        for ((host, port) in BROKERS) {
            runCatching {
                val rawSocket = Socket()
                rawSocket.connect(InetSocketAddress(host, port), CONNECT_TIMEOUT_MS)
                val sslSocket = (SSLSocketFactory.getDefault() as SSLSocketFactory)
                    .createSocket(rawSocket, host, port, true) as SSLSocket
                sslSocket.soTimeout = SOCKET_READ_TIMEOUT_MS
                sslSocket.startHandshake()

                val input = DataInputStream(BufferedInputStream(sslSocket.inputStream, 8192))
                val output = BufferedOutputStream(sslSocket.outputStream, 8192)

                // Send MQTT 3.1.1 CONNECT packet
                val connectBytes = buildConnectPacket(clientId)
                output.write(connectBytes)
                output.flush()

                // Expect CONNACK (type = 0x20, remainingLen = 2, flags, returnCode == 0)
                val firstByte = input.readUnsignedByte()
                val packetType = (firstByte ushr 4) and 0x0F
                val remLen = readRemainingLength(input)
                if (packetType != 2 || remLen < 2) {
                    error("Unexpected MQTT handshake packet type=$packetType")
                }
                val connAck = ByteArray(remLen)
                input.readFully(connAck)
                val returnCode = connAck[1].toInt() and 0xFF
                if (returnCode != 0) {
                    error("MQTT broker rejected connection (code=$returnCode)")
                }

                socket = sslSocket
                outStream = output
                activeBroker = "$host:$port"

                startReaderLoop(input, onMessage, onDisconnected)
                startKeepAliveLoop()
                return@withContext Result.success(activeBroker)
            }.onFailure { err ->
                lastError = err
                runCatching { socket?.close() }
                socket = null
                outStream = null
            }
        }
        Result.failure(lastError ?: IllegalStateException("Unable to reach any global Listen Together broker"))
    }

    suspend fun subscribe(topicFilter: String, qos: Int = 1) = withContext(Dispatchers.IO) {
        val out = outStream ?: error("MQTT not connected")
        val packetId = nextPacketId()
        val payload = ByteArrayOutputStream().apply {
            write((packetId ushr 8) and 0xFF)
            write(packetId and 0xFF)
            writeMqttString(topicFilter)
            write(qos and 0x03)
        }.toByteArray()
        writeMutex.withLock {
            writePacket(out, headerByte = 0x82, payload = payload)
        }
    }

    suspend fun publish(topic: String, message: String, retain: Boolean = false, qos: Int = 0) =
        withContext(Dispatchers.IO) {
            val out = outStream ?: return@withContext
            val payload = ByteArrayOutputStream().apply {
                writeMqttString(topic)
                if (qos > 0) {
                    val pid = nextPacketId()
                    write((pid ushr 8) and 0xFF)
                    write(pid and 0xFF)
                }
                write(message.toByteArray(StandardCharsets.UTF_8))
            }.toByteArray()
            val flags = ((qos and 0x03) shl 1) or (if (retain) 0x01 else 0x00)
            writeMutex.withLock {
                writePacket(out, headerByte = 0x30 or flags, payload = payload)
            }
        }

    fun disconnect() {
        pingJob?.cancel()
        pingJob = null
        readerJob?.cancel()
        readerJob = null
        runCatching {
            val out = outStream
            if (out != null) {
                out.write(byteArrayOf(0xE0.toByte(), 0x00)) // DISCONNECT
                out.flush()
            }
        }
        runCatching { socket?.close() }
        socket = null
        outStream = null
        activeBroker = ""
    }

    private fun startKeepAliveLoop() {
        pingJob?.cancel()
        pingJob = scope.launch(Dispatchers.IO) {
            while (isActive && isConnected) {
                delay(KEEP_ALIVE_INTERVAL_MS)
                if (!isConnected) break
                runCatching {
                    val out = outStream ?: return@runCatching
                    writeMutex.withLock {
                        out.write(byteArrayOf(0xC0.toByte(), 0x00)) // PINGREQ
                        out.flush()
                    }
                }.onFailure {
                    disconnect()
                }
            }
        }
    }

    private fun startReaderLoop(
        input: DataInputStream,
        onMessage: (topic: String, payload: String) -> Unit,
        onDisconnected: (Throwable?) -> Unit
    ) {
        readerJob?.cancel()
        readerJob = scope.launch(Dispatchers.IO) {
            var disconnectError: Throwable? = null
            try {
                while (isActive) {
                    val header = try {
                        input.readUnsignedByte()
                    } catch (_: java.net.SocketTimeoutException) {
                        continue
                    }
                    val packetType = (header ushr 4) and 0x0F
                    val qos = (header ushr 1) and 0x03
                    val remainingLength = readRemainingLength(input)
                    val body = ByteArray(remainingLength)
                    if (remainingLength > 0) {
                        input.readFully(body)
                    }

                    when (packetType) {
                        3 -> { // PUBLISH
                            if (body.size >= 2) {
                                val topicLen = ((body[0].toInt() and 0xFF) shl 8) or (body[1].toInt() and 0xFF)
                                var offset = 2
                                if (offset + topicLen <= body.size) {
                                    val topic = String(body, offset, topicLen, StandardCharsets.UTF_8)
                                    offset += topicLen
                                    if (qos > 0 && offset + 2 <= body.size) {
                                        val pidHi = body[offset].toInt() and 0xFF
                                        val pidLo = body[offset + 1].toInt() and 0xFF
                                        offset += 2
                                        if (qos == 1) {
                                            sendPubAck(pidHi, pidLo)
                                        }
                                    }
                                    val msgBytes = if (offset <= body.size) body.copyOfRange(offset, body.size) else ByteArray(0)
                                    val payload = String(msgBytes, StandardCharsets.UTF_8)
                                    if (payload.isNotEmpty()) {
                                        onMessage(topic, payload)
                                    }
                                }
                            }
                        }
                        // SUBACK (9), PINGRESP (13), PUBACK (4) -> ignored / connection healthy
                    }
                }
            } catch (eof: EOFException) {
                disconnectError = eof
            } catch (t: Throwable) {
                if (isActive && socket != null) {
                    disconnectError = t
                }
            } finally {
                if (socket != null) {
                    runCatching { socket?.close() }
                    socket = null
                    outStream = null
                    onDisconnected(disconnectError)
                }
            }
        }
    }

    private suspend fun sendPubAck(pidHi: Int, pidLo: Int) {
        val out = outStream ?: return
        runCatching {
            writeMutex.withLock {
                out.write(byteArrayOf(0x40, 0x02, pidHi.toByte(), pidLo.toByte()))
                out.flush()
            }
        }
    }

    private fun nextPacketId(): Int {
        val id = packetIdCounter
        packetIdCounter = if (packetIdCounter >= 65534) 1 else packetIdCounter + 1
        return id
    }

    private fun buildConnectPacket(clientId: String): ByteArray {
        val payload = ByteArrayOutputStream().apply {
            // Protocol Name "MQTT"
            writeMqttString("MQTT")
            // Protocol Level 4 (MQTT 3.1.1)
            write(0x04)
            // Connect Flags: Clean Session (0x02)
            write(0x02)
            // Keep Alive (60 seconds)
            write(0x00)
            write(60)
            // Client Identifier
            writeMqttString(clientId)
        }.toByteArray()

        return ByteArrayOutputStream().apply {
            write(0x10) // CONNECT
            writeRemainingLength(this, payload.size)
            write(payload)
        }.toByteArray()
    }

    private fun writePacket(out: BufferedOutputStream, headerByte: Int, payload: ByteArray) {
        val packet = ByteArrayOutputStream(payload.size + 5).apply {
            write(headerByte)
            writeRemainingLength(this, payload.size)
            write(payload)
        }.toByteArray()
        out.write(packet)
        out.flush()
    }

    private fun ByteArrayOutputStream.writeMqttString(value: String) {
        val bytes = value.toByteArray(StandardCharsets.UTF_8)
        write((bytes.size ushr 8) and 0xFF)
        write(bytes.size and 0xFF)
        write(bytes)
    }

    private fun writeRemainingLength(out: ByteArrayOutputStream, length: Int) {
        var x = length
        do {
            var encodedByte = x % 128
            x /= 128
            if (x > 0) {
                encodedByte = encodedByte or 0x80
            }
            out.write(encodedByte)
        } while (x > 0)
    }

    private fun readRemainingLength(input: DataInputStream): Int {
        var multiplier = 1
        var value = 0
        var encodedByte: Int
        do {
            encodedByte = input.readUnsignedByte()
            value += (encodedByte and 0x7F) * multiplier
            multiplier *= 128
            if (multiplier > 128 * 128 * 128) {
                error("Malformed MQTT remaining length")
            }
        } while ((encodedByte and 0x80) != 0)
        return value
    }

    companion object {
        private val BROKERS = listOf(
            "broker.emqx.io" to 8883,
            "broker.hivemq.com" to 8883
        )
        private const val CONNECT_TIMEOUT_MS = 8_000
        private const val SOCKET_READ_TIMEOUT_MS = 10_000
        private const val KEEP_ALIVE_INTERVAL_MS = 25_000L

        /**
         * Estimates difference (serverUtcMs - deviceUtcMs) using HTTPS Date header so
         * participants across phones/timezones share an accurate playback anchor.
         */
        suspend fun measureUtcClockOffsetMs(): Long = withContext(Dispatchers.IO) {
            val endpoints = listOf("https://www.google.com/generate_204", "https://cloudflare.com/cdn-cgi/trace")
            for (endpoint in endpoints) {
                val result = runCatching {
                    val t0 = System.currentTimeMillis()
                    val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                        requestMethod = "HEAD"
                        connectTimeout = 3500
                        readTimeout = 3500
                        instanceFollowRedirects = false
                    }
                    try {
                        conn.connect()
                        val serverDateMs = conn.date
                        val t1 = System.currentTimeMillis()
                        if (serverDateMs > 0L) {
                            val rtt = (t1 - t0).coerceIn(0L, 4000L)
                            val midLocal = t0 + rtt / 2L
                            val offset = serverDateMs - midLocal
                            if (abs(offset) < 86_400_000L) {
                                return@runCatching offset
                            }
                        }
                        null
                    } finally {
                        conn.disconnect()
                    }
                }.getOrNull()
                if (result != null) return@withContext result
            }
            0L
        }
    }
}
