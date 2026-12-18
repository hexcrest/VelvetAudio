package com.velvetaudio.app

import com.velvetaudio.app.data.lyrics.KuGouLyricsProvider
import com.velvetaudio.app.data.lyrics.LrcParser
import com.velvetaudio.app.data.lyrics.LrclibLyricsProvider
import com.velvetaudio.app.domain.model.Track
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Test

class LyricsVerifyTest {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val client = HttpClient(OkHttp)

    @Test
    fun verifySyncedLyricsFromLrclibAndKuGou() = runBlocking {
        val lrclib = LrclibLyricsProvider(client, json)
        val noisyTrack = Track(
            id = "4NRXx6U8ABQ",
            title = "Blinding Lights (Official Audio)",
            artist = "The Weeknd - Topic",
            durationMs = 200_000L
        )
        val lrcRes = lrclib.fetchLyrics(noisyTrack)
        println("LRCLIB: source=${lrcRes?.sourceName} synced=${lrcRes?.isSynced} lines=${lrcRes?.lines?.size}")
        requireNotNull(lrcRes) { "LRCLIB returned null" }
        assert(lrcRes.isSynced) { "Expected synced LRCLIB lyrics" }
        assert(lrcRes.lines.size > 10) { "Expected > 10 lyric lines" }

        val kugou = KuGouLyricsProvider(client, json)
        val kugouRes = kugou.fetchLyrics(noisyTrack)
        println("KuGou: source=${kugouRes?.sourceName} synced=${kugouRes?.isSynced} wordSync=${kugouRes?.hasWordTiming} lines=${kugouRes?.lines?.size}")
        if (kugouRes != null) {
            assert(kugouRes.isSynced)
            assert(kugouRes.hasWordTiming)
        }

        val (parsedLines, _) = LrcParser.parseLrc("[00:10.50]First line\n[00:15.00]Second line")
        assert(parsedLines.size == 2 && parsedLines[0].startTimeMs == 10_500L)
    }
}
