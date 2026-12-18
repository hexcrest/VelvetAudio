package com.velvetaudio.app.data.local.db

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.velvetaudio.app.domain.model.AudioSourceType
import com.velvetaudio.app.domain.model.AudioSpec
import com.velvetaudio.app.domain.model.Track

@Entity(tableName = "tracks")
data class TrackEntity(
    @PrimaryKey val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: String?,
    val artistId: String?,
    val durationMs: Long,
    val artworkUrl: String?,
    val localUri: String?,
    val sourceType: String,
    val codec: String,
    val bitrateKbps: Int,
    val sampleRateHz: Int,
    val bitDepth: Int,
    val channelCount: Int,
    val isLossless: Boolean,
    val container: String,
    val isLiked: Boolean = false,
    val isDownloaded: Boolean = false,
    val localAudioPath: String? = null,
    val localArtPath: String? = null,
    val localLrcPath: String? = null,
    val playedAt: Long = 0L,
    val addedAt: Long = System.currentTimeMillis()
) {
    fun toDomain(): Track = Track(
        id = id,
        title = title,
        artist = artist,
        album = album,
        albumId = albumId,
        artistId = artistId,
        durationMs = durationMs,
        artworkUrl = localArtPath?.let { "file://$it" } ?: artworkUrl,
        localUri = localAudioPath?.let { "file://$it" } ?: localUri,
        sourceType = runCatching { AudioSourceType.valueOf(sourceType) }
            .getOrDefault(AudioSourceType.YOUTUBE_MUSIC),
        audioSpec = AudioSpec(
            codec = codec,
            bitrateKbps = bitrateKbps,
            sampleRateHz = sampleRateHz,
            bitDepth = bitDepth,
            channelCount = channelCount,
            isLossless = isLossless,
            sourceType = runCatching { AudioSourceType.valueOf(sourceType) }
                .getOrDefault(AudioSourceType.YOUTUBE_MUSIC),
            container = container
        ),
        isLiked = isLiked,
        isDownloaded = isDownloaded,
        playedAt = playedAt
    )

    companion object {
        fun fromDomain(
            track: Track,
            localAudioPath: String? = null,
            localArtPath: String? = null,
            localLrcPath: String? = null
        ): TrackEntity = TrackEntity(
            id = track.id,
            title = track.title,
            artist = track.artist,
            album = track.album,
            albumId = track.albumId,
            artistId = track.artistId,
            durationMs = track.durationMs,
            artworkUrl = track.artworkUrl,
            localUri = track.localUri,
            sourceType = track.sourceType.name,
            codec = track.audioSpec.codec,
            bitrateKbps = track.audioSpec.bitrateKbps,
            sampleRateHz = track.audioSpec.sampleRateHz,
            bitDepth = track.audioSpec.bitDepth,
            channelCount = track.audioSpec.channelCount,
            isLossless = track.audioSpec.isLossless,
            container = track.audioSpec.container,
            isLiked = track.isLiked,
            isDownloaded = track.isDownloaded,
            localAudioPath = localAudioPath,
            localArtPath = localArtPath,
            localLrcPath = localLrcPath,
            playedAt = track.playedAt
        )
    }
}

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String = "",
    val artworkUrl: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "playlist_tracks",
    primaryKeys = ["playlistId", "trackId"]
)
data class PlaylistTrackCrossRef(
    val playlistId: String,
    val trackId: String,
    val position: Int,
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "lyrics_cache",
    primaryKeys = ["trackId", "sourceName"]
)
data class LyricsCacheEntity(
    val trackId: String,
    val sourceName: String,
    val isSynced: Boolean,
    val hasWordTiming: Boolean,
    val linesJson: String,
    val plainText: String,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "iem_profiles")
data class IemProfileEntity(
    @PrimaryKey val id: String,
    val name: String,
    val deviceMatchKeyword: String?,
    val preampDb: Float,
    val bandsJson: String,
    val crossfeedEnabled: Boolean,
    val channelBalanceDb: Float,
    val softwareVolumePercent: Float,
    val isBuiltIn: Boolean
)
