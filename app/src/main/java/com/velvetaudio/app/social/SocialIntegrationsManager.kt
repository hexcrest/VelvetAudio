package com.velvetaudio.app.social

import com.velvetaudio.app.data.local.SocialIntegrationsState
import com.velvetaudio.app.data.local.VelvetPreferences
import com.velvetaudio.app.domain.model.Track
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.forms.submitForm
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.Parameters
import io.ktor.http.contentType
import io.ktor.websocket.Frame
import io.ktor.websocket.WebSocketSession
import io.ktor.websocket.readText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SocialIntegrationsManager @Inject constructor(
    private val httpClient: HttpClient,
    private val json: Json,
    private val preferences: VelvetPreferences
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var discordJob: Job? = null
    private var discordSession: WebSocketSession? = null
    private var lastTrackIdScrobbled: String? = null
    private var currentTrackStartEpochMs: Long = 0L

    fun onTrackStarted(track: Track, positionMs: Long, durationMs: Long, isPlaying: Boolean) {
        currentTrackStartEpochMs = System.currentTimeMillis() - positionMs
        if (lastTrackIdScrobbled != track.id) {
            lastTrackIdScrobbled = null
        }

        scope.launch {
            val social = preferences.socialIntegrations.first()
            if (social.discordEnabled && social.discordToken.isNotBlank()) {
                updateDiscordPresence(social, track, positionMs, durationMs, isPlaying)
            } else {
                disconnectDiscord()
            }

            if (isPlaying && social.lastFmEnabled && social.lastFmSessionKey.isNotBlank()) {
                sendLastFmNowPlaying(social, track)
            }

            if (isPlaying && social.listenBrainzEnabled && social.listenBrainzToken.isNotBlank()) {
                submitListenBrainz(social.listenBrainzToken, track, "playing_now")
            }
        }
    }

    fun onPlaybackProgress(track: Track, positionMs: Long, durationMs: Long, isPlaying: Boolean) {
        if (!isPlaying || durationMs <= 10_000L) return
        if (lastTrackIdScrobbled == track.id) return

        val thresholdMs = minOf(durationMs / 2L, 240_000L).coerceAtLeast(15_000L)
        if (positionMs >= thresholdMs) {
            lastTrackIdScrobbled = track.id
            scope.launch {
                val social = preferences.socialIntegrations.first()
                if (social.lastFmEnabled && social.lastFmSessionKey.isNotBlank()) {
                    sendLastFmScrobble(social, track, currentTrackStartEpochMs / 1000L)
                }
                if (social.listenBrainzEnabled && social.listenBrainzToken.isNotBlank()) {
                    submitListenBrainz(social.listenBrainzToken, track, "single", currentTrackStartEpochMs / 1000L)
                }
            }
        }
    }

    fun disconnectDiscord() {
        discordJob?.cancel()
        discordJob = null
        discordSession = null
    }

    private fun updateDiscordPresence(
        social: SocialIntegrationsState,
        track: Track,
        positionMs: Long,
        durationMs: Long,
        isPlaying: Boolean
    ) {
        val active = discordSession
        if (active != null && discordJob?.isActive == true) {
            scope.launch {
                runCatching {
                    active.send(Frame.Text(buildPresencePayload(track, positionMs, durationMs, isPlaying).toString()))
                }
            }
            return
        }

        discordJob?.cancel()
        discordJob = scope.launch {
            runCatching {
                httpClient.webSocket("wss://gateway.discord.gg/?v=10&encoding=json") {
                    discordSession = this
                    var heartbeatJob: Job? = null
                    try {
                        for (frame in incoming) {
                            val raw = (frame as? Frame.Text)?.readText() ?: continue
                            val obj = json.parseToJsonElement(raw).jsonObject
                            val op = obj["op"]?.jsonPrimitive?.intOrNull ?: continue
                            if (op == 10) {
                                val intervalMs = obj["d"]?.jsonObject?.get("heartbeat_interval")?.jsonPrimitive?.longOrNull ?: 41250L
                                heartbeatJob?.cancel()
                                heartbeatJob = launch {
                                    while (isActive) {
                                        send(Frame.Text("""{"op":1,"d":null}"""))
                                        delay(intervalMs)
                                    }
                                }
                                // Send IDENTIFY
                                val identify = buildJsonObject {
                                    put("op", 2)
                                    put("d", buildJsonObject {
                                        put("token", social.discordToken.trim())
                                        put("properties", buildJsonObject {
                                            put("os", "Android")
                                            put("browser", "VelvetAudio")
                                            put("device", "VelvetAudio")
                                        })
                                        put("presence", buildPresencePayload(track, positionMs, durationMs, isPlaying)["d"]!!)
                                    })
                                }
                                send(Frame.Text(identify.toString()))
                            }
                        }
                    } finally {
                        heartbeatJob?.cancel()
                        discordSession = null
                    }
                }
            }
        }
    }

    private fun buildPresencePayload(
        track: Track,
        positionMs: Long,
        durationMs: Long,
        isPlaying: Boolean
    ): JsonObject {
        val now = System.currentTimeMillis()
        val start = now - positionMs
        val end = if (durationMs > positionMs) start + durationMs else now + 180_000L
        return buildJsonObject {
            put("op", 3)
            put("d", buildJsonObject {
                put("since", now)
                put("status", "online")
                put("afk", false)
                putJsonArray("activities") {
                    if (isPlaying) {
                        addJsonObject {
                            put("name", "VelvetAudio")
                            put("type", 2) // Listening
                            put("details", track.title)
                            put("state", "by ${track.artist}")
                            put("timestamps", buildJsonObject {
                                put("start", start)
                                put("end", end)
                            })
                        }
                    }
                }
            })
        }
    }

    private suspend fun sendLastFmNowPlaying(social: SocialIntegrationsState, track: Track) {
        val params = sortedMapOf(
            "method" to "track.updateNowPlaying",
            "api_key" to social.lastFmApiKey,
            "sk" to social.lastFmSessionKey,
            "track" to track.title,
            "artist" to track.artist
        )
        if (track.album.isNotBlank()) params["album"] = track.album
        postLastFm(params, social.lastFmApiSecret)
    }

    private suspend fun sendLastFmScrobble(social: SocialIntegrationsState, track: Track, timestampSec: Long) {
        val params = sortedMapOf(
            "method" to "track.scrobble",
            "api_key" to social.lastFmApiKey,
            "sk" to social.lastFmSessionKey,
            "track" to track.title,
            "artist" to track.artist,
            "timestamp" to timestampSec.toString()
        )
        if (track.album.isNotBlank()) params["album"] = track.album
        postLastFm(params, social.lastFmApiSecret)
    }

    private suspend fun postLastFm(params: Map<String, String>, secret: String) {
        val sigBase = params.toSortedMap().entries.joinToString("") { "${it.key}${it.value}" } + secret
        val md5 = MessageDigest.getInstance("MD5").digest(sigBase.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

        runCatching {
            httpClient.submitForm(
                url = "https://ws.audioscrobbler.com/2.0/",
                formParameters = Parameters.build {
                    params.forEach { (k, v) -> append(k, v) }
                    append("api_sig", md5)
                    append("format", "json")
                }
            )
        }
    }

    private suspend fun submitListenBrainz(
        token: String,
        track: Track,
        listenType: String,
        listenedAtSec: Long? = null
    ) {
        val payload = buildJsonObject {
            put("listen_type", listenType)
            putJsonArray("payload") {
                addJsonObject {
                    if (listenedAtSec != null) put("listened_at", listenedAtSec)
                    put("track_metadata", buildJsonObject {
                        put("artist_name", track.artist)
                        put("track_name", track.title)
                        if (track.album.isNotBlank()) put("release_name", track.album)
                        put("additional_info", buildJsonObject {
                            put("media_player", "VelvetAudio")
                        })
                    })
                }
            }
        }
        runCatching {
            httpClient.post("https://api.listenbrainz.org/1/submit-listens") {
                header("Authorization", "Token ${token.trim()}")
                contentType(ContentType.Application.Json)
                setBody(payload.toString())
            }.body<String>()
        }
    }
}
