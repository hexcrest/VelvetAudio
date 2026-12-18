package com.velvetaudio.app.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioMixerAttributes
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.velvetaudio.app.domain.model.ConnectedAudioDevice
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AudioDeviceMonitor @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private val _connectedDevice = MutableStateFlow(ConnectedAudioDevice())
    val connectedDevice: StateFlow<ConnectedAudioDevice> = _connectedDevice.asStateFlow()

    private val _availableOutputs = MutableStateFlow<List<ConnectedAudioDevice>>(emptyList())
    val availableOutputs: StateFlow<List<ConnectedAudioDevice>> = _availableOutputs.asStateFlow()

    private var currentRawDevice: AudioDeviceInfo? = null

    private val callback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            refreshDevices()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            refreshDevices()
        }
    }

    init {
        audioManager.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
        refreshDevices()
    }

    fun refreshDevices(trackSampleRateHz: Int = 48000, trackBitDepth: Int = 16, bitPerfectActive: Boolean = false) {
        val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList()
        val mapped = outputs.mapNotNull { info ->
            mapDevice(info, trackSampleRateHz, trackBitDepth, bitPerfectActive)
        }.distinctBy { "${it.name}_${it.typeLabel}" }
        _availableOutputs.value = mapped

        val bestRaw = outputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_USB_HEADSET || it.type == AudioDeviceInfo.TYPE_USB_DEVICE }
            ?: outputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET || it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES }
            ?: outputs.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                    (Build.VERSION.SDK_INT >= 31 && it.type == AudioDeviceInfo.TYPE_BLE_HEADSET)
            }
            ?: outputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
            ?: outputs.firstOrNull()

        currentRawDevice = bestRaw
        if (bestRaw != null) {
            _connectedDevice.value = mapDevice(bestRaw, trackSampleRateHz, trackBitDepth, bitPerfectActive)
                ?: ConnectedAudioDevice()
        } else {
            _connectedDevice.value = ConnectedAudioDevice()
        }
    }

    fun applyPreferredMixerAttributes(
        trackSampleRateHz: Int,
        trackBitDepth: Int,
        bitPerfectRequested: Boolean
    ): Boolean {
        val device = currentRawDevice ?: return false
        val isUsb = device.type == AudioDeviceInfo.TYPE_USB_DEVICE || device.type == AudioDeviceInfo.TYPE_USB_HEADSET

        if (Build.VERSION.SDK_INT < 34 || !isUsb) {
            refreshDevices(trackSampleRateHz, trackBitDepth, bitPerfectActive = false)
            return false
        }

        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()

        if (!bitPerfectRequested) {
            runCatching { audioManager.clearPreferredMixerAttributes(attrs, device) }
            refreshDevices(trackSampleRateHz, trackBitDepth, bitPerfectActive = false)
            return false
        }

        return runCatching {
            val supported = audioManager.getSupportedMixerAttributes(device)
            val bitPerfectCandidates = supported.filter {
                it.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT
            }
            val exactMatch = bitPerfectCandidates.firstOrNull {
                it.format.sampleRate == trackSampleRateHz
            } ?: bitPerfectCandidates.firstOrNull()

            if (exactMatch != null) {
                val applied = audioManager.setPreferredMixerAttributes(attrs, device, exactMatch)
                val activeSr = exactMatch.format.sampleRate
                val activeBd = encodingToBitDepth(exactMatch.format.encoding)
                refreshDevices(activeSr, activeBd, bitPerfectActive = applied)
                applied
            } else {
                audioManager.clearPreferredMixerAttributes(attrs, device)
                refreshDevices(trackSampleRateHz, trackBitDepth, bitPerfectActive = false)
                false
            }
        }.getOrElse {
            refreshDevices(trackSampleRateHz, trackBitDepth, bitPerfectActive = false)
            false
        }
    }

    private fun mapDevice(
        info: AudioDeviceInfo,
        trackSampleRateHz: Int,
        trackBitDepth: Int,
        bitPerfectActive: Boolean
    ): ConnectedAudioDevice? {
        val isUsb = info.type == AudioDeviceInfo.TYPE_USB_DEVICE || info.type == AudioDeviceInfo.TYPE_USB_HEADSET
        val isWired = info.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
            info.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
            info.type == AudioDeviceInfo.TYPE_LINE_ANALOG
        val isBt = info.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
            (Build.VERSION.SDK_INT >= 31 && (info.type == AudioDeviceInfo.TYPE_BLE_HEADSET || info.type == AudioDeviceInfo.TYPE_BLE_SPEAKER))
        val isSpeaker = info.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER

        if (!isUsb && !isWired && !isBt && !isSpeaker) return null

        val typeLabel = when {
            isUsb -> "USB-C DAC"
            isWired -> "Wired IEM"
            isBt -> "Bluetooth"
            else -> "Speaker"
        }

        val rawName = info.productName?.toString()?.trim().orEmpty()
        val displayName = when {
            rawName.isNotBlank() && !rawName.equals(Build.MODEL, ignoreCase = true) -> rawName
            isUsb -> "USB-C Audio DAC"
            isWired -> "Wired IEM / 3.5mm"
            isBt -> "Bluetooth Audio"
            else -> "Device Speaker"
        }

        val sampleRates = info.sampleRates.toList().ifEmpty {
            if (isUsb) listOf(44100, 48000, 96000, 192000) else listOf(48000)
        }.sorted()

        val bitDepths = info.encodings.map(::encodingToBitDepth).distinct().sorted().ifEmpty {
            if (isUsb) listOf(16, 24, 32) else listOf(16)
        }

        val supportsBitPerfect = if (Build.VERSION.SDK_INT >= 34 && isUsb) {
            runCatching {
                audioManager.getSupportedMixerAttributes(info)
                    .any { it.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT }
            }.getOrDefault(false)
        } else {
            false
        }

        val activeSr = if (trackSampleRateHz in sampleRates) trackSampleRateHz
        else sampleRates.lastOrNull() ?: 48000

        val activeBd = if (trackBitDepth in bitDepths) trackBitDepth
        else bitDepths.maxOrNull() ?: 16

        return ConnectedAudioDevice(
            id = info.id,
            name = displayName,
            typeLabel = typeLabel,
            isUsbDac = isUsb,
            isWiredIem = isWired,
            isBluetooth = isBt,
            supportedSampleRates = sampleRates,
            supportedBitDepths = bitDepths,
            activeSampleRateHz = activeSr,
            activeBitDepth = activeBd,
            bitPerfectSupported = supportsBitPerfect,
            bitPerfectActive = bitPerfectActive && isUsb
        )
    }

    private fun encodingToBitDepth(encoding: Int): Int = when (encoding) {
        AudioFormat.ENCODING_PCM_24BIT_PACKED -> 24
        AudioFormat.ENCODING_PCM_32BIT, AudioFormat.ENCODING_PCM_FLOAT -> 32
        else -> 16
    }
}
