package com.velvetaudio.app.data.lyrics

import com.velvetaudio.app.domain.model.LyricsResult
import com.velvetaudio.app.domain.model.Track
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

@Singleton
class LrclibLyricsProvider @Inject constructor(
    private val httpClient: HttpClient,
    private val json: Json
) : LyricsProvider {
    override val sourceName: String = "LRCLIB"

    override suspend fun fetchLyrics(track: Track): LyricsResult? {
        val (cleanTitle, cleanArtist) = LyricsQueryCleaner.cleanTrack(track)
        val targetArtist = track.artist.ifBlank { cleanArtist }
        val durationSec = (track.durationMs / 1000.0).takeIf { it > 5.0 }

        // 1. Direct /api/get only when we know the duration (LRCLIB requires duration on /api/get)
        if (durationSec != null) {
            val getObj = runCatching {
                val text: String = httpClient.get("https://lrclib.net/api/get") {
                    header("User-Agent", "VelvetAudio/2.1.0 (https://github.com/hexcrest/VelvetAudio)")
                    header("Lrclib-Client", "VelvetAudio/2.1.0")
                    parameter("track_name", cleanTitle)
                    parameter("artist_name", cleanArtist)
                    if (track.album.isNotBlank()) parameter("album_name", track.album)
                    parameter("duration", durationSec.toInt())
                }.body()
                json.parseToJsonElement(text).jsonObject
            }.getOrNull()

            getObj?.let { obj ->
                if (scoreLrclibCandidate(obj, cleanTitle, targetArtist, track.durationMs) >= 0) {
                    parseLrclibItem(track.id, obj, durationSec)
                } else null
            }?.let {
                if (it.isSynced) return it
            }
        }

        // 2. /api/search with cleaned title + artist, then title-only, then free-text q= fallback
        val searchItems = searchLrclib(cleanTitle, cleanArtist)
            .ifEmpty { searchLrclib(cleanTitle, null) }
            .ifEmpty { searchLrclibFreeText("$cleanTitle $cleanArtist") }
        if (searchItems.isEmpty()) return null

        // Strictly validate title, artist, and duration before picking best match
        val rankedCandidates = searchItems
            .map { obj -> obj to scoreLrclibCandidate(obj, cleanTitle, targetArtist, track.durationMs) }
            .filter { it.second >= 0 }
            .sortedByDescending { it.second }
            .map { it.first }
        if (rankedCandidates.isEmpty()) return null

        // Prefer SYNCED results first, then plain lyrics fallback from validated candidates only
        val syncedMatch = rankedCandidates.firstNotNullOfOrNull {
            parseLrclibItem(track.id, it, durationSec, syncedOnly = true)
        }
        if (syncedMatch != null) return syncedMatch

        return rankedCandidates.firstNotNullOfOrNull {
            parseLrclibItem(track.id, it, durationSec, syncedOnly = false)
        }
    }

    private fun scoreLrclibCandidate(
        obj: JsonObject,
        targetTitle: String,
        targetArtist: String,
        targetDurationMs: Long
    ): Int {
        val candTitle = obj["trackName"]?.jsonPrimitive?.contentOrNull
            ?: obj["name"]?.jsonPrimitive?.contentOrNull
            ?: ""
        val candArtist = obj["artistName"]?.jsonPrimitive?.contentOrNull ?: ""
        val candDurMs = obj["duration"]?.jsonPrimitive?.doubleOrNull?.times(1000.0)?.toLong()
        return LyricsQueryCleaner.scoreMatch(
            candidateTitle = candTitle,
            candidateArtist = candArtist,
            candidateDurationMs = candDurMs,
            targetTitle = targetTitle,
            targetArtist = targetArtist,
            targetDurationMs = targetDurationMs,
            strictDurationToleranceMs = 6_000L
        )
    }

    private suspend fun searchLrclib(title: String, artist: String?): List<JsonObject> {
        return runCatching {
            val text: String = httpClient.get("https://lrclib.net/api/search") {
                header("User-Agent", "VelvetAudio/2.1.0 (https://github.com/hexcrest/VelvetAudio)")
                header("Lrclib-Client", "VelvetAudio/2.1.0")
                parameter("track_name", title)
                if (!artist.isNullOrBlank()) parameter("artist_name", artist)
            }.body()
            json.parseToJsonElement(text).jsonArray.mapNotNull { it as? JsonObject }
        }.getOrDefault(emptyList())
    }

    private suspend fun searchLrclibFreeText(query: String): List<JsonObject> {
        return runCatching {
            val text: String = httpClient.get("https://lrclib.net/api/search") {
                header("User-Agent", "VelvetAudio/2.1.0 (https://github.com/hexcrest/VelvetAudio)")
                header("Lrclib-Client", "VelvetAudio/2.1.0")
                parameter("q", query)
            }.body()
            json.parseToJsonElement(text).jsonArray.mapNotNull { it as? JsonObject }
        }.getOrDefault(emptyList())
    }

    private fun parseLrclibItem(
        trackId: String,
        obj: JsonObject,
        targetDurationSec: Double?,
        syncedOnly: Boolean = false
    ): LyricsResult? {
        val itemDur = obj["duration"]?.jsonPrimitive?.doubleOrNull
        if (targetDurationSec != null && itemDur != null && abs(itemDur - targetDurationSec) > 6.0) {
            return null
        }

        val synced = obj["syncedLyrics"]?.jsonPrimitive?.contentOrNull
        val plain = obj["plainLyrics"]?.jsonPrimitive?.contentOrNull.orEmpty()

        if (!synced.isNullOrBlank()) {
            val (lines, hasWords) = LrcParser.parseLrc(synced)
            if (lines.isNotEmpty()) {
                return LyricsResult(
                    trackId = trackId,
                    sourceName = sourceName,
                    isSynced = true,
                    hasWordTiming = hasWords,
                    lines = lines,
                    plainText = plain.ifBlank { lines.joinToString("\n") { it.text } }
                )
            }
        }

        if (!syncedOnly && plain.isNotBlank()) {
            return LyricsResult(
                trackId = trackId,
                sourceName = sourceName,
                isSynced = false,
                hasWordTiming = false,
                lines = LrcParser.plainTextToLines(plain),
                plainText = plain
            )
        }
        return null
    }
}
