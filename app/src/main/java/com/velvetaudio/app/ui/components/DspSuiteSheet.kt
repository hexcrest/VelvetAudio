package com.velvetaudio.app.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.velvetaudio.app.data.local.DspSettingsState
import com.velvetaudio.app.domain.model.ConnectedAudioDevice
import com.velvetaudio.app.domain.model.FilterType
import com.velvetaudio.app.domain.model.IemProfile
import com.velvetaudio.app.domain.model.PeqBand
import com.velvetaudio.app.ui.theme.LiquidGlassSurface
import com.velvetaudio.app.ui.theme.VelvetColors
import java.util.Locale
import kotlin.math.ln
import kotlin.math.pow

@Composable
fun DspSuiteContent(
    dspSettings: DspSettingsState,
    profiles: List<IemProfile>,
    connectedDevice: ConnectedAudioDevice,
    onApplyProfile: (IemProfile) -> Unit,
    onUpdateBand: (Int, Float?, Float?, Float?, Boolean?) -> Unit,
    onUpdateUtilities: (Float?, Boolean?, Float?, Float?, Boolean?, Boolean?) -> Unit,
    onToggleBypass: () -> Unit,
    onSaveCustomProfile: (String, String?) -> Unit,
    onImportAutoEq: (String, String, String?) -> Unit,
    onDeleteProfile: (String) -> Unit
) {
    val context = LocalContext.current
    var selectedBandIndex by remember { mutableIntStateOf(0) }
    var showSaveDialog by remember { mutableStateOf(false) }
    var showAutoEqDialog by remember { mutableStateOf(false) }
    var autoEqText by remember { mutableStateOf("") }
    var autoEqName by remember { mutableStateOf("AutoEq IEM") }
    var autoEqKeyword by remember { mutableStateOf(if (connectedDevice.isUsbDac) connectedDevice.name else "") }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            val content = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()
            if (!content.isNullOrBlank()) {
                autoEqText = content
                showAutoEqDialog = true
            }
        }
    }

    val selectedBand = dspSettings.bands.getOrNull(selectedBandIndex) ?: dspSettings.bands.firstOrNull()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Header + One-Tap A/B EQ Compare
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Audiophile DSP & IEM Suite",
                    color = VelvetColors.TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${connectedDevice.name} • ${dspSettings.activeProfileName}",
                    color = VelvetColors.TextSecondary,
                    fontSize = 12.sp
                )
            }
            Surface(
                onClick = onToggleBypass,
                shape = CircleShape,
                color = if (dspSettings.bypassAllDsp) Color.White.copy(alpha = 0.12f) else VelvetColors.Magenta
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.CompareArrows, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Text(
                        text = if (dspSettings.bypassAllDsp) "Bypassed (B)" else "DSP On (A)",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Profiles & Per-IEM Nozzle Presets
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("IEM / Nozzle Profiles", color = VelvetColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = { filePicker.launch(arrayOf("text/plain", "*/*")) }) {
                        Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Import AutoEq", fontSize = 12.sp)
                    }
                    TextButton(onClick = { showSaveDialog = true }) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Save", fontSize = 12.sp)
                    }
                }
            }

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                profiles.forEach { profile ->
                    val selected = profile.id == dspSettings.activeProfileId
                    FilterChip(
                        selected = selected,
                        onClick = { onApplyProfile(profile) },
                        label = { Text(profile.name, fontSize = 12.sp) },
                        trailingIcon = if (!profile.isBuiltIn && selected) {
                            {
                                Icon(
                                    Icons.Rounded.Delete,
                                    contentDescription = "Delete",
                                    modifier = Modifier
                                        .size(15.dp)
                                        .clickable { onDeleteProfile(profile.id) }
                                )
                            }
                        } else null,
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = VelvetColors.Indigo.copy(alpha = 0.6f),
                            selectedLabelColor = Color.White,
                            labelColor = VelvetColors.TextSecondary
                        )
                    )
                }
            }
        }

        // Frequency Response Curve Preview
        LiquidGlassSurface(
            modifier = Modifier.fillMaxWidth().height(120.dp),
            shape = RoundedCornerShape(16.dp)
        ) {
            PeqCurveCanvas(
                bands = dspSettings.bands,
                preampDb = dspSettings.preampDb,
                bypassed = dspSettings.bypassAllDsp,
                selectedBand = selectedBandIndex
            )
        }

        // Pre-Amp Headroom
        Column {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Pre-Amp Headroom", color = VelvetColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    text = String.format(Locale.US, "%+.1f dB", dspSettings.preampDb),
                    color = VelvetColors.GoldAccent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Slider(
                value = dspSettings.preampDb,
                onValueChange = { onUpdateUtilities(it, null, null, null, null, null) },
                valueRange = -15f..6f,
                colors = SliderDefaults.colors(thumbColor = VelvetColors.GoldAccent, activeTrackColor = VelvetColors.GoldAccent)
            )
        }

        // 10-Band PEQ Selector
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            dspSettings.bands.forEach { band ->
                val isSel = band.index == selectedBandIndex
                Surface(
                    onClick = { selectedBandIndex = band.index },
                    shape = RoundedCornerShape(12.dp),
                    color = when {
                        isSel -> VelvetColors.Magenta
                        band.enabled && kotlin.math.abs(band.gainDb) > 0.05f -> VelvetColors.Indigo.copy(alpha = 0.45f)
                        else -> Color.White.copy(alpha = 0.08f)
                    }
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = if (band.frequencyHz >= 1000f) "${(band.frequencyHz / 1000f).toInt()}k" else "${band.frequencyHz.toInt()}",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = String.format(Locale.US, "%+.1f", band.gainDb),
                            color = Color.White.copy(alpha = 0.85f),
                            fontSize = 10.sp
                        )
                    }
                }
            }
        }

        // Selected Band Controls
        if (selectedBand != null) {
            LiquidGlassSurface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Band ${selectedBand.index + 1} (${selectedBand.type.name.replace('_', ' ')})",
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Switch(
                            checked = selectedBand.enabled,
                            onCheckedChange = { onUpdateBand(selectedBand.index, null, null, null, it) },
                            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = VelvetColors.Magenta)
                        )
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Gain", color = VelvetColors.TextSecondary, fontSize = 12.sp)
                        Text(String.format(Locale.US, "%+.1f dB", selectedBand.gainDb), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    Slider(
                        value = selectedBand.gainDb,
                        onValueChange = { onUpdateBand(selectedBand.index, it, null, null, null) },
                        valueRange = -12f..12f,
                        colors = SliderDefaults.colors(thumbColor = VelvetColors.Magenta, activeTrackColor = VelvetColors.Magenta)
                    )

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Frequency", color = VelvetColors.TextSecondary, fontSize = 12.sp)
                        Text("${selectedBand.frequencyHz.toInt()} Hz", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    val logMin = ln(20f)
                    val logMax = ln(20000f)
                    val normFreq = ((ln(selectedBand.frequencyHz.coerceIn(20f, 20000f)) - logMin) / (logMax - logMin)).coerceIn(0f, 1f)
                    Slider(
                        value = normFreq,
                        onValueChange = { v ->
                            val hz = kotlin.math.exp(logMin + v * (logMax - logMin))
                            onUpdateBand(selectedBand.index, null, hz, null, null)
                        },
                        colors = SliderDefaults.colors(thumbColor = VelvetColors.Indigo, activeTrackColor = VelvetColors.Indigo)
                    )

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Q-Factor", color = VelvetColors.TextSecondary, fontSize = 12.sp)
                        Text(String.format(Locale.US, "%.2f", selectedBand.qFactor), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    Slider(
                        value = selectedBand.qFactor,
                        onValueChange = { onUpdateBand(selectedBand.index, null, null, it, null) },
                        valueRange = 0.25f..8.0f,
                        colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White.copy(alpha = 0.7f))
                    )
                }
            }
        }

        HorizontalDivider(color = VelvetColors.GlassBorder)

        // IEM Utilities Section
        Text("IEM & USB-C DAC Utilities", color = VelvetColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)

        // Software Volume Attenuator
        val attenDb = if (dspSettings.softwareVolumePercent <= 0.1f) -40f
        else -40f * (1f - dspSettings.softwareVolumePercent / 100f)
        Column {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Fine IEM Software Volume", color = VelvetColors.TextPrimary, fontSize = 13.sp)
                Text(
                    text = String.format(Locale.US, "%.0f%% (%+.1f dB)", dspSettings.softwareVolumePercent, attenDb),
                    color = VelvetColors.GoldAccent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Slider(
                value = dspSettings.softwareVolumePercent,
                onValueChange = { onUpdateUtilities(null, null, null, it, null, null) },
                valueRange = 0f..100f,
                colors = SliderDefaults.colors(thumbColor = VelvetColors.Magenta, activeTrackColor = VelvetColors.Magenta)
            )
        }

        // L/R Channel Balance
        Column {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("L / R Channel Balance", color = VelvetColors.TextPrimary, fontSize = 13.sp)
                val balLabel = when {
                    dspSettings.channelBalanceDb < -0.1f -> String.format(Locale.US, "L %.1f dB", kotlin.math.abs(dspSettings.channelBalanceDb))
                    dspSettings.channelBalanceDb > 0.1f -> String.format(Locale.US, "R %.1f dB", dspSettings.channelBalanceDb)
                    else -> "Center (0.0 dB)"
                }
                Text(balLabel, color = VelvetColors.TextSecondary, fontSize = 12.sp)
            }
            Slider(
                value = dspSettings.channelBalanceDb,
                onValueChange = { onUpdateUtilities(null, null, it, null, null, null) },
                valueRange = -6f..6f,
                colors = SliderDefaults.colors(thumbColor = VelvetColors.Indigo, activeTrackColor = VelvetColors.Indigo)
            )
        }

        DspSwitchRow(
            title = "Headphone Crossfeed",
            subtitle = "Natural speaker-like stereo stage for sensitive IEMs",
            checked = dspSettings.crossfeedEnabled,
            onCheckedChange = { onUpdateUtilities(null, it, null, null, null, null) }
        )

        DspSwitchRow(
            title = "Bit-Perfect USB DAC Output (API 34+)",
            subtitle = "Bypass Android mixer resampling when USB DAC matches local Hi-Res rate",
            checked = dspSettings.bitPerfectEnabled,
            onCheckedChange = { onUpdateUtilities(null, null, null, null, it, null) }
        )

        DspSwitchRow(
            title = "Auto-Apply IEM Profile on Plug-In",
            subtitle = "Automatically load matching Nozzle / IEM profile when USB DAC connects",
            checked = dspSettings.autoApplyIemProfile,
            onCheckedChange = { onUpdateUtilities(null, null, null, null, null, it) }
        )

        Spacer(modifier = Modifier.height(24.dp))
    }

    if (showSaveDialog) {
        var name by remember { mutableStateOf("My IEM Profile") }
        var kw by remember { mutableStateOf(if (connectedDevice.isUsbDac) connectedDevice.name else "") }
        AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            title = { Text("Save Per-IEM Profile") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Profile Name") }, singleLine = true)
                    OutlinedTextField(
                        value = kw,
                        onValueChange = { kw = it },
                        label = { Text("USB Device Match Keyword (optional)") },
                        placeholder = { Text("e.g. Kefine") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    onSaveCustomProfile(name, kw)
                    showSaveDialog = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showSaveDialog = false }) { Text("Cancel") } }
        )
    }

    if (showAutoEqDialog) {
        AlertDialog(
            onDismissRequest = { showAutoEqDialog = false },
            title = { Text("Import AutoEq / Squiglink") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = autoEqName, onValueChange = { autoEqName = it }, label = { Text("Profile Name") }, singleLine = true)
                    OutlinedTextField(value = autoEqKeyword, onValueChange = { autoEqKeyword = it }, label = { Text("Device Keyword (optional)") }, singleLine = true)
                    OutlinedTextField(
                        value = autoEqText,
                        onValueChange = { autoEqText = it },
                        label = { Text("AutoEq .txt content") },
                        maxLines = 6,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    onImportAutoEq(autoEqName, autoEqText, autoEqKeyword)
                    showAutoEqDialog = false
                }) { Text("Import") }
            },
            dismissButton = { TextButton(onClick = { showAutoEqDialog = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun DspSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, color = VelvetColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = VelvetColors.TextSecondary, fontSize = 12.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = VelvetColors.Magenta)
        )
    }
}

