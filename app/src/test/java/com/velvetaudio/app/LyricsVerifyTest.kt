package com.velvetaudio.app

import com.velvetaudio.app.data.lyrics.KuGouLyricsProvider
import com.velvetaudio.app.data.lyrics.LrcParser
import com.velvetaudio.app.data.lyrics.LrclibLyricsProvider
import com.velvetaudio.app.data.lyrics.LyricsQueryCleaner
import com.velvetaudio.app.domain.model.LyricLine
import com.velvetaudio.app.domain.model.Track
import com.velvetaudio.app.ui.components.synthesizeWordTimings
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Test

class LyricsVerifyTest {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val client = HttpClient(OkHttp)

    @Test
    fun verifyStrictLyricsMatchingRejectsWrongSongs() {
        // Different artist or wildly different duration must be rejected even if title overlaps
        assert(
            !LyricsQueryCleaner.isLikelyMatch(
                candidateTitle = "Paradise",
                candidateArtist = "Coldplay",
                candidateDurationMs = 278_000L,
                targetTitle = "Paradise",
                targetArtist = "Bazzi",
                targetDurationMs = 169_000L
            )
        )
        assert(
            !LyricsQueryCleaner.isLikelyMatch(
                candidateTitle = "Someone You Loved",
                candidateArtist = "Lewis Capaldi",
                candidateDurationMs = 182_000L,
                targetTitle = "Love",
                targetArtist = "Kendrick Lamar",
                targetDurationMs = 213_000L
            )
        )
        // Exact same song with noisy YouTube suffix must match strongly
        assert(
            LyricsQueryCleaner.isLikelyMatch(
                candidateTitle = "Blinding Lights",
                candidateArtist = "The Weeknd",
                candidateDurationMs = 200_000L,
                targetTitle = "Blinding Lights (Official Audio)",
                targetArtist = "The Weeknd - Topic",
                targetDurationMs = 201_000L
            )
        )
    }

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

        // Verify word timing spans ~94% of a 5-second line instead of cutting short at ~1.7s
        val longLine = LyricLine(startTimeMs = 10_000L, endTimeMs = 15_000L, text = "I said ooh I'm blinded by the lights")
        val words = synthesizeWordTimings(longLine)
        assert(words.size >= 6)
        assert(words.last().endTimeMs >= 14_400L) {
            "Expected words to span full line near 14,700ms, got ${words.last().endTimeMs}"
        }
    }
}
