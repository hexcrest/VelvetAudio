package com.velvetaudio.app.data.lyrics

import com.velvetaudio.app.domain.model.Track

object LyricsQueryCleaner {
    private val bracketNoise = Regex(
        """[\(\[](?:official\s*(?:music\s*)?(?:video|audio|lyric\s*video|visualizer)|lyrics?|audio|hd|4k|hq|explicit|remastered(?:\s*\d{4})?|live|feat\.?[^)\]]*|ft\.?[^)\]]*|prod\.?[^)\]]*)[\)\]]""",
        RegexOption.IGNORE_CASE
    )
    private val trailingNoise = Regex("""\s*[-–|]\s*(?:official\s*(?:audio|video)|lyrics?|topic).*$""", RegexOption.IGNORE_CASE)

    fun cleanTitle(raw: String): String {
        return raw
            .replace(bracketNoise, " ")
            .replace(trailingNoise, "")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .ifBlank { raw.trim() }
    }

    fun cleanArtist(raw: String): String {
        val noTopic = raw
            .replace(Regex("""\s*-\s*Topic$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s*•.*$"""), "")
            .trim()
        // Take primary artist if comma/ampersand separated for cleaner LRCLIB/NetEase/KuGou hits
        val primary = noTopic.split(Regex("""\s*(?:,|&|feat\.|ft\.| x )\s*""", RegexOption.IGNORE_CASE))
            .firstOrNull()
            ?.trim()
            .orEmpty()
        return primary.ifBlank { noTopic }.ifBlank { raw.trim() }
    }

    fun cleanTrack(track: Track): Pair<String, String> = cleanTitle(track.title) to cleanArtist(track.artist)
}
