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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

private val Context.velvetDataStore: DataStore<Preferences> by preferencesDataStore(name = "velvet_prefs")

enum class AudioQualityTier(val label: String) {
    AUTO_HIGHEST("Auto (Highest Available)"),
    HIGH("High (Opus 251 / AAC 256)"),
    NORMAL("Normal (128 kbps)"),
    DATA_SAVER("Data Saver (48–64 kbps)")
}

enum class GlassIntensity(val label: String, val alphaMultiplier: Float) {
    SUBTLE("Subtle", 0.72f),
    RICH("Rich iOS Glass", 1.0f),
    ULTRA("Ultra Frosted", 1.35f)
}

enum class ListenTogetherMode(val label: String) {
    GLOBAL_RELAY("Global Party (Worldwide)"),
    BUILT_IN_LAN("Built-in LAN / Hotspot Server"),
    CUSTOM_SERVER("Custom WebSocket Server")
}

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
    val wifiQuality: AudioQualityTier = AudioQualityTier.AUTO_HIGHEST,
    val mobileQuality: AudioQualityTier = AudioQualityTier.HIGH,
    val crossfadeDurationSec: Int = 3,
    val automixEnabled: Boolean = true,
    val gaplessPlayback: Boolean = true,
    val skipSilence: Boolean = false,
    val normalizeAudio: Boolean = false,
    val playbackSpeed: Float = 1.0f,
    val playbackPitch: Float = 1.0f,
    val showLyricsTranslation: Boolean = true,
    val wordGlowLyrics: Boolean = true,
    val lyricsBlurEnabled: Boolean = true,
    val lyricsInterludeDots: Boolean = true
)

data class AppearancePreferences(
    val highRefreshRate120Hz: Boolean = true,
    val glassIntensity: GlassIntensity = GlassIntensity.RICH,
    val dynamicArtworkTheme: Boolean = true,
    val amoledPureBlack: Boolean = false
)

data class SocialIntegrationsState(
    val discordEnabled: Boolean = false,
    val discordToken: String = "",
    val lastFmEnabled: Boolean = false,
    val lastFmApiKey: String = "",
    val lastFmApiSecret: String = "",
    val lastFmSessionKey: String = "",
    val lastFmUsername: String = "",
    val listenBrainzEnabled: Boolean = false,
    val listenBrainzToken: String = ""
)

data class ListenTogetherSettings(
    val displayName: String = "Velvet Listener",
    val mode: ListenTogetherMode = ListenTogetherMode.GLOBAL_RELAY,
    val customServerUrl: String = "wss://listen.velvetaudio.app/ws",
    val lanPort: Int = 8765,
    val syncToleranceMs: Int = 450
)

data class ProxySettings(
    val enabled: Boolean = false,
    val type: String = "HTTP", // HTTP or SOCKS
    val host: String = "",
    val port: Int = 8080
)

