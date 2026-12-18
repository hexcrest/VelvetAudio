package com.velvetaudio.app.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class AudioSourceType {
    YOUTUBE_MUSIC,
    LOCAL
}

@Serializable
data class AudioSpec(
    val codec: String = "Opus",
    val bitrateKbps: Int = 160,
    val sampleRateHz: Int = 48000,
    val bitDepth: Int = 16,
    val channelCount: Int = 2,
    val isLossless: Boolean = false,
    val sourceType: AudioSourceType = AudioSourceType.YOUTUBE_MUSIC,
    val container: String = "webm",
    val itag: Int? = null
) {
    fun displayBadge(): String {
        return if (sourceType == AudioSourceType.LOCAL && isLossless) {
            val srKhz = formatSampleRate(sampleRateHz)
            "LOSSLESS ${bitDepth}-bit/$srKhz $codec"
        } else if (sourceType == AudioSourceType.LOCAL) {
            if (bitrateKbps > 0) "$codec • $bitrateKbps kbps" else codec
        } else {
            // Transparent stream badge: never fake Hi-Res Lossless for YouTube Music
            if (bitrateKbps > 0) "$codec • $bitrateKbps kbps" else codec
        }
    }

    fun shortBadge(): String {
        return if (sourceType == AudioSourceType.LOCAL && isLossless) {
            val srKhz = formatSampleRate(sampleRateHz)
            "LOSSLESS ${bitDepth}b/$srKhz"
        } else {
            if (bitrateKbps > 0) "$codec ${bitrateKbps}k" else codec
        }
    }

    companion object {
        fun formatSampleRate(sampleRateHz: Int): String {
            return if (sampleRateHz % 1000 == 0) {
                "${sampleRateHz / 1000} kHz"
            } else {
                String.format(java.util.Locale.US, "%.1f kHz", sampleRateHz / 1000.0)
            }
        }
    }
}

@Serializable
data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val albumId: String? = null,
    val artistId: String? = null,
    val durationMs: Long = 0L,
    val artworkUrl: String? = null,
    val localUri: String? = null,
    val sourceType: AudioSourceType = AudioSourceType.YOUTUBE_MUSIC,
    val audioSpec: AudioSpec = AudioSpec(),
    val isLiked: Boolean = false,
    val isDownloaded: Boolean = false,
    val playedAt: Long = 0L
)

@Serializable
data class MusicCollection(
    val id: String,
    val title: String,
    val subtitle: String = "",
    val artworkUrl: String? = null,
    val type: CollectionType = CollectionType.PLAYLIST,
    val browseParams: String? = null
)

@Serializable
enum class CollectionType {
    ALBUM,
    PLAYLIST,
    ARTIST,
    MOOD_GENRE,
    CHART,
    RADIO
}

@Serializable
data class HomeSection(
    val title: String,
    val subtitle: String? = null,
    val items: List<HomeCardItem>
)

@Serializable
sealed interface HomeCardItem {
    val id: String
    val title: String
    val subtitle: String
    val artworkUrl: String?

    @Serializable
    data class SongItem(val track: Track) : HomeCardItem {
        override val id: String get() = track.id
        override val title: String get() = track.title
        override val subtitle: String get() = track.artist
        override val artworkUrl: String? get() = track.artworkUrl
    }

    @Serializable
    data class CollectionItem(val collection: MusicCollection) : HomeCardItem {
        override val id: String get() = collection.id
        override val title: String get() = collection.title
        override val subtitle: String get() = collection.subtitle
        override val artworkUrl: String? get() = collection.artworkUrl
    }
}

@Serializable
data class SearchResults(
    val songs: List<Track> = emptyList(),
    val albums: List<MusicCollection> = emptyList(),
    val artists: List<MusicCollection> = emptyList(),
    val playlists: List<MusicCollection> = emptyList()
)

@Serializable
data class CollectionDetail(
    val collection: MusicCollection,
    val description: String = "",
    val tracks: List<Track> = emptyList(),
    val subCollections: List<MusicCollection> = emptyList()
)
