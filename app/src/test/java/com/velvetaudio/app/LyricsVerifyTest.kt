package com.velvetaudio.app

import com.velvetaudio.app.data.lyrics.KuGouLyricsProvider
import com.velvetaudio.app.data.lyrics.LrcParser
import com.velvetaudio.app.data.lyrics.LrclibLyricsProvider
import com.velvetaudio.app.data.lyrics.LyricsQueryCleaner
import com.velvetaudio.app.data.remote.innertube.InnerTubeParser
import com.velvetaudio.app.data.repository.AppUpdateManager
import com.velvetaudio.app.domain.model.LyricLine
import com.velvetaudio.app.domain.model.Track
import com.velvetaudio.app.ui.components.synthesizeWordTimings
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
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
        // Mismatched version tags (Slowed/Live/Remix) must be rejected when original track is studio version
        assert(
            !LyricsQueryCleaner.isLikelyMatch(
                candidateTitle = "Blinding Lights (Slowed + Reverb)",
                candidateArtist = "The Weeknd",
                candidateDurationMs = 200_000L,
                targetTitle = "Blinding Lights",
                targetArtist = "The Weeknd",
                targetDurationMs = 200_000L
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
    fun verifySearchAllParserAndLrcOffset() {
        val sampleAllSearchJson = """
            {
              "contents": {
                "tabbedSearchResultsRenderer": {
                  "tabs": [{
                    "tabRenderer": {
                      "content": {
                        "sectionListRenderer": {
                          "contents": [
                            {
                              "musicCardShelfRenderer": {
                                "title": { "runs": [{ "text": "Blinding Lights" }] },
                                "subtitle": { "runs": [{ "text": "Song • The Weeknd • 3:20" }] },
                                "onTap": { "watchEndpoint": { "videoId": "J7p4bzqLvCw" } }
                              }
                            },
                            {
                              "itemSectionRenderer": {
                                "contents": [
                                  {
                                    "musicResponsiveListItemRenderer": {
                                      "flexColumns": [
                                        { "musicResponsiveListItemFlexColumnRenderer": { "text": { "runs": [{ "text": "Save Your Tears" }] } } },
                                        { "musicResponsiveListItemFlexColumnRenderer": { "text": { "runs": [{ "text": "The Weeknd • 3:35" }] } } }
                                      ],
                                      "playlistItemData": { "videoId": "XXYlFuWEuKI" }
                                    }
                                  }
                                ]
                              }
                            }
                          ]
                        }
                      }
                    }
                  }]
                }
              }
            }
        """.trimIndent()
        val parsed = InnerTubeParser.parseSearchResults(json.parseToJsonElement(sampleAllSearchJson).jsonObject)
        assert(parsed.songs.size == 2) { "Expected 2 songs from Search ALL, got ${parsed.songs.size}" }
        assert(parsed.songs[0].id == "J7p4bzqLvCw" && parsed.songs[1].id == "XXYlFuWEuKI")

        val (offsetLines, _) = LrcParser.parseLrc("[offset:1500]\n[00:10.00]Line one\n[00:15.00]Line two")
        assert(offsetLines[0].startTimeMs == 8_500L && offsetLines[1].startTimeMs == 13_500L)

        assert(AppUpdateManager.isRemoteVersionNewer("v2.4.0", "2.3.0"))
        assert(!AppUpdateManager.isRemoteVersionNewer("v2.4.0", "2.4.0"))
        assert(!AppUpdateManager.isRemoteVersionNewer("2.2.0", "2.4.0"))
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
