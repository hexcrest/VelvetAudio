package com.velvetaudio.app.data.remote.innertube

import com.velvetaudio.app.data.local.VelvetPreferences
import com.velvetaudio.app.domain.model.AudioSourceType
import com.velvetaudio.app.domain.model.CollectionDetail
import com.velvetaudio.app.domain.model.CollectionType
import com.velvetaudio.app.domain.model.HomeCardItem
import com.velvetaudio.app.domain.model.HomeSection
import com.velvetaudio.app.domain.model.MusicCollection
import com.velvetaudio.app.domain.model.SearchResults
import com.velvetaudio.app.domain.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

data class YouTubeLibraryBundle(
    val playlists: List<MusicCollection> = emptyList(),
    val likedSongs: List<Track> = emptyList(),
    val savedAlbums: List<MusicCollection> = emptyList(),
    val subscribedArtists: List<MusicCollection> = emptyList(),
    val ytHistory: List<Track> = emptyList()
)

@Singleton
class YouTubeMusicRepository @Inject constructor(
    private val client: InnerTubeClient,
    private val preferences: VelvetPreferences
) {
    private val streamCache = ConcurrentHashMap<String, ResolvedStream>()

    suspend fun getHomeFeed(): List<HomeSection> {
        val allSections = mutableListOf<HomeSection>()
        val firstPage = client.browse("FEmusic_home") ?: return emptyList()
        allSections.addAll(InnerTubeParser.parseHomeSections(firstPage))

        var continuation = InnerTubeParser.extractContinuationToken(firstPage)
        var pageCount = 0
        while (!continuation.isNullOrBlank() && pageCount < 2) {
            val nextPage = client.browse("FEmusic_home", continuation = continuation) ?: break
            allSections.addAll(InnerTubeParser.parseHomeSections(nextPage))
            continuation = InnerTubeParser.extractContinuationToken(nextPage)
            pageCount++
        }
        return allSections
    }

    suspend fun getMoodsAndGenres(): List<HomeSection> {
        val root = client.browse("FEmusic_moods_and_genres") ?: return emptyList()
        return InnerTubeParser.parseMoodsAndGenres(root)
    }

    suspend fun getCharts(): List<HomeSection> {
        val root = client.browse("FEmusic_charts") ?: return emptyList()
        return InnerTubeParser.parseHomeSections(root)
    }

    suspend fun getNewReleases(): List<HomeSection> {
        val root = client.browse("FEmusic_new_releases") ?: return emptyList()
        return InnerTubeParser.parseHomeSections(root)
    }

    suspend fun getCollectionDetail(collection: MusicCollection): CollectionDetail {
        val root = client.browse(collection.id, collection.browseParams)
            ?: return CollectionDetail(collection = collection)
        val initial = InnerTubeParser.parseCollectionDetail(root, collection)
        val allTracks = initial.tracks.toMutableList()
        var continuation = InnerTubeParser.extractContinuationToken(root)
        var pages = 0
        while (!continuation.isNullOrBlank() && pages < 5) {
            val next = client.browse(collection.id, continuation = continuation) ?: break
            val more = InnerTubeParser.parsePlaylistContinuationTracks(next, initial.collection.artworkUrl)
            if (more.isEmpty()) break
            allTracks.addAll(more)
            continuation = InnerTubeParser.extractContinuationToken(next)
            pages++
        }
        return initial.copy(tracks = allTracks.distinctBy { it.id })
    }

    suspend fun getPersonalizedRadio(seedTrack: Track): List<Track> {
        val root = client.next(
            videoId = seedTrack.id,
            playlistId = "RDAMVM${seedTrack.id}"
        ) ?: return emptyList()
        return InnerTubeParser.parseUpNextTracks(root)
    }

    suspend fun searchAll(query: String, filter: SearchFilter = SearchFilter.ALL): SearchResults {
        val params = when (filter) {
            SearchFilter.ALL -> null
            SearchFilter.SONGS -> "EgWKAQIIAWoKEAMQBBAJEAoQBQ%3D%3D"
            SearchFilter.ALBUMS -> "EgWKAQIYAWoKEAMQBBAJEAoQBQ%3D%3D"
            SearchFilter.ARTISTS -> "EgWKAQIgAWoKEAMQBBAJEAoQBQ%3D%3D"
            SearchFilter.PLAYLISTS -> "EgWKAQIoAWoKEAMQBBAJEAoQBQ%3D%3D"
        }
        val root = client.search(query, params) ?: return SearchResults()
        return InnerTubeParser.parseSearchResults(root)
    }

    suspend fun getFullYouTubeLibrary(): YouTubeLibraryBundle = coroutineScope {
        val auth = preferences.authState.first()
        if (!auth.isLoggedIn) return@coroutineScope YouTubeLibraryBundle()

        val playlistsDef = async { getSignedInPlaylists() }
        val likesDef = async { getSignedInLikedSongs() }
        val albumsDef = async { getSignedInAlbums() }
        val artistsDef = async { getSignedInArtists() }
        val historyDef = async { getYouTubeHistory() }

        YouTubeLibraryBundle(
            playlists = playlistsDef.await(),
            likedSongs = likesDef.await(),
            savedAlbums = albumsDef.await(),
            subscribedArtists = artistsDef.await(),
            ytHistory = historyDef.await()
        )
    }

    suspend fun getSignedInPlaylists(): List<MusicCollection> {
        val auth = preferences.authState.first()
        if (!auth.isLoggedIn) return emptyList()
        val root = client.browse("FEmusic_liked_playlists") ?: return emptyList()
        val items = InnerTubeParser.parseHomeSections(root)
            .flatMap { it.items }
            .mapNotNull { (it as? HomeCardItem.CollectionItem)?.collection }
        // Always include "Liked Music" (VLLM) as a pinned YouTube playlist if not already listed
        val likedCard = MusicCollection(
            id = "VLLM",
            title = "Liked Music (YouTube)",
            subtitle = "Auto Playlist • YouTube Music",
            type = CollectionType.PLAYLIST
        )
        return (listOf(likedCard) + items).distinctBy { it.id }
    }

    suspend fun getSignedInLikedSongs(): List<Track> {
        val auth = preferences.authState.first()
        if (!auth.isLoggedIn) return emptyList()
        return getCollectionDetail(
            MusicCollection("VLLM", "Liked Music", type = CollectionType.PLAYLIST)
        ).tracks
    }

    suspend fun getSignedInAlbums(): List<MusicCollection> {
        val auth = preferences.authState.first()
        if (!auth.isLoggedIn) return emptyList()
        val root = client.browse("FEmusic_liked_albums") ?: return emptyList()
        return InnerTubeParser.parseHomeSections(root)
            .flatMap { it.items }
            .mapNotNull { (it as? HomeCardItem.CollectionItem)?.collection?.copy(type = CollectionType.ALBUM) }
            .distinctBy { it.id }
    }

    suspend fun getSignedInArtists(): List<MusicCollection> {
        val auth = preferences.authState.first()
        if (!auth.isLoggedIn) return emptyList()
        val root = client.browse("FEmusic_library_corpus_track_artists") ?: return emptyList()
        return InnerTubeParser.parseHomeSections(root)
            .flatMap { it.items }
            .mapNotNull { (it as? HomeCardItem.CollectionItem)?.collection?.copy(type = CollectionType.ARTIST) }
            .distinctBy { it.id }
    }

    suspend fun getYouTubeHistory(): List<Track> {
        val auth = preferences.authState.first()
        if (!auth.isLoggedIn) return emptyList()
        val root = client.browse("FEmusic_history") ?: return emptyList()
        return InnerTubeParser.parseHomeSections(root)
            .flatMap { it.items }
            .mapNotNull { (it as? HomeCardItem.SongItem)?.track }
            .distinctBy { it.id }
    }

    suspend fun fetchSignedInProfileName(): String? {
        val root = client.accountMenu() ?: return null
        return InnerTubeParser.extractAccountName(root)
    }

    suspend fun syncLikeToYouTube(videoId: String, liked: Boolean): Boolean {
        return client.setLikeStatus(videoId, liked)
    }

    suspend fun addTrackToYouTubePlaylist(playlistId: String, videoId: String): Boolean {
        if (playlistId == "VLLM") return client.setLikeStatus(videoId, true)
        return client.addVideoToYouTubePlaylist(playlistId, videoId)
    }

    suspend fun createYouTubePlaylist(title: String, description: String = ""): String? {
        return client.createYouTubePlaylist(title, description)
    }

    fun invalidateStreamCache(videoId: String) {
        streamCache.remove(videoId)
    }

    suspend fun resolveStream(track: Track): ResolvedStream? = withContext(Dispatchers.IO) {
        if (track.sourceType == AudioSourceType.LOCAL && !track.localUri.isNullOrBlank()) {
            return@withContext ResolvedStream(
                url = track.localUri,
                audioSpec = track.audioSpec,
                expiresAtMs = Long.MAX_VALUE
            )
        }
        if (track.isDownloaded && !track.localUri.isNullOrBlank()) {
            return@withContext ResolvedStream(
                url = track.localUri,
                audioSpec = track.audioSpec,
                expiresAtMs = Long.MAX_VALUE
            )
        }

        val cached = streamCache[track.id]
        if (cached != null && cached.expiresAtMs > System.currentTimeMillis()) {
            return@withContext cached
        }
        val resolved = client.resolveAudioStream(track.id)
        if (resolved != null) {
            streamCache[track.id] = resolved
        }
        resolved
    }

    suspend fun fetchInnerTubeLyrics(videoId: String): String? {
        val nextRoot = client.next(videoId = videoId) ?: return null
        val lyricsBrowseId = InnerTubeParser.extractLyricsBrowseId(nextRoot) ?: return null
        val browseRoot = client.browse(lyricsBrowseId) ?: return null
        return InnerTubeParser.extractLyricsText(browseRoot)
    }

    enum class SearchFilter {
        ALL, SONGS, ALBUMS, ARTISTS, PLAYLISTS
    }
}
