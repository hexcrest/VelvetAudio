package com.velvetaudio.app.data.lyrics

import com.velvetaudio.app.domain.model.Track
import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.max

object LyricsQueryCleaner {
    private val bracketNoise = Regex(
        """[\(\[](?:official\s*(?:music\s*)?(?:video|audio|lyric\s*video|visualizer)|lyrics?|audio|hd|4k|hq|explicit|remastered(?:\s*\d{4})?|live|feat\.?[^)\]]*|ft\.?[^)\]]*|prod\.?[^)\]]*)[\)\]]""",
        RegexOption.IGNORE_CASE
    )
    private val trailingNoise = Regex(
        """\s*[-–|]\s*(?:official\s*(?:audio|video|music\s*video)|lyrics?|topic).*$""",
        RegexOption.IGNORE_CASE
    )
    private val combiningMarks = Regex("""\p{InCombiningDiacriticalMarks}+""")
    private val artistSplit = Regex("""\s*(?:,|&|feat\.?|ft\.?| x |/|;|\+)\s*""", RegexOption.IGNORE_CASE)
    private val ignoredTitleTokens = setOf(
        "official", "audio", "video", "lyrics", "lyric", "visualizer",
        "hd", "4k", "hq", "explicit", "remaster", "remastered", "version"
    )
    private val ignoredArtistTokens = setOf(
        "topic", "vevo", "official", "music", "records", "record", "entertainment"
    )
    private val versionMismatchKeywords = listOf(
        "slowed", "reverb", "sped up", "nightcore", "8d", "karaoke",
        "instrumental", "acoustic", "live", "remix", "cover", "tribute", "lofi"
    )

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
        val primary = noTopic.split(artistSplit)
            .firstOrNull()
            ?.trim()
            .orEmpty()
        return primary.ifBlank { noTopic }.ifBlank { raw.trim() }
    }

    fun cleanTrack(track: Track): Pair<String, String> {
        var title = cleanTitle(track.title)
        val artist = cleanArtist(track.artist)
        // Handle YouTube titles like "The Weeknd - Blinding Lights"
        if (title.contains(" - ")) {
            val left = title.substringBefore(" - ").trim()
            val right = title.substringAfter(" - ").trim()
            val normLeft = normalizeCompact(left)
            val normArtist = normalizeCompact(artist).removeSuffix("vevo")
            if (right.isNotBlank() && (
                    normArtist.contains(normLeft) ||
                        normLeft.contains(normArtist) ||
                        isGenericArtist(artist)
                    )
            ) {
                title = right
            }
        }
        return title to artist
    }

    /**
     * Strict metadata verification to prevent caching/displaying a completely different song's lyrics.
     */
    fun isLikelyMatch(
        candidateTitle: String,
        candidateArtist: String,
        candidateDurationMs: Long?,
        targetTitle: String,
        targetArtist: String,
        targetDurationMs: Long,
        strictDurationToleranceMs: Long = 8_000L
    ): Boolean {
        return scoreMatch(
            candidateTitle = candidateTitle,
            candidateArtist = candidateArtist,
            candidateDurationMs = candidateDurationMs,
            targetTitle = targetTitle,
            targetArtist = targetArtist,
            targetDurationMs = targetDurationMs,
            strictDurationToleranceMs = strictDurationToleranceMs
        ) >= 0
    }

    /**
     * Returns >= 0 for valid matches (higher = better match) or -1 if the candidate is rejected.
     */
    fun scoreMatch(
        candidateTitle: String,
        candidateArtist: String,
        candidateDurationMs: Long?,
        targetTitle: String,
        targetArtist: String,
        targetDurationMs: Long,
        strictDurationToleranceMs: Long = 8_000L
    ): Int {
        val normTargetTitle = normalizeTitleForComparison(cleanTitle(targetTitle))
        val normCandTitle = normalizeTitleForComparison(cleanTitle(candidateTitle))
        if (normTargetTitle.isBlank() || normCandTitle.isBlank()) return -1

        // Reject mismatched edits/versions (Slowed/Remix/Acoustic/Live/Instrumental) that desync lyrics
        val lowerTarget = targetTitle.lowercase()
        val lowerCand = candidateTitle.lowercase()
        for (kw in versionMismatchKeywords) {
            if (lowerCand.contains(kw) && !lowerTarget.contains(kw)) {
                return -1
            }
        }

        // 1. Duration check (hard reject if both known and too far apart)
        var score = 0
        if (targetDurationMs > 5_000L && candidateDurationMs != null && candidateDurationMs > 5_000L) {
            val diff = abs(candidateDurationMs - targetDurationMs)
            if (diff > strictDurationToleranceMs) return -1
            score += when {
                diff <= 2_000L -> 30
                diff <= 4_500L -> 20
                else -> 10
            }
        }

        // 2. Title check (mandatory strong match)
        val tTokens = tokenize(normTargetTitle, ignoredTitleTokens)
        val cTokens = tokenize(normCandTitle, ignoredTitleTokens)
        val titleMatches = when {
            normCandTitle == normTargetTitle -> {
                score += 60
                true
            }
            normTargetTitle.length >= 4 && normCandTitle.length >= 4 &&
                (normCandTitle.contains(normTargetTitle) || normTargetTitle.contains(normCandTitle)) &&
                tokenOverlapRatio(tTokens, cTokens) >= 0.55 -> {
                score += 40
                true
            }
            tTokens.isNotEmpty() && cTokens.isNotEmpty() -> {
                val overlapTarget = (tTokens intersect cTokens).size.toDouble() / tTokens.size.toDouble()
                val overlapCand = (tTokens intersect cTokens).size.toDouble() / cTokens.size.toDouble()
                if (overlapTarget >= 0.7 && overlapCand >= 0.55) {
                    score += (overlapTarget * 45).toInt()
                    true
                } else {
                    false
                }
            }
            else -> false
        }
        if (!titleMatches) return -1

        // 3. Artist check (mandatory whenever we know the target artist)
        val artistCandidates = splitArtistVariants(targetArtist)
            .filterNot { isGenericArtist(it) }
        val candArtistNorm = normalizePlain(candidateArtist)
        val candTitlePlain = normalizePlain(candidateTitle)

        if (artistCandidates.isNotEmpty()) {
            if (candArtistNorm.isBlank()) {
                // Only allow missing candidate artist if title match is exact & duration matches tightly
                val exactTitle = normCandTitle == normTargetTitle
                val tightDur = targetDurationMs <= 5_000L || candidateDurationMs == null ||
                    abs(candidateDurationMs - targetDurationMs) <= 4_000L
                if (!exactTitle || !tightDur) return -1
            } else {
                val matchedArtist = artistCandidates.any { targetVariant ->
                    val targetNorm = normalizePlain(targetVariant)
                    if (targetNorm.isBlank()) return@any false
                    if (candArtistNorm == targetNorm ||
                        (targetNorm.length >= 3 && candArtistNorm.contains(targetNorm)) ||
                        (candArtistNorm.length >= 3 && targetNorm.contains(candArtistNorm)) ||
                        candTitlePlain.contains(targetNorm)
                    ) {
                        true
                    } else {
                        val tArtTokens = tokenize(targetNorm, ignoredArtistTokens)
                        val cArtTokens = tokenize(candArtistNorm, ignoredArtistTokens)
                        tArtTokens.isNotEmpty() && cArtTokens.isNotEmpty() &&
                            (tArtTokens intersect cArtTokens).isNotEmpty() &&
                            (tArtTokens intersect cArtTokens).size.toDouble() / max(1, minOf(tArtTokens.size, cArtTokens.size)) >= 0.5
                    }
                }
                if (!matchedArtist) return -1
                score += if (candArtistNorm == normalizePlain(artistCandidates.first())) 45 else 30
            }
        }

        return score
    }

    private fun isGenericArtist(artist: String): Boolean {
        val norm = artist.trim().lowercase()
        return norm.isBlank() ||
            norm == "unknown" ||
            norm == "unknown artist" ||
            norm == "youtube music" ||
            norm == "various artists"
    }

    private fun splitArtistVariants(rawArtist: String): List<String> {
        val cleaned = rawArtist
            .replace(Regex("""\s*-\s*Topic$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s*•.*$"""), "")
            .trim()
        val parts = cleaned.split(artistSplit).map { it.trim() }.filter { it.isNotBlank() }
        return (listOf(cleaned) + parts).distinct()
    }

    private fun normalizeTitleForComparison(input: String): String {
        return normalizePlain(input)
            .split(' ')
            .filter { it.isNotBlank() && it !in ignoredTitleTokens }
            .joinToString(" ")
    }

    private fun normalizePlain(input: String): String {
        val decomposed = Normalizer.normalize(input, Normalizer.Form.NFKD)
        return combiningMarks.replace(decomposed, "")
            .lowercase()
            .replace("&", " and ")
            .replace(Regex("""['’`]"""), "")
            .replace(Regex("""[^\p{L}\p{N}\s]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    private fun normalizeCompact(input: String): String =
        normalizePlain(input).replace(" ", "")

    private fun tokenize(norm: String, ignore: Set<String>): Set<String> =
        norm.split(' ')
            .filter { it.isNotBlank() && it !in ignore }
            .toSet()

    private fun tokenOverlapRatio(a: Set<String>, b: Set<String>): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val common = (a intersect b).size.toDouble()
        return common / max(a.size, b.size).toDouble()
    }
}
