package com.velvetaudio.app.data.lyrics

import com.velvetaudio.app.domain.model.LyricLine
import com.velvetaudio.app.domain.model.LyricWord
import java.io.ByteArrayOutputStream
import java.util.zip.Inflater

object LrcParser {

    private val lineTagRegex = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")
    private val offsetTagRegex = Regex("""^\[offset:\s*([+-]?\d+)\s*]$""", RegexOption.IGNORE_CASE)
    private val enhancedWordRegex = Regex("""<(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?>([^<]+)""")
    private val krcLineRegex = Regex("""^\[(\d+),(\d+)](.+)$""")
    private val krcWordRegex = Regex("""<(\d+),(\d+),\d+>([^<]*)""")

    fun parseLrc(
        lrcText: String,
        translationLrc: String? = null
    ): Pair<List<LyricLine>, Boolean> {
        var globalOffsetMs = 0L
        for (raw in lrcText.lines()) {
            val match = offsetTagRegex.matchEntire(raw.trim())
            if (match != null) {
                globalOffsetMs = match.groupValues[1].toLongOrNull() ?: 0L
                break
            }
        }
        val translationMap = mutableMapOf<Long, String>()
        if (!translationLrc.isNullOrBlank()) {
            for (raw in translationLrc.lines()) {
                val matches = lineTagRegex.findAll(raw).toList()
                if (matches.isEmpty()) continue
                val content = raw.substring(matches.last().range.last + 1).trim()
                if (content.isBlank()) continue
                for (m in matches) {
                    val ts = parseTimestampMs(m)
                    translationMap[ts] = content
                }
            }
        }

        val parsed = mutableListOf<LyricLine>()
        var hasWordTiming = false

        for (raw in lrcText.lines()) {
            val trimmed = raw.trim()
            if (trimmed.isBlank()) continue
            val tags = lineTagRegex.findAll(trimmed).toList()
            if (tags.isEmpty()) continue

            val body = trimmed.substring(tags.last().range.last + 1).trim()
            val wordMatches = enhancedWordRegex.findAll(body).toList()

            for (tag in tags) {
                val rawStartMs = parseTimestampMs(tag)
                val startMs = (rawStartMs - globalOffsetMs).coerceAtLeast(0L)
                val words = if (wordMatches.isNotEmpty()) {
                    hasWordTiming = true
                    wordMatches.mapIndexed { idx, wm ->
                        val wStart = (parseTimestampMs(wm) - globalOffsetMs).coerceAtLeast(startMs)
                        val nextStart = wordMatches.getOrNull(idx + 1)
                            ?.let { (parseTimestampMs(it) - globalOffsetMs).coerceAtLeast(wStart) }
                            ?: (wStart + 550L)
                        LyricWord(
                            text = wm.groupValues[4],
                            startTimeMs = wStart,
                            endTimeMs = nextStart.coerceAtLeast(wStart + 120L)
                        )
                    }
                } else {
                    emptyList()
                }
                val cleanText = if (words.isNotEmpty()) {
                    words.joinToString("") { it.text }.trim()
                } else {
                    body.replace(Regex("""<\d{1,3}:\d{2}(?:[.:]\d{1,3})?>"""), "").trim()
                }
                if (cleanText.isNotBlank()) {
                    val trans = translationMap[rawStartMs]
                        ?: translationMap[startMs]
                        ?: translationMap.entries.firstOrNull { kotlin.math.abs(it.key - rawStartMs) <= 400L }?.value
                    parsed.add(
                        LyricLine(
                            startTimeMs = startMs,
                            endTimeMs = startMs + 4000L,
                            text = cleanText,
                            translation = trans,
                            words = words
                        )
                    )
                }
            }
        }

        val sorted = parsed.sortedBy { it.startTimeMs }
        val withEndTimes = sorted.mapIndexed { idx, line ->
            // Pick the next line that strictly advances in timestamp so overlapping/dual-vocal lines
            // don't collapse the duration of the current line.
            val nextStart = sorted.drop(idx + 1)
                .firstOrNull { it.startTimeMs > line.startTimeMs }
                ?.startTimeMs
                ?: (line.startTimeMs + 5000L)
            val resolvedEnd = if (line.words.isNotEmpty()) {
                maxOf(line.words.last().endTimeMs, nextStart)
            } else {
                nextStart
            }
            line.copy(endTimeMs = resolvedEnd.coerceAtLeast(line.startTimeMs + 800L))
        }
        return withEndTimes to hasWordTiming
    }