data class AuthState(
    val cookieHeader: String = "",
    val sapisid: String = "",
    val visitorData: String = "",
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
        val YT_VISITOR_DATA = stringPreferencesKey("yt_visitor_data")
        val YT_ACCOUNT_LABEL = stringPreferencesKey("yt_account_label")

        val DATA_SAVER = booleanPreferencesKey("data_saver")
        val WIFI_QUALITY = stringPreferencesKey("wifi_quality")
        val MOBILE_QUALITY = stringPreferencesKey("mobile_quality")
        val CROSSFADE_SEC = intPreferencesKey("crossfade_sec")
        val AUTOMIX = booleanPreferencesKey("automix_enabled")
        val GAPLESS = booleanPreferencesKey("gapless_playback")
        val SKIP_SILENCE = booleanPreferencesKey("skip_silence")
        val NORMALIZE_AUDIO = booleanPreferencesKey("normalize_audio")
        val PLAYBACK_SPEED = floatPreferencesKey("playback_speed")
        val PLAYBACK_PITCH = floatPreferencesKey("playback_pitch")
        val SHOW_TRANSLATION = booleanPreferencesKey("show_translation")
        val WORD_GLOW = booleanPreferencesKey("word_glow_lyrics")
        val LYRICS_BLUR = booleanPreferencesKey("lyrics_blur")
        val LYRICS_DOTS = booleanPreferencesKey("lyrics_interlude_dots")

        val HIGH_REFRESH_120HZ = booleanPreferencesKey("ui_120hz")
        val GLASS_INTENSITY = stringPreferencesKey("ui_glass_intensity")
        val DYNAMIC_ARTWORK_THEME = booleanPreferencesKey("ui_dynamic_theme")
        val AMOLED_BLACK = booleanPreferencesKey("ui_amoled_black")

        val DISCORD_ENABLED = booleanPreferencesKey("social_discord_enabled")
        val DISCORD_TOKEN = stringPreferencesKey("social_discord_token")
        val LASTFM_ENABLED = booleanPreferencesKey("social_lastfm_enabled")
        val LASTFM_API_KEY = stringPreferencesKey("social_lastfm_api_key")
        val LASTFM_SECRET = stringPreferencesKey("social_lastfm_secret")
        val LASTFM_SESSION = stringPreferencesKey("social_lastfm_session")
        val LASTFM_USER = stringPreferencesKey("social_lastfm_user")
        val LB_ENABLED = booleanPreferencesKey("social_lb_enabled")
        val LB_TOKEN = stringPreferencesKey("social_lb_token")

        val LT_DISPLAY_NAME = stringPreferencesKey("lt_display_name")
        val LT_MODE = stringPreferencesKey("lt_mode")
        val LT_SERVER_URL = stringPreferencesKey("lt_server_url")
        val LT_LAN_PORT = intPreferencesKey("lt_lan_port")
        val LT_TOLERANCE = intPreferencesKey("lt_tolerance_ms")

        val PROXY_ENABLED = booleanPreferencesKey("proxy_enabled")
        val PROXY_TYPE = stringPreferencesKey("proxy_type")
        val PROXY_HOST = stringPreferencesKey("proxy_host")
        val PROXY_PORT = intPreferencesKey("proxy_port")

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
        val PREFERRED_LYRICS_PROVIDERS = stringPreferencesKey("preferred_lyrics_providers_json")
    }

    val authState: Flow<AuthState> = context.velvetDataStore.data.map { prefs ->
        val cookie = prefs[Keys.YT_COOKIE].orEmpty()
        val sapisid = prefs[Keys.YT_SAPISID].orEmpty()
        AuthState(
            cookieHeader = cookie,
            sapisid = sapisid,
            visitorData = prefs[Keys.YT_VISITOR_DATA].orEmpty(),
            accountLabel = prefs[Keys.YT_ACCOUNT_LABEL] ?: "Guest Mode",
            isLoggedIn = cookie.isNotBlank() && sapisid.isNotBlank()
        )
    }

    val playbackPreferences: Flow<PlaybackPreferences> = context.velvetDataStore.data.map { prefs ->
        val dataSaver = prefs[Keys.DATA_SAVER] ?: false
        PlaybackPreferences(
            dataSaverEnabled = dataSaver,
            wifiQuality = runCatching { AudioQualityTier.valueOf(prefs[Keys.WIFI_QUALITY] ?: "") }
                .getOrDefault(if (dataSaver) AudioQualityTier.DATA_SAVER else AudioQualityTier.AUTO_HIGHEST),
            mobileQuality = runCatching { AudioQualityTier.valueOf(prefs[Keys.MOBILE_QUALITY] ?: "") }
                .getOrDefault(if (dataSaver) AudioQualityTier.DATA_SAVER else AudioQualityTier.HIGH),
            crossfadeDurationSec = (prefs[Keys.CROSSFADE_SEC] ?: 3).coerceIn(0, 12),
            automixEnabled = prefs[Keys.AUTOMIX] ?: true,
            gaplessPlayback = prefs[Keys.GAPLESS] ?: true,
            skipSilence = prefs[Keys.SKIP_SILENCE] ?: false,
            normalizeAudio = prefs[Keys.NORMALIZE_AUDIO] ?: false,
            playbackSpeed = (prefs[Keys.PLAYBACK_SPEED] ?: 1.0f).coerceIn(0.5f, 2.0f),
            playbackPitch = (prefs[Keys.PLAYBACK_PITCH] ?: 1.0f).coerceIn(0.5f, 2.0f),
            showLyricsTranslation = prefs[Keys.SHOW_TRANSLATION] ?: true,
            wordGlowLyrics = prefs[Keys.WORD_GLOW] ?: true,
            lyricsBlurEnabled = prefs[Keys.LYRICS_BLUR] ?: true,
            lyricsInterludeDots = prefs[Keys.LYRICS_DOTS] ?: true
        )
    }

    val appearancePreferences: Flow<AppearancePreferences> = context.velvetDataStore.data.map { prefs ->
        AppearancePreferences(
            highRefreshRate120Hz = prefs[Keys.HIGH_REFRESH_120HZ] ?: true,
            glassIntensity = runCatching { GlassIntensity.valueOf(prefs[Keys.GLASS_INTENSITY] ?: "") }
                .getOrDefault(GlassIntensity.RICH),
            dynamicArtworkTheme = prefs[Keys.DYNAMIC_ARTWORK_THEME] ?: true,
            amoledPureBlack = prefs[Keys.AMOLED_BLACK] ?: false
        )
    }

    val socialIntegrations: Flow<SocialIntegrationsState> = context.velvetDataStore.data.map { prefs ->
        SocialIntegrationsState(
            discordEnabled = prefs[Keys.DISCORD_ENABLED] ?: false,
            discordToken = prefs[Keys.DISCORD_TOKEN].orEmpty(),
            lastFmEnabled = prefs[Keys.LASTFM_ENABLED] ?: false,
            lastFmApiKey = prefs[Keys.LASTFM_API_KEY].orEmpty(),
            lastFmApiSecret = prefs[Keys.LASTFM_SECRET].orEmpty(),
            lastFmSessionKey = prefs[Keys.LASTFM_SESSION].orEmpty(),
            lastFmUsername = prefs[Keys.LASTFM_USER].orEmpty(),
            listenBrainzEnabled = prefs[Keys.LB_ENABLED] ?: false,
            listenBrainzToken = prefs[Keys.LB_TOKEN].orEmpty()
        )
    }

    val listenTogetherSettings: Flow<ListenTogetherSettings> = context.velvetDataStore.data.map { prefs ->
        ListenTogetherSettings(
            displayName = prefs[Keys.LT_DISPLAY_NAME]?.takeIf { it.isNotBlank() } ?: "Velvet Listener",
            mode = runCatching { ListenTogetherMode.valueOf(prefs[Keys.LT_MODE] ?: "") }
                .getOrDefault(ListenTogetherMode.GLOBAL_RELAY),
            customServerUrl = prefs[Keys.LT_SERVER_URL]?.takeIf { it.isNotBlank() }
                ?: "wss://listen.velvetaudio.app/ws",
            lanPort = (prefs[Keys.LT_LAN_PORT] ?: 8765).coerceIn(1024, 65535),
            syncToleranceMs = (prefs[Keys.LT_TOLERANCE] ?: 450).coerceIn(100, 2000)
        )
    }

    val proxySettings: Flow<ProxySettings> = context.velvetDataStore.data.map { prefs ->
        ProxySettings(
            enabled = prefs[Keys.PROXY_ENABLED] ?: false,
            type = prefs[Keys.PROXY_TYPE] ?: "HTTP",
            host = prefs[Keys.PROXY_HOST].orEmpty(),
            port = (prefs[Keys.PROXY_PORT] ?: 8080).coerceIn(1, 65535)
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

    suspend fun saveYouTubeAuth(cookieHeader: String, sapisid: String, accountLabel: String, visitorData: String = "") {
        context.velvetDataStore.edit { prefs ->
            prefs[Keys.YT_COOKIE] = cookieHeader
            prefs[Keys.YT_SAPISID] = sapisid
            if (visitorData.isNotBlank()) prefs[Keys.YT_VISITOR_DATA] = visitorData
            prefs[Keys.YT_ACCOUNT_LABEL] = accountLabel
        }
    }

    suspend fun saveVisitorData(visitorData: String) {
        if (visitorData.isBlank()) return
        context.velvetDataStore.edit { it[Keys.YT_VISITOR_DATA] = visitorData }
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

    suspend fun setNetworkQuality(wifi: AudioQualityTier, mobile: AudioQualityTier) {
        context.velvetDataStore.edit {
            it[Keys.WIFI_QUALITY] = wifi.name
            it[Keys.MOBILE_QUALITY] = mobile.name
            it[Keys.DATA_SAVER] = (wifi == AudioQualityTier.DATA_SAVER && mobile == AudioQualityTier.DATA_SAVER)
        }
    }

    suspend fun setCrossfadeSec(seconds: Int) {
        context.velvetDataStore.edit { it[Keys.CROSSFADE_SEC] = seconds.coerceIn(0, 12) }
    }

    suspend fun setPlaybackFlags(
        automix: Boolean? = null,
        gapless: Boolean? = null,
        skipSilence: Boolean? = null,
        normalize: Boolean? = null,
        wordGlow: Boolean? = null,
        lyricsBlur: Boolean? = null,
        interludeDots: Boolean? = null
    ) {
        context.velvetDataStore.edit { prefs ->
            automix?.let { prefs[Keys.AUTOMIX] = it }
            gapless?.let { prefs[Keys.GAPLESS] = it }
            skipSilence?.let { prefs[Keys.SKIP_SILENCE] = it }
            normalize?.let { prefs[Keys.NORMALIZE_AUDIO] = it }
            wordGlow?.let { prefs[Keys.WORD_GLOW] = it }
            lyricsBlur?.let { prefs[Keys.LYRICS_BLUR] = it }
            interludeDots?.let { prefs[Keys.LYRICS_DOTS] = it }
        }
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

    suspend fun updateAppearance(state: AppearancePreferences) {
        context.velvetDataStore.edit { prefs ->
            prefs[Keys.HIGH_REFRESH_120HZ] = state.highRefreshRate120Hz
            prefs[Keys.GLASS_INTENSITY] = state.glassIntensity.name
            prefs[Keys.DYNAMIC_ARTWORK_THEME] = state.dynamicArtworkTheme
            prefs[Keys.AMOLED_BLACK] = state.amoledPureBlack
        }
    }

    suspend fun updateSocialIntegrations(state: SocialIntegrationsState) {
        context.velvetDataStore.edit { prefs ->
            prefs[Keys.DISCORD_ENABLED] = state.discordEnabled
            prefs[Keys.DISCORD_TOKEN] = state.discordToken
            prefs[Keys.LASTFM_ENABLED] = state.lastFmEnabled
            prefs[Keys.LASTFM_API_KEY] = state.lastFmApiKey
            prefs[Keys.LASTFM_SECRET] = state.lastFmApiSecret
            prefs[Keys.LASTFM_SESSION] = state.lastFmSessionKey
            prefs[Keys.LASTFM_USER] = state.lastFmUsername
            prefs[Keys.LB_ENABLED] = state.listenBrainzEnabled
            prefs[Keys.LB_TOKEN] = state.listenBrainzToken
        }
    }

    suspend fun updateListenTogetherSettings(state: ListenTogetherSettings) {
        context.velvetDataStore.edit { prefs ->
            prefs[Keys.LT_DISPLAY_NAME] = state.displayName
            prefs[Keys.LT_MODE] = state.mode.name
            prefs[Keys.LT_SERVER_URL] = state.customServerUrl
            prefs[Keys.LT_LAN_PORT] = state.lanPort
            prefs[Keys.LT_TOLERANCE] = state.syncToleranceMs
        }
    }

    suspend fun updateProxySettings(state: ProxySettings) {
        context.velvetDataStore.edit { prefs ->
            prefs[Keys.PROXY_ENABLED] = state.enabled
            prefs[Keys.PROXY_TYPE] = state.type
            prefs[Keys.PROXY_HOST] = state.host
            prefs[Keys.PROXY_PORT] = state.port
        }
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

    suspend fun getPreferredLyricsProvider(trackId: String): String? {
        if (trackId.isBlank()) return null
        val raw = context.velvetDataStore.data.first()[Keys.PREFERRED_LYRICS_PROVIDERS] ?: return null
        val map = runCatching { json.decodeFromString<Map<String, String>>(raw) }.getOrNull() ?: return null
        return map[trackId]?.takeIf { it.isNotBlank() }
    }

    suspend fun setPreferredLyricsProvider(trackId: String, sourceName: String?) {
        if (trackId.isBlank()) return
        context.velvetDataStore.edit { prefs ->
            val raw = prefs[Keys.PREFERRED_LYRICS_PROVIDERS]
            val map = runCatching { json.decodeFromString<LinkedHashMap<String, String>>(raw.orEmpty()) }
                .getOrElse { linkedMapOf() }
            map.remove(trackId)
            if (!sourceName.isNullOrBlank()) {
                map[trackId] = sourceName
            }
            while (map.size > 250) {
                val oldestKey = map.keys.firstOrNull() ?: break
                map.remove(oldestKey)
            }
            prefs[Keys.PREFERRED_LYRICS_PROVIDERS] = json.encodeToString(map)
        }
    }
}
