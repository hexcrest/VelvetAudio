package com.velvetaudio.app.data.remote.innertube

import com.velvetaudio.app.data.local.VelvetPreferences
import com.velvetaudio.app.domain.model.AudioSourceType
import com.velvetaudio.app.domain.model.CollectionDetail
import com.velvetaudio.app.domain.model.CollectionType
import com.velvetaudio.app.domain.model.HomeSection
import com.velvetaudio.app.domain.model.MusicCollection
import com.velvetaudio.app.domain.model.SearchResults
import com.velvetaudio.app.domain.model.Track
import kotlinx.coroutines.flow.first
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class YouTubeMusicRepository @Inject constructor(
    private val client: InnerTubeClient,
    private val preferences: VelvetPreferences
) {
    private val streamCache = ConcurrentHashMap<String, ResolvedStream>()

    suspend fun getHomeFeed(): List<HomeSection> {
        val root = client.browse("FEmusic_home") ?: return emptyList()
        return InnerTubeParser.parseHomeSections(root)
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
        return InnerTubeParser.parseCollectionDetail(root, collection)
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

    suspend fun getSignedInPlaylists(): List<MusicCollection> {
        val auth = preferences.authState.first()
        if (!auth.isLoggedIn) return emptyList()
        val root = client.browse("FEmusic_liked_playlists") ?: return emptyList()
        return InnerTubeParser.parseHomeSections(root)
            .flatMap { it.items }
            .mapNotNull { (it as? com.velvetaudio.app.domain.model.HomeCardItem.CollectionItem)?.collection }
    }

    suspend fun getSignedInLikedSongs(): List<Track> {
        val auth = preferences.authState.first()
        if (!auth.isLoggedIn) return emptyList()
        val root = client.browse("VLLM") ?: return emptyList()
        return InnerTubeParser.parseCollectionDetail(
            root,
            MusicCollection("VLLM", "YT Music Likes", type = CollectionType.PLAYLIST)
        ).tracks
    }

    suspend fun resolveStream(track: Track): ResolvedStream? {
        if (track.sourceType == AudioSourceType.LOCAL && !track.localUri.isNullOrBlank()) {
            return ResolvedStream(
                url = track.localUri,
                audioSpec = track.audioSpec,
                expiresAtMs = Long.MAX_VALUE
            )
        }
        if (track.isDownloaded && !track.localUri.isNullOrBlank()) {
            return ResolvedStream(
                url = track.localUri,
                audioSpec = track.audioSpec,
                expiresAtMs = Long.MAX_VALUE
            )
        }

        val cached = streamCache[track.id]
        val dataSaver = preferences.playbackPreferences.first().dataSaverEnabled
        if (cached != null && cached.expiresAtMs > System.currentTimeMillis() && !dataSaver) {
            return cached
        }
        val resolved = client.resolveAudioStream(track.id, dataSaver)
        if (resolved != null && !dataSaver) {
            streamCache[track.id] = resolved
        }
        return resolved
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
