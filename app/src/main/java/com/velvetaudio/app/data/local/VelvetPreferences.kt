package com.velvetaudio.app.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.velvetaudio.app.domain.model.PeqBand
import com.velvetaudio.app.domain.model.defaultFlatBands
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

private val Context.velvetDataStore: DataStore<Preferences> by preferencesDataStore(name = "velvet_prefs")

data class DspSettingsState(
    val activeProfileId: String = "preset_flat",
    val activeProfileName: String = "Flat",
    val preampDb: Float = 0f,
    val bands: List<PeqBand> = defaultFlatBands(),
    val crossfeedEnabled: Boolean = false,
    val channelBalanceDb: Float = 0f,
    val softwareVolumePercent: Float = 100f,
    val bypassAllDsp: Boolean = false,
    val bitPerfectEnabled: Boolean = true,
    val autoApplyIemProfile: Boolean = true
)

data class PlaybackPreferences(
    val dataSaverEnabled: Boolean = false,
    val crossfadeDurationSec: Int = 3,
    val playbackSpeed: Float = 1.0f,
    val playbackPitch: Float = 1.0f,
    val showLyricsTranslation: Boolean = true
)

data class AuthState(
    val cookieHeader: String = "",
    val sapisid: String = "",
    val accountLabel: String = "Guest Mode",
    val isLoggedIn: Boolean = false
)

