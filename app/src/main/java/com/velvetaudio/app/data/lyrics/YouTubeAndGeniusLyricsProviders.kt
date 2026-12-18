package com.velvetaudio.app.data.lyrics

import com.velvetaudio.app.data.remote.innertube.YouTubeMusicRepository
import com.velvetaudio.app.domain.model.AudioSourceType
import com.velvetaudio.app.domain.model.LyricsResult
import com.velvetaudio.app.domain.model.Track
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class YouTubeLyricsProvider @Inject constructor(
    private val ytRepository: YouTubeMusicRepository
) : LyricsProvider {
    override val sourceName: String = "YouTube Music"

    override suspend fun fetchLyrics(track: Track): LyricsResult? {
        if (track.sourceType != AudioSourceType.YOUTUBE_MUSIC) return null
        val text = ytRepository.fetchInnerTubeLyrics(track.id) ?: return null
        if (text.isBlank()) return null
        val (lrcLines, hasWords) = LrcParser.parseLrc(text)
        return if (lrcLines.isNotEmpty()) {
            LyricsResult(
                trackId = track.id,
                sourceName = sourceName,
                isSynced = true,
                hasWordTiming = hasWords,
                lines = lrcLines,
                plainText = text
            )
        } else {
            LyricsResult(
                trackId = track.id,
                sourceName = sourceName,
                isSynced = false,
                hasWordTiming = false,
                lines = LrcParser.plainTextToLines(text),
                plainText = text
            )
        }
    }
}

@Singleton
class GeniusLyricsProvider @Inject constructor(
    private val httpClient: HttpClient,
    private val json: Json
) : LyricsProvider {
    override val sourceName: String = "Genius"

    override suspend fun fetchLyrics(track: Track): LyricsResult? {
        val (cleanTitle, cleanArtist) = LyricsQueryCleaner.cleanTrack(track)
        val searchBody: String = httpClient.get("https://genius.com/api/search/multi") {
            header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
            parameter("q", "$cleanTitle $cleanArtist")
        }.body()

        val root = json.parseToJsonElement(searchBody).jsonObject
        val sections = root["response"]?.jsonObject?.get("sections")?.jsonArray ?: return null
        val targetArtist = track.artist.ifBlank { cleanArtist }
        val songHits = sections
            .firstOrNull { it.jsonObject["type"]?.jsonPrimitive?.contentOrNull == "song" }
            ?.jsonObject?.get("hits")?.jsonArray
            ?.mapNotNull { it.jsonObject["result"]?.jsonObject }
            ?: return null

        val songHit = songHits
            .mapNotNull { resultObj ->
                val hitTitle = resultObj["title"]?.jsonPrimitive?.contentOrNull ?: ""
                val hitArtist = resultObj["artist_names"]?.jsonPrimitive?.contentOrNull
                    ?: resultObj["primary_artist"]?.jsonObject?.get("name")?.jsonPrimitive?.contentOrNull
                    ?: ""
                val score = LyricsQueryCleaner.scoreMatch(
                    candidateTitle = hitTitle,
                    candidateArtist = hitArtist,
                    candidateDurationMs = null,
                    targetTitle = cleanTitle,
                    targetArtist = targetArtist,
                    targetDurationMs = track.durationMs
                )
                if (score >= 0) resultObj to score else null
            }
            .maxByOrNull { it.second }
            ?.first
            ?: return null

        val songUrl = songHit["url"]?.jsonPrimitive?.contentOrNull ?: return null
        val html: String = httpClient.get(songUrl) {
            header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
        }.body()

        val containerRegex = Regex("""<div[^>]*data-lyrics-container="true"[^>]*>(.*?)</div>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        val blocks = containerRegex.findAll(html).map { match ->
            match.groupValues[1]
                .replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "\n")
                .replace(Regex("""<[^>]+>"""), "")
                .replace("&amp;", "&")
                .replace("&#x27;", "'")
                .replace("&quot;", "\"")
                .trim()
        }.filter { it.isNotBlank() }.toList()

        val plain = blocks.joinToString("\n\n").trim()
        if (plain.isBlank()) return null

        return LyricsResult(
            trackId = track.id,
            sourceName = sourceName,
            isSynced = false,
            hasWordTiming = false,
            lines = LrcParser.plainTextToLines(plain),
            plainText = plain
        )
    }
}
