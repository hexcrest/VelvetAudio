package com.velvetaudio.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.velvetaudio.app.data.local.DspSettingsState
import com.velvetaudio.app.domain.model.AudioSourceType
import com.velvetaudio.app.domain.model.AudioSpec
import com.velvetaudio.app.domain.model.ConnectedAudioDevice
import com.velvetaudio.app.domain.model.Track
import com.velvetaudio.app.ui.theme.LiquidGlassSurface
import com.velvetaudio.app.ui.theme.VelvetColors
import java.util.Locale

@Composable
fun AudioSpecsSheetContent(
    track: Track,
    device: ConnectedAudioDevice,
    dspSettings: DspSettingsState,
    onToggleBitPerfect: (Boolean) -> Unit
) {
    val spec = track.audioSpec
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "Audio Signal & DAC Specs",
            color = VelvetColors.TextPrimary,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold
        )

        LiquidGlassSurface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Source Stream / File", color = VelvetColors.GoldAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                SpecRow("Origin", if (spec.sourceType == AudioSourceType.LOCAL) "Local Device Storage" else "YouTube Music (InnerTube)")
                SpecRow("Format Badge", spec.displayBadge())
                SpecRow("Codec / Container", "${spec.codec} (${spec.container.uppercase()})")
                SpecRow("Bitrate", if (spec.bitrateKbps > 0) "${spec.bitrateKbps} kbps" else "Variable")
                SpecRow("Sample Rate / Depth", "${AudioSpec.formatSampleRate(spec.sampleRateHz)} • ${spec.bitDepth}-bit (${spec.channelCount}ch)")
                if (spec.itag != null) {
                    SpecRow("InnerTube itag", "${spec.itag}")
                }
            }
        }

        LiquidGlassSurface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Output Hardware & USB-C DAC", color = VelvetColors.LosslessEmerald, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                SpecRow("Connected Device", "${device.name} (${device.typeLabel})")
                SpecRow("Active Output Rate", "${device.activeBitDepth}-bit / ${AudioSpec.formatSampleRate(device.activeSampleRateHz)}")
                SpecRow("Supported Rates", device.supportedSampleRates.joinToString(", ") { AudioSpec.formatSampleRate(it) })
                SpecRow("Float PCM Pipeline", "Enabled (32-bit Float AudioTrack)")
                SpecRow(
                    "Bit-Perfect Mixer (API 34+)",
                    when {
                        device.bitPerfectActive -> "Active (Direct Hardware Path)"
                        device.bitPerfectSupported -> "Supported (Standby)"
                        else -> "Standard Android Audio Mixer"
                    }
                )
            }
        }

        LiquidGlassSurface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Active DSP Chain", color = VelvetColors.Magenta, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                val activeBands = dspSettings.bands.count { it.enabled && kotlin.math.abs(it.gainDb) > 0.05f }
                SpecRow("DSP Status", if (dspSettings.bypassAllDsp) "Bypassed (Bit-Clean)" else "Active (${dspSettings.activeProfileName})")
                SpecRow("Parametric EQ", "$activeBands / 10 Biquad Bands Active")
                SpecRow("Pre-Amp / Sw Vol", String.format(Locale.US, "%+.1f dB / %.0f%%", dspSettings.preampDb, dspSettings.softwareVolumePercent))
                SpecRow("Crossfeed / Balance", "${if (dspSettings.crossfeedEnabled) "On" else "Off"} / ${String.format(Locale.US, "%+.1f dB", dspSettings.channelBalanceDb)}")
            }
        }

        HorizontalDivider(color = VelvetColors.GlassBorder)

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text("Bit-Perfect Output Mode", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text("Request direct USB DAC mixer attributes for local lossless tracks", color = VelvetColors.TextSecondary, fontSize = 12.sp)
            }
            Switch(
                checked = dspSettings.bitPerfectEnabled,
                onCheckedChange = onToggleBitPerfect,
                colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = VelvetColors.LosslessEmerald)
            )
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
private fun SpecRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = VelvetColors.TextSecondary, fontSize = 12.sp)
        Text(value, color = VelvetColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}
