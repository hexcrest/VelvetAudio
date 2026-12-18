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
import kotlinx.coroutines.async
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
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.max

data class ListenTogetherUiState(
    val isConnected: Boolean = false,
    val isConnecting: Boolean = false,
    val isHost: Boolean = false,
    val roomCode: String = "",
    val connectionAddress: String = "",
    val participants: List<String> = emptyList(),
    val clockOffsetMs: Long = 0L,
    val pingRttMs: Long = 0L,
    val lastReaction: String? = null,
    val statusText: String = "Not in a party",
    val errorMessage: String? = null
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
    private val mqttClient = MqttGlobalRelayClient(scope)
    private val instanceId = UUID.randomUUID().toString().replace("-", "").take(10)

    private val _state = MutableStateFlow(ListenTogetherUiState())
    val state: StateFlow<ListenTogetherUiState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<RemoteSyncEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<RemoteSyncEvent> = _events.asSharedFlow()

    private var wsJob: Job? = null
    private var globalJob: Job? = null
    private var activeSession: WebSocketSession? = null

    @Volatile
    private var clockOffsetMs: Long = 0L

    @Volatile
    private var activeMode: ListenTogetherMode = ListenTogetherMode.GLOBAL_RELAY

    @Volatile
    private var latestGlobalState: ListenTogetherPacket? = null

    private val globalParticipants = linkedSetOf<String>()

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
            activeMode = settings.mode
            val myName = settings.displayName.ifBlank { "Velvet Listener" }

            when (settings.mode) {
                ListenTogetherMode.GLOBAL_RELAY -> {
                    val code = generateRoomCode()
                    _state.value = ListenTogetherUiState(
                        isConnecting = true,
                        isHost = true,
                        roomCode = code,
                        statusText = "Creating global room $code..."
                    )
                    globalJob = scope.launch {
                        connectGlobalRelay(
                            roomCode = code,
                            isHost = true,
                            displayName = myName,
                            initialState = ListenTogetherPacket(
                                type = "room_state",
                                roomCode = code,
                                sender = myName,
                                originId = instanceId,
                                positionMs = positionMs,
                                anchorMs = System.currentTimeMillis(),
                                isPlaying = isPlaying,
                                currentIndex = currentIndex.coerceAtLeast(0),
                                track = currentTrack,
                                queue = queue,
                                participants = listOf(myName)
                            )
                        )
                    }
                }

                ListenTogetherMode.BUILT_IN_LAN -> {
                    _state.value = ListenTogetherUiState(
                        isConnecting = true,
                        isHost = true,
                        statusText = "Starting LAN party server..."
                    )
                    val packet = ListenTogetherPacket(
                        type = "create_room",
                        sender = myName,
                        originId = instanceId,
                        positionMs = positionMs,
                        anchorMs = System.currentTimeMillis(),
                        isPlaying = isPlaying,
                        currentIndex = currentIndex.coerceAtLeast(0),
                        track = currentTrack,
                        queue = queue
                    )
                    runCatching {
                        val code = lanServer.start(settings.lanPort, packet)
                        val ip = LanPartyServer.getLocalLanIp()
                        val addr = "ws://$ip:${settings.lanPort}"
                        _state.value = ListenTogetherUiState(
                            isConnected = true,
                            isConnecting = false,
                            isHost = true,
                            roomCode = code,
                            connectionAddress = addr,
                            participants = listOf(myName),
                            statusText = "Hosting LAN Party ($code)"
                        )
                    }.onFailure { err ->
                        _state.value = ListenTogetherUiState(
                            isConnected = false,
                            isConnecting = false,
                            statusText = "Could not start LAN host",
                            errorMessage = err.message ?: "Socket bind error"
                        )
                    }
                }

                ListenTogetherMode.CUSTOM_SERVER -> {
                    val code = generateRoomCode()
                    val packet = ListenTogetherPacket(
                        type = "create_room",
                        roomCode = code,
                        sender = myName,
                        originId = instanceId,
                        positionMs = positionMs,
                        anchorMs = System.currentTimeMillis(),
                        isPlaying = isPlaying,
                        currentIndex = currentIndex.coerceAtLeast(0),
                        track = currentTrack,
                        queue = queue
                    )
                    connectRemoteWebSocket(settings.customServerUrl, packet)
                }
            }
        }
    }

    fun joinParty(roomCode: String, customAddressOverride: String? = null) {
        val cleanCode = roomCode.trim().uppercase()
        if (cleanCode.length < 4) {
            _state.update {
                it.copy(
                    isConnecting = false,
                    statusText = "Enter a valid 6-character room code",
                    errorMessage = "Room code must be 6 characters."
                )
            }
            return
        }

        scope.launch {
            leaveParty()
            val settings = preferences.listenTogetherSettings.first()
            val myName = settings.displayName.ifBlank { "Velvet Listener" }
            val addressOverride = customAddressOverride?.trim()?.takeIf { it.isNotBlank() }

            if (addressOverride != null || settings.mode == ListenTogetherMode.CUSTOM_SERVER) {
                activeMode = ListenTogetherMode.CUSTOM_SERVER
                val targetUrl = addressOverride ?: settings.customServerUrl
                val packet = ListenTogetherPacket(
                    type = "join_room",
                    roomCode = cleanCode,
                    sender = myName,
                    originId = instanceId
                )
                connectRemoteWebSocket(targetUrl, packet)
            } else {
                activeMode = ListenTogetherMode.GLOBAL_RELAY
                _state.value = ListenTogetherUiState(
                    isConnecting = true,
                    isHost = false,
                    roomCode = cleanCode,
                    statusText = "Joining global room $cleanCode..."
                )
                globalJob = scope.launch {
                    connectGlobalRelay(
                        roomCode = cleanCode,
                        isHost = false,
                        displayName = myName,
                        initialState = null
                    )
                }
            }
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
            val myName = settings.displayName.ifBlank { "Velvet Listener" }
            val nowUtc = System.currentTimeMillis() + clockOffsetMs

            if (activeMode == ListenTogetherMode.GLOBAL_RELAY) {
                synchronized(globalParticipants) {
                    if (globalParticipants.isEmpty()) globalParticipants.add(myName)
                }
                val members = synchronized(globalParticipants) { globalParticipants.toList() }
                val pkt = ListenTogetherPacket(
                    type = "room_state",
                    roomCode = st.roomCode,
                    sender = myName,
                    originId = instanceId,
                    positionMs = positionMs,
                    anchorMs = nowUtc,
                    serverMs = nowUtc,
                    isPlaying = isPlaying,
                    currentIndex = currentIndex.coerceAtLeast(0),
                    track = currentTrack,
                    queue = queue.take(80),
                    participants = members
                )
                latestGlobalState = pkt
                val encoded = json.encodeToString(pkt)
                mqttClient.publish(stateTopic(st.roomCode), encoded, retain = true, qos = 1)
                mqttClient.publish(ctrlTopic(st.roomCode), encoded, retain = false, qos = 1)
            } else if (st.isHost && activeMode == ListenTogetherMode.BUILT_IN_LAN) {
                val pkt = ListenTogetherPacket(
                    type = "sync_state",
                    roomCode = st.roomCode,
                    sender = myName,
                    originId = instanceId,
                    positionMs = positionMs,
                    anchorMs = nowUtc,
                    isPlaying = isPlaying,
                    currentIndex = currentIndex.coerceAtLeast(0),
                    track = currentTrack,
                    queue = queue
                )
                lanServer.broadcastHostState(pkt)
            } else {
                val pkt = ListenTogetherPacket(
                    type = "sync_state",
                    roomCode = st.roomCode,
                    sender = myName,
                    originId = instanceId,
                    positionMs = positionMs,
                    anchorMs = nowUtc,
                    isPlaying = isPlaying,
                    currentIndex = currentIndex.coerceAtLeast(0),
                    track = currentTrack,
                    queue = queue
                )
                sendPacket(pkt)
            }
        }
    }

    fun sendReaction(emoji: String) {
        val st = _state.value
        if (!st.isConnected) return
        scope.launch {
            val settings = preferences.listenTogetherSettings.first()
            val myName = settings.displayName.ifBlank { "Velvet Listener" }
            val pkt = ListenTogetherPacket(
                type = "reaction",
                roomCode = st.roomCode,
                sender = myName,
                originId = instanceId,
                emoji = emoji
            )
            when {
                activeMode == ListenTogetherMode.GLOBAL_RELAY -> {
                    _state.update { it.copy(lastReaction = "$myName: $emoji") }
                    _events.emit(RemoteSyncEvent.Reaction(myName, emoji))
                    mqttClient.publish(reactTopic(st.roomCode), json.encodeToString(pkt), retain = false, qos = 0)
                }
                st.isHost && activeMode == ListenTogetherMode.BUILT_IN_LAN -> {
                    lanServer.broadcastHostState(pkt)
                }
                else -> sendPacket(pkt)
            }
        }
    }

    fun leaveParty() {
        val prev = _state.value
        if (prev.isConnected && prev.roomCode.isNotBlank() && activeMode == ListenTogetherMode.GLOBAL_RELAY) {
            val code = prev.roomCode
            val name = prev.participants.firstOrNull().orEmpty().ifBlank { "Listener" }
            scope.launch(Dispatchers.IO) {
                runCatching {
                    val leavePkt = ListenTogetherPacket(
                        type = "leave_room",
                        roomCode = code,
                        sender = name,
                        originId = instanceId
                    )
                    mqttClient.publish(ctrlTopic(code), json.encodeToString(leavePkt), retain = false, qos = 0)
                    delay(100)
                }
                mqttClient.disconnect()
            }
        } else {
            mqttClient.disconnect()
        }
        globalJob?.cancel()
        globalJob = null
        wsJob?.cancel()
        wsJob = null
        activeSession = null
        lanServer.stop()
        synchronized(globalParticipants) { globalParticipants.clear() }
        latestGlobalState = null
        clockOffsetMs = 0L
        _state.value = ListenTogetherUiState()
    }

    private suspend fun connectGlobalRelay(
        roomCode: String,
        isHost: Boolean,
        displayName: String,
        initialState: ListenTogetherPacket?
    ) {
        val clockDeferred = scope.async { MqttGlobalRelayClient.measureUtcClockOffsetMs() }
        val t0 = System.currentTimeMillis()
        val clientId = "va_${roomCode}_${instanceId}"

        val connectResult = mqttClient.connect(
            clientId = clientId,
            onMessage = { topic, payload ->
                scope.launch {
                    handleGlobalRelayMessage(roomCode, isHost, displayName, topic, payload)
                }
            },
            onDisconnected = { err ->
                if (_state.value.roomCode == roomCode && _state.value.isConnected) {
                    _state.update {
                        it.copy(
                            isConnected = false,
                            isConnecting = false,
                            statusText = "Disconnected from global relay",
                            errorMessage = err?.message
                        )
                    }
                }
            }
        )

        val broker = connectResult.getOrElse { err ->
            _state.value = ListenTogetherUiState(
                isConnected = false,
                isConnecting = false,
                isHost = isHost,
                roomCode = "",
                statusText = "Could not connect to global relay",
                errorMessage = err.message ?: "Check your internet connection and try again."
            )
            return
        }

        val rtt = (System.currentTimeMillis() - t0).coerceAtLeast(1L)
        clockOffsetMs = runCatching { clockDeferred.await() }.getOrDefault(0L)
        val nowUtc = System.currentTimeMillis() + clockOffsetMs

        synchronized(globalParticipants) {
            globalParticipants.clear()
            globalParticipants.add(displayName)
        }

        mqttClient.subscribe(roomWildcard(roomCode), qos = 1)

        if (isHost && initialState != null) {
            val statePkt = initialState.copy(
                type = "room_state",
                roomCode = roomCode,
                sender = displayName,
                originId = instanceId,
                anchorMs = nowUtc,
                serverMs = nowUtc,
                participants = listOf(displayName)
            )
            latestGlobalState = statePkt
            mqttClient.publish(stateTopic(roomCode), json.encodeToString(statePkt), retain = true, qos = 1)
            _state.value = ListenTogetherUiState(
                isConnected = true,
                isConnecting = false,
                isHost = true,
                roomCode = roomCode,
                connectionAddress = "Worldwide Party ($broker)",
                participants = listOf(displayName),
                clockOffsetMs = clockOffsetMs,
                pingRttMs = rtt,
                statusText = "Live Worldwide Party • 1 listening",
                errorMessage = null
            )
        } else {
            val joinPkt = ListenTogetherPacket(
                type = "join_room",
                roomCode = roomCode,
                sender = displayName,
                originId = instanceId,
                serverMs = nowUtc
            )
            mqttClient.publish(ctrlTopic(roomCode), json.encodeToString(joinPkt), retain = false, qos = 1)
            _state.value = ListenTogetherUiState(
                isConnected = true,
                isConnecting = false,
                isHost = false,
                roomCode = roomCode,
                connectionAddress = "Worldwide Party ($broker)",
                participants = listOf(displayName),
                clockOffsetMs = clockOffsetMs,
                pingRttMs = rtt,
                statusText = "Joined room $roomCode • Syncing with host...",
                errorMessage = null
            )
        }
    }

    private suspend fun handleGlobalRelayMessage(
        roomCode: String,
        isHost: Boolean,
        myName: String,
        topic: String,
        payload: String
    ) {
        val pkt = runCatching { json.decodeFromString<ListenTogetherPacket>(payload) }.getOrNull() ?: return
        if (pkt.originId == instanceId) return

        when {
            topic.endsWith("/react") || pkt.type == "reaction" -> {
                _state.update { it.copy(lastReaction = "${pkt.sender}: ${pkt.emoji}") }
                _events.emit(RemoteSyncEvent.Reaction(pkt.sender, pkt.emoji))
            }

            pkt.type == "join_room" -> {
                val joinedName = pkt.sender.ifBlank { "Guest" }
                val updatedMembers = synchronized(globalParticipants) {
                    globalParticipants.add(myName)
                    globalParticipants.add(joinedName)
                    globalParticipants.toList()
                }
                _state.update {
                    it.copy(
                        participants = updatedMembers,
                        statusText = "Synced • ${updatedMembers.size} listening"
                    )
                }
                if (isHost) {
                    val base = latestGlobalState ?: ListenTogetherPacket(
                        type = "room_state",
                        roomCode = roomCode,
                        sender = myName,
                        originId = instanceId
                    )
                    val nowUtc = System.currentTimeMillis() + clockOffsetMs
                    val elapsed = if (base.isPlaying && base.anchorMs > 0L) max(0L, nowUtc - base.anchorMs) else 0L
                    val updatedState = base.copy(
                        type = "room_state",
                        roomCode = roomCode,
                        sender = myName,
                        originId = instanceId,
                        positionMs = base.positionMs + elapsed,
                        anchorMs = nowUtc,
                        serverMs = nowUtc,
                        participants = updatedMembers
                    )
                    latestGlobalState = updatedState
                    mqttClient.publish(stateTopic(roomCode), json.encodeToString(updatedState), retain = true, qos = 1)
                }
            }

            pkt.type == "leave_room" -> {
                val leftName = pkt.sender
                val updatedMembers = synchronized(globalParticipants) {
                    globalParticipants.remove(leftName)
                    if (globalParticipants.isEmpty()) globalParticipants.add(myName)
                    globalParticipants.toList()
                }
                _state.update {
                    it.copy(
                        participants = updatedMembers,
                        statusText = "Synced • ${updatedMembers.size} listening"
                    )
                }
                if (isHost) {
                    latestGlobalState?.let { base ->
                        val nowUtc = System.currentTimeMillis() + clockOffsetMs
                        val elapsed = if (base.isPlaying && base.anchorMs > 0L) max(0L, nowUtc - base.anchorMs) else 0L
                        val updatedState = base.copy(
                            positionMs = base.positionMs + elapsed,
                            anchorMs = nowUtc,
                            serverMs = nowUtc,
                            participants = updatedMembers
                        )
                        latestGlobalState = updatedState
                        mqttClient.publish(stateTopic(roomCode), json.encodeToString(updatedState), retain = true, qos = 1)
                    }
                }
            }

            pkt.type == "room_state" || pkt.type == "sync_state" -> {
                latestGlobalState = pkt
                val updatedMembers = synchronized(globalParticipants) {
                    globalParticipants.addAll(pkt.participants)
                    globalParticipants.add(myName)
                    globalParticipants.toList()
                }
                handleIncomingPacket(pkt.copy(participants = updatedMembers))
            }
        }
    }

    private fun connectRemoteWebSocket(url: String, initialPacket: ListenTogetherPacket) {
        val normalizedUrl = if (url.startsWith("ws://") || url.startsWith("wss://")) url else "ws://$url"
        _state.update {
            it.copy(
                isConnecting = true,
                errorMessage = null,
                statusText = "Connecting to $normalizedUrl..."
            )
        }

        wsJob = scope.launch {
            runCatching {
                httpClient.webSocket(normalizedUrl) {
                    activeSession = this
                    send(Frame.Text(json.encodeToString(initialPacket)))
                    _state.update {
                        it.copy(
                            isConnected = true,
                            isConnecting = false,
                            isHost = initialPacket.type == "create_room",
                            roomCode = initialPacket.roomCode,
                            connectionAddress = normalizedUrl,
                            errorMessage = null,
                            statusText = "Connected to party"
                        )
                    }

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
                            if (pkt.originId == instanceId) continue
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
                        isConnecting = false,
                        statusText = "Connection failed",
                        errorMessage = err.message ?: "Unreachable WebSocket endpoint ($normalizedUrl)"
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
                        isConnecting = false,
                        errorMessage = null,
                        roomCode = pkt.roomCode.ifBlank { it.roomCode },
                        participants = pkt.participants.ifEmpty { it.participants },
                        statusText = "Synced • ${pkt.participants.size.coerceAtLeast(1)} listening"
                    )
                }

                if (pkt.queue.isNotEmpty() || pkt.track != null) {
                    suppressOutgoingUntilMs = System.currentTimeMillis() + 1800L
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
                _state.update {
                    it.copy(
                        isConnecting = false,
                        statusText = "Party error",
                        errorMessage = pkt.error
                    )
                }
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

    companion object {
        private const val CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        private fun generateRoomCode(): String =
            (1..6).map { CODE_ALPHABET.random() }.joinToString("")

        private fun roomWildcard(code: String) = "velvetaudio/v1/room/$code/#"
        private fun stateTopic(code: String) = "velvetaudio/v1/room/$code/state"
        private fun ctrlTopic(code: String) = "velvetaudio/v1/room/$code/ctrl"
        private fun reactTopic(code: String) = "velvetaudio/v1/room/$code/react"
    }
}
