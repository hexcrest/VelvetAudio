package com.velvetaudio.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.velvetaudio.app.BuildConfig
import com.velvetaudio.app.data.local.AppearancePreferences
import com.velvetaudio.app.data.local.AudioQualityTier
import com.velvetaudio.app.data.local.AuthState
import com.velvetaudio.app.data.local.GlassIntensity
import com.velvetaudio.app.data.local.ListenTogetherMode
import com.velvetaudio.app.data.local.ListenTogetherSettings
import com.velvetaudio.app.data.local.PlaybackPreferences
import com.velvetaudio.app.data.local.ProxySettings
import com.velvetaudio.app.data.local.SocialIntegrationsState
import com.velvetaudio.app.data.repository.AppUpdateState
import com.velvetaudio.app.ui.theme.LiquidGlassSurface
import com.velvetaudio.app.ui.theme.LocalCanvasColor
import com.velvetaudio.app.ui.theme.VelvetColors

@Composable
fun BitChordSettingsScreen(
    authState: AuthState,
    playbackPrefs: PlaybackPreferences,
    appearancePrefs: AppearancePreferences,
    socialState: SocialIntegrationsState,
    listenTogetherSettings: ListenTogetherSettings,
    proxySettings: ProxySettings,
    spotifyImporting: Boolean,
    appUpdateState: AppUpdateState = AppUpdateState(),
    onCheckForUpdates: () -> Unit = {},
    onDownloadAndInstallUpdate: () -> Unit = {},
    onInstallDownloadedApk: () -> Unit = {},
    onBack: () -> Unit,
    onOpenLogin: () -> Unit,
    onSignOut: () -> Unit,
    onSyncYtNow: () -> Unit,
    onImportSpotify: (String) -> Unit,
    onOpenDspSuite: () -> Unit,
    onOpenListenTogether: () -> Unit,
    onSetNetworkQuality: (AudioQualityTier, AudioQualityTier) -> Unit,
    onSetCrossfadeSec: (Int) -> Unit,
    onSetPlaybackFlags: (Boolean?, Boolean?, Boolean?, Boolean?, Boolean?, Boolean?, Boolean?) -> Unit,
    onUpdateAppearance: (AppearancePreferences) -> Unit,
    onUpdateSocial: (SocialIntegrationsState) -> Unit,
    onUpdateListenTogether: (ListenTogetherSettings) -> Unit,
    onUpdateProxy: (ProxySettings) -> Unit
) {
    var spotifyUrl by remember { mutableStateOf("") }
    val context = LocalContext.current

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = LocalCanvasColor.current
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
                    }
                    Text("Settings", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
                }
            }

            // 1. Account & YouTube Music + Spotify Import
            item {
                SettingsSectionHeader(Icons.Rounded.AccountCircle, "Account & Music Sync", VelvetColors.Magenta)
                Spacer(modifier = Modifier.height(8.dp))
                LiquidGlassSurface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (authState.isLoggedIn) authState.accountLabel else "Guest Mode",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp
                                )
                                Text(
                                    text = if (authState.isLoggedIn) "Connected to YouTube Music (2FA/Cookies)"
                                    else "Sign in via WebView to sync all YT playlists, likes & history",
                                    color = VelvetColors.TextSecondary,
                                    fontSize = 12.sp
                                )
                            }
                            if (authState.isLoggedIn) {
                                IconButton(onClick = onSyncYtNow) {
                                    Icon(Icons.Rounded.Sync, contentDescription = "Sync YT", tint = VelvetColors.LosslessEmerald)
                                }
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (authState.isLoggedIn) {
                                OutlinedButton(onClick = onSignOut, modifier = Modifier.weight(1f)) {
                                    Text("Switch to Guest", color = Color.White)
                                }
                            } else {
                                Button(
                                    onClick = onOpenLogin,
                                    colors = ButtonDefaults.buttonColors(containerColor = VelvetColors.Magenta),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Sign in to YouTube Music")
                                }
                            }
                        }

                        HorizontalDivider(color = VelvetColors.GlassBorder)

                        Text("Import Spotify Playlist", color = VelvetColors.GoldAccent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        OutlinedTextField(
                            value = spotifyUrl,
                            onValueChange = { spotifyUrl = it },
                            label = { Text("Public Spotify Playlist URL") },
                            placeholder = { Text("https://open.spotify.com/playlist/...") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = {
                                if (spotifyUrl.isNotBlank()) onImportSpotify(spotifyUrl)
                            },
                            enabled = !spotifyImporting && spotifyUrl.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(containerColor = VelvetColors.LosslessEmerald.copy(alpha = 0.25f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (spotifyImporting) {
                                CircularProgressIndicator(color = VelvetColors.LosslessEmerald, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                            }
                            Text("Match & Import to VelvetAudio", color = VelvetColors.LosslessEmerald, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            // 2. Appearance & 120Hz Display
            item {
                SettingsSectionHeader(Icons.Rounded.Palette, "Appearance & 120Hz Display", VelvetColors.Indigo)
                Spacer(modifier = Modifier.height(8.dp))
                LiquidGlassSurface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SettingsToggle(
                            title = "120Hz High Refresh Rate",
                            subtitle = "Request highest ProMotion / LTPO display refresh mode",
                            checked = appearancePrefs.highRefreshRate120Hz,
                            onCheckedChange = { onUpdateAppearance(appearancePrefs.copy(highRefreshRate120Hz = it)) }
                        )
                        SettingsToggle(
                            title = "Dynamic Artwork Mesh Theme",
                            subtitle = "Animate multi-blob gradients from album artwork palette",
                            checked = appearancePrefs.dynamicArtworkTheme,
                            onCheckedChange = { onUpdateAppearance(appearancePrefs.copy(dynamicArtworkTheme = it)) }
                        )
                        SettingsToggle(
                            title = "AMOLED Pitch Black",
                            subtitle = "Pure #000000 background canvas on OLED displays",
                            checked = appearancePrefs.amoledPureBlack,
                            onCheckedChange = { onUpdateAppearance(appearancePrefs.copy(amoledPureBlack = it)) }
                        )
                        Text("iOS Liquid-Glass Frost Intensity", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            GlassIntensity.entries.forEach { level ->
                                FilterChip(
                                    selected = appearancePrefs.glassIntensity == level,
                                    onClick = { onUpdateAppearance(appearancePrefs.copy(glassIntensity = level)) },
                                    label = { Text(level.label, fontSize = 12.sp) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = VelvetColors.Indigo,
                                        selectedLabelColor = Color.White
                                    )
                                )
                            }
                        }
                    }
                }
            }

            // 3. Audio, Quality & BitChord Automix
            item {
                SettingsSectionHeader(Icons.Rounded.HighQuality, "Audio, Quality & Automix", VelvetColors.GoldAccent)
                Spacer(modifier = Modifier.height(8.dp))
                LiquidGlassSurface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Wi-Fi Stream Quality", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AudioQualityTier.entries.forEach { tier ->
                                FilterChip(
                                    selected = playbackPrefs.wifiQuality == tier,
                                    onClick = { onSetNetworkQuality(tier, playbackPrefs.mobileQuality) },
                                    label = { Text(tier.label, fontSize = 11.sp) }
                                )
                            }
                        }

                        Text("Mobile Data Quality", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AudioQualityTier.entries.forEach { tier ->
                                FilterChip(
                                    selected = playbackPrefs.mobileQuality == tier,
                                    onClick = { onSetNetworkQuality(playbackPrefs.wifiQuality, tier) },
                                    label = { Text(tier.label, fontSize = 11.sp) }
                                )
                            }
                        }

                        HorizontalDivider(color = VelvetColors.GlassBorder)

                        SettingsToggle(
                            title = "Automix DJ Transitions",
                            subtitle = "Smooth equal-power crossfade between queue tracks",
                            checked = playbackPrefs.automixEnabled,
                            onCheckedChange = { onSetPlaybackFlags(it, null, null, null, null, null, null) }
                        )
                        Column {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Crossfade Duration", color = Color.White, fontSize = 13.sp)
                                Text("${playbackPrefs.crossfadeDurationSec}s", color = VelvetColors.GoldAccent, fontWeight = FontWeight.Bold)
                            }
                            Slider(
                                value = playbackPrefs.crossfadeDurationSec.toFloat(),
                                onValueChange = { onSetCrossfadeSec(it.toInt()) },
                                valueRange = 0f..12f,
                                colors = SliderDefaults.colors(thumbColor = VelvetColors.Magenta, activeTrackColor = VelvetColors.Magenta)
                            )
                        }
                        SettingsToggle(
                            title = "Gapless Playback",
                            subtitle = "Seamless album & live concert transitions",
                            checked = playbackPrefs.gaplessPlayback,
                            onCheckedChange = { onSetPlaybackFlags(null, it, null, null, null, null, null) }
                        )
                        SettingsToggle(
                            title = "Skip Silence",
                            subtitle = "Automatically trim quiet gaps in audio streams",
                            checked = playbackPrefs.skipSilence,
                            onCheckedChange = { onSetPlaybackFlags(null, null, it, null, null, null, null) }
                        )
                        SettingsToggle(
                            title = "Audio Normalization",
                            subtitle = "Balance perceived loudness across mixed sources",
                            checked = playbackPrefs.normalizeAudio,
                            onCheckedChange = { onSetPlaybackFlags(null, null, null, it, null, null, null) }
                        )

                        Button(
                            onClick = onOpenDspSuite,
                            colors = ButtonDefaults.buttonColors(containerColor = VelvetColors.Indigo),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Equalizer, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Open 10-Band PEQ, AutoEq & USB DAC Suite")
                        }
                    }
                }
            }

            // 4. Listen Together Settings
            item {
                SettingsSectionHeader(Icons.Rounded.Groups, "Listen Together", VelvetColors.Magenta)
                Spacer(modifier = Modifier.height(8.dp))
                LiquidGlassSurface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(
                            onClick = onOpenListenTogether,
                            colors = ButtonDefaults.buttonColors(containerColor = VelvetColors.Magenta),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Groups, null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Open Listen Together Party Room")
                        }

                        var name by remember(listenTogetherSettings.displayName) { mutableStateOf(listenTogetherSettings.displayName) }
                        var serverUrl by remember(listenTogetherSettings.customServerUrl) { mutableStateOf(listenTogetherSettings.customServerUrl) }
                        OutlinedTextField(
                            value = name,
                            onValueChange = {
                                name = it
                                onUpdateListenTogether(listenTogetherSettings.copy(displayName = it))
                            },
                            label = { Text("Display Name in Party") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ListenTogetherMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = listenTogetherSettings.mode == mode,
                                    onClick = { onUpdateListenTogether(listenTogetherSettings.copy(mode = mode)) },
                                    label = { Text(mode.label, fontSize = 11.sp) }
                                )
                            }
                        }

                        if (listenTogetherSettings.mode == ListenTogetherMode.CUSTOM_SERVER) {
                            OutlinedTextField(
                                value = serverUrl,
                                onValueChange = {
                                    serverUrl = it
                                    onUpdateListenTogether(listenTogetherSettings.copy(customServerUrl = it))
                                },
                                label = { Text("Custom WebSocket Server URL") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            // 5. Social & Scrobbling (Discord RPC, Last.fm, ListenBrainz)
            item {
                SettingsSectionHeader(Icons.Rounded.MusicNote, "Discord RPC, Last.fm & ListenBrainz", VelvetColors.LosslessEmerald)
                Spacer(modifier = Modifier.height(8.dp))
                LiquidGlassSurface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SettingsToggle(
                            title = "Discord Rich Presence",
                            subtitle = "Broadcast current song, artist & timestamps via Discord Gateway",
                            checked = socialState.discordEnabled,
                            onCheckedChange = { onUpdateSocial(socialState.copy(discordEnabled = it)) }
                        )
                        if (socialState.discordEnabled) {
                            OutlinedTextField(
                                value = socialState.discordToken,
                                onValueChange = { onUpdateSocial(socialState.copy(discordToken = it)) },
                                label = { Text("Discord Gateway Token") },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        HorizontalDivider(color = VelvetColors.GlassBorder)

                        SettingsToggle(
                            title = "Last.fm Scrobbling",
                            subtitle = "Submit Now Playing & Scrobbles to Last.fm",
                            checked = socialState.lastFmEnabled,
                            onCheckedChange = { onUpdateSocial(socialState.copy(lastFmEnabled = it)) }
                        )
                        if (socialState.lastFmEnabled) {
                            OutlinedTextField(
                                value = socialState.lastFmApiKey,
                                onValueChange = { onUpdateSocial(socialState.copy(lastFmApiKey = it)) },
                                label = { Text("Last.fm API Key") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = socialState.lastFmApiSecret,
                                onValueChange = { onUpdateSocial(socialState.copy(lastFmApiSecret = it)) },
                                label = { Text("Last.fm API Secret") },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = socialState.lastFmSessionKey,
                                onValueChange = { onUpdateSocial(socialState.copy(lastFmSessionKey = it)) },
                                label = { Text("Last.fm Session Key") },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        HorizontalDivider(color = VelvetColors.GlassBorder)

                        SettingsToggle(
                            title = "ListenBrainz Scrobbling",
                            subtitle = "Submit real-time listens to listenbrainz.org",
                            checked = socialState.listenBrainzEnabled,
                            onCheckedChange = { onUpdateSocial(socialState.copy(listenBrainzEnabled = it)) }
                        )
                        if (socialState.listenBrainzEnabled) {
                            OutlinedTextField(
                                value = socialState.listenBrainzToken,
                                onValueChange = { onUpdateSocial(socialState.copy(listenBrainzToken = it)) },
                                label = { Text("ListenBrainz User Token") },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            // 6. Lyrics & Visuals
            item {
                SettingsSectionHeader(Icons.Rounded.Lyrics, "Lyrics Engine", VelvetColors.GoldAccent)
                Spacer(modifier = Modifier.height(8.dp))
                LiquidGlassSurface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SettingsToggle(
                            title = "Apple-Style Word Karaoke Glow",
                            subtitle = "Real-time horizontal BlendMode glow sweep",
                            checked = playbackPrefs.wordGlowLyrics,
                            onCheckedChange = { onSetPlaybackFlags(null, null, null, null, it, null, null) }
                        )
                        SettingsToggle(
                            title = "Depth-of-Field Lyric Blur",
                            subtitle = "Progressive blur on inactive lines (Android 12+)",
                            checked = playbackPrefs.lyricsBlurEnabled,
                            onCheckedChange = { onSetPlaybackFlags(null, null, null, null, null, it, null) }
                        )
                        SettingsToggle(
                            title = "Instrumental Interlude Dots",
                            subtitle = "Show 3 animated countdown dots during >4s breaks",
                            checked = playbackPrefs.lyricsInterludeDots,
                            onCheckedChange = { onSetPlaybackFlags(null, null, null, null, null, null, it) }
                        )
                    }
                }
            }

            // 7. Network & Proxy
            item {
                SettingsSectionHeader(Icons.Rounded.Public, "Network & Proxy", VelvetColors.Indigo)
                Spacer(modifier = Modifier.height(8.dp))
                LiquidGlassSurface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SettingsToggle(
                            title = "Enable HTTP / SOCKS5 Proxy",
                            subtitle = "Route InnerTube, Lyrics & WebSockets through custom proxy",
                            checked = proxySettings.enabled,
                            onCheckedChange = { onUpdateProxy(proxySettings.copy(enabled = it)) }
                        )
                        if (proxySettings.enabled) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("HTTP", "SOCKS").forEach { t ->
                                    FilterChip(
                                        selected = proxySettings.type == t,
                                        onClick = { onUpdateProxy(proxySettings.copy(type = t)) },
                                        label = { Text(t) }
                                    )
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = proxySettings.host,
                                    onValueChange = { onUpdateProxy(proxySettings.copy(host = it)) },
                                    label = { Text("Host") },
                                    singleLine = true,
                                    modifier = Modifier.weight(2f)
                                )
                                OutlinedTextField(
                                    value = proxySettings.port.toString(),
                                    onValueChange = {
                                        val p = it.toIntOrNull() ?: 8080
                                        onUpdateProxy(proxySettings.copy(port = p))
                                    },
                                    label = { Text("Port") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }

            // 8. About & In-App GitHub Updater
            item {
                SettingsSectionHeader(Icons.Rounded.Info, "About & App Updates", Color.White)
                Spacer(modifier = Modifier.height(8.dp))
                LiquidGlassSurface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "VelvetAudio v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                        Text("Package: ${BuildConfig.APPLICATION_ID}", color = VelvetColors.TextSecondary, fontSize = 12.sp)
                        Text(
                            "Engine: Media3 1.5.1 Float PCM + 64-bit Biquad PEQ + InnerTube + 6-Source Synced Lyrics + Listen Together",
                            color = VelvetColors.TextSecondary,
                            fontSize = 12.sp
                        )

                        HorizontalDivider(color = VelvetColors.GlassBorder)

                        Button(
                            onClick = onCheckForUpdates,
                            enabled = !appUpdateState.isChecking && !appUpdateState.isDownloading,
                            colors = ButtonDefaults.buttonColors(containerColor = VelvetColors.Indigo),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (appUpdateState.isChecking) {
                                CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                            } else {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                if (appUpdateState.isChecking) "Checking GitHub Releases..." else "Check for Updates",
                                fontWeight = FontWeight.Bold
                            )
                        }

                        if (appUpdateState.statusMessage.isNotBlank()) {
                            Text(
                                text = appUpdateState.statusMessage,
                                color = if (appUpdateState.updateAvailable) VelvetColors.LosslessEmerald else VelvetColors.TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }

                        appUpdateState.errorMessage?.takeIf { it.isNotBlank() }?.let { err ->
                            Text(text = err, color = Color(0xFFFCA5A5), fontSize = 12.sp)
                        }

                        if (appUpdateState.updateAvailable) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = VelvetColors.LosslessEmerald.copy(alpha = 0.14f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(Icons.Rounded.SystemUpdate, null, tint = VelvetColors.LosslessEmerald, modifier = Modifier.size(20.dp))
                                        val sizeMb = if (appUpdateState.apkSizeBytes > 0L) {
                                            String.format("%.1f MB", appUpdateState.apkSizeBytes / (1024f * 1024f))
                                        } else ""
                                        Text(
                                            text = "v${appUpdateState.latestVersion}${if (sizeMb.isNotBlank()) " • $sizeMb" else ""}",
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp
                                        )
                                    }

                                    if (appUpdateState.releaseNotes.isNotBlank()) {
                                        Text(
                                            text = appUpdateState.releaseNotes.take(420),
                                            color = VelvetColors.TextSecondary,
                                            fontSize = 11.sp
                                        )
                                    }

                                    if (appUpdateState.isDownloading) {
                                        LinearProgressIndicator(
                                            progress = { appUpdateState.downloadProgress },
                                            color = VelvetColors.LosslessEmerald,
                                            trackColor = Color.White.copy(alpha = 0.12f),
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }

                                    val actionLabel = when {
                                        appUpdateState.isDownloading ->
                                            "Downloading ${(appUpdateState.downloadProgress * 100).toInt()}%..."
                                        appUpdateState.needsInstallPermission ->
                                            "Permission Granted? Install Now"
                                        appUpdateState.downloadedApkPath != null ->
                                            "Install v${appUpdateState.latestVersion} Now"
                                        else ->
                                            "Download & Install v${appUpdateState.latestVersion}"
                                    }

                                    Button(
                                        onClick = {
                                            if (appUpdateState.downloadedApkPath != null) onInstallDownloadedApk()
                                            else onDownloadAndInstallUpdate()
                                        },
                                        enabled = !appUpdateState.isDownloading,
                                        colors = ButtonDefaults.buttonColors(containerColor = VelvetColors.Magenta),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(Icons.Rounded.Download, null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(actionLabel, fontWeight = FontWeight.Bold)
                                    }

                                    if (appUpdateState.releaseHtmlUrl.isNotBlank()) {
                                        OutlinedButton(
                                            onClick = {
                                                runCatching {
                                                    context.startActivity(
                                                        Intent(Intent.ACTION_VIEW, Uri.parse(appUpdateState.releaseHtmlUrl))
                                                    )
                                                }
                                            },
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text("Open Release on GitHub", color = Color.White, fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSectionHeader(icon: ImageVector, title: String, tint: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
        Text(title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun SettingsToggle(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) },
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = VelvetColors.TextSecondary, fontSize = 12.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = VelvetColors.Magenta)
        )
    }
}
