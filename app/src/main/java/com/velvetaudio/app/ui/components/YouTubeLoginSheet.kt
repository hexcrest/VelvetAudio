package com.velvetaudio.app.ui.components

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.velvetaudio.app.ui.theme.VelvetColors

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YouTubeLoginScreen(
    onAuthCaptured: (cookieHeader: String, sapisid: String, label: String) -> Unit,
    onContinueAsGuest: () -> Unit,
    onDismiss: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = VelvetColors.Obsidian
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("YouTube Music Sync", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text("Optional sign-in to sync Likes, Playlists & AAC 256k", color = VelvetColors.TextSecondary, fontSize = 12.sp)
                }
                TextButton(onClick = onContinueAsGuest) {
                    Text("Guest Mode", color = VelvetColors.GoldAccent)
                }
                TextButton(onClick = onDismiss) {
                    Text("Close", color = Color.White)
                }
            }

            AndroidView(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)

                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                return false
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                val cookieStr = CookieManager.getInstance().getCookie("https://music.youtube.com").orEmpty()
                                val sapisid = extractCookieValue(cookieStr, "SAPISID")
                                    ?: extractCookieValue(cookieStr, "__Secure-3PAPISID")
                                if (!sapisid.isNullOrBlank()) {
                                    onAuthCaptured(cookieStr, sapisid, "YouTube Music Account")
                                }
                            }
                        }
                        loadUrl("https://accounts.google.com/ServiceLogin?continue=https://music.youtube.com")
                    }
                }
            )

            Button(
                onClick = {
                    val cookieStr = CookieManager.getInstance().getCookie("https://music.youtube.com").orEmpty()
                    val sapisid = extractCookieValue(cookieStr, "SAPISID")
                        ?: extractCookieValue(cookieStr, "__Secure-3PAPISID")
                    if (!sapisid.isNullOrBlank()) {
                        onAuthCaptured(cookieStr, sapisid, "YouTube Music Account")
                    } else {
                        onContinueAsGuest()
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = VelvetColors.Magenta),
                modifier = Modifier.fillMaxWidth().padding(16.dp)
            ) {
                Text("Verify Sign-In & Sync", fontWeight = FontWeight.Bold)
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

private fun extractCookieValue(cookieHeader: String, key: String): String? {
    return cookieHeader.split(";")
        .map { it.trim() }
        .firstOrNull { it.startsWith("$key=") }
        ?.substringAfter("$key=")
        ?.takeIf { it.isNotBlank() }
}
