package com.velvetaudio.app.social

import com.velvetaudio.app.data.remote.innertube.YouTubeMusicRepository
import com.velvetaudio.app.data.remote.innertube.YouTubeMusicRepository.SearchFilter
import com.velvetaudio.app.data.repository.LibraryRepository
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.header
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import javax.inject.Inject
import javax.inject.Singleton

data class SpotifyImportResult(
    val playlistName: String,
    val matchedCount: Int,
    val totalCount: Int
)

@Singleton
class SpotifyImporter @Inject constructor(
    private val httpClient: HttpClient,
    private val json: Json,
    private val ytRepository: YouTubeMusicRepository,
    private val libraryRepository: LibraryRepository
) {
    private val playlistIdRegex = Regex("""playlist/([a-zA-Z0-9]+)""")

    suspend fun importPublicPlaylist(spotifyUrl: String): Result<SpotifyImportResult> = withContext(Dispatchers.IO) {
        runCatching {
            val id = playlistIdRegex.find(spotifyUrl)?.groupValues?.getOrNull(1)
                ?: spotifyUrl.trim().takeIf { it.matches(Regex("[a-zA-Z0-9]{15,30}")) }
                ?: error("Invalid Spotify playlist URL")

            val embedHtml: String = httpClient.get("https://open.spotify.com/embed/playlist/$id") {
                header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
            }.body()

            val nextDataMatch = Regex("""<script id="__NEXT_DATA__" type="application/json">(.*?)</script>""", RegexOption.DOT_MATCHES_ALL)
                .find(embedHtml)
                ?: error("Unable to read Spotify playlist metadata")

            val root = json.parseToJsonElement(nextDataMatch.groupValues[1]).jsonObject
            val entity = root["props"]?.jsonObject
                ?.get("pageProps")?.jsonObject
                ?.get("state")?.jsonObject
                ?.get("data")?.jsonObject
                ?.get("entity")?.jsonObject
                ?: error("Playlist is private or unavailable")

            val playlistName = entity["name"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                ?: "Spotify Import"
            val trackList = entity["trackList"]?.jsonArray ?: error("No tracks found in Spotify playlist")

            val playlist = libraryRepository.createPlaylist(playlistName, "Imported from Spotify")
            var matched = 0
            for (el in trackList.take(50)) {
                val obj = el.jsonObject
                val title = obj["title"]?.jsonPrimitive?.contentOrNull ?: continue
                val artist = obj["subtitle"]?.jsonPrimitive?.contentOrNull ?: ""
                val searchRes = ytRepository.searchAll("$title $artist", SearchFilter.SONGS)
                val match = searchRes.songs.firstOrNull()
                if (match != null) {
                    libraryRepository.addTrackToPlaylist(playlist.id, match)
                    matched++
                }
            }
            SpotifyImportResult(playlistName, matched, trackList.size)
        }
    }
}
