package com.velvetaudio.app.audio.dsp

import com.velvetaudio.app.domain.model.FilterType
import com.velvetaudio.app.domain.model.PeqBand
import com.velvetaudio.app.domain.model.defaultFlatBands

data class ParsedAutoEq(
    val preampDb: Float,
    val bands: List<PeqBand>
)

object AutoEqParser {
    private val preampRegex = Regex("""Preamp:\s*([-+]?\d+(?:\.\d+)?)\s*dB""", RegexOption.IGNORE_CASE)
    private val filterRegex = Regex(
        """Filter\s+\d+:\s*(ON|OFF)\s+(PK|LS|LSC|HS|HSC)\s+Fc\s+(\d+(?:\.\d+)?)\s*Hz\s+Gain\s+([-+]?\d+(?:\.\d+)?)\s*dB\s+Q\s+(\d+(?:\.\d+)?)""",
        RegexOption.IGNORE_CASE
    )

    fun parse(text: String): ParsedAutoEq? {
        val lines = text.lines()
        var preampDb = 0f
        val parsedBands = mutableListOf<PeqBand>()

        for (line in lines) {
            preampRegex.find(line)?.let { match ->
                preampDb = match.groupValues[1].toFloatOrNull()?.coerceIn(-20f, 6f) ?: 0f
            }
            filterRegex.find(line)?.let { match ->
                val enabled = match.groupValues[1].equals("ON", ignoreCase = true)
                val typeCode = match.groupValues[2].uppercase()
                val freq = match.groupValues[3].toFloatOrNull()?.coerceIn(20f, 20000f) ?: return@let
                val gain = match.groupValues[4].toFloatOrNull()?.coerceIn(-15f, 15f) ?: 0f
                val q = match.groupValues[5].toFloatOrNull()?.coerceIn(0.1f, 15f) ?: 1.41f
                val type = when (typeCode) {
                    "LS", "LSC" -> FilterType.LOW_SHELF
                    "HS", "HSC" -> FilterType.HIGH_SHELF
                    else -> FilterType.PEAK
                }
                if (parsedBands.size < 10) {
                    parsedBands.add(
                        PeqBand(
                            index = parsedBands.size,
                            frequencyHz = freq,
                            gainDb = gain,
                            qFactor = q,
                            type = type,
                            enabled = enabled
                        )
                    )
                }
            }
        }

        if (parsedBands.isEmpty()) return null

        // Pad up to 10 bands if fewer than 10 filters were provided
        val defaults = defaultFlatBands()
        while (parsedBands.size < 10) {
            val idx = parsedBands.size
            parsedBands.add(defaults[idx].copy(index = idx, gainDb = 0f, enabled = false))
        }

        // Auto-compute safe negative preamp if file omitted one
        if (preampDb == 0f) {
            val maxPositiveGain = parsedBands.filter { it.enabled }.maxOfOrNull { it.gainDb } ?: 0f
            if (maxPositiveGain > 0f) {
                preampDb = -(maxPositiveGain + 0.5f).coerceAtMost(12f)
            }
        }

        return ParsedAutoEq(preampDb = preampDb, bands = parsedBands)
    }
}
