package com.velvetaudio.app.data.lyrics

import android.util.Base64
import com.velvetaudio.app.domain.model.LyricsResult
import com.velvetaudio.app.domain.model.Track
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class KuGouLyricsProvider @Inject constructor(
    private val httpClient: HttpClient,
    private val json: Json
) : LyricsProvider {
    override val sourceName: String = "KuGou"

    override suspend fun fetchLyrics(track: Track): LyricsResult? {
        val (cleanTitle, cleanArtist) = LyricsQueryCleaner.cleanTrack(track)
        val targetArtist = track.artist.ifBlank { cleanArtist }
        val durationMs = track.durationMs.takeIf { it > 0 } ?: 200_000L

        val rawCandidates = searchKuGou("$cleanArtist - $cleanTitle", durationMs)
            .ifEmpty { searchKuGou(cleanTitle, durationMs) }
        if (rawCandidates.isEmpty()) return null

        val validCandidates = rawCandidates
            .mapNotNull { cand ->
                val candSong = cand["song"]?.jsonPrimitive?.contentOrNull ?: ""
                val candSinger = cand["singer"]?.jsonPrimitive?.contentOrNull ?: ""
                val candDur = cand["duration"]?.jsonPrimitive?.contentOrNull?.toLongOrNull()
                val score = LyricsQueryCleaner.scoreMatch(
                    candidateTitle = candSong,
                    candidateArtist = candSinger,
                    candidateDurationMs = candDur,
                    targetTitle = cleanTitle,
                    targetArtist = targetArtist,
                    targetDurationMs = track.durationMs
                )
                if (score >= 0) cand to score else null
            }
            .sortedByDescending { it.second }
            .map { it.first }

        for (candidate in validCandidates) {
            val id = candidate["id"]?.jsonPrimitive?.contentOrNull ?: continue
            val accesskey = candidate["accesskey"]?.jsonPrimitive?.contentOrNull ?: continue

            // Try KRC first for word-level karaoke timing; fallback to LRC
            val krcResult = downloadAndDecode(track.id, id, accesskey, fmt = "krc")
            if (krcResult != null) return krcResult

            val lrcResult = downloadAndDecode(track.id, id, accesskey, fmt = "lrc")
            if (lrcResult != null) return lrcResult
        }
        return null
    }

    private suspend fun searchKuGou(keyword: String, durationMs: Long): List<kotlinx.serialization.json.JsonObject> {
        val searchBody: String = httpClient.get("https://lyrics.kugou.com/search") {
            parameter("ver", "1")
            parameter("man", "yes")
            parameter("client", "pc")
            parameter("keyword", keyword)
            parameter("duration", durationMs)
        }.body()
        val searchJson = json.parseToJsonElement(searchBody).jsonObject
        return searchJson["candidates"]?.jsonArray?.mapNotNull { it.jsonObject } ?: emptyList()
    }

    private suspend fun downloadAndDecode(
        trackId: String,
        id: String,
        accesskey: String,
        fmt: String
    ): LyricsResult? {
        val dlBody: String = httpClient.get("https://lyrics.kugou.com/download") {
            parameter("ver", "1")
            parameter("client", "pc")
            parameter("id", id)
            parameter("accesskey", accesskey)
            parameter("fmt", fmt)
            parameter("charset", "utf8")
        }.body()

        val dlJson = json.parseToJsonElement(dlBody).jsonObject
        val base64Content = dlJson["content"]?.jsonPrimitive?.contentOrNull ?: return null
        val decodedBytes = runCatching { Base64.decode(base64Content, Base64.DEFAULT) }.getOrNull()
            ?: return null

        return if (fmt == "krc") {
            val krcText = LrcParser.decryptKrcBytes(decodedBytes) ?: return null
            val (lines, hasWords) = LrcParser.parseKrc(krcText)
            if (lines.isEmpty()) return null
            LyricsResult(
                trackId = trackId,
                sourceName = sourceName,
                isSynced = true,
                hasWordTiming = hasWords,
                lines = lines,
                plainText = lines.joinToString("\n") { it.text }
            )
        } else {
            val lrcText = decodedBytes.toString(Charsets.UTF_8)
            val (lines, hasWords) = LrcParser.parseLrc(lrcText)
            if (lines.isEmpty()) return null
            LyricsResult(
                trackId = trackId,
                sourceName = sourceName,
                isSynced = true,
                hasWordTiming = hasWords,
                lines = lines,
                plainText = lines.joinToString("\n") { it.text }
            )
        }
    }
}
