package com.velvetaudio.app.data.lyrics

import com.velvetaudio.app.data.local.db.LyricsCacheDao
import com.velvetaudio.app.data.local.db.LyricsCacheEntity
import com.velvetaudio.app.domain.model.LyricsResult
import com.velvetaudio.app.domain.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LyricsRepository @Inject constructor(
    private val localCacheProvider: LocalCacheLyricsProvider,
    private val lrclibProvider: LrclibLyricsProvider,
    private val netEaseProvider: NetEaseLyricsProvider,
    private val kuGouProvider: KuGouLyricsProvider,
    private val ytProvider: YouTubeLyricsProvider,
    private val geniusProvider: GeniusLyricsProvider,
    private val lyricsCacheDao: LyricsCacheDao,
    private val json: Json
) {
    private val remoteProviders: List<LyricsProvider> by lazy {
        listOf(
            lrclibProvider,
            netEaseProvider,
            kuGouProvider,
            ytProvider,
            geniusProvider
        )
    }

    /**
     * Sequential fallback chain:
     * 1. Local Cache (Room / sidecar .lrc)
     * 2. LRCLIB -> 3. NetEase -> 4. KuGou -> 5. YT Music InnerTube -> 6. Genius
     * Enforces a 3.8s timeout per provider and holds the best plain fallback if no synced source matches.
     */
    suspend fun getLyrics(track: Track, forceRefresh: Boolean = false): LyricsResult? = withContext(Dispatchers.IO) {
        var bestPlainFallback: LyricsResult? = null

        if (!forceRefresh) {
            val local = withTimeoutOrNull(3500L) {
                runCatching { localCacheProvider.fetchLyrics(track) }.getOrNull()
            }
            if (local != null) {
                if (local.isSynced && local.lines.isNotEmpty()) {
                    return@withContext local
                }
                bestPlainFallback = local
            }
        }

        for (provider in remoteProviders) {
            val timeoutMs = if (provider.sourceName == "NetEase") 1600L else 3800L
            val result = withTimeoutOrNull(timeoutMs) {
                runCatching { provider.fetchLyrics(track) }.getOrNull()
            } ?: continue

            if (result.isSynced && result.lines.isNotEmpty()) {
                cacheResult(result)
                return@withContext result
            }
            if (bestPlainFallback == null && (result.lines.isNotEmpty() || result.plainText.isNotBlank())) {
                bestPlainFallback = result
            }
        }

        if (bestPlainFallback != null) {
            val hasSyncedAlready = runCatching {
                lyricsCacheDao.getAllForTrack(track.id).any { it.isSynced }
            }.getOrDefault(false)
            if (!hasSyncedAlready) {
                cacheResult(bestPlainFallback)
            }
        }
        bestPlainFallback
    }

    private suspend fun cacheResult(result: LyricsResult) {
        runCatching {
            lyricsCacheDao.upsertLyrics(
                LyricsCacheEntity(
                    trackId = result.trackId,
                    sourceName = result.sourceName,
                    isSynced = result.isSynced,
                    hasWordTiming = result.hasWordTiming,
                    linesJson = json.encodeToString(result.lines),
                    plainText = result.plainText,
                    updatedAt = result.fetchedAt
                )
            )
        }
    }
}
