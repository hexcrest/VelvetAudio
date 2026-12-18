package com.velvetaudio.app.di

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.velvetaudio.app.data.local.ProxySettings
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
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Singleton
class DynamicProxySelector {
    @Volatile
    var currentProxy: ProxySettings = ProxySettings()

    fun asSelector(): ProxySelector = object : ProxySelector() {
        override fun select(uri: URI?): List<Proxy> {
            val cfg = currentProxy
            if (!cfg.enabled || cfg.host.isBlank()) return listOf(Proxy.NO_PROXY)
            val type = if (cfg.type.equals("SOCKS", ignoreCase = true)) Proxy.Type.SOCKS else Proxy.Type.HTTP
            return listOf(Proxy(type, InetSocketAddress(cfg.host.trim(), cfg.port)))
        }

        override fun connectFailed(uri: URI?, sa: SocketAddress?, ioe: IOException?) = Unit
    }
}

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideDynamicProxySelector(): DynamicProxySelector = DynamicProxySelector()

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
    fun provideHttpClient(json: Json, proxySelector: DynamicProxySelector): HttpClient {
        return HttpClient(OkHttp) {
            engine {
                config {
                    connectTimeout(12, TimeUnit.SECONDS)
                    readTimeout(18, TimeUnit.SECONDS)
                    writeTimeout(18, TimeUnit.SECONDS)
                    followRedirects(true)
                    proxySelector(proxySelector.asSelector())
                }
            }
            install(ContentNegotiation) {
                json(json)
            }
            install(WebSockets) {
                pingIntervalMillis = 15_000
            }
            install(HttpTimeout) {
                requestTimeoutMillis = 18_000
                connectTimeoutMillis = 12_000
                socketTimeoutMillis = 18_000
            }
        }
    }

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): VelvetDatabase {
        val purgeBadLyricsMigration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DELETE FROM lyrics_cache")
            }
        }
        return Room.databaseBuilder(
            context,
            VelvetDatabase::class.java,
            "velvet_audio.db"
        )
            .addMigrations(purgeBadLyricsMigration)
            .fallbackToDestructiveMigration()
            .build()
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
