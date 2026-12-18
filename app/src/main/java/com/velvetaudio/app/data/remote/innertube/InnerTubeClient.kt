package com.velvetaudio.app.data.remote.innertube

import com.velvetaudio.app.data.local.AuthState
import com.velvetaudio.app.data.local.VelvetPreferences
import com.velvetaudio.app.domain.model.AudioSourceType
import com.velvetaudio.app.domain.model.AudioSpec
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

data class ResolvedStream(
    val url: String,
    val audioSpec: AudioSpec,
    val expiresAtMs: Long
)

@Singleton
class InnerTubeClient @Inject constructor(
    private val httpClient: HttpClient,
    private val json: Json,
    private val preferences: VelvetPreferences
) {
    companion object {
        private const val BASE_URL = "https://music.youtube.com/youtubei/v1"
        private const val ORIGIN = "https://music.youtube.com"
        private const val WEB_REMIX_VERSION = "1.20250115.01.00"
        private const val ANDROID_MUSIC_VERSION = "7.29.52"
        private const val IOS_MUSIC_VERSION = "7.29"
    }

    suspend fun browse(browseId: String, params: String? = null): JsonObject? {
        val body = buildJsonObject {
            put("context", webRemixContext())
            put("browseId", browseId)
            if (!params.isNullOrBlank()) put("params", params)
        }
        return postEndpoint("browse", body, clientNameHeader = "67", clientVersion = WEB_REMIX_VERSION)
    }

    suspend fun search(query: String, params: String? = null): JsonObject? {
        val body = buildJsonObject {
            put("context", webRemixContext())
            put("query", query)
            if (!params.isNullOrBlank()) put("params", params)
        }
        return postEndpoint("search", body, clientNameHeader = "67", clientVersion = WEB_REMIX_VERSION)
    }

    suspend fun next(videoId: String?, playlistId: String? = null, params: String? = null): JsonObject? {
        val body = buildJsonObject {
            put("context", webRemixContext())
            if (!videoId.isNullOrBlank()) put("videoId", videoId)
            if (!playlistId.isNullOrBlank()) put("playlistId", playlistId)
            if (!params.isNullOrBlank()) put("params", params)
            put("isAudioOnly", true)
        }
        return postEndpoint("next", body, clientNameHeader = "67", clientVersion = WEB_REMIX_VERSION)
    }

    suspend fun resolveAudioStream(videoId: String, dataSaver: Boolean): ResolvedStream? {
        // Try ANDROID_MUSIC first (returns direct URLs cleanly for Opus 251 / AAC 141 / M4A 140),
        // then IOS_MUSIC, then ANDROID_VR, then WEB_REMIX fallback.
        val clients = listOf(
            ClientProfile(
                name = "ANDROID_MUSIC",
                version = ANDROID_MUSIC_VERSION,
                headerId = "21",
                userAgent = "com.google.android.apps.youtube.music/7.29.52 (Linux; U; Android 14) gzip",
                context = androidMusicContext()
            ),
            ClientProfile(
                name = "IOS_MUSIC",
                version = IOS_MUSIC_VERSION,
                headerId = "26",
                userAgent = "com.google.ios.youtubemusic/7.29 (iPhone16,2; U; CPU iOS 18_1 like Mac OS X)",
                context = iosMusicContext()
            ),
            ClientProfile(
                name = "ANDROID_VR",
                version = "1.60.19",
                headerId = "28",
                userAgent = "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; Quest 3 Build/SQ3A.220605.009.A1) gzip",
                context = androidVrContext()
            ),
            ClientProfile(
                name = "WEB_REMIX",
                version = WEB_REMIX_VERSION,
                headerId = "67",
                userAgent = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36",
                context = webRemixContext()
            )
        )

        for (profile in clients) {
            val body = buildJsonObject {
                put("context", profile.context)
                put("videoId", videoId)
                put("contentCheckOk", true)
                put("racyCheckOk", true)
            }
            val response = postEndpoint(
                endpoint = "player",
                body = body,
                clientNameHeader = profile.headerId,
                clientVersion = profile.version,
                userAgentOverride = profile.userAgent
            ) ?: continue

            val status = response["playabilityStatus"]?.jsonObject
                ?.get("status")?.jsonPrimitive?.contentOrNull
            if (status != null && status != "OK" && status != "LIVE_STREAM_OFFLINE") {
                continue
            }

            val streamingData = response["streamingData"]?.jsonObject ?: continue
            val adaptive = streamingData["adaptiveFormats"]?.jsonArray ?: JsonArray(emptyList())
            val formats = streamingData["formats"]?.jsonArray ?: JsonArray(emptyList())
            val expiresSec = streamingData["expiresInSeconds"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 18000L

            val selected = selectBestAudioFormat(adaptive + formats, dataSaver)
            if (selected != null) {
                return selected.copy(expiresAtMs = System.currentTimeMillis() + (expiresSec * 1000L) - 60_000L)
            }
        }
        return null
    }

    private fun selectBestAudioFormat(formats: List<JsonElement>, dataSaver: Boolean): ResolvedStream? {
        data class Candidate(
            val url: String,
            val itag: Int,
            val mimeType: String,
            val bitrateBps: Int,
            val sampleRate: Int,
            val channels: Int
        )

        val candidates = formats.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val mime = obj["mimeType"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            if (!mime.startsWith("audio/")) return@mapNotNull null
            val directUrl = obj["url"]?.jsonPrimitive?.contentOrNull
            if (directUrl.isNullOrBlank()) return@mapNotNull null

            val itag = obj["itag"]?.jsonPrimitive?.intOrNull ?: 0
            val bitrate = obj["averageBitrate"]?.jsonPrimitive?.intOrNull
                ?: obj["bitrate"]?.jsonPrimitive?.intOrNull
                ?: 128_000
            val sr = obj["audioSampleRate"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
                ?: if (mime.contains("opus", ignoreCase = true)) 48000 else 44100
            val channels = obj["audioChannels"]?.jsonPrimitive?.intOrNull ?: 2
            Candidate(directUrl, itag, mime, bitrate, sr, channels)
        }

        if (candidates.isEmpty()) return null

        val chosen = if (dataSaver) {
            // Data Saver: pick 48-70 kbps stream (itag 249, 250, 139) if present
            candidates.minByOrNull { it.bitrateBps }!!
        } else {
            // Filter out low-quality 48/64 kbps unless nothing higher exists
            val highQualityPool = candidates.filter { it.bitrateBps >= 85_000 && it.itag !in setOf(139, 249, 250, 599, 600) }
                .ifEmpty { candidates }

            // Preference order:
            // 1. Opus 774 / AAC 141 (256 kbps Premium)
            // 2. Opus 251 (~160 kbps VBR)
            // 3. M4A / AAC 140 (128 kbps)
            // 4. Highest bitrate remaining
            highQualityPool.firstOrNull { it.itag == 774 }
                ?: highQualityPool.firstOrNull { it.itag == 141 }
                ?: highQualityPool.firstOrNull { it.itag == 251 }
                ?: highQualityPool.firstOrNull { it.itag == 140 }
                ?: highQualityPool.maxByOrNull { it.bitrateBps }!!
        }

        val isOpus = chosen.mimeType.contains("opus", ignoreCase = true)
        val isAac = chosen.mimeType.contains("mp4a", ignoreCase = true) || chosen.mimeType.contains("audio/mp4", ignoreCase = true)
        val codecLabel = when {
            isOpus -> "Opus"
            chosen.itag == 141 -> "AAC"
            isAac -> "M4A"
            else -> chosen.mimeType.substringAfter("audio/").substringBefore(";").uppercase()
        }
        val container = if (chosen.mimeType.contains("webm")) "webm" else "m4a"
        val kbps = (chosen.bitrateBps / 1000).coerceAtLeast(32)

        return ResolvedStream(
            url = chosen.url,
            audioSpec = AudioSpec(
                codec = codecLabel,
                bitrateKbps = kbps,
                sampleRateHz = chosen.sampleRate,
                bitDepth = 16,
                channelCount = chosen.channels,
                isLossless = false,
                sourceType = AudioSourceType.YOUTUBE_MUSIC,
                container = container,
                itag = chosen.itag
            ),
            expiresAtMs = 0L
        )
    }

    private suspend fun postEndpoint(
        endpoint: String,
        body: JsonObject,
        clientNameHeader: String,
        clientVersion: String,
        userAgentOverride: String? = null
    ): JsonObject? {
        val auth: AuthState = preferences.authState.first()
        return runCatching {
            val responseText: String = httpClient.post("$BASE_URL/$endpoint?prettyPrint=false") {
                contentType(ContentType.Application.Json)
                header("Origin", ORIGIN)
                header("Referer", "$ORIGIN/")
                header("X-Origin", ORIGIN)
                header("X-YouTube-Client-Name", clientNameHeader)
                header("X-YouTube-Client-Version", clientVersion)
                header(
                    "User-Agent",
                    userAgentOverride
                        ?: "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
                )
                if (auth.isLoggedIn) {
                    header("Cookie", auth.cookieHeader)
                    header("Authorization", buildSapisidHash(auth.sapisid))
                    header("X-Goog-AuthUser", "0")
                }
                setBody(body.toString())
            }.body()
            json.parseToJsonElement(responseText).jsonObject
        }.getOrNull()
    }

    private fun buildSapisidHash(sapisid: String): String {
        val ts = System.currentTimeMillis() / 1000L
        val input = "$ts $sapisid $ORIGIN"
        val digest = MessageDigest.getInstance("SHA-1").digest(input.toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02x".format(it) }
        return "SAPISIDHASH ${ts}_$hex"
    }

    private fun webRemixContext(): JsonObject = buildJsonObject {
        put("client", buildJsonObject {
            put("clientName", "WEB_REMIX")
            put("clientVersion", WEB_REMIX_VERSION)
            put("hl", "en")
            put("gl", "US")
        })
    }

    private fun androidMusicContext(): JsonObject = buildJsonObject {
        put("client", buildJsonObject {
            put("clientName", "ANDROID_MUSIC")
            put("clientVersion", ANDROID_MUSIC_VERSION)
            put("androidSdkVersion", 34)
            put("hl", "en")
            put("gl", "US")
        })
    }

    private fun iosMusicContext(): JsonObject = buildJsonObject {
        put("client", buildJsonObject {
            put("clientName", "IOS_MUSIC")
            put("clientVersion", IOS_MUSIC_VERSION)
            put("deviceModel", "iPhone16,2")
            put("osVersion", "18.1")
            put("hl", "en")
            put("gl", "US")
        })
    }

    private fun androidVrContext(): JsonObject = buildJsonObject {
        put("client", buildJsonObject {
            put("clientName", "ANDROID_VR")
            put("clientVersion", "1.60.19")
            put("deviceMake", "Oculus")
            put("deviceModel", "Quest 3")
            put("osName", "Android")
            put("osVersion", "12L")
            put("androidSdkVersion", 32)
            put("hl", "en")
            put("gl", "US")
        })
    }

    private data class ClientProfile(
        val name: String,
        val version: String,
        val headerId: String,
        val userAgent: String,
        val context: JsonObject
    )
}
