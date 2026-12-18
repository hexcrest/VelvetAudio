package com.velvetaudio.app.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class FilterType {
    PEAK,
    LOW_SHELF,
    HIGH_SHELF
}

@Serializable
data class PeqBand(
    val index: Int,
    val frequencyHz: Float,
    val gainDb: Float,
    val qFactor: Float = 1.41f,
    val type: FilterType = FilterType.PEAK,
    val enabled: Boolean = true
)

@Serializable
data class IemProfile(
    val id: String,
    val name: String,
    val deviceMatchKeyword: String? = null,
    val preampDb: Float = 0f,
    val bands: List<PeqBand> = defaultFlatBands(),
    val crossfeedEnabled: Boolean = false,
    val channelBalanceDb: Float = 0f,
    val softwareVolumePercent: Float = 100f,
    val isBuiltIn: Boolean = false
)

data class ConnectedAudioDevice(
    val id: Int = -1,
    val name: String = "Phone Speaker",
    val typeLabel: String = "Speaker",
    val isUsbDac: Boolean = false,
    val isWiredIem: Boolean = false,
    val isBluetooth: Boolean = false,
    val supportedSampleRates: List<Int> = listOf(48000),
    val supportedBitDepths: List<Int> = listOf(16),
    val activeSampleRateHz: Int = 48000,
    val activeBitDepth: Int = 16,
    val bitPerfectSupported: Boolean = false,
    val bitPerfectActive: Boolean = false
)

fun defaultFlatBands(): List<PeqBand> {
    val freqs = listOf(32f, 64f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f)
    return freqs.mapIndexed { idx, freq ->
        val type = when (idx) {
            0 -> FilterType.LOW_SHELF
            9 -> FilterType.HIGH_SHELF
            else -> FilterType.PEAK
        }
        PeqBand(
            index = idx,
            frequencyHz = freq,
            gainDb = 0f,
            qFactor = if (type == FilterType.PEAK) 1.41f else 0.71f,
            type = type,
            enabled = true
        )
    }
}

fun starterIemProfiles(): List<IemProfile> {
    val freqs = listOf(32f, 64f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f)
    fun makeBands(gains: List<Float>, qs: List<Float>? = null): List<PeqBand> =
        freqs.mapIndexed { idx, f ->
            val type = when (idx) {
                0 -> FilterType.LOW_SHELF
                9 -> FilterType.HIGH_SHELF
                else -> FilterType.PEAK
            }
            PeqBand(
                index = idx,
                frequencyHz = f,
                gainDb = gains.getOrElse(idx) { 0f },
                qFactor = qs?.getOrElse(idx) { 1.41f } ?: if (type == FilterType.PEAK) 1.41f else 0.71f,
                type = type,
                enabled = true
            )
        }

    return listOf(
        IemProfile(
            id = "preset_flat",
            name = "Flat",
            preampDb = 0f,
            bands = defaultFlatBands(),
            isBuiltIn = true
        ),
        IemProfile(
            id = "preset_neutral_warm",
            name = "Neutral-Warm",
            preampDb = -2.5f,
            bands = makeBands(listOf(2.0f, 1.8f, 1.2f, 0.5f, 0.0f, -0.3f, 0.5f, 0.2f, -1.0f, -0.5f)),
            isBuiltIn = true
        ),
        IemProfile(
            id = "preset_vocal_forward",
            name = "Vocal Forward",
            preampDb = -3.0f,
            bands = makeBands(listOf(-0.8f, -0.5f, 0.0f, 0.5f, 1.2f, 2.2f, 2.8f, 2.0f, 0.5f, 0.0f)),
            isBuiltIn = true
        ),
        IemProfile(
            id = "preset_deep_bass",
            name = "Deep Bass",
            preampDb = -4.5f,
            bands = makeBands(listOf(4.5f, 3.8f, 1.5f, -0.5f, -0.5f, 0.0f, 1.0f, 1.2f, 0.5f, 0.0f)),
            isBuiltIn = true
        ),
        IemProfile(
            id = "preset_studio_reference",
            name = "Studio Reference",
            preampDb = -1.5f,
            bands = makeBands(listOf(0.5f, 0.3f, 0.0f, -0.4f, 0.0f, 0.2f, 1.2f, 1.0f, -0.5f, 0.3f)),
            isBuiltIn = true
        ),
        IemProfile(
            id = "iem_kefine_klean_silver",
            name = "Kefine Klean SV – Silver Nozzle",
            deviceMatchKeyword = "Kefine",
            preampDb = -3.2f,
            bands = makeBands(
                gains = listOf(1.8f, 1.0f, -0.6f, -0.8f, 0.4f, 0.8f, 1.6f, -1.2f, -1.5f, 0.8f),
                qs = listOf(0.71f, 1.1f, 1.2f, 1.3f, 1.4f, 1.5f, 1.8f, 2.2f, 2.0f, 0.71f)
            ),
            crossfeedEnabled = false,
            isBuiltIn = true
        ),
        IemProfile(
            id = "iem_kefine_klean_black",
            name = "Kefine Klean SV – Black Nozzle",
            deviceMatchKeyword = "Klean",
            preampDb = -2.8f,
            bands = makeBands(
                gains = listOf(2.4f, 1.5f, -0.3f, -0.5f, 0.6f, 1.2f, 2.2f, 0.5f, -0.6f, 1.2f),
                qs = listOf(0.71f, 1.0f, 1.2f, 1.3f, 1.4f, 1.4f, 1.6f, 2.0f, 1.8f, 0.71f)
            ),
            crossfeedEnabled = false,
            isBuiltIn = true
        )
    )
}
