package com.velvetaudio.app.data.remote.innertube

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.velvetaudio.app.data.local.AudioQualityTier
import com.velvetaudio.app.data.local.AuthState
import com.velvetaudio.app.data.local.VelvetPreferences
import com.velvetaudio.app.domain.model.AudioSourceType
import com.velvetaudio.app.domain.model.AudioSpec
import dagger.hilt.android.qualifiers.ApplicationContext
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

data class ResolvedStream(
    val url: String,
    val audioSpec: AudioSpec,
    val expiresAtMs: Long,
    val resolvedTitle: String? = null,
    val resolvedArtist: String? = null,
    val resolvedDurationMs: Long = 0L
)

@Singleton
class InnerTubeClient @Inject constructor(
    @ApplicationContext private val context: Context,
    private val httpClient: HttpClient,
    private val json: Json,
    private val preferences: VelvetPreferences,
    private val newPipeResolver: NewPipeStreamResolver
) {
    companion object {
        private const val MUSIC_BASE_URL = "https://music.youtube.com/youtubei/v1"
        private const val WWW_BASE_URL = "https://www.youtube.com/youtubei/v1"
        private const val MUSIC_ORIGIN = "https://music.youtube.com"
        private const val WWW_ORIGIN = "https://www.youtube.com"
        private const val WEB_REMIX_VERSION = "1.20250115.01.00"
        private const val ANDROID_MUSIC_VERSION = "7.29.52"
        private const val IOS_VERSION = "20.10.4"
        private const val ANDROID_VERSION = "20.10.38"
    }

    @Volatile
    private var cachedVisitorData: String = ""

    suspend fun ensureVisitorData(): String {
        if (cachedVisitorData.isNotBlank()) return cachedVisitorData
        val stored = preferences.authState.first().visitorData
        if (stored.isNotBlank()) {
            cachedVisitorData = stored
            return stored
        }
        val fetched = runCatching {
            val html: String = httpClient.get(MUSIC_ORIGIN) {
                header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36")
            }.body()
            Regex(""""VISITOR_DATA":"([^"]+)"""").find(html)?.groupValues?.getOrNull(1).orEmpty()
        }.getOrDefault("")
        if (fetched.isNotBlank()) {
            cachedVisitorData = fetched
            preferences.saveVisitorData(fetched)
        }
        return cachedVisitorData
    }

    suspend fun browse(browseId: String, params: String? = null, continuation: String? = null): JsonObject? {
        val visitor = ensureVisitorData()
        val body = buildJsonObject {
            put("context", webRemixContext(visitor))
            if (continuation.isNullOrBlank()) {
                put("browseId", browseId)
                if (!params.isNullOrBlank()) put("params", params)
            }
        }
        return postEndpoint(
            endpoint = "browse",
            body = body,
            clientNameHeader = "67",
            clientVersion = WEB_REMIX_VERSION,
            visitorData = visitor,
            continuation = continuation
        )
    }

    suspend fun search(query: String, params: String? = null): JsonObject? {
        val visitor = ensureVisitorData()
        val body = buildJsonObject {
            put("context", webRemixContext(visitor))
            put("query", query)
            if (!params.isNullOrBlank()) put("params", params)
        }
        return postEndpoint("search", body, clientNameHeader = "67", clientVersion = WEB_REMIX_VERSION, visitorData = visitor)
    }

    suspend fun next(videoId: String?, playlistId: String? = null, params: String? = null): JsonObject? {
        val visitor = ensureVisitorData()
        val body = buildJsonObject {
            put("context", webRemixContext(visitor))
            if (!videoId.isNullOrBlank()) put("videoId", videoId)
            if (!playlistId.isNullOrBlank()) put("playlistId", playlistId)
            if (!params.isNullOrBlank()) put("params", params)
            put("isAudioOnly", true)
        }
        return postEndpoint("next", body, clientNameHeader = "67", clientVersion = WEB_REMIX_VERSION, visitorData = visitor)
    }

    suspend fun accountMenu(): JsonObject? {
        val auth = preferences.authState.first()
        if (!auth.isLoggedIn) return null
        val visitor = ensureVisitorData()
        val body = buildJsonObject {
            put("context", webRemixContext(visitor))
        }
        return postEndpoint("account/account_menu", body, clientNameHeader = "67", clientVersion = WEB_REMIX_VERSION, visitorData = visitor)
    }

    suspend fun setLikeStatus(videoId: String, like: Boolean): Boolean {
        val auth = preferences.authState.first()
        if (!auth.isLoggedIn) return false
        val visitor = ensureVisitorData()
        val body = buildJsonObject {
            put("context", webRemixContext(visitor))
            put("target", buildJsonObject { put("videoId", videoId) })
        }
        val endpoint = if (like) "like/like" else "like/removelike"
        return postEndpoint(endpoint, body, clientNameHeader = "67", clientVersion = WEB_REMIX_VERSION, visitorData = visitor) != null
    }

    suspend fun addVideoToYouTubePlaylist(playlistId: String, videoId: String): Boolean {
        val auth = preferences.authState.first()
        if (!auth.isLoggedIn) return false
        val visitor = ensureVisitorData()
        val cleanId = playlistId.removePrefix("VL")
        val body = buildJsonObject {
            put("context", webRemixContext(visitor))
            put("playlistId", cleanId)
            putJsonArray("actions") {
                addJsonObject {
                    put("action", "ACTION_ADD_VIDEO")
                    put("addedVideoId", videoId)
                }
            }
        }
        val resp = postEndpoint(
            "browse/edit_playlist",
            body,
            clientNameHeader = "67",
            clientVersion = WEB_REMIX_VERSION,
            visitorData = visitor
        ) ?: return false
        val status = resp["status"]?.jsonPrimitive?.contentOrNull
        return status == null || !status.equals("STATUS_FAILED", ignoreCase = true)
    }

    suspend fun createYouTubePlaylist(title: String, description: String = ""): String? {
        val auth = preferences.authState.first()
        if (!auth.isLoggedIn) return null
        val visitor = ensureVisitorData()
        val body = buildJsonObject {
            put("context", webRemixContext(visitor))
            put("title", title.trim().ifBlank { "Untitled Playlist" })
            if (description.isNotBlank()) put("description", description.trim())
            put("privacyStatus", "PRIVATE")
        }
        val resp = postEndpoint(
            "playlist/create",
            body,
            clientNameHeader = "67",
            clientVersion = WEB_REMIX_VERSION,
            visitorData = visitor
        ) ?: return null
        val id = resp["playlistId"]?.jsonPrimitive?.contentOrNull ?: return null
        return if (id.startsWith("VL")) id else "VL$id"
    }

    suspend fun resolveAudioStream(videoId: String): ResolvedStream? {
        val prefs = preferences.playbackPreferences.first()
        val auth = preferences.authState.first()
        val isWifi = isOnUnmeteredNetwork()
        val qualityTier = if (isWifi) prefs.wifiQuality else prefs.mobileQuality
        val visitor = ensureVisitorData()

        val iosProfile = ClientProfile(
            name = "IOS",
            version = IOS_VERSION,
            headerId = "5",
            userAgent = "com.google.ios.youtube/$IOS_VERSION (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X)",
            context = iosContext(visitor),
            baseUrl = WWW_BASE_URL,
            origin = WWW_ORIGIN,
            sendAuth = false
        )
        val androidProfile = ClientProfile(
            name = "ANDROID",
            version = ANDROID_VERSION,
            headerId = "3",
            userAgent = "com.google.android.youtube/$ANDROID_VERSION (Linux; U; Android 14) gzip",
            context = androidContext(visitor),
            baseUrl = WWW_BASE_URL,
            origin = WWW_ORIGIN,
            sendAuth = false
        )
        val androidMusicProfile = ClientProfile(
            name = "ANDROID_MUSIC",
            version = ANDROID_MUSIC_VERSION,
            headerId = "21",
            userAgent = "com.google.android.apps.youtube.music/$ANDROID_MUSIC_VERSION (Linux; U; Android 14) gzip",
            context = androidMusicContext(visitor),
            baseUrl = MUSIC_BASE_URL,
            origin = MUSIC_ORIGIN,
            sendAuth = true
        )
        val androidVrProfile = ClientProfile(
            name = "ANDROID_VR",
            version = "1.60.19",
            headerId = "28",
            userAgent = "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; Quest 3 Build/SQ3A.220605.009.A1) gzip",
            context = androidVrContext(),
            baseUrl = WWW_BASE_URL,
            origin = WWW_ORIGIN,
            sendAuth = false
        )

        // 1. When logged in, try ANDROID_MUSIC first (for Premium AAC 141 / Opus 774) and probe it
        if (auth.isLoggedIn) {
            tryResolveProfile(androidMusicProfile, videoId, qualityTier, visitor)?.let { candidate ->
                if (newPipeResolver.probeStreamUrl(candidate.url)) return candidate
            }
        }

        // 2. Use NewPipeExtractor (handles signatureCipher, n-parameter, and latest client fallbacks) + probe
        newPipeResolver.resolve(videoId, qualityTier)?.let { return it }

        // 3. Direct InnerTube client fallbacks with probe (first full probe, then 0-32KB fallback)
        val fallbackClients = listOf(iosProfile, androidProfile, androidVrProfile)
        var firstRangeFallback: ResolvedStream? = null
        for (profile in fallbackClients) {
            val candidate = tryResolveProfile(profile, videoId, qualityTier, visitor) ?: continue
            if (newPipeResolver.probeStreamUrl(candidate.url)) {
                return candidate
            }
            if (firstRangeFallback == null) {
                firstRangeFallback = candidate
            }
        }
        return firstRangeFallback
    }

    private suspend fun tryResolveProfile(
        profile: ClientProfile,
        videoId: String,
        qualityTier: AudioQualityTier,
        visitor: String
    ): ResolvedStream? {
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
            userAgentOverride = profile.userAgent,
            visitorData = visitor,
            baseUrl = profile.baseUrl,
            origin = profile.origin,
            sendAuth = profile.sendAuth
        ) ?: return null

        val status = response["playabilityStatus"]?.jsonObject
            ?.get("status")?.jsonPrimitive?.contentOrNull
        if (status != null && status != "OK" && status != "LIVE_STREAM_OFFLINE") {
            return null
        }

        val streamingData = response["streamingData"]?.jsonObject ?: return null
        val adaptive = streamingData["adaptiveFormats"]?.jsonArray ?: JsonArray(emptyList())
        val formats = streamingData["formats"]?.jsonArray ?: JsonArray(emptyList())
        val expiresSec = streamingData["expiresInSeconds"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 18000L

        val selected = selectAudioFormat(adaptive + formats, qualityTier) ?: return null
        val videoDetails = response["videoDetails"]?.jsonObject
        val vdTitle = videoDetails?.get("title")?.jsonPrimitive?.contentOrNull
        val vdAuthor = videoDetails?.get("author")?.jsonPrimitive?.contentOrNull
            ?.replace(Regex("""\s*-\s*Topic$""", RegexOption.IGNORE_CASE), "")
            ?.trim()
        val vdDurMs = (videoDetails?.get("lengthSeconds")?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L) * 1000L

        return selected.copy(
            expiresAtMs = System.currentTimeMillis() + (expiresSec * 1000L) - 60_000L,
            resolvedTitle = vdTitle,
            resolvedArtist = vdAuthor,
            resolvedDurationMs = vdDurMs
        )
    }

    private fun selectAudioFormat(formats: List<JsonElement>, tier: AudioQualityTier): ResolvedStream? {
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

        val chosen = when (tier) {
            AudioQualityTier.DATA_SAVER -> {
                candidates.minByOrNull { it.bitrateBps }!!
            }
            AudioQualityTier.NORMAL -> {
                candidates.firstOrNull { it.itag == 140 }
                    ?: candidates.filter { it.bitrateBps in 90_000..150_000 }.maxByOrNull { it.bitrateBps }
                    ?: candidates.maxByOrNull { it.bitrateBps }!!
            }
            AudioQualityTier.AUTO_HIGHEST, AudioQualityTier.HIGH -> {
                val highPool = candidates.filter { it.bitrateBps >= 85_000 && it.itag !in setOf(139, 249, 250, 599, 600) }
                    .ifEmpty { candidates }
                highPool.firstOrNull { it.itag == 774 }
                    ?: highPool.firstOrNull { it.itag == 141 }
                    ?: highPool.firstOrNull { it.itag == 251 }
                    ?: highPool.firstOrNull { it.itag == 140 }
                    ?: highPool.maxByOrNull { it.bitrateBps }!!
            }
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

    private fun isOnUnmeteredNetwork(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val net = cm.activeNetwork ?: return true
        val caps = cm.getNetworkCapabilities(net) ?: return true
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    private suspend fun postEndpoint(
        endpoint: String,
        body: JsonObject,
        clientNameHeader: String,
        clientVersion: String,
        userAgentOverride: String? = null,
        visitorData: String = "",
        continuation: String? = null,
        baseUrl: String = MUSIC_BASE_URL,
        origin: String = MUSIC_ORIGIN,
        sendAuth: Boolean = true
    ): JsonObject? {
        val auth: AuthState = preferences.authState.first()
        return runCatching {
            val responseText: String = httpClient.post("$baseUrl/$endpoint") {
                parameter("prettyPrint", "false")
                if (!continuation.isNullOrBlank()) {
                    parameter("continuation", continuation)
                    parameter("type", "next")
                }
                contentType(ContentType.Application.Json)
                header("Origin", origin)
                header("Referer", "$origin/")
                header("X-Origin", origin)
                header("X-YouTube-Client-Name", clientNameHeader)
                header("X-YouTube-Client-Version", clientVersion)
                if (visitorData.isNotBlank()) {
                    header("X-Goog-Visitor-Id", visitorData)
                }
                header(
                    "User-Agent",
                    userAgentOverride
                        ?: "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
                )
                if (sendAuth && auth.isLoggedIn) {
                    header("Cookie", auth.cookieHeader)
                    header("Authorization", buildSapisidHash(auth.sapisid, origin))
                    header("X-Goog-AuthUser", "0")
                }
                setBody(body.toString())
            }.body()
            json.parseToJsonElement(responseText).jsonObject
        }.getOrNull()
    }

    private fun buildSapisidHash(sapisid: String, origin: String = MUSIC_ORIGIN): String {
        val ts = System.currentTimeMillis() / 1000L
        val input = "$ts $sapisid $origin"
        val digest = MessageDigest.getInstance("SHA-1").digest(input.toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02x".format(it) }
        return "SAPISIDHASH ${ts}_$hex"
    }

    private fun webRemixContext(visitorData: String = ""): JsonObject = buildJsonObject {
        put("client", buildJsonObject {
            put("clientName", "WEB_REMIX")
            put("clientVersion", WEB_REMIX_VERSION)
            put("hl", "en")
            put("gl", "US")
            if (visitorData.isNotBlank()) put("visitorData", visitorData)
        })
    }

    private fun androidMusicContext(visitorData: String = ""): JsonObject = buildJsonObject {
        put("client", buildJsonObject {
            put("clientName", "ANDROID_MUSIC")
            put("clientVersion", ANDROID_MUSIC_VERSION)
            put("androidSdkVersion", 34)
            put("hl", "en")
            put("gl", "US")
            if (visitorData.isNotBlank()) put("visitorData", visitorData)
        })
    }

    private fun iosContext(visitorData: String = ""): JsonObject = buildJsonObject {
        put("client", buildJsonObject {
            put("clientName", "IOS")
            put("clientVersion", IOS_VERSION)
            put("deviceMake", "Apple")
            put("deviceModel", "iPhone16,2")
            put("osName", "iOS")
            put("osVersion", "18.3.2.22D82")
            put("hl", "en")
            put("gl", "US")
            if (visitorData.isNotBlank()) put("visitorData", visitorData)
        })
    }

    private fun androidContext(visitorData: String = ""): JsonObject = buildJsonObject {
        put("client", buildJsonObject {
            put("clientName", "ANDROID")
            put("clientVersion", ANDROID_VERSION)
            put("androidSdkVersion", 34)
            put("hl", "en")
            put("gl", "US")
            if (visitorData.isNotBlank()) put("visitorData", visitorData)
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
        val context: JsonObject,
        val baseUrl: String,
        val origin: String,
        val sendAuth: Boolean
    )
}
