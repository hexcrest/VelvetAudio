package com.velvetaudio.app.data.repository

import com.velvetaudio.app.audio.AudioDeviceMonitor
import com.velvetaudio.app.audio.dsp.AudiophileDspAudioProcessor
import com.velvetaudio.app.audio.dsp.AutoEqParser
import com.velvetaudio.app.data.local.DspSettingsState
import com.velvetaudio.app.data.local.VelvetPreferences
import com.velvetaudio.app.data.local.db.IemProfileDao
import com.velvetaudio.app.data.local.db.IemProfileEntity
import com.velvetaudio.app.domain.model.IemProfile
import com.velvetaudio.app.domain.model.PeqBand
import com.velvetaudio.app.domain.model.starterIemProfiles
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DspProfileRepository @Inject constructor(
    private val profileDao: IemProfileDao,
    private val preferences: VelvetPreferences,
    private val dspProcessor: AudiophileDspAudioProcessor,
    private val audioDeviceMonitor: AudioDeviceMonitor,
    private val json: Json
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val dspSettings: Flow<DspSettingsState> = preferences.dspSettings

    val profiles: Flow<List<IemProfile>> = profileDao.observeProfiles().map { entities ->
        entities.map { it.toDomain() }
    }

    init {
        scope.launch {
            seedBuiltInProfiles()
            // Keep Media3 DSP AudioProcessor synchronized with DataStore state
            preferences.dspSettings.collect { state ->
                dspProcessor.updateSettings(state)
            }
        }
        scope.launch {
            // Auto-apply matching Per-IEM / Nozzle profile when USB-C IEM / DAC connects
            audioDeviceMonitor.connectedDevice
                .map { it.name to (it.isUsbDac || it.isWiredIem) }
                .distinctUntilChanged()
                .collect { (deviceName, isIemOrDac) ->
                    if (!isIemOrDac) return@collect
                    val current = preferences.dspSettings.first()
                    if (!current.autoApplyIemProfile) return@collect
                    val all = profileDao.getAllProfiles().map { it.toDomain() }
                    val matched = all.firstOrNull { profile ->
                        val kw = profile.deviceMatchKeyword
                        !kw.isNullOrBlank() && deviceName.contains(kw, ignoreCase = true)
                    }
                    if (matched != null && matched.id != current.activeProfileId) {
                        applyProfile(matched)
                    }
                }
        }
    }

    private suspend fun seedBuiltInProfiles() {
        val entities = starterIemProfiles().map { it.toEntity() }
        profileDao.insertIgnore(entities)
    }

    suspend fun applyProfile(profile: IemProfile) {
        val current = preferences.dspSettings.first()
        preferences.updateDspSettings(
            current.copy(
                activeProfileId = profile.id,
                activeProfileName = profile.name,
                preampDb = profile.preampDb,
                bands = profile.bands,
                crossfeedEnabled = profile.crossfeedEnabled,
                channelBalanceDb = profile.channelBalanceDb,
                softwareVolumePercent = profile.softwareVolumePercent
            )
        )
    }

    suspend fun updateBand(bandIndex: Int, gainDb: Float? = null, frequencyHz: Float? = null, qFactor: Float? = null, enabled: Boolean? = null) {
        val current = preferences.dspSettings.first()
        val updatedBands = current.bands.map { band ->
            if (band.index == bandIndex) {
                band.copy(
                    gainDb = gainDb?.coerceIn(-15f, 15f) ?: band.gainDb,
                    frequencyHz = frequencyHz?.coerceIn(20f, 20000f) ?: band.frequencyHz,
                    qFactor = qFactor?.coerceIn(0.1f, 15f) ?: band.qFactor,
                    enabled = enabled ?: band.enabled
                )
            } else {
                band
            }
        }
        preferences.updateDspSettings(current.copy(bands = updatedBands))
    }

    suspend fun updateUtilities(
        preampDb: Float? = null,
        crossfeedEnabled: Boolean? = null,
        channelBalanceDb: Float? = null,
        softwareVolumePercent: Float? = null,
        bitPerfectEnabled: Boolean? = null,
        autoApplyIemProfile: Boolean? = null
    ) {
        val current = preferences.dspSettings.first()
        preferences.updateDspSettings(
            current.copy(
                preampDb = preampDb?.coerceIn(-20f, 6f) ?: current.preampDb,
                crossfeedEnabled = crossfeedEnabled ?: current.crossfeedEnabled,
                channelBalanceDb = channelBalanceDb?.coerceIn(-6f, 6f) ?: current.channelBalanceDb,
                softwareVolumePercent = softwareVolumePercent?.coerceIn(0f, 100f) ?: current.softwareVolumePercent,
                bitPerfectEnabled = bitPerfectEnabled ?: current.bitPerfectEnabled,
                autoApplyIemProfile = autoApplyIemProfile ?: current.autoApplyIemProfile
            )
        )
    }

    suspend fun toggleBypass() {
        preferences.toggleBypassDsp()
    }

    suspend fun saveCustomProfile(name: String, deviceMatchKeyword: String?): IemProfile {
        val current = preferences.dspSettings.first()
        val profile = IemProfile(
            id = "custom_${UUID.randomUUID()}",
            name = name.trim().ifBlank { "Custom IEM Profile" },
            deviceMatchKeyword = deviceMatchKeyword?.trim()?.takeIf { it.isNotBlank() },
            preampDb = current.preampDb,
            bands = current.bands,
            crossfeedEnabled = current.crossfeedEnabled,
            channelBalanceDb = current.channelBalanceDb,
            softwareVolumePercent = current.softwareVolumePercent,
            isBuiltIn = false
        )
        profileDao.upsertProfile(profile.toEntity())
        applyProfile(profile)
        return profile
    }

    suspend fun importAutoEqText(profileName: String, rawText: String, deviceKeyword: String? = null): Result<IemProfile> {
        val parsed = AutoEqParser.parse(rawText)
            ?: return Result.failure(IllegalArgumentException("No valid AutoEq / Squiglink Filter lines found"))
        val current = preferences.dspSettings.first()
        val profile = IemProfile(
            id = "autoeq_${UUID.randomUUID()}",
            name = profileName.trim().ifBlank { "Imported AutoEq" },
            deviceMatchKeyword = deviceKeyword?.trim()?.takeIf { it.isNotBlank() },
            preampDb = parsed.preampDb,
            bands = parsed.bands,
            crossfeedEnabled = current.crossfeedEnabled,
            channelBalanceDb = current.channelBalanceDb,
            softwareVolumePercent = current.softwareVolumePercent,
            isBuiltIn = false
        )
        profileDao.upsertProfile(profile.toEntity())
        applyProfile(profile)
        return Result.success(profile)
    }

    suspend fun deleteCustomProfile(id: String) {
        profileDao.deleteCustomProfile(id)
    }

    private fun IemProfileEntity.toDomain(): IemProfile {
        val parsedBands = runCatching { json.decodeFromString<List<PeqBand>>(bandsJson) }
            .getOrElse { com.velvetaudio.app.domain.model.defaultFlatBands() }
        return IemProfile(
            id = id,
            name = name,
            deviceMatchKeyword = deviceMatchKeyword,
            preampDb = preampDb,
            bands = parsedBands,
            crossfeedEnabled = crossfeedEnabled,
            channelBalanceDb = channelBalanceDb,
            softwareVolumePercent = softwareVolumePercent,
            isBuiltIn = isBuiltIn
        )
    }

    private fun IemProfile.toEntity(): IemProfileEntity = IemProfileEntity(
        id = id,
        name = name,
        deviceMatchKeyword = deviceMatchKeyword,
        preampDb = preampDb,
        bandsJson = json.encodeToString(bands),
        crossfeedEnabled = crossfeedEnabled,
        channelBalanceDb = channelBalanceDb,
        softwareVolumePercent = softwareVolumePercent,
        isBuiltIn = isBuiltIn
    )
}
