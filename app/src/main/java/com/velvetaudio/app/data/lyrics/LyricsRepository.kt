package com.velvetaudio.app.data.lyrics

import android.content.Context
import com.velvetaudio.app.data.local.VelvetPreferences
import com.velvetaudio.app.data.local.db.LyricsCacheDao
import com.velvetaudio.app.data.local.db.LyricsCacheEntity
import com.velvetaudio.app.domain.model.LyricLine
import com.velvetaudio.app.domain.model.LyricsResult
import com.velvetaudio.app.domain.model.Track
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

data class LyricsProviderOption(
    val sourceName: String,
    val isChecking: Boolean = false,
    val result: LyricsResult? = null
)

@Singleton
class LyricsRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val localCacheProvider: LocalCacheLyricsProvider,
    private val lrclibProvider: LrclibLyricsProvider,
    private val netEaseProvider: NetEaseLyricsProvider,
    private val kuGouProvider: KuGouLyricsProvider,
    private val ytProvider: YouTubeLyricsProvider,
    private val geniusProvider: GeniusLyricsProvider,
    private val lyricsCacheDao: LyricsCacheDao,
    private val preferences: VelvetPreferences,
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
     * 0. User's per-song preferred provider (if selected for this trackId)
     * 1. Local Cache (Room / sidecar .lrc)
     * 2. LRCLIB -> 3. NetEase -> 4. KuGou -> 5. YT Music InnerTube -> 6. Genius
     */
    suspend fun getLyrics(track: Track, forceRefresh: Boolean = false): LyricsResult? = withContext(Dispatchers.IO) {
        val preferredSource = preferences.getPreferredLyricsProvider(track.id)
        if (!preferredSource.isNullOrBlank()) {
            val preferred = fetchFromSpecificProvider(track, preferredSource, forceRefresh = forceRefresh)
            if (preferred != null) {
                return@withContext preferred
            }
        }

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

    /**
     * Fetches lyrics explicitly from a single named provider (checking local cache for that source first
     * unless forceRefresh is true) without overwriting other sources in cache.
     */
    suspend fun fetchFromSpecificProvider(
        track: Track,
        sourceName: String,
        forceRefresh: Boolean = false
    ): LyricsResult? = withContext(Dispatchers.IO) {
        if (sourceName == "Local .lrc") {
            return@withContext readSidecarLrc(track)
        }

        if (!forceRefresh) {
            val cachedEntity = runCatching { lyricsCacheDao.getByTrackAndSource(track.id, sourceName) }.getOrNull()
            val decoded = cachedEntity?.let(::decodeCacheEntity)
            if (decoded != null) return@withContext decoded
        }

        val provider = remoteProviders.firstOrNull { it.sourceName.equals(sourceName, ignoreCase = true) }
            ?: return@withContext null
        val timeoutMs = if (provider.sourceName == "NetEase") 2200L else 4200L
        val fetched = withTimeoutOrNull(timeoutMs) {
            runCatching { provider.fetchLyrics(track) }.getOrNull()
        }
        if (fetched != null) {
            cacheResult(fetched)
        }
        fetched
    }

    /**
     * Probes every available lyrics provider in parallel for the current song so the user can
     * inspect synced/word-by-word/plain availability and switch between them at any time.
     */
    suspend fun probeAllProviders(
        track: Track,
        onUpdate: suspend (List<LyricsProviderOption>) -> Unit
    ) = withContext(Dispatchers.IO) {
        val stateMutex = Mutex()
        val cachedBySource = runCatching { lyricsCacheDao.getAllForTrack(track.id) }
            .getOrDefault(emptyList())
            .associate { it.sourceName to decodeCacheEntity(it) }

        val optionsMap = linkedMapOf<String, LyricsProviderOption>()
        val sidecar = readSidecarLrc(track)
        if (sidecar != null) {
            optionsMap["Local .lrc"] = LyricsProviderOption(
                sourceName = "Local .lrc",
                isChecking = false,
                result = sidecar
            )
        }
        for (provider in remoteProviders) {
            val cached = cachedBySource[provider.sourceName]
            optionsMap[provider.sourceName] = LyricsProviderOption(
                sourceName = provider.sourceName,
                isChecking = cached == null,
                result = cached
            )
        }
        onUpdate(optionsMap.values.toList())

        coroutineScope {
            remoteProviders.map { provider ->
                async {
                    val existing = optionsMap[provider.sourceName]?.result
                    if (existing != null) return@async
                    val timeoutMs = if (provider.sourceName == "NetEase") 2000L else 4000L
                    val fetched = withTimeoutOrNull(timeoutMs) {
                        runCatching { provider.fetchLyrics(track) }.getOrNull()
                    }
                    if (fetched != null) {
                        cacheResult(fetched)
                    }
                    stateMutex.withLock {
                        optionsMap[provider.sourceName] = LyricsProviderOption(
                            sourceName = provider.sourceName,
                            isChecking = false,
                            result = fetched
                        )
                        onUpdate(optionsMap.values.toList())
                    }
                }
            }.awaitAll()
        }
    }

    private fun readSidecarLrc(track: Track): LyricsResult? {
        val sidecar = File(context.filesDir, "downloads/lyrics/${track.id}.lrc")
        if (!sidecar.exists()) return null
        val text = runCatching { sidecar.readText() }.getOrNull() ?: return null
        if (text.isBlank()) return null
        val (lines, hasWords) = LrcParser.parseLrc(text)
        if (lines.isEmpty()) return null
        return LyricsResult(
            trackId = track.id,
            sourceName = "Local .lrc",
            isSynced = true,
            hasWordTiming = hasWords,
            lines = lines,
            plainText = text
        )
    }

    private fun decodeCacheEntity(entity: LyricsCacheEntity): LyricsResult? {
        val lines = runCatching { json.decodeFromString<List<LyricLine>>(entity.linesJson) }
            .getOrElse { emptyList() }
        if (lines.isEmpty() && entity.plainText.isBlank()) return null
        return LyricsResult(
            trackId = entity.trackId,
            sourceName = entity.sourceName,
            isSynced = entity.isSynced,
            hasWordTiming = entity.hasWordTiming,
            lines = lines.ifEmpty { LrcParser.plainTextToLines(entity.plainText) },
            plainText = entity.plainText,
            fetchedAt = entity.updatedAt
        )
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
