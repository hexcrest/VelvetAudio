package com.velvetaudio.app.data.repository

import com.velvetaudio.app.data.local.LocalMusicScanner
import com.velvetaudio.app.data.local.db.PlaylistDao
import com.velvetaudio.app.data.local.db.PlaylistEntity
import com.velvetaudio.app.data.local.db.PlaylistTrackCrossRef
import com.velvetaudio.app.data.local.db.TrackDao
import com.velvetaudio.app.data.local.db.TrackEntity
import com.velvetaudio.app.domain.model.Track
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LibraryRepository @Inject constructor(
    private val trackDao: TrackDao,
    private val playlistDao: PlaylistDao,
    private val localMusicScanner: LocalMusicScanner
) {
    val likedTracks: Flow<List<Track>> = trackDao.observeLikedTracks().map { list -> list.map { it.toDomain() } }
    val recentlyPlayed: Flow<List<Track>> = trackDao.observeRecentlyPlayed().map { list -> list.map { it.toDomain() } }
    val downloadedTracks: Flow<List<Track>> = trackDao.observeDownloadedTracks().map { list -> list.map { it.toDomain() } }
    val localTracks: Flow<List<Track>> = trackDao.observeLocalTracks().map { list -> list.map { it.toDomain() } }
    val playlists: Flow<List<PlaylistEntity>> = playlistDao.observePlaylists()

    fun observePlaylistTracks(playlistId: String): Flow<List<Track>> =
        playlistDao.observePlaylistTracks(playlistId).map { list -> list.map { it.toDomain() } }

    suspend fun toggleLike(track: Track): Boolean {
        val existing = trackDao.getTrackById(track.id)
        val newLiked = !(existing?.isLiked ?: track.isLiked)
        if (existing != null) {
            trackDao.setLiked(track.id, newLiked)
        } else {
            trackDao.upsertTrack(TrackEntity.fromDomain(track.copy(isLiked = newLiked)))
        }
        return newLiked
    }

    suspend fun createPlaylist(name: String, description: String = ""): PlaylistEntity {
        val playlist = PlaylistEntity(
            id = "pl_${UUID.randomUUID()}",
            name = name.trim().ifBlank { "Untitled Playlist" },
            description = description.trim()
        )
        playlistDao.upsertPlaylist(playlist)
        return playlist
    }

    suspend fun addTrackToPlaylist(playlistId: String, track: Track) {
        val existing = trackDao.getTrackById(track.id)
        if (existing == null) {
            trackDao.upsertTrack(TrackEntity.fromDomain(track))
        }
        val pos = playlistDao.nextPosition(playlistId)
        playlistDao.addTrackToPlaylist(
            PlaylistTrackCrossRef(
                playlistId = playlistId,
                trackId = track.id,
                position = pos
            )
        )
    }

    suspend fun removeTrackFromPlaylist(playlistId: String, trackId: String) {
        playlistDao.removeTrackFromPlaylist(playlistId, trackId)
    }

    suspend fun deletePlaylist(playlistId: String) {
        playlistDao.deletePlaylist(playlistId)
    }

    suspend fun scanLocalHiRes(): List<Track> = localMusicScanner.scanLocalAudio()
}