    fun parseKrc(krcText: String): Pair<List<LyricLine>, Boolean> {
        val lines = mutableListOf<LyricLine>()
        var hasWordTiming = false
        var globalOffsetMs = 0L

        for (raw in krcText.lines()) {
            val trimmed = raw.trim()
            val offsetMatch = offsetTagRegex.matchEntire(trimmed)
            if (offsetMatch != null) {
                globalOffsetMs = offsetMatch.groupValues[1].toLongOrNull() ?: 0L
                continue
            }
            val match = krcLineRegex.matchEntire(trimmed) ?: continue
            val lineStart = ((match.groupValues[1].toLongOrNull() ?: continue) - globalOffsetMs).coerceAtLeast(0L)
            val lineDur = match.groupValues[2].toLongOrNull() ?: 4000L
            val body = match.groupValues[3]

            val wordMatches = krcWordRegex.findAll(body).toList()
            val words = wordMatches.mapNotNull { wm ->
                val offset = wm.groupValues[1].toLongOrNull() ?: 0L
                val dur = wm.groupValues[2].toLongOrNull() ?: 300L
                val text = wm.groupValues[3]
                if (text.isEmpty()) null
                else {
                    hasWordTiming = true
                    val wStart = lineStart + offset
                    LyricWord(
                        text = text,
                        startTimeMs = wStart,
                        endTimeMs = wStart + dur.coerceAtLeast(80L)
                    )
                }
            }
            val fullText = if (words.isNotEmpty()) words.joinToString("") { it.text }.trim()
            else body.replace(Regex("""<\d+,\d+,\d+>"""), "").trim()

            if (fullText.isNotBlank()) {
                lines.add(
                    LyricLine(
                        startTimeMs = lineStart,
                        endTimeMs = lineStart + lineDur.coerceAtLeast(400L),
                        text = fullText,
                        words = words
                    )
                )
            }
        }
        return lines.sortedBy { it.startTimeMs } to hasWordTiming
    }

    fun decryptKrcBytes(rawBytes: ByteArray): String? {
        // KRC header is 4 bytes ("krc1") followed by XOR-obfuscated zlib stream
        if (rawBytes.size <= 4) return null
        val key = intArrayOf(
            0x40, 0x47, 0x61, 0x77, 0x5E, 0x32, 0x74, 0x47,
            0x51, 0x36, 0x31, 0x2D, 0xCE, 0xD2, 0x6E, 0x69
        )
        val encrypted = ByteArray(rawBytes.size - 4)
        for (i in encrypted.indices) {
            encrypted[i] = (rawBytes[i + 4].toInt() and 0xFF xor key[i % key.size]).toByte()
        }
        return runCatching {
            val inflater = Inflater()
            inflater.setInput(encrypted)
            val out = ByteArrayOutputStream()
            val buf = ByteArray(4096)
            while (!inflater.finished()) {
                val count = inflater.inflate(buf)
                if (count == 0 && inflater.needsInput()) break
                if (count > 0) out.write(buf, 0, count)
            }
            inflater.end()
            out.toString("UTF-8")
        }.getOrNull()
    }

    fun plainTextToLines(plain: String): List<LyricLine> {
        return plain.lines()
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .mapIndexed { index, text ->
                LyricLine(
                    startTimeMs = index * 4000L,
                    endTimeMs = (index + 1) * 4000L,
                    text = text
                )
            }
    }

    private fun parseTimestampMs(match: MatchResult): Long {
        val min = match.groupValues[1].toLongOrNull() ?: 0L
        val sec = match.groupValues[2].toLongOrNull() ?: 0L
        val fracStr = match.groupValues[3]
        val ms = when (fracStr.length) {
            0 -> 0L
            1 -> (fracStr.toLongOrNull() ?: 0L) * 100L
            2 -> (fracStr.toLongOrNull() ?: 0L) * 10L
            else -> (fracStr.take(3).toLongOrNull() ?: 0L)
        }
        return (min * 60_000L) + (sec * 1000L) + ms
    }
}
