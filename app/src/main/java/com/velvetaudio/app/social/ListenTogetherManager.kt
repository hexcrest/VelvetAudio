package com.velvetaudio.app.social

import com.velvetaudio.app.data.local.ListenTogetherMode
import com.velvetaudio.app.data.local.VelvetPreferences
import com.velvetaudio.app.domain.model.Track
import io.ktor.client.HttpClient
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.websocket.Frame
import io.ktor.websocket.WebSocketSession
import io.ktor.websocket.readText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.max

data class ListenTogetherUiState(
    val isConnected: Boolean = false,
    val isHost: Boolean = false,
    val roomCode: String = "",
    val connectionAddress: String = "",
    val participants: List<String> = emptyList(),
    val clockOffsetMs: Long = 0L,
    val pingRttMs: Long = 0L,
    val lastReaction: String? = null,
    val statusText: String = "Not in a party"
)

sealed interface RemoteSyncEvent {
    data class ApplyRoomState(
        val queue: List<Track>,
        val currentIndex: Int,
        val targetPositionMs: Long,
        val isPlaying: Boolean,
        val updatedBy: String
    ) : RemoteSyncEvent

    data class Reaction(val sender: String, val emoji: String) : RemoteSyncEvent
}

@Singleton
class ListenTogetherManager @Inject constructor(
    private val httpClient: HttpClient,
    private val json: Json,
    private val preferences: VelvetPreferences
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lanServer = LanPartyServer(json)

    private val _state = MutableStateFlow(ListenTogetherUiState())
    val state: StateFlow<ListenTogetherUiState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<RemoteSyncEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<RemoteSyncEvent> = _events.asSharedFlow()

    private var wsJob: Job? = null
    private var activeSession: WebSocketSession? = null

    @Volatile
    private var clockOffsetMs: Long = 0L

    @Volatile
    var suppressOutgoingUntilMs: Long = 0L
        private set

    fun createParty(
        currentTrack: Track?,
        queue: List<Track>,
        currentIndex: Int,
        positionMs: Long,
        isPlaying: Boolean
    ) {
        scope.launch {
            leaveParty()
            val settings = preferences.listenTogetherSettings.first()
            val packet = ListenTogetherPacket(
                type = "create_room",
                sender = settings.displayName,
                positionMs = positionMs,
                anchorMs = System.currentTimeMillis(),
                isPlaying = isPlaying,
                currentIndex = currentIndex.coerceAtLeast(0),
                track = currentTrack,
                queue = queue
            )

            if (settings.mode == ListenTogetherMode.BUILT_IN_LAN) {
                runCatching {
                    val code = lanServer.start(settings.lanPort, packet)
                    val ip = LanPartyServer.getLocalLanIp()
                    val addr = "ws://$ip:${settings.lanPort}"
                    _state.value = ListenTogetherUiState(
                        isConnected = true,
                        isHost = true,
                        roomCode = code,
                        connectionAddress = addr,
                        participants = listOf(settings.displayName),
                        statusText = "Hosting LAN Party ($code)"
                    )
                }.onFailure { err ->
                    _state.update { it.copy(statusText = "Host error: ${err.message}") }
                }
            } else {
                connectRemoteWebSocket(settings.customServerUrl, packet)
            }
        }
    }

    fun joinParty(roomCode: String, customAddressOverride: String? = null) {
        scope.launch {
            leaveParty()
            val settings = preferences.listenTogetherSettings.first()
            val targetUrl = customAddressOverride?.takeIf { it.isNotBlank() } ?: settings.customServerUrl
            val packet = ListenTogetherPacket(
                type = "join_room",
                roomCode = roomCode.trim().uppercase(),
                sender = settings.displayName
            )
            connectRemoteWebSocket(targetUrl, packet)
        }
    }

    fun broadcastPlaybackChange(
        currentTrack: Track?,
        queue: List<Track>,
        currentIndex: Int,
        positionMs: Long,
        isPlaying: Boolean
    ) {
        val st = _state.value
        if (!st.isConnected) return
        if (System.currentTimeMillis() < suppressOutgoingUntilMs) return

        scope.launch {
            val settings = preferences.listenTogetherSettings.first()
            val now = System.currentTimeMillis() + clockOffsetMs
            val pkt = ListenTogetherPacket(
                type = "sync_state",
                roomCode = st.roomCode,
                sender = settings.displayName,
                positionMs = positionMs,
                anchorMs = now,
                isPlaying = isPlaying,
                currentIndex = currentIndex.coerceAtLeast(0),
                track = currentTrack,
                queue = queue
            )
            if (st.isHost && settings.mode == ListenTogetherMode.BUILT_IN_LAN) {
                lanServer.broadcastHostState(pkt)
            } else {
                sendPacket(pkt)
            }
        }
    }

    fun sendReaction(emoji: String) {
        val st = _state.value
        if (!st.isConnected) return
        scope.launch {
            val settings = preferences.listenTogetherSettings.first()
            val pkt = ListenTogetherPacket(
                type = "reaction",
                roomCode = st.roomCode,
                sender = settings.displayName,
                emoji = emoji
            )
            if (st.isHost && preferences.listenTogetherSettings.first().mode == ListenTogetherMode.BUILT_IN_LAN) {
                lanServer.broadcastHostState(pkt)
            } else {
                sendPacket(pkt)
            }
        }
    }

    fun leaveParty() {
        wsJob?.cancel()
        wsJob = null
        activeSession = null
        lanServer.stop()
        clockOffsetMs = 0L
        _state.value = ListenTogetherUiState()
    }

    private fun connectRemoteWebSocket(url: String, initialPacket: ListenTogetherPacket) {
        val normalizedUrl = if (url.startsWith("ws://") || url.startsWith("wss://")) url else "ws://$url"
        _state.update { it.copy(statusText = "Connecting to $normalizedUrl...") }

        wsJob = scope.launch {
            runCatching {
                httpClient.webSocket(normalizedUrl) {
                    activeSession = this
                    send(Frame.Text(json.encodeToString(initialPacket)))
                    _state.update {
                        it.copy(
                            isConnected = true,
                            isHost = initialPacket.type == "create_room",
                            roomCode = initialPacket.roomCode,
                            connectionAddress = normalizedUrl,
                            statusText = "Connected to party"
                        )
                    }

                    // NTP-style clock sync ping loop
                    val pingJob = launch {
                        while (isActive) {
                            send(
                                Frame.Text(
                                    json.encodeToString(
                                        ListenTogetherPacket(
                                            type = "ping",
                                            clientMs = System.currentTimeMillis()
                                        )
                                    )
                                )
                            )
                            delay(3500L)
                        }
                    }

                    try {
                        for (frame in incoming) {
                            val text = (frame as? Frame.Text)?.readText() ?: continue
                            val pkt = runCatching { json.decodeFromString<ListenTogetherPacket>(text) }
                                .getOrNull() ?: continue
                            handleIncomingPacket(pkt)
                        }
                    } finally {
                        pingJob.cancel()
                    }
                }
            }.onFailure { err ->
                _state.update {
                    it.copy(
                        isConnected = false,
                        statusText = "Connection failed: ${err.message ?: "Unreachable"}"
                    )
                }
            }
            activeSession = null
        }
    }

    private suspend fun handleIncomingPacket(pkt: ListenTogetherPacket) {
        when (pkt.type) {
            "pong" -> {
                val now = System.currentTimeMillis()
                val rtt = (now - pkt.clientMs).coerceAtLeast(0L)
                val offset = pkt.serverMs - (pkt.clientMs + rtt / 2L)
                clockOffsetMs = offset
                _state.update { it.copy(clockOffsetMs = offset, pingRttMs = rtt) }
            }
            "room_state", "sync_state" -> {
                val serverNow = System.currentTimeMillis() + clockOffsetMs
                val elapsed = if (pkt.isPlaying && pkt.anchorMs > 0L) max(0L, serverNow - pkt.anchorMs) else 0L
                val targetPos = pkt.positionMs + elapsed

                _state.update {
                    it.copy(
                        isConnected = true,
                        roomCode = pkt.roomCode.ifBlank { it.roomCode },
                        participants = pkt.participants.ifEmpty { it.participants },
                        statusText = "Synced • ${pkt.participants.size.coerceAtLeast(1)} listening"
                    )
                }

                if (pkt.queue.isNotEmpty() || pkt.track != null) {
                    suppressOutgoingUntilMs = System.currentTimeMillis() + 1200L
                    val queue = pkt.queue.ifEmpty { listOfNotNull(pkt.track) }
                    _events.emit(
                        RemoteSyncEvent.ApplyRoomState(
                            queue = queue,
                            currentIndex = pkt.currentIndex.coerceIn(0, queue.lastIndex.coerceAtLeast(0)),
                            targetPositionMs = targetPos,
                            isPlaying = pkt.isPlaying,
                            updatedBy = pkt.sender
                        )
                    )
                }
            }
            "reaction" -> {
                _state.update { it.copy(lastReaction = "${pkt.sender}: ${pkt.emoji}") }
                _events.emit(RemoteSyncEvent.Reaction(pkt.sender, pkt.emoji))
            }
            "error" -> {
                _state.update { it.copy(statusText = "Party error: ${pkt.error}") }
            }
        }
    }

    private suspend fun sendPacket(packet: ListenTogetherPacket) {
        val session = activeSession ?: return
        runCatching {
            session.send(Frame.Text(json.encodeToString(packet)))
        }
    }

    fun shouldCorrectDrift(localPositionMs: Long, targetPositionMs: Long, toleranceMs: Int): Boolean {
        return abs(localPositionMs - targetPositionMs) > toleranceMs
    }
}
