package com.velvetaudio.app.audio.dsp

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.velvetaudio.app.data.local.DspSettingsState
import com.velvetaudio.app.domain.model.FilterType
import com.velvetaudio.app.domain.model.PeqBand
import java.nio.ByteBuffer
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 64-bit Double precision Biquad Parametric EQ + Pre-Amp + L/R Balance +
 * Software Volume Attenuator + Headphone Crossfeed AudioProcessor for Media3.
 */
@UnstableApi
@Singleton
class AudiophileDspAudioProcessor @Inject constructor() : BaseAudioProcessor() {

    private data class BiquadCoeffs(
        val b0: Double,
        val b1: Double,
        val b2: Double,
        val a1: Double,
        val a2: Double
    )

    private class BiquadState {
        var z1: Double = 0.0
        var z2: Double = 0.0
        fun reset() {
            z1 = 0.0
            z2 = 0.0
        }
    }

    @Volatile
    private var settings: DspSettingsState = DspSettingsState()

    @Volatile
    private var compiledBands: List<BiquadCoeffs> = emptyList()

    @Volatile
    private var preampLinear: Double = 1.0

    @Volatile
    private var swVolumeLinear: Double = 1.0

    @Volatile
    private var leftGainLinear: Double = 1.0

    @Volatile
    private var rightGainLinear: Double = 1.0

    @Volatile
    private var crossfeedAlpha: Double = 0.0

    private var sampleRateHz: Int = 48000
    private var channelCount: Int = 2
    private var biquadStates: Array<Array<BiquadState>> = emptyArray()
    private var crossfeedLpLeft: Double = 0.0
    private var crossfeedLpRight: Double = 0.0