@Composable
private fun PeqCurveCanvas(
    bands: List<PeqBand>,
    preampDb: Float,
    bypassed: Boolean,
    selectedBand: Int
) {
    Canvas(modifier = Modifier.fillMaxWidth().height(120.dp).padding(12.dp)) {
        val w = size.width
        val h = size.height
        val midY = h / 2f

        // 0 dB center line
        drawLine(
            color = Color.White.copy(alpha = 0.2f),
            start = Offset(0f, midY),
            end = Offset(w, midY),
            strokeWidth = 1.5f
        )

        val logMin = ln(20f)
        val logMax = ln(20000f)

        val path = Path()
        val steps = 80
        for (i in 0..steps) {
            val frac = i / steps.toFloat()
            val freq = kotlin.math.exp(logMin + frac * (logMax - logMin))
            var db = if (bypassed) 0f else preampDb * 0.25f
            if (!bypassed) {
                for (band in bands) {
                    if (!band.enabled) continue
                    val distOct = kotlin.math.abs(ln(freq / band.frequencyHz.coerceAtLeast(20f)) / ln(2f))
                    val bw = 1.2f / band.qFactor.coerceAtLeast(0.3f)
                    val influence = when (band.type) {
                        FilterType.LOW_SHELF -> if (freq <= band.frequencyHz) 1f else (1f / (1f + (distOct / bw).pow(2)))
                        FilterType.HIGH_SHELF -> if (freq >= band.frequencyHz) 1f else (1f / (1f + (distOct / bw).pow(2)))
                        FilterType.PEAK -> 1f / (1f + (distOct / (bw * 0.65f)).pow(2))
                    }
                    db += band.gainDb * influence
                }
            }
            val clamped = db.coerceIn(-12f, 12f)
            val y = midY - (clamped / 12f) * (h * 0.44f)
            val x = frac * w
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }

        drawPath(
            path = path,
            brush = Brush.horizontalGradient(listOf(VelvetColors.Magenta, VelvetColors.Indigo)),
            style = Stroke(width = 4f)
        )

        // Draw band nodes
        bands.forEach { band ->
            val frac = ((ln(band.frequencyHz.coerceIn(20f, 20000f)) - logMin) / (logMax - logMin)).coerceIn(0f, 1f)
            val x = frac * w
            val y = midY - (band.gainDb.coerceIn(-12f, 12f) / 12f) * (h * 0.44f)
            drawCircle(
                color = if (band.index == selectedBand) VelvetColors.GoldAccent else Color.White.copy(alpha = 0.7f),
                radius = if (band.index == selectedBand) 8f else 4.5f,
                center = Offset(x, y)
            )
        }
    }
}
