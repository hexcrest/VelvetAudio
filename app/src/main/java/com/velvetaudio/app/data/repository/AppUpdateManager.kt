package com.velvetaudio.app.data.repository

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.velvetaudio.app.BuildConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

data class AppUpdateState(
    val currentVersion: String = BuildConfig.VERSION_NAME,
    val isChecking: Boolean = false,
    val isDownloading: Boolean = false,
    val downloadProgress: Float = 0f,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val updateAvailable: Boolean = false,
    val isUpToDate: Boolean = false,
    val bannerDismissed: Boolean = false,
    val latestVersion: String = "",
    val releaseTitle: String = "",
    val releaseNotes: String = "",
    val apkUrl: String = "",
    val apkSha256Url: String = "",
    val apkSizeBytes: Long = 0L,
    val releaseHtmlUrl: String = "",
    val downloadedApkPath: String? = null,
    val needsInstallPermission: Boolean = false,
    val statusMessage: String = "",
    val errorMessage: String? = null
)

@Singleton
class AppUpdateManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val json: Json
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val _state = MutableStateFlow(AppUpdateState())
    val state: StateFlow<AppUpdateState> = _state.asStateFlow()

    private var downloadJob: Job? = null

    fun checkForUpdates(silent: Boolean = false) {
        if (_state.value.isChecking || _state.value.isDownloading) return
        scope.launch {
            _state.update {
                it.copy(
                    isChecking = true,
                    isUpToDate = false,
                    errorMessage = null,
                    statusMessage = if (silent) it.statusMessage else "Checking GitHub for updates..."
                )
            }

            val releaseResult = runCatching { fetchLatestReleaseJson() }
            val releaseObj = releaseResult.getOrNull()
            if (releaseObj == null) {
                val errMsg = releaseResult.exceptionOrNull()?.message ?: "Unable to reach GitHub Releases"
                _state.update {
                    it.copy(
                        isChecking = false,
                        statusMessage = if (silent) "" else "Update check failed",
                        errorMessage = if (silent) null else errMsg
                    )
                }
                return@launch
            }

            val tagName = releaseObj["tag_name"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val cleanRemoteVersion = tagName.trim().removePrefix("v").removePrefix("V")
            val releaseTitle = releaseObj["name"]?.jsonPrimitive?.contentOrNull ?: tagName
            val releaseNotes = releaseObj["body"]?.jsonPrimitive?.contentOrNull.orEmpty().trim()
            val htmlUrl = releaseObj["html_url"]?.jsonPrimitive?.contentOrNull.orEmpty()

            val assets = releaseObj["assets"]?.jsonArray.orEmpty().mapNotNull { it as? JsonObject }
            val apkAsset = assets.firstOrNull {
                val name = it["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                name.equals("VelvetAudio.apk", ignoreCase = true)
            } ?: assets.firstOrNull {
                val name = it["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                name.endsWith(".apk", ignoreCase = true)
            }
            val shaAsset = assets.firstOrNull {
                val name = it["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                name.endsWith(".sha256", ignoreCase = true)
            }

            val apkUrl = apkAsset?.get("browser_download_url")?.jsonPrimitive?.contentOrNull.orEmpty()
            val apkSize = apkAsset?.get("size")?.jsonPrimitive?.longOrNull ?: 0L
            val shaUrl = shaAsset?.get("browser_download_url")?.jsonPrimitive?.contentOrNull.orEmpty()

            val newer = cleanRemoteVersion.isNotBlank() &&
                apkUrl.isNotBlank() &&
                isRemoteVersionNewer(cleanRemoteVersion, BuildConfig.VERSION_NAME)

            val existingDownloaded = if (newer) {
                val candidate = apkTargetFile(cleanRemoteVersion)
                if (candidate.exists() && (apkSize <= 0L || candidate.length() == apkSize)) {
                    candidate.absolutePath
                } else null
            } else null

            _state.update {
                it.copy(
                    isChecking = false,
                    updateAvailable = newer,
                    isUpToDate = !newer,
                    bannerDismissed = if (newer && !silent) false else it.bannerDismissed,
                    latestVersion = cleanRemoteVersion.ifBlank { BuildConfig.VERSION_NAME },
                    releaseTitle = releaseTitle,
                    releaseNotes = releaseNotes,
                    apkUrl = apkUrl,
                    apkSha256Url = shaUrl,
                    apkSizeBytes = apkSize,
                    releaseHtmlUrl = htmlUrl,
                    downloadedApkPath = existingDownloaded,
                    needsInstallPermission = false,
                    statusMessage = when {
                        newer -> "Update v$cleanRemoteVersion available!"
                        silent -> ""
                        else -> "You're on the latest version (v${BuildConfig.VERSION_NAME})"
                    },
                    errorMessage = null
                )
            }
        }
    }

    fun downloadAndInstallUpdate() {
        val st = _state.value
        if (st.isDownloading) return

        // If already downloaded & verified on disk, install directly
        val existingPath = st.downloadedApkPath
        if (!existingPath.isNullOrBlank() && File(existingPath).exists()) {
            triggerApkInstaller(File(existingPath))
            return
        }

        if (st.apkUrl.isBlank()) {
            _state.update { it.copy(errorMessage = "No APK download asset found in latest GitHub release") }
            return
        }

        downloadJob?.cancel()
        downloadJob = scope.launch {
            _state.update {
                it.copy(
                    isDownloading = true,
                    downloadProgress = 0f,
                    downloadedBytes = 0L,
                    totalBytes = st.apkSizeBytes,
                    needsInstallPermission = false,
                    errorMessage = null,
                    statusMessage = "Downloading VelvetAudio v${st.latestVersion}..."
                )
            }

            runCatching {
                val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
                // Clean old cached update APKs
                updatesDir.listFiles()?.forEach { old -> old.delete() }

                val outFile = apkTargetFile(st.latestVersion)
                val tempFile = File(updatesDir, "${outFile.name}.part")

                val request = Request.Builder()
                    .url(st.apkUrl)
                    .header("User-Agent", "VelvetAudio/${BuildConfig.VERSION_NAME}")
                    .build()

                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        error("Download failed (HTTP ${response.code})")
                    }
                    val body = response.body ?: error("Empty download response")
                    val contentLength = body.contentLength().takeIf { it > 0L } ?: st.apkSizeBytes
                    val digest = MessageDigest.getInstance("SHA-256")
                    var totalRead = 0L
                    var lastEmitBytes = 0L

                    body.byteStream().use { input ->
                        FileOutputStream(tempFile).use { output ->
                            val buffer = ByteArray(16 * 1024)
                            while (true) {
                                val read = input.read(buffer)
                                if (read == -1) break
                                output.write(buffer, 0, read)
                                digest.update(buffer, 0, read)
                                totalRead += read
                                if (totalRead - lastEmitBytes >= 80_000L || totalRead == contentLength) {
                                    lastEmitBytes = totalRead
                                    val progress = if (contentLength > 0L) {
                                        (totalRead.toFloat() / contentLength.toFloat()).coerceIn(0f, 1f)
                                    } else 0f
                                    _state.update { cur ->
                                        cur.copy(
                                            downloadedBytes = totalRead,
                                            totalBytes = contentLength,
                                            downloadProgress = progress,
                                            statusMessage = "Downloading v${st.latestVersion} (${(progress * 100).toInt()}%)..."
                                        )
                                    }
                                }
                            }
                            output.flush()
                        }
                    }

                    // Verify SHA-256 if published alongside the release APK
                    if (st.apkSha256Url.isNotBlank()) {
                        val expectedSha = fetchExpectedSha256(st.apkSha256Url)
                        if (!expectedSha.isNullOrBlank()) {
                            val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
                            if (!actualSha.equals(expectedSha, ignoreCase = true)) {
                                tempFile.delete()
                                error("APK SHA-256 verification failed. Please retry download.")
                            }
                        }
                    }

                    if (outFile.exists()) outFile.delete()
                    if (!tempFile.renameTo(outFile)) {
                        tempFile.copyTo(outFile, overwrite = true)
                        tempFile.delete()
                    }

                    _state.update {
                        it.copy(
                            isDownloading = false,
                            downloadProgress = 1f,
                            downloadedApkPath = outFile.absolutePath,
                            statusMessage = "Ready to install v${st.latestVersion}"
                        )
                    }
                    triggerApkInstaller(outFile)
                }
            }.onFailure { err ->
                _state.update {
                    it.copy(
                        isDownloading = false,
                        statusMessage = "Update download failed",
                        errorMessage = err.message ?: "Network error while downloading APK"
                    )
                }
            }
        }
    }

    fun installDownloadedApk() {
        val path = _state.value.downloadedApkPath ?: return
        val file = File(path)
        if (file.exists()) {
            triggerApkInstaller(file)
        } else {
            _state.update { it.copy(downloadedApkPath = null, errorMessage = "Downloaded APK expired; tap Update again.") }
        }
    }

    fun dismissBanner() {
        _state.update { it.copy(bannerDismissed = true) }
    }

    private fun triggerApkInstaller(apkFile: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            _state.update {
                it.copy(
                    needsInstallPermission = true,
                    statusMessage = "Grant 'Install unknown apps' permission, then tap Install Update"
                )
            }
            val permIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(permIntent) }
            return
        }

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching {
            context.startActivity(installIntent)
            _state.update {
                it.copy(
                    needsInstallPermission = false,
                    statusMessage = "Installer opened for v${it.latestVersion}"
                )
            }
        }.onFailure { err ->
            _state.update {
                it.copy(errorMessage = "Could not launch installer: ${err.message}")
            }
        }
    }

    private fun apkTargetFile(version: String): File {
        val safeVer = version.replace(Regex("[^A-Za-z0-9._-]"), "_")
        return File(File(context.cacheDir, "updates").apply { mkdirs() }, "VelvetAudio-$safeVer.apk")
    }

    private fun fetchLatestReleaseJson(): JsonObject? {
        val endpoints = listOf(
            "https://api.github.com/repos/$GITHUB_OWNER/$GITHUB_REPO/releases/latest",
            "https://api.github.com/repos/$GITHUB_OWNER/$GITHUB_REPO/releases?per_page=1"
        )
        for (url in endpoints) {
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "VelvetAudio/${BuildConfig.VERSION_NAME}")
                .build()
            val bodyStr = runCatching {
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) null else resp.body?.string()
                }
            }.getOrNull() ?: continue

            val elem = runCatching { json.parseToJsonElement(bodyStr) }.getOrNull() ?: continue
            if (elem is JsonObject) return elem
            if (elem is JsonArray && elem.isNotEmpty()) {
                return elem.firstOrNull() as? JsonObject
            }
        }
        return null
    }

    private fun fetchExpectedSha256(url: String): String? {
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "VelvetAudio/${BuildConfig.VERSION_NAME}")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val raw = resp.body?.string()?.trim().orEmpty()
                Regex("""\b[a-fA-F0-9]{64}\b""").find(raw)?.value?.lowercase()
            }
        }.getOrNull()
    }

    companion object {
        const val GITHUB_OWNER = "hexcrest"
        const val GITHUB_REPO = "VelvetAudio"

        fun isRemoteVersionNewer(remoteTag: String, currentVersion: String): Boolean {
            val remoteParts = parseVersionParts(remoteTag)
            val currentParts = parseVersionParts(currentVersion)
            val maxLen = maxOf(remoteParts.size, currentParts.size)
            for (i in 0 until maxLen) {
                val r = remoteParts.getOrElse(i) { 0 }
                val c = currentParts.getOrElse(i) { 0 }
                if (r != c) return r > c
            }
            return false
        }

        private fun parseVersionParts(raw: String): List<Int> {
            return raw.trim()
                .removePrefix("v")
                .removePrefix("V")
                .substringBefore("-")
                .split(".")
                .map { part -> part.filter { it.isDigit() }.toIntOrNull() ?: 0 }
                .ifEmpty { listOf(0) }
        }
    }
}