    fun updateSettings(newSettings: DspSettingsState) {
        settings = newSettings
        recomputeParameters()
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT &&
            inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT
        ) {
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }
        sampleRateHz = inputAudioFormat.sampleRate.coerceAtLeast(8000)
        channelCount = inputAudioFormat.channelCount.coerceAtLeast(1)
        biquadStates = Array(channelCount) { Array(10) { BiquadState() } }
        recomputeParameters()
        return inputAudioFormat
    }

    override fun onFlush() {
        for (ch in biquadStates) {
            for (state in ch) state.reset()
        }
        crossfeedLpLeft = 0.0
        crossfeedLpRight = 0.0
    }

    override fun onReset() {
        biquadStates = emptyArray()
        crossfeedLpLeft = 0.0
        crossfeedLpRight = 0.0
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val outputBuffer = replaceOutputBuffer(remaining)
        val current = settings

        if (current.bypassAllDsp) {
            outputBuffer.put(inputBuffer)
            outputBuffer.flip()
            return
        }

        val bands = compiledBands
        val preGain = preampLinear * swVolumeLinear
        val lGain = leftGainLinear
        val rGain = rightGainLinear
        val useCrossfeed = current.crossfeedEnabled && channelCount == 2
        val cfAlpha = crossfeedAlpha
        val channels = channelCount
        val states = biquadStates

        if (inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT) {
            while (inputBuffer.remaining() >= 4 * channels) {
                if (channels == 2 && states.size >= 2) {
                    var l = inputBuffer.getFloat().toDouble() * preGain
                    var r = inputBuffer.getFloat().toDouble() * preGain

                    for (bIdx in bands.indices) {
                        val c = bands[bIdx]
                        val sL = states[0][bIdx]
                        val outL = c.b0 * l + sL.z1
                        sL.z1 = c.b1 * l - c.a1 * outL + sL.z2
                        sL.z2 = c.b2 * l - c.a2 * outL
                        l = outL

                        val sR = states[1][bIdx]
                        val outR = c.b0 * r + sR.z1
                        sR.z1 = c.b1 * r - c.a1 * outR + sR.z2
                        sR.z2 = c.b2 * r - c.a2 * outR
                        r = outR
                    }

                    if (useCrossfeed) {
                        // Meier/Bs2b style low-pass crossfeed (~700 Hz, -4.5 dB bleed)
                        crossfeedLpLeft += cfAlpha * (l - crossfeedLpLeft)
                        crossfeedLpRight += cfAlpha * (r - crossfeedLpRight)
                        val newL = 0.84 * l + 0.28 * crossfeedLpRight
                        val newR = 0.84 * r + 0.28 * crossfeedLpLeft
                        l = newL
                        r = newR
                    }

                    l = (l * lGain).coerceIn(-1.0, 1.0)
                    r = (r * rGain).coerceIn(-1.0, 1.0)
                    outputBuffer.putFloat(l.toFloat())
                    outputBuffer.putFloat(r.toFloat())
                } else {
                    for (ch in 0 until channels) {
                        var sample = inputBuffer.getFloat().toDouble() * preGain
                        if (ch < states.size) {
                            for (bIdx in bands.indices) {
                                val c = bands[bIdx]
                                val s = states[ch][bIdx]
                                val y = c.b0 * sample + s.z1
                                s.z1 = c.b1 * sample - c.a1 * y + s.z2
                                s.z2 = c.b2 * sample - c.a2 * y
                                sample = y
                            }
                        }
                        outputBuffer.putFloat(sample.coerceIn(-1.0, 1.0).toFloat())
                    }
                }
            }
        } else {
            // 16-bit PCM
            while (inputBuffer.remaining() >= 2 * channels) {
                if (channels == 2 && states.size >= 2) {
                    var l = (inputBuffer.getShort().toDouble() / 32768.0) * preGain
                    var r = (inputBuffer.getShort().toDouble() / 32768.0) * preGain

                    for (bIdx in bands.indices) {
                        val c = bands[bIdx]
                        val sL = states[0][bIdx]
                        val outL = c.b0 * l + sL.z1
                        sL.z1 = c.b1 * l - c.a1 * outL + sL.z2
                        sL.z2 = c.b2 * l - c.a2 * outL
                        l = outL

                        val sR = states[1][bIdx]
                        val outR = c.b0 * r + sR.z1
                        sR.z1 = c.b1 * r - c.a1 * outR + sR.z2
                        sR.z2 = c.b2 * r - c.a2 * outR
                        r = outR
                    }

                    if (useCrossfeed) {
                        crossfeedLpLeft += cfAlpha * (l - crossfeedLpLeft)
                        crossfeedLpRight += cfAlpha * (r - crossfeedLpRight)
                        val newL = 0.84 * l + 0.28 * crossfeedLpRight
                        val newR = 0.84 * r + 0.28 * crossfeedLpLeft
                        l = newL
                        r = newR
                    }

                    val sOutL = (l * lGain * 32767.0).coerceIn(-32768.0, 32767.0).toInt().toShort()
                    val sOutR = (r * rGain * 32767.0).coerceIn(-32768.0, 32767.0).toInt().toShort()
                    outputBuffer.putShort(sOutL)
                    outputBuffer.putShort(sOutR)
                } else {
                    for (ch in 0 until channels) {
                        var sample = (inputBuffer.getShort().toDouble() / 32768.0) * preGain
                        if (ch < states.size) {
                            for (bIdx in bands.indices) {
                                val c = bands[bIdx]
                                val s = states[ch][bIdx]
                                val y = c.b0 * sample + s.z1
                                s.z1 = c.b1 * sample - c.a1 * y + s.z2
                                s.z2 = c.b2 * sample - c.a2 * y
                                sample = y
                            }
                        }
                        val out = (sample * 32767.0).coerceIn(-32768.0, 32767.0).toInt().toShort()
                        outputBuffer.putShort(out)
                    }
                }
            }
        }
        outputBuffer.flip()
    }

    private fun recomputeParameters() {
        val current = settings
        val fs = sampleRateHz.toDouble().coerceAtLeast(8000.0)

        preampLinear = 10.0.pow(current.preampDb.toDouble() / 20.0)

        // Fine perceptual software volume attenuator (0-100%)
        val pct = current.softwareVolumePercent.coerceIn(0f, 100f) / 100.0
        swVolumeLinear = when {
            pct <= 0.001 -> 0.0
            pct >= 0.999 -> 1.0
            else -> {
                // Smooth -40 dB to 0 dB logarithmic taper for sensitive IEMs
                val db = -40.0 * (1.0 - pct)
                10.0.pow(db / 20.0)
            }
        }

        // L/R balance: attenuate opposite side so we never introduce clipping
        val bal = current.channelBalanceDb.coerceIn(-6f, 6f).toDouble()
        if (bal < 0.0) {
            leftGainLinear = 1.0
            rightGainLinear = 10.0.pow(bal / 20.0)
        } else if (bal > 0.0) {
            leftGainLinear = 10.0.pow(-bal / 20.0)
            rightGainLinear = 1.0
        } else {
            leftGainLinear = 1.0
            rightGainLinear = 1.0
        }

        // 700 Hz 1-pole low-pass coefficient for crossfeed
        val rc = 1.0 / (2.0 * PI * 700.0)
        val dt = 1.0 / fs
        crossfeedAlpha = dt / (rc + dt)

        compiledBands = current.bands.take(10).mapNotNull { band ->
            if (!band.enabled || kotlin.math.abs(band.gainDb) < 0.05f) null
            else computeBiquad(band, fs)
        }
    }

    private fun computeBiquad(band: PeqBand, fs: Double): BiquadCoeffs {
        val f0 = band.frequencyHz.toDouble().coerceIn(20.0, fs * 0.45)
        val gainDb = band.gainDb.toDouble().coerceIn(-15.0, 15.0)
        val q = band.qFactor.toDouble().coerceIn(0.1, 15.0)

        val a = 10.0.pow(gainDb / 40.0)
        val w0 = 2.0 * PI * f0 / fs
        val cosW0 = cos(w0)
        val sinW0 = sin(w0)
        val alpha = sinW0 / (2.0 * q)

        return when (band.type) {
            FilterType.PEAK -> {
                val b0 = 1.0 + alpha * a
                val b1 = -2.0 * cosW0
                val b2 = 1.0 - alpha * a
                val a0 = 1.0 + alpha / a
                val a1 = -2.0 * cosW0
                val a2 = 1.0 - alpha / a
                BiquadCoeffs(b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0)
            }
            FilterType.LOW_SHELF -> {
                val twoSqrtAAlpha = 2.0 * sqrt(a) * alpha
                val b0 = a * ((a + 1.0) - (a - 1.0) * cosW0 + twoSqrtAAlpha)
                val b1 = 2.0 * a * ((a - 1.0) - (a + 1.0) * cosW0)
                val b2 = a * ((a + 1.0) - (a - 1.0) * cosW0 - twoSqrtAAlpha)
                val a0 = (a + 1.0) + (a - 1.0) * cosW0 + twoSqrtAAlpha
                val a1 = -2.0 * ((a - 1.0) + (a + 1.0) * cosW0)
                val a2 = (a + 1.0) + (a - 1.0) * cosW0 - twoSqrtAAlpha
                BiquadCoeffs(b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0)
            }
            FilterType.HIGH_SHELF -> {
                val twoSqrtAAlpha = 2.0 * sqrt(a) * alpha
                val b0 = a * ((a + 1.0) + (a - 1.0) * cosW0 + twoSqrtAAlpha)
                val b1 = -2.0 * a * ((a - 1.0) + (a + 1.0) * cosW0)
                val b2 = a * ((a + 1.0) + (a - 1.0) * cosW0 - twoSqrtAAlpha)
                val a0 = (a + 1.0) - (a - 1.0) * cosW0 + twoSqrtAAlpha
                val a1 = 2.0 * ((a - 1.0) - (a + 1.0) * cosW0)
                val a2 = (a + 1.0) - (a - 1.0) * cosW0 - twoSqrtAAlpha
                BiquadCoeffs(b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0)
            }
        }
    }
}