@Singleton
class VelvetPreferences @Inject constructor(
    @ApplicationContext private val context: Context,
    private val json: Json
) {
    private object Keys {
        val YT_COOKIE = stringPreferencesKey("yt_cookie")
        val YT_SAPISID = stringPreferencesKey("yt_sapisid")
        val YT_ACCOUNT_LABEL = stringPreferencesKey("yt_account_label")
        val DATA_SAVER = booleanPreferencesKey("data_saver")
        val CROSSFADE_SEC = intPreferencesKey("crossfade_sec")
        val PLAYBACK_SPEED = floatPreferencesKey("playback_speed")
        val PLAYBACK_PITCH = floatPreferencesKey("playback_pitch")
        val SHOW_TRANSLATION = booleanPreferencesKey("show_translation")

        val ACTIVE_PROFILE_ID = stringPreferencesKey("dsp_profile_id")
        val ACTIVE_PROFILE_NAME = stringPreferencesKey("dsp_profile_name")
        val PREAMP_DB = floatPreferencesKey("dsp_preamp_db")
        val BANDS_JSON = stringPreferencesKey("dsp_bands_json")
        val CROSSFEED = booleanPreferencesKey("dsp_crossfeed")
        val BALANCE_DB = floatPreferencesKey("dsp_balance_db")
        val SW_VOLUME_PCT = floatPreferencesKey("dsp_sw_vol_pct")
        val BYPASS_DSP = booleanPreferencesKey("dsp_bypass_all")
        val BIT_PERFECT = booleanPreferencesKey("dsp_bit_perfect")
        val AUTO_APPLY_IEM = booleanPreferencesKey("dsp_auto_apply_iem")
    }

    val authState: Flow<AuthState> = context.velvetDataStore.data.map { prefs ->
        val cookie = prefs[Keys.YT_COOKIE].orEmpty()
        val sapisid = prefs[Keys.YT_SAPISID].orEmpty()
        AuthState(
            cookieHeader = cookie,
            sapisid = sapisid,
            accountLabel = prefs[Keys.YT_ACCOUNT_LABEL] ?: "Guest Mode",
            isLoggedIn = cookie.isNotBlank() && sapisid.isNotBlank()
        )
    }

    val playbackPreferences: Flow<PlaybackPreferences> = context.velvetDataStore.data.map { prefs ->
        PlaybackPreferences(
            dataSaverEnabled = prefs[Keys.DATA_SAVER] ?: false,
            crossfadeDurationSec = (prefs[Keys.CROSSFADE_SEC] ?: 3).coerceIn(0, 12),
            playbackSpeed = (prefs[Keys.PLAYBACK_SPEED] ?: 1.0f).coerceIn(0.5f, 2.0f),
            playbackPitch = (prefs[Keys.PLAYBACK_PITCH] ?: 1.0f).coerceIn(0.5f, 2.0f),
            showLyricsTranslation = prefs[Keys.SHOW_TRANSLATION] ?: true
        )
    }

    val dspSettings: Flow<DspSettingsState> = context.velvetDataStore.data.map { prefs ->
        val bandsJson = prefs[Keys.BANDS_JSON]
        val bands = if (!bandsJson.isNullOrBlank()) {
            runCatching { json.decodeFromString<List<PeqBand>>(bandsJson) }
                .getOrElse { defaultFlatBands() }
        } else {
            defaultFlatBands()
        }
        DspSettingsState(
            activeProfileId = prefs[Keys.ACTIVE_PROFILE_ID] ?: "preset_flat",
            activeProfileName = prefs[Keys.ACTIVE_PROFILE_NAME] ?: "Flat",
            preampDb = prefs[Keys.PREAMP_DB] ?: 0f,
            bands = bands,
            crossfeedEnabled = prefs[Keys.CROSSFEED] ?: false,
            channelBalanceDb = prefs[Keys.BALANCE_DB] ?: 0f,
            softwareVolumePercent = prefs[Keys.SW_VOLUME_PCT] ?: 100f,
            bypassAllDsp = prefs[Keys.BYPASS_DSP] ?: false,
            bitPerfectEnabled = prefs[Keys.BIT_PERFECT] ?: true,
            autoApplyIemProfile = prefs[Keys.AUTO_APPLY_IEM] ?: true
        )
    }

    suspend fun saveYouTubeAuth(cookieHeader: String, sapisid: String, accountLabel: String) {
        context.velvetDataStore.edit { prefs ->
            prefs[Keys.YT_COOKIE] = cookieHeader
            prefs[Keys.YT_SAPISID] = sapisid
            prefs[Keys.YT_ACCOUNT_LABEL] = accountLabel
        }
    }

    suspend fun clearYouTubeAuth() {
        context.velvetDataStore.edit { prefs ->
            prefs.remove(Keys.YT_COOKIE)
            prefs.remove(Keys.YT_SAPISID)
            prefs[Keys.YT_ACCOUNT_LABEL] = "Guest Mode"
        }
    }

    suspend fun setDataSaver(enabled: Boolean) {
        context.velvetDataStore.edit { it[Keys.DATA_SAVER] = enabled }
    }

    suspend fun setCrossfadeSec(seconds: Int) {
        context.velvetDataStore.edit { it[Keys.CROSSFADE_SEC] = seconds.coerceIn(0, 12) }
    }

    suspend fun setPlaybackSpeedPitch(speed: Float, pitch: Float) {
        context.velvetDataStore.edit {
            it[Keys.PLAYBACK_SPEED] = speed.coerceIn(0.5f, 2.0f)
            it[Keys.PLAYBACK_PITCH] = pitch.coerceIn(0.5f, 2.0f)
        }
    }

    suspend fun setShowLyricsTranslation(show: Boolean) {
        context.velvetDataStore.edit { it[Keys.SHOW_TRANSLATION] = show }
    }

    suspend fun updateDspSettings(state: DspSettingsState) {
        context.velvetDataStore.edit { prefs ->
            prefs[Keys.ACTIVE_PROFILE_ID] = state.activeProfileId
            prefs[Keys.ACTIVE_PROFILE_NAME] = state.activeProfileName
            prefs[Keys.PREAMP_DB] = state.preampDb
            prefs[Keys.BANDS_JSON] = json.encodeToString(state.bands)
            prefs[Keys.CROSSFEED] = state.crossfeedEnabled
            prefs[Keys.BALANCE_DB] = state.channelBalanceDb
            prefs[Keys.SW_VOLUME_PCT] = state.softwareVolumePercent
            prefs[Keys.BYPASS_DSP] = state.bypassAllDsp
            prefs[Keys.BIT_PERFECT] = state.bitPerfectEnabled
            prefs[Keys.AUTO_APPLY_IEM] = state.autoApplyIemProfile
        }
    }

    suspend fun toggleBypassDsp() {
        context.velvetDataStore.edit { prefs ->
            val current = prefs[Keys.BYPASS_DSP] ?: false
            prefs[Keys.BYPASS_DSP] = !current
        }
    }

    suspend fun setBitPerfectEnabled(enabled: Boolean) {
        context.velvetDataStore.edit { it[Keys.BIT_PERFECT] = enabled }
    }
}
