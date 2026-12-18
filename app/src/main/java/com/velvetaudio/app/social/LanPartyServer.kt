package com.velvetaudio.app.social

import com.velvetaudio.app.domain.model.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList

@Serializable
data class ListenTogetherPacket(
    val type: String,
    val roomCode: String = "",
    val sender: String = "",
    val originId: String = "",
    val clientMs: Long = 0L,
    val serverMs: Long = 0L,
    val positionMs: Long = 0L,
    val anchorMs: Long = 0L,
    val isPlaying: Boolean = false,
    val currentIndex: Int = 0,
    val track: Track? = null,
    val queue: List<Track> = emptyList(),
    val participants: List<String> = emptyList(),
    val emoji: String = "",
    val error: String = ""
)

/**
 * Lightweight RFC 6455 WebSocket server running locally on the host phone for
 * zero-setup LAN / Wi-Fi Hotspot Listen Together parties (up to 8 devices).
 */
class LanPartyServer(
    private val json: Json
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null
    private val clients = CopyOnWriteArrayList<ClientSession>()

    @Volatile
    private var currentRoomCode: String = ""

    @Volatile
    private var latestState: ListenTogetherPacket? = null

    private class ClientSession(
        val socket: Socket,
        val out: OutputStream,
        var memberName: String = "Listener"
    )

    fun start(port: Int, initialState: ListenTogetherPacket): String {
        stop()
        val code = generateRoomCode()
        currentRoomCode = code
        latestState = initialState.copy(
            type = "room_state",
            roomCode = code,
            serverMs = System.currentTimeMillis(),
            anchorMs = System.currentTimeMillis(),
            participants = listOf(initialState.sender.ifBlank { "Host" })
        )

        val ss = ServerSocket().apply {
            reuseAddress = true
            bind(java.net.InetSocketAddress(port))
        }
        serverSocket = ss
        acceptJob = scope.launch {
            while (isActive && !ss.isClosed) {
                val sock = runCatching { ss.accept() }.getOrNull() ?: break
                launch { handleClient(sock) }
            }
        }
        return code
    }

    fun broadcastHostState(packet: ListenTogetherPacket) {
        if (currentRoomCode.isBlank()) return
        val now = System.currentTimeMillis()
        val participants = buildParticipantList(packet.sender.ifBlank { "Host" })
        val normalized = packet.copy(
            type = "room_state",
            roomCode = currentRoomCode,
            serverMs = now,
            anchorMs = now,
            participants = participants
        )
        latestState = normalized
        broadcast(normalized)
    }

    fun stop() {
        acceptJob?.cancel()
        acceptJob = null
        clients.forEach { runCatching { it.socket.close() } }
        clients.clear()
        runCatching { serverSocket?.close() }
        serverSocket = null
        currentRoomCode = ""
        latestState = null
    }

    private fun handleClient(socket: Socket) {
        val input = BufferedInputStream(socket.getInputStream())
        val out = socket.getOutputStream()

        if (!performHandshake(input, out)) {
            runCatching { socket.close() }
            return
        }

        val session = ClientSession(socket, out)
        clients.add(session)

        try {
            while (!socket.isClosed) {
                val text = readFrame(input) ?: break
                val pkt = runCatching { json.decodeFromString<ListenTogetherPacket>(text) }.getOrNull()
                    ?: continue
                when (pkt.type) {
                    "ping" -> {
                        sendText(
                            session,
                            json.encodeToString(
                                ListenTogetherPacket(
                                    type = "pong",
                                    clientMs = pkt.clientMs,
                                    serverMs = System.currentTimeMillis()
                                )
                            )
                        )
                    }
                    "join_room" -> {
                        if (pkt.roomCode.equals(currentRoomCode, ignoreCase = true) || pkt.roomCode.isBlank()) {
                            if (clients.size > 8) {
                                sendText(session, json.encodeToString(ListenTogetherPacket(type = "error", error = "Room full (max 8)")))
                            } else {
                                session.memberName = pkt.sender.ifBlank { "Guest ${clients.size}" }
                                val current = latestState
                                if (current != null) {
                                    val updated = current.copy(
                                        participants = buildParticipantList(current.sender.ifBlank { "Host" })
                                    )
                                    latestState = updated
                                    broadcast(updated)
                                }
                            }
                        } else {
                            sendText(session, json.encodeToString(ListenTogetherPacket(type = "error", error = "Invalid room code")))
                        }
                    }
                    "sync_state" -> {
                        val now = System.currentTimeMillis()
                        val updated = pkt.copy(
                            type = "room_state",
                            roomCode = currentRoomCode,
                            serverMs = now,
                            anchorMs = now,
                            participants = buildParticipantList(latestState?.sender ?: "Host")
                        )
                        latestState = updated
                        broadcast(updated)
                    }
                    "reaction" -> broadcast(pkt)
                }
            }
        } catch (_: Exception) {
            // Client disconnected
        } finally {
            clients.remove(session)
            runCatching { socket.close() }
            latestState?.let { st ->
                val updated = st.copy(participants = buildParticipantList(st.sender.ifBlank { "Host" }))
                latestState = updated
                broadcast(updated)
            }
        }
    }

    private fun buildParticipantList(hostName: String): List<String> {
        return (listOf(hostName) + clients.map { it.memberName }).distinct()
    }

    private fun broadcast(packet: ListenTogetherPacket) {
        val raw = json.encodeToString(packet)
        for (client in clients) {
            sendText(client, raw)
        }
    }

    private fun sendText(session: ClientSession, message: String) {
        val payload = message.toByteArray(Charsets.UTF_8)
        synchronized(session.out) {
            runCatching {
                val header = ByteArrayOutputStream()
                header.write(0x81) // FIN + Text frame
                when {
                    payload.size <= 125 -> header.write(payload.size)
                    payload.size <= 65535 -> {
                        header.write(126)
                        header.write((payload.size shr 8) and 0xFF)
                        header.write(payload.size and 0xFF)
                    }
                    else -> {
                        header.write(127)
                        val len = payload.size.toLong()
                        for (shift in 56 downTo 0 step 8) {
                            header.write(((len ushr shift) and 0xFFL).toInt())
                        }
                    }
                }
                session.out.write(header.toByteArray())
                session.out.write(payload)
                session.out.flush()
            }
        }
    }

    private fun performHandshake(input: BufferedInputStream, out: OutputStream): Boolean {
        val headers = StringBuilder()
        var prev = 0
        while (true) {
            val b = input.read()
            if (b == -1) return false
            headers.append(b.toChar())
            if (headers.endsWith("\r\n\r\n")) break
            if (++prev > 8192) return false
        }
        val keyMatch = Regex("""Sec-WebSocket-Key:\s*(.+)\r\n""", RegexOption.IGNORE_CASE)
            .find(headers.toString()) ?: return false
        val key = keyMatch.groupValues[1].trim()
        val acceptSeed = "${key}258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
        val sha1 = MessageDigest.getInstance("SHA-1").digest(acceptSeed.toByteArray(Charsets.US_ASCII))
        val accept = Base64.getEncoder().encodeToString(sha1)

        val response = buildString {
            append("HTTP/1.1 101 Switching Protocols\r\n")
            append("Upgrade: websocket\r\n")
            append("Connection: Upgrade\r\n")
            append("Sec-WebSocket-Accept: $accept\r\n\r\n")
        }
        out.write(response.toByteArray(Charsets.US_ASCII))
        out.flush()
        return true
    }

    private fun readFrame(input: BufferedInputStream): String? {
        val b1 = input.read()
        val b2 = input.read()
        if (b1 == -1 || b2 == -1) return null
        val opcode = b1 and 0x0F
        if (opcode == 0x8) return null // Close frame

        val masked = (b2 and 0x80) != 0
        var len = (b2 and 0x7F).toLong()
        if (len == 126L) {
            len = (((input.read() and 0xFF) shl 8) or (input.read() and 0xFF)).toLong()
        } else if (len == 127L) {
            len = 0L
            repeat(8) { len = (len shl 8) or (input.read() and 0xFF).toLong() }
        }
        if (len < 0 || len > 2_000_000) return null

        val maskKey = if (masked) ByteArray(4) { input.read().toByte() } else null
        val payload = ByteArray(len.toInt())
        var offset = 0
        while (offset < payload.size) {
            val read = input.read(payload, offset, payload.size - offset)
            if (read == -1) return null
            offset += read
        }
        if (maskKey != null) {
            for (i in payload.indices) {
                payload[i] = (payload[i].toInt() xor maskKey[i % 4].toInt()).toByte()
            }
        }
        return if (opcode == 0x9) "" else String(payload, Charsets.UTF_8)
    }

    companion object {
        fun getLocalLanIp(): String {
            return runCatching {
                NetworkInterface.getNetworkInterfaces().toList()
                    .flatMap { it.inetAddresses.toList() }
                    .firstOrNull { !it.isLoopbackAddress && it is Inet4Address }
                    ?.hostAddress
            }.getOrNull() ?: "127.0.0.1"
        }

        fun generateRoomCode(): String {
            val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
            return (1..6).map { chars.random() }.joinToString("")
        }
    }
}
