package com.velvetaudio.app.data.remote.innertube

import android.net.Uri
import com.velvetaudio.app.audio.StreamClientHeaders
import com.velvetaudio.app.data.local.AudioQualityTier
import com.velvetaudio.app.di.DynamicProxySelector
import com.velvetaudio.app.domain.model.AudioSourceType
import com.velvetaudio.app.domain.model.AudioSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Headers.Companion.toHeaders
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.stream.AudioStream
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class NewPipeStreamResolver @Inject constructor(
    private val proxySelector: DynamicProxySelector
) {
    companion object {
        private const val NEXT_ENDPOINT = "/youtubei/v1/next"
        private const val EMPTY_NEXT_RESPONSE =
            """{"responseContext":{},"contents":{},"currentVideoEndpoint":{},"trackingParams":""}"""
    }

    private val okHttp: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(18, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .proxySelector(proxySelector.asSelector())
            .build()
    }

    @Volatile
    private var initialized = false

    private fun ensureInit() {
        if (initialized) return
        synchronized(this) {
            if (!initialized) {
                NewPipe.init(OkHttpNewPipeDownloader(okHttp), Localization("en", "US"))
                initialized = true
            }
        }
    }

    suspend fun resolve(videoId: String, qualityTier: AudioQualityTier): ResolvedStream? = withContext(Dispatchers.IO) {
        ensureInit()
        runCatching {
            val extractor = ServiceList.YouTube.getStreamExtractor("https://www.youtube.com/watch?v=$videoId")
            extractor.fetchPage()
            val streams = extractor.audioStreams
                .filter { it.isUrl && it.content.isNotBlank() }
            if (streams.isEmpty()) return@withContext null

            val ordered = orderCandidates(streams, qualityTier)
            for (candidate in ordered) {
                val url = candidate.content
                if (probeStreamUrl(url)) {
                    val fmt = candidate.format
                    val isOpus = fmt == MediaFormat.WEBMA_OPUS || fmt == MediaFormat.OPUS ||
                        url.contains("mime=audio%2Fwebm") || url.contains("mime=audio/webm")
                    val codec = when {
                        isOpus -> "Opus"
                        candidate.itag == 141 -> "AAC"
                        else -> "M4A"
                    }
                    val container = if (isOpus) "webm" else "m4a"
                    val kbps = candidate.averageBitrate.takeIf { it > 0 } ?: 128

                    val extTitle = extractor.name?.takeIf { it.isNotBlank() }
                    val extArtist = extractor.uploaderName
                        ?.replace(Regex("""\s*-\s*Topic$""", RegexOption.IGNORE_CASE), "")
                        ?.trim()
                        ?.takeIf { it.isNotBlank() }
                    val extDurMs = (extractor.length.takeIf { it > 0L } ?: 0L) * 1000L

                    return@withContext ResolvedStream(
                        url = url,
                        audioSpec = AudioSpec(
                            codec = codec,
                            bitrateKbps = kbps,
                            sampleRateHz = if (isOpus) 48000 else 44100,
                            bitDepth = 16,
                            channelCount = 2,
                            isLossless = false,
                            sourceType = AudioSourceType.YOUTUBE_MUSIC,
                            container = container,
                            itag = candidate.itag
                        ),
                        expiresAtMs = System.currentTimeMillis() + 4 * 3600_000L,
                        resolvedTitle = extTitle,
                        resolvedArtist = extArtist,
                        resolvedDurationMs = extDurMs
                    )
                }
            }
            null
        }.getOrNull()
    }

    suspend fun probeStreamUrl(url: String): Boolean = withContext(Dispatchers.IO) {
        val headers = StreamClientHeaders.headersFor(url)
        val clen = runCatching { Uri.parse(url).getQueryParameter("clen")?.toLongOrNull() }.getOrNull()

        // Probe first 32 KB
        if (!probeRange(url, headers, "bytes=0-32767")) return@withContext false

        // Also probe past 1 MB if the track is > 1.2 MB to avoid 1MB PO-token 403 walls mid-song
        if (clen != null && clen > 1_200_000L) {
            if (!probeRange(url, headers, "bytes=1048576-1081343")) return@withContext false
        }
        true
    }

    private fun probeRange(url: String, headers: Map<String, String>, rangeHeader: String): Boolean {
        return runCatching {
            val reqBuilder = okhttp3.Request.Builder()
                .url(url)
                .get()
                .header("Range", rangeHeader)
            headers.forEach { (k, v) -> reqBuilder.header(k, v) }
            okHttp.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) return false
                val bytes = resp.body?.byteStream()?.read(ByteArray(1024)) ?: -1
                bytes > 0
            }
        }.getOrDefault(false)
    }

    private fun orderCandidates(streams: List<AudioStream>, tier: AudioQualityTier): List<AudioStream> {
        return when (tier) {
            AudioQualityTier.DATA_SAVER -> streams.sortedBy { it.averageBitrate }
            AudioQualityTier.NORMAL -> {
                val mid = streams.filter { it.averageBitrate in 85..150 }.sortedByDescending { it.averageBitrate }
                (mid + streams.sortedBy { kotlin.math.abs(it.averageBitrate - 128) }).distinct()
            }
            AudioQualityTier.AUTO_HIGHEST, AudioQualityTier.HIGH -> {
                val high = streams.filter { it.averageBitrate >= 85 && it.itag !in setOf(139, 249, 250, 599, 600) }
                    .sortedWith(
                        compareByDescending<AudioStream> { it.itag == 774 || it.itag == 141 }
                            .thenByDescending { it.itag == 251 }
                            .thenByDescending { it.itag == 140 }
                            .thenByDescending { it.averageBitrate }
                    )
                (high + streams.sortedByDescending { it.averageBitrate }).distinct()
            }
        }
    }

    private class OkHttpNewPipeDownloader(
        private val client: OkHttpClient
    ) : Downloader() {
        override fun execute(request: Request): Response {
            val url = request.url()
            // Skip unrelated /youtubei/v1/next autoplay calls during extraction
            if (url.contains(NEXT_ENDPOINT)) {
                return Response(200, "OK", emptyMap(), EMPTY_NEXT_RESPONSE, url)
            }

            val reqBuilder = okhttp3.Request.Builder().url(url)
            val reqHeaders = mutableMapOf<String, String>()
            request.headers().forEach { (k, values) ->
                values.firstOrNull()?.let { v ->
                    reqHeaders[k] = v
                    reqBuilder.header(k, v)
                }
            }
            if (!reqHeaders.keys.any { it.equals("User-Agent", ignoreCase = true) }) {
                reqBuilder.header(
                    "User-Agent",
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36"
                )
            }

            val data = request.dataToSend()
            val method = request.httpMethod().uppercase()
            if (method == "POST") {
                val contentType = reqHeaders.entries.firstOrNull { it.key.equals("Content-Type", true) }?.value
                    ?: "application/json; charset=utf-8"
                reqBuilder.post((data ?: ByteArray(0)).toRequestBody(contentType.toMediaTypeOrNull()))
            } else if (method == "HEAD") {
                reqBuilder.head()
            } else {
                reqBuilder.get()
            }

            client.newCall(reqBuilder.build()).execute().use { resp ->
                val bodyText = resp.body?.string().orEmpty()
                val headerMap = resp.headers.toMultimap()
                return Response(
                    resp.code,
                    resp.message,
                    headerMap,
                    bodyText,
                    resp.request.url.toString()
                )
            }
        }
    }
}
