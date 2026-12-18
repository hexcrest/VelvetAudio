package com.velvetaudio.app

import com.velvetaudio.app.data.local.AudioQualityTier
import com.velvetaudio.app.data.remote.innertube.NewPipeStreamResolver
import com.velvetaudio.app.di.DynamicProxySelector
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Test

class StreamSeekVerifyTest {
    @Test
    fun verifySeekAcrossFullStream() {
        val resolver = NewPipeStreamResolver(DynamicProxySelector())
        val resolved = resolver.resolve("4NRXx6U8ABQ", AudioQualityTier.AUTO_HIGHEST)
        println("RESOLVED: $resolved")
        requireNotNull(resolved) { "Resolved stream was null" }

        val client = OkHttpClient()
        val headers = com.velvetaudio.app.audio.StreamClientHeaders.headersFor(resolved.url)
        val clen = Regex("""clen=(\d+)""").find(resolved.url)?.groupValues?.get(1)?.toLong() ?: 3_000_000L
        println("CLEN=$clen")

        for (frac in listOf(0.0, 0.25, 0.50, 0.75, 0.90)) {
            val start = (clen * frac).toLong()
            val end = minOf(start + 262143L, clen - 1L)
            val rb = Request.Builder().url(resolved.url).header("Range", "bytes=$start-$end")
            headers.forEach { (k, v) -> rb.header(k, v) }
            client.newCall(rb.build()).execute().use { resp ->
                println("Seek ${(frac * 100).toInt()}% ($start-$end): HTTP ${resp.code}")
                assert(resp.isSuccessful) { "Failed at ${(frac * 100).toInt()}% with HTTP ${resp.code}" }
            }
        }
    }
}
