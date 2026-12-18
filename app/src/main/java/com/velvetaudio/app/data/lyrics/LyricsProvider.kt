package com.velvetaudio.app.data.lyrics

import com.velvetaudio.app.domain.model.LyricsResult
import com.velvetaudio.app.domain.model.Track

interface LyricsProvider {
    val sourceName: String
    suspend fun fetchLyrics(track: Track): LyricsResult?
}
