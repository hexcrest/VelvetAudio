package com.velvetaudio.app.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.velvetaudio.app.data.local.ListenTogetherMode
import com.velvetaudio.app.data.local.ListenTogetherSettings
import com.velvetaudio.app.social.ListenTogetherUiState
import com.velvetaudio.app.ui.theme.LiquidGlassSurface
import com.velvetaudio.app.ui.theme.VelvetColors

@Composable
fun ListenTogetherSheetContent(
    state: ListenTogetherUiState,
    settings: ListenTogetherSettings,
    onCreateParty: () -> Unit,
    onJoinParty: (roomCode: String, addressOverride: String?) -> Unit,
    onLeaveParty: () -> Unit,
    onSendReaction: (String) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    var joinCode by remember { mutableStateOf("") }
    var showAdvancedJoin by remember { mutableStateOf(settings.mode != ListenTogetherMode.GLOBAL_RELAY) }
    var joinHostAddress by remember(settings.mode) {
        mutableStateOf(
            if (settings.mode == ListenTogetherMode.CUSTOM_SERVER) settings.customServerUrl else ""
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Rounded.Groups, contentDescription = null, tint = VelvetColors.Magenta, modifier = Modifier.size(28.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("Listen Together", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                Text(state.statusText, color = VelvetColors.TextSecondary, fontSize = 12.sp)
            }
            if (state.isConnecting) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = VelvetColors.Magenta
                )
            }
        }

        state.errorMessage?.takeIf { it.isNotBlank() }?.let { err ->
            LiquidGlassSurface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                tint = Color(0xFFEF4444).copy(alpha = 0.22f)
            ) {
                Text(
                    text = err,
                    color = Color(0xFFFCA5A5),
                    fontSize = 12.sp,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        if (state.isConnected) {
            LiquidGlassSurface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                tint = VelvetColors.Indigo.copy(alpha = 0.25f)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("ROOM CODE", color = VelvetColors.GoldAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            Text(state.roomCode, color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 4.sp)
                        }
                        Row {
                            IconButton(onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                val text = if (settings.mode == ListenTogetherMode.GLOBAL_RELAY) {
                                    state.roomCode
                                } else {
                                    "${state.roomCode} (${state.connectionAddress})"
                                }
                                cm.setPrimaryClip(ClipData.newPlainText("VelvetAudio Party", text))
                                onShowMessage("Copied room code: ${state.roomCode}")
                            }) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy", tint = Color.White)
                            }
                            IconButton(onClick = {
                                val body = if (settings.mode == ListenTogetherMode.GLOBAL_RELAY) {
                                    "Join my VelvetAudio Listen Together Worldwide Party!\nOpen Listen Together in VelvetAudio and enter Room Code: ${state.roomCode}"
                                } else {
                                    "Join my VelvetAudio Listen Together party!\nRoom Code: ${state.roomCode}\nServer: ${state.connectionAddress}"
                                }
                                val share = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, body)
                                }
                                context.startActivity(Intent.createChooser(share, "Invite to Listen Together"))
                            }) {
                                Icon(Icons.Rounded.Share, contentDescription = "Share", tint = Color.White)
                            }
                        }
                    }

                    if (state.connectionAddress.isNotBlank()) {
                        Text(
                            text = "Host Endpoint: ${state.connectionAddress}",
                            color = VelvetColors.TextSecondary,
                            fontSize = 12.sp
                        )
                    }

                    if (state.pingRttMs > 0L) {
                        Text(
                            text = "Clock Sync: RTT ${state.pingRttMs} ms • Offset ${state.clockOffsetMs} ms",
                            color = VelvetColors.LosslessEmerald,
                            fontSize = 12.sp
                        )
                    }

                    Text("Participants (${state.participants.size})", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.participants.forEach { member ->
                            Surface(shape = CircleShape, color = Color.White.copy(alpha = 0.14f)) {
                                Text(
                                    member,
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }

                    Text("Live Reactions", color = VelvetColors.TextSecondary, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        listOf("🔥", "❤️", "🎧", "✨", "🚀").forEach { emoji ->
                            Surface(
                                onClick = { onSendReaction(emoji) },
                                shape = CircleShape,
                                color = Color.White.copy(alpha = 0.12f)
                            ) {
                                Text(emoji, fontSize = 20.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
                            }
                        }
                    }

                    Button(
                        onClick = onLeaveParty,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Leave Party")
                    }
                }
            }
        } else {
            LiquidGlassSurface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Host a Party", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text(
                        text = when (settings.mode) {
                            ListenTogetherMode.GLOBAL_RELAY ->
                                "Creates an encrypted Worldwide Party room. Friends anywhere in the world join instantly with just your 6-character code."
                            ListenTogetherMode.BUILT_IN_LAN ->
                                "Starts a local WebSocket party on your phone over Wi-Fi/Hotspot (port ${settings.lanPort})."
                            ListenTogetherMode.CUSTOM_SERVER ->
                                "Creates a synced room on ${settings.customServerUrl}."
                        },
                        color = VelvetColors.TextSecondary,
                        fontSize = 12.sp
                    )
                    Button(
                        onClick = onCreateParty,
                        enabled = !state.isConnecting,
                        colors = ButtonDefaults.buttonColors(containerColor = VelvetColors.Magenta),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (state.isConnecting && state.isHost) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                        } else {
                            Icon(Icons.Rounded.GroupAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            if (state.isConnecting && state.isHost) "Creating Room..." else "Create Party & Generate Code",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            LiquidGlassSurface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Join a Party", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "Enter a friend's 6-character code to listen in real-time sync from anywhere in the world.",
                        color = VelvetColors.TextSecondary,
                        fontSize = 12.sp
                    )
                    OutlinedTextField(
                        value = joinCode,
                        onValueChange = { joinCode = it.uppercase().filter { ch -> ch.isLetterOrDigit() }.take(6) },
                        label = { Text("6-Character Room Code") },
                        placeholder = { Text("e.g. K4M9P2") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    TextButton(onClick = { showAdvancedJoin = !showAdvancedJoin }) {
                        Text(
                            if (showAdvancedJoin) "Hide LAN / Custom Server URL" else "Joining a LAN or Custom Server?",
                            color = VelvetColors.TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                    if (showAdvancedJoin) {
                        OutlinedTextField(
                            value = joinHostAddress,
                            onValueChange = { joinHostAddress = it },
                            label = { Text("Host Address / WebSocket URL (optional)") },
                            placeholder = { Text("Leave blank for Worldwide Party, or ws://192.168.1.42:8765") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    OutlinedButton(
                        enabled = !state.isConnecting && joinCode.length >= 4,
                        onClick = {
                            if (joinCode.isNotBlank()) {
                                onJoinParty(joinCode, if (showAdvancedJoin) joinHostAddress.takeIf { it.isNotBlank() } else null)
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            if (state.isConnecting && !state.isHost) "Joining Room..." else "Join Party",
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}
