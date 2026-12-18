package com.velvetaudio.app.data.local.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        TrackEntity::class,
        PlaylistEntity::class,
        PlaylistTrackCrossRef::class,
        LyricsCacheEntity::class,
        IemProfileEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class VelvetDatabase : RoomDatabase() {
    abstract fun trackDao(): TrackDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun lyricsCacheDao(): LyricsCacheDao
    abstract fun iemProfileDao(): IemProfileDao
}
