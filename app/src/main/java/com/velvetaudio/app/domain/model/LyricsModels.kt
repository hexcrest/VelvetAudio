package com.velvetaudio.app.domain.model

import kotlinx.serialization.Serializable

@Serializable
data class LyricWord(
    val text: String,
    val startTimeMs: Long,
    val endTimeMs: Long
)

@Serializable
data class LyricLine(
    val startTimeMs: Long,
    val endTimeMs: Long,
    val text: String,
    val translation: String? = null,
    val words: List<LyricWord> = emptyList()
)

@Serializable
data class LyricsResult(
    val trackId: String,
    val sourceName: String,
    val isSynced: Boolean,
    val hasWordTiming: Boolean,
    val lines: List<LyricLine>,
    val plainText: String = "",
    val fetchedAt: Long = System.currentTimeMillis()
)
