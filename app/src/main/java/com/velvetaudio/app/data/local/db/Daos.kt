package com.velvetaudio.app.data.local.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface TrackDao {
    @Query("SELECT * FROM tracks WHERE isLiked = 1 ORDER BY addedAt DESC")
    fun observeLikedTracks(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE playedAt > 0 ORDER BY playedAt DESC LIMIT 50")
    fun observeRecentlyPlayed(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE isDownloaded = 1 ORDER BY addedAt DESC")
    fun observeDownloadedTracks(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE sourceType = 'LOCAL' ORDER BY title ASC")
    fun observeLocalTracks(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE id = :id LIMIT 1")
    suspend fun getTrackById(id: String): TrackEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTrack(track: TrackEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTracks(tracks: List<TrackEntity>)

    @Query("UPDATE tracks SET isLiked = :liked WHERE id = :id")
    suspend fun setLiked(id: String, liked: Boolean)

    @Query("UPDATE tracks SET playedAt = :playedAt WHERE id = :id")
    suspend fun updatePlayedAt(id: String, playedAt: Long)

    @Query("UPDATE tracks SET isDownloaded = :downloaded, localAudioPath = :audioPath, localArtPath = :artPath, localLrcPath = :lrcPath WHERE id = :id")
    suspend fun updateDownloadState(
        id: String,
        downloaded: Boolean,
        audioPath: String?,
        artPath: String?,
        lrcPath: String?
    )

    @Query("DELETE FROM tracks WHERE sourceType = 'LOCAL' AND id NOT IN (:activeIds)")
    suspend fun deleteStaleLocalTracks(activeIds: List<String>)
}

@Dao
interface PlaylistDao {
    @Query("SELECT * FROM playlists ORDER BY createdAt DESC")
    fun observePlaylists(): Flow<List<PlaylistEntity>>

    @Query(
        """
        SELECT t.* FROM tracks t
        INNER JOIN playlist_tracks pt ON t.id = pt.trackId
        WHERE pt.playlistId = :playlistId
        ORDER BY pt.position ASC
        """
    )
    fun observePlaylistTracks(playlistId: String): Flow<List<TrackEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlaylist(playlist: PlaylistEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addTrackToPlaylist(ref: PlaylistTrackCrossRef)

    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM playlist_tracks WHERE playlistId = :playlistId")
    suspend fun nextPosition(playlistId: String): Int

    @Query("DELETE FROM playlist_tracks WHERE playlistId = :playlistId AND trackId = :trackId")
    suspend fun removeTrackFromPlaylist(playlistId: String, trackId: String)

    @Query("DELETE FROM playlists WHERE id = :playlistId")
    suspend fun deletePlaylist(playlistId: String)
}

@Dao
interface LyricsCacheDao {
    @Query("SELECT * FROM lyrics_cache WHERE trackId = :trackId ORDER BY isSynced DESC, updatedAt DESC")
    suspend fun getAllForTrack(trackId: String): List<LyricsCacheEntity>

    @Query("SELECT * FROM lyrics_cache WHERE trackId = :trackId AND sourceName = :sourceName LIMIT 1")
    suspend fun getByTrackAndSource(trackId: String, sourceName: String): LyricsCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLyrics(entity: LyricsCacheEntity)
}

@Dao
interface IemProfileDao {
    @Query("SELECT * FROM iem_profiles ORDER BY isBuiltIn DESC, name ASC")
    fun observeProfiles(): Flow<List<IemProfileEntity>>

    @Query("SELECT * FROM iem_profiles ORDER BY isBuiltIn DESC, name ASC")
    suspend fun getAllProfiles(): List<IemProfileEntity>

    @Query("SELECT * FROM iem_profiles WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): IemProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProfile(profile: IemProfileEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(profiles: List<IemProfileEntity>)

    @Query("DELETE FROM iem_profiles WHERE id = :id AND isBuiltIn = 0")
    suspend fun deleteCustomProfile(id: String)
}
