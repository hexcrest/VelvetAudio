package com.velvetaudio.app.data.lyrics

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
import kotlinx.serialization.json.longOrNull
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class NetEaseLyricsProvider @Inject constructor(
    private val httpClient: HttpClient,
    private val json: Json
) : LyricsProvider {
    override val sourceName: String = "NetEase"

    override suspend fun fetchLyrics(track: Track): LyricsResult? {
        val (cleanTitle, cleanArtist) = LyricsQueryCleaner.cleanTrack(track)
        val searchBody: String = httpClient.get("https://music.163.com/api/search/get/web") {
            header("Referer", "https://music.163.com/")
            header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
            parameter("s", "$cleanTitle $cleanArtist")
            parameter("type", "1")
            parameter("limit", "5")
            parameter("offset", "0")
        }.body()

        val searchJson = json.parseToJsonElement(searchBody).jsonObject
        val songs = searchJson["result"]?.jsonObject?.get("songs")?.jsonArray ?: return null
        val bestSongId = songs.firstOrNull()?.jsonObject?.get("id")?.jsonPrimitive?.longOrNull
            ?: return null

        val lyricBody: String = httpClient.get("https://music.163.com/api/song/lyric") {
            header("Referer", "https://music.163.com/")
            parameter("id", bestSongId)
            parameter("lv", "1")
            parameter("tv", "1")
        }.body()

        val lyricJson = json.parseToJsonElement(lyricBody).jsonObject
        val lrcText = lyricJson["lrc"]?.jsonObject?.get("lyric")?.jsonPrimitive?.contentOrNull
        if (lrcText.isNullOrBlank()) return null

        val tLrcText = lyricJson["tlyric"]?.jsonObject?.get("lyric")?.jsonPrimitive?.contentOrNull
        val (lines, hasWords) = LrcParser.parseLrc(lrcText, tLrcText)
        if (lines.isEmpty()) return null

        return LyricsResult(
            trackId = track.id,
            sourceName = sourceName,
            isSynced = true,
            hasWordTiming = hasWords,
            lines = lines,
            plainText = lines.joinToString("\n") { it.text }
        )
    }
}
