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
        val durationSec = (track.durationMs / 1000.0).takeIf { it > 5.0 }

        // 1. Direct /api/get only when we know the duration (LRCLIB requires duration on /api/get)
        if (durationSec != null) {
            val getObj = runCatching {
                val text: String = httpClient.get("https://lrclib.net/api/get") {
                    header("User-Agent", "VelvetAudio/2.0.5 (https://github.com/hexcrest/VelvetAudio)")
                    header("Lrclib-Client", "VelvetAudio/2.0.5")
                    parameter("track_name", cleanTitle)
                    parameter("artist_name", cleanArtist)
                    if (track.album.isNotBlank()) parameter("album_name", track.album)
                    parameter("duration", durationSec.toInt())
                }.body()
                json.parseToJsonElement(text).jsonObject
            }.getOrNull()

            getObj?.let { parseLrclibItem(track.id, it, durationSec) }?.let {
                if (it.isSynced) return it
            }
        }

        // 2. /api/search with cleaned title + artist, then title-only, then free-text q= fallback
        val searchItems = searchLrclib(cleanTitle, cleanArtist)
            .ifEmpty { searchLrclib(cleanTitle, null) }
            .ifEmpty { searchLrclibFreeText("$cleanTitle $cleanArtist") }
        if (searchItems.isEmpty()) return null

        // Always prefer SYNCED results first (duration-matched first, then any synced)
        val syncedMatched = searchItems
            .filter { item ->
                val itemDur = item["duration"]?.jsonPrimitive?.doubleOrNull
                durationSec == null || itemDur == null || abs(itemDur - durationSec) <= 4.5
            }
            .firstNotNullOfOrNull { parseLrclibItem(track.id, it, durationSec, syncedOnly = true) }
        if (syncedMatched != null) return syncedMatched

        val anySynced = searchItems.firstNotNullOfOrNull {
            parseLrclibItem(track.id, it, targetDurationSec = null, syncedOnly = true)
        }
        if (anySynced != null) return anySynced

        // 3. Plain lyrics fallback
        return searchItems.firstNotNullOfOrNull {
            parseLrclibItem(track.id, it, targetDurationSec = null, syncedOnly = false)
        }
    }

    private suspend fun searchLrclib(title: String, artist: String?): List<JsonObject> {
        return runCatching {
            val text: String = httpClient.get("https://lrclib.net/api/search") {
                header("User-Agent", "VelvetAudio/2.0.5 (https://github.com/hexcrest/VelvetAudio)")
                header("Lrclib-Client", "VelvetAudio/2.0.5")
                parameter("track_name", title)
                if (!artist.isNullOrBlank()) parameter("artist_name", artist)
            }.body()
            json.parseToJsonElement(text).jsonArray.mapNotNull { it as? JsonObject }
        }.getOrDefault(emptyList())
    }

    private suspend fun searchLrclibFreeText(query: String): List<JsonObject> {
        return runCatching {
            val text: String = httpClient.get("https://lrclib.net/api/search") {
                header("User-Agent", "VelvetAudio/2.0.5 (https://github.com/hexcrest/VelvetAudio)")
                header("Lrclib-Client", "VelvetAudio/2.0.5")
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
        if (targetDurationSec != null && itemDur != null && abs(itemDur - targetDurationSec) > 5.0) {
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
