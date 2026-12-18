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
        val durationSec = (track.durationMs / 1000.0).takeIf { it > 0.0 }

        // 1. Direct /api/get
        val getObj = runCatching {
            val text: String = httpClient.get("https://lrclib.net/api/get") {
                header("Lrclib-App-Id", "VelvetAudio/1.0.0")
                parameter("track_name", track.title)
                parameter("artist_name", track.artist)
                if (track.album.isNotBlank()) parameter("album_name", track.album)
                if (durationSec != null) parameter("duration", durationSec.toInt())
            }.body()
            json.parseToJsonElement(text).jsonObject
        }.getOrNull()

        getObj?.let { parseLrclibItem(track.id, it, durationSec) }?.let { return it }

        // 2. Fallback /api/search
        val searchItems = runCatching {
            val text: String = httpClient.get("https://lrclib.net/api/search") {
                header("Lrclib-App-Id", "VelvetAudio/1.0.0")
                parameter("track_name", track.title)
                parameter("artist_name", track.artist)
            }.body()
            json.parseToJsonElement(text).jsonArray
        }.getOrNull() ?: return null

        val matchingSynced = searchItems.mapNotNull { it as? JsonObject }
            .filter { item ->
                val itemDur = item["duration"]?.jsonPrimitive?.doubleOrNull
                durationSec == null || itemDur == null || abs(itemDur - durationSec) <= 2.5
            }
            .firstNotNullOfOrNull { parseLrclibItem(track.id, it, durationSec) }

        return matchingSynced ?: searchItems.mapNotNull { it as? JsonObject }
            .firstNotNullOfOrNull { parseLrclibItem(track.id, it, durationSec) }
    }

    private fun parseLrclibItem(
        trackId: String,
        obj: JsonObject,
        targetDurationSec: Double?
    ): LyricsResult? {
        val itemDur = obj["duration"]?.jsonPrimitive?.doubleOrNull
        if (targetDurationSec != null && itemDur != null && abs(itemDur - targetDurationSec) > 3.0) {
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

        if (plain.isNotBlank()) {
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
