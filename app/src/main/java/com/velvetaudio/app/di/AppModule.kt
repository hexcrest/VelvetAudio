package com.velvetaudio.app.di

import android.content.Context
import androidx.room.Room
import com.velvetaudio.app.data.local.db.IemProfileDao
import com.velvetaudio.app.data.local.db.LyricsCacheDao
import com.velvetaudio.app.data.local.db.PlaylistDao
import com.velvetaudio.app.data.local.db.TrackDao
import com.velvetaudio.app.data.local.db.VelvetDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideJson(): Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
        coerceInputValues = true
    }

    @Provides
    @Singleton
    fun provideHttpClient(json: Json): HttpClient {
        return HttpClient(OkHttp) {
            engine {
                config {
                    connectTimeout(10, TimeUnit.SECONDS)
                    readTimeout(15, TimeUnit.SECONDS)
                    writeTimeout(15, TimeUnit.SECONDS)
                    followRedirects(true)
                }
            }
            install(ContentNegotiation) {
                json(json)
            }
            install(HttpTimeout) {
                requestTimeoutMillis = 15_000
                connectTimeoutMillis = 10_000
                socketTimeoutMillis = 15_000
            }
        }
    }

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): VelvetDatabase {
        return Room.databaseBuilder(
            context,
            VelvetDatabase::class.java,
            "velvet_audio.db"
        ).fallbackToDestructiveMigration().build()
    }

    @Provides
    fun provideTrackDao(db: VelvetDatabase): TrackDao = db.trackDao()

    @Provides
    fun providePlaylistDao(db: VelvetDatabase): PlaylistDao = db.playlistDao()

    @Provides
    fun provideLyricsCacheDao(db: VelvetDatabase): LyricsCacheDao = db.lyricsCacheDao()

    @Provides
    fun provideIemProfileDao(db: VelvetDatabase): IemProfileDao = db.iemProfileDao()
}
