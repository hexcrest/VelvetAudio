package com.velvetaudio.app.data.lyrics

import android.content.Context
import com.velvetaudio.app.data.local.db.LyricsCacheDao
import com.velvetaudio.app.domain.model.LyricLine
import com.velvetaudio.app.domain.model.LyricsResult
import com.velvetaudio.app.domain.model.Track
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.json.Json
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LocalCacheLyricsProvider @Inject constructor(
    @ApplicationContext private val context: Context,
    private val lyricsCacheDao: LyricsCacheDao,
    private val json: Json
) : LyricsProvider {
    override val sourceName: String = "Local Cache"

    override suspend fun fetchLyrics(track: Track): LyricsResult? {
        // 1. Check downloaded sidecar .lrc file
        val sidecar = File(context.filesDir, "downloads/lyrics/${track.id}.lrc")
        if (sidecar.exists()) {
            val text = runCatching { sidecar.readText() }.getOrNull()
            if (!text.isNullOrBlank()) {
                val (lines, hasWords) = LrcParser.parseLrc(text)
                if (lines.isNotEmpty()) {
                    return LyricsResult(
                        trackId = track.id,
                        sourceName = "Local .lrc",
                        isSynced = true,
                        hasWordTiming = hasWords,
                        lines = lines,
                        plainText = text
                    )
                }
            }
        }

        // 2. Check Room lyrics cache
        val cached = lyricsCacheDao.getAllForTrack(track.id)
        val best = cached.firstOrNull { it.isSynced } ?: cached.firstOrNull() ?: return null
        val lines = runCatching { json.decodeFromString<List<LyricLine>>(best.linesJson) }
            .getOrElse { emptyList() }
        if (lines.isEmpty() && best.plainText.isBlank()) return null

        return LyricsResult(
            trackId = track.id,
            sourceName = best.sourceName,
            isSynced = best.isSynced,
            hasWordTiming = best.hasWordTiming,
            lines = lines.ifEmpty { LrcParser.plainTextToLines(best.plainText) },
            plainText = best.plainText,
            fetchedAt = best.updatedAt
        )
    }
}
