package com.velvetaudio.app.audio

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import java.util.Locale

object StreamClientHeaders {
    private const val WEB_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36"

    private val visionOsUa: String by lazy {
        runCatching { YoutubeParsingHelper.getVisionOsUserAgent(Localization("en", "US")) }
            .getOrDefault("Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Safari/605.1.15")
    }

    fun headersFor(url: String): Map<String, String> {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return mapOf("User-Agent" to WEB_UA)
        val client = uri.getQueryParameter("c")?.uppercase(Locale.ROOT).orEmpty()
        val cver = uri.getQueryParameter("cver").orEmpty()

        return when {
            client == "VISIONOS" -> mapOf(
                "User-Agent" to visionOsUa
            )
            client.startsWith("IOS") -> mapOf(
                "User-Agent" to "com.google.ios.youtube/${cver.ifBlank { "20.10.4" }} (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X)"
            )
            client == "ANDROID_VR" -> mapOf(
                "User-Agent" to "com.google.android.apps.youtube.vr.oculus/${cver.ifBlank { "1.61.48" }} (Linux; U; Android 12L; Quest 3 Build/SQ3A.220605.009.A1) gzip"
            )
            client == "ANDROID_MUSIC" -> mapOf(
                "User-Agent" to "com.google.android.apps.youtube.music/${cver.ifBlank { "7.29.52" }} (Linux; U; Android 14) gzip"
            )
            client.startsWith("ANDROID") -> mapOf(
                "User-Agent" to "com.google.android.youtube/${cver.ifBlank { "20.10.38" }} (Linux; U; Android 14) gzip"
            )
            client.startsWith("TVHTML5") -> mapOf(
                "User-Agent" to "Mozilla/5.0 (SMART-TV; Linux; Tizen 4.0.0.2) AppleWebKit/605.1.15 (KHTML, like Gecko) SamsungBrowser/9.2 TV Safari/605.1.15",
                "Origin" to "https://www.youtube.com",
                "Referer" to "https://www.youtube.com/"
            )
            client == "WEB_REMIX" -> mapOf(
                "User-Agent" to WEB_UA,
                "Origin" to "https://music.youtube.com",
                "Referer" to "https://music.youtube.com/"
            )
            else -> mapOf(
                "User-Agent" to WEB_UA,
                "Origin" to "https://www.youtube.com",
                "Referer" to "https://www.youtube.com/"
            )
        }
    }

    fun chunkSizeFor(url: String): Long {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return 512L * 1024L
        val host = uri.host.orEmpty()
        if (!host.endsWith("googlevideo.com")) return Long.MAX_VALUE
        val client = uri.getQueryParameter("c")?.uppercase(Locale.ROOT).orEmpty()
        return if (client == "ANDROID_VR" || client.startsWith("TVHTML5_SIMPLY")) {
            512L * 1024L
        } else {
            900L * 1024L
        }
    }
}

/**
 * Fetches YouTube googlevideo streams in bounded HTTP byte ranges (<= 900 KB) with
 * per-client headers matching the URL's `c=` query parameter. Local files and non-clen
 * URLs pass straight through untouched.
 */
@UnstableApi
class ChunkedDataSource(
    private val upstream: DataSource
) : DataSource {

    private var baseSpec: DataSpec? = null
    private var position: Long = 0L
    private var bytesRemaining: Long = 0L
    private var chunkRemaining: Long = 0L
    private var chunkOpen: Boolean = false
    private var chunkSize: Long = 512L * 1024L
    private var passthrough: Boolean = false
    private var clientHeaders: Map<String, String> = emptyMap()

    override fun addTransferListener(transferListener: TransferListener) {
        upstream.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        closeChunk()
        baseSpec = dataSpec
        position = dataSpec.position

        val scheme = dataSpec.uri.scheme?.lowercase(Locale.ROOT).orEmpty()
        val isHttp = scheme == "http" || scheme == "https"
        val total = if (isHttp) dataSpec.uri.getQueryParameter("clen")?.toLongOrNull() else null

        if (!isHttp || total == null || total <= 0L) {
            passthrough = true
            chunkOpen = true
            val spec = if (isHttp) {
                dataSpec.buildUpon()
                    .setHttpRequestHeaders(dataSpec.httpRequestHeaders + StreamClientHeaders.headersFor(dataSpec.uri.toString()))
                    .build()
            } else {
                dataSpec
            }
            return upstream.open(spec)
        }

        passthrough = false
        clientHeaders = dataSpec.httpRequestHeaders + StreamClientHeaders.headersFor(dataSpec.uri.toString())
        chunkSize = StreamClientHeaders.chunkSizeFor(dataSpec.uri.toString())

        val end = if (dataSpec.length == C.LENGTH_UNSET.toLong()) {
            total
        } else {
            minOf(total, position + dataSpec.length)
        }
        bytesRemaining = (end - position).coerceAtLeast(0L)
        if (bytesRemaining > 0L) {
            openNextChunk()
        }
        return bytesRemaining
    }

    private fun openNextChunk() {
        val length = minOf(chunkSize, bytesRemaining)
        val spec = requireNotNull(baseSpec).buildUpon()
            .setPosition(position)
            .setLength(length)
            .setHttpRequestHeaders(clientHeaders)
            .build()
        val opened = upstream.open(spec)
        chunkRemaining = if (opened > 0L) minOf(opened, length) else length
        chunkOpen = true
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (passthrough) return upstream.read(buffer, offset, length)
        if (bytesRemaining <= 0L) return C.RESULT_END_OF_INPUT

        repeat(3) {
            if (chunkRemaining <= 0L) {
                closeChunk()
                openNextChunk()
            }
            val toRead = minOf(length.toLong(), chunkRemaining).toInt()
            val read = upstream.read(buffer, offset, toRead)
            if (read != C.RESULT_END_OF_INPUT) {
                position += read
                chunkRemaining -= read
                bytesRemaining -= read
                return read
            }
            chunkRemaining = 0L
        }
        return C.RESULT_END_OF_INPUT
    }

    private fun closeChunk() {
        if (chunkOpen) {
            runCatching { upstream.close() }
            chunkOpen = false
        }
    }

    override fun getUri(): Uri? = upstream.uri ?: baseSpec?.uri

    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    override fun close() {
        closeChunk()
        baseSpec = null
        bytesRemaining = 0L
        chunkRemaining = 0L
    }

    class Factory(
        private val upstreamFactory: DataSource.Factory
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource =
            ChunkedDataSource(upstreamFactory.createDataSource())
    }
}
