package com.velvetaudio.app.data.repository

import android.content.Context
import android.net.Uri
import com.velvetaudio.app.audio.StreamClientHeaders
import com.velvetaudio.app.data.local.db.TrackDao
import com.velvetaudio.app.data.local.db.TrackEntity
import com.velvetaudio.app.data.lyrics.LyricsRepository
import com.velvetaudio.app.data.remote.innertube.YouTubeMusicRepository
import com.velvetaudio.app.domain.model.Track
import dagger.hilt.android.qualifiers.ApplicationContext
import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.contentLength
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class OfflineDownloadManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val httpClient: HttpClient,
    private val ytRepository: YouTubeMusicRepository,
    private val trackDao: TrackDao,
    private val lyricsRepository: LyricsRepository
) {
    private val _downloadProgress = MutableStateFlow<Map<String, Float>>(emptyMap())
    val downloadProgress: StateFlow<Map<String, Float>> = _downloadProgress.asStateFlow()

    private val audioDir by lazy { File(context.filesDir, "downloads/audio").apply { mkdirs() } }
    private val artDir by lazy { File(context.filesDir, "downloads/art").apply { mkdirs() } }
    private val lrcDir by lazy { File(context.filesDir, "downloads/lyrics").apply { mkdirs() } }

    suspend fun downloadTrack(track: Track): Result<Track> = withContext(Dispatchers.IO) {
        runCatching {
            _downloadProgress.update { it + (track.id to 0.02f) }
            val resolved = ytRepository.resolveStream(track)
                ?: error("Unable to resolve audio stream for offline download")

            val ext = resolved.audioSpec.container.ifBlank { "webm" }
            val audioFile = File(audioDir, "${track.id}.$ext")
            val tempFile = File(audioDir, "${track.id}.$ext.part")

            val reqHeaders = StreamClientHeaders.headersFor(resolved.url)
            val clen = runCatching { Uri.parse(resolved.url).getQueryParameter("clen")?.toLongOrNull() }.getOrNull()

            if (clen != null && clen > 0L) {
                val chunkBytes = StreamClientHeaders.chunkSizeFor(resolved.url).coerceAtMost(768L * 1024L)
                var pos = 0L
                val buffer = ByteArray(16 * 1024)
                tempFile.outputStream().use { out ->
                    while (pos < clen) {
                        val end = minOf(pos + chunkBytes - 1L, clen - 1L)
                        httpClient.prepareGet(resolved.url) {
                            reqHeaders.forEach { (k, v) -> header(k, v) }
                            header("Range", "bytes=$pos-$end")
                        }.execute { response ->
                            val channel = response.bodyAsChannel()
                            while (!channel.isClosedForRead) {
                                val read = channel.readAvailable(buffer)
                                if (read <= 0) break
                                out.write(buffer, 0, read)
                                pos += read
                                val pct = (pos.toFloat() / clen.toFloat()).coerceIn(0.05f, 0.90f)
                                _downloadProgress.update { it + (track.id to pct) }
                            }
                        }
                    }
                }
            } else {
                httpClient.prepareGet(resolved.url) {
                    reqHeaders.forEach { (k, v) -> header(k, v) }
                }.execute { response ->
                    val total = response.contentLength() ?: -1L
                    val channel = response.bodyAsChannel()
                    val buffer = ByteArray(16 * 1024)
                    var downloadedBytes = 0L
                    tempFile.outputStream().use { out ->
                        while (!channel.isClosedForRead) {
                            val read = channel.readAvailable(buffer)
                            if (read <= 0) break
                            out.write(buffer, 0, read)
                            downloadedBytes += read
                            if (total > 0) {
                                val pct = (downloadedBytes.toFloat() / total).coerceIn(0.05f, 0.90f)
                                _downloadProgress.update { it + (track.id to pct) }
                            }
                        }
                    }
                }
            }
            if (audioFile.exists()) audioFile.delete()
            tempFile.renameTo(audioFile)

            // Download cover art
            var artPath: String? = null
            val artUrl = track.artworkUrl
            if (!artUrl.isNullOrBlank() && artUrl.startsWith("http")) {
                val artFile = File(artDir, "${track.id}.jpg")
                runCatching {
                    httpClient.prepareGet(artUrl).execute { resp ->
                        val ch = resp.bodyAsChannel()
                        val buf = ByteArray(8192)
                        artFile.outputStream().use { out ->
                            while (!ch.isClosedForRead) {
                                val n = ch.readAvailable(buf)
                                if (n <= 0) break
                                out.write(buf, 0, n)
                            }
                        }
                    }
                    artPath = artFile.absolutePath
                }
            }

            // Fetch & save .lrc lyrics sidecar
            var lrcPath: String? = null
            runCatching {
                val lyrics = lyricsRepository.getLyrics(track)
                if (lyrics != null && lyrics.lines.isNotEmpty()) {
                    val lrcFile = File(lrcDir, "${track.id}.lrc")
                    val lrcContent = buildString {
                        appendLine("[ti:${track.title}]")
                        appendLine("[ar:${track.artist}]")
                        if (track.album.isNotBlank()) appendLine("[al:${track.album}]")
                        lyrics.lines.forEach { line ->
                            val mm = (line.startTimeMs / 60000).toString().padStart(2, '0')
                            val ss = ((line.startTimeMs % 60000) / 1000).toString().padStart(2, '0')
                            val cs = ((line.startTimeMs % 1000) / 10).toString().padStart(2, '0')
                            appendLine("[$mm:$ss.$cs]${line.text}")
                        }
                    }
                    lrcFile.writeText(lrcContent)
                    lrcPath = lrcFile.absolutePath
                }
            }

            val updated = track.copy(
                localUri = "file://${audioFile.absolutePath}",
                artworkUrl = artPath?.let { "file://$it" } ?: track.artworkUrl,
                audioSpec = resolved.audioSpec,
                isDownloaded = true
            )

            val existing = trackDao.getTrackById(track.id)
            val entity = if (existing != null) {
                existing.copy(
                    codec = resolved.audioSpec.codec,
                    bitrateKbps = resolved.audioSpec.bitrateKbps,
                    sampleRateHz = resolved.audioSpec.sampleRateHz,
                    container = resolved.audioSpec.container,
                    isDownloaded = true,
                    localAudioPath = audioFile.absolutePath,
                    localArtPath = artPath,
                    localLrcPath = lrcPath
                )
            } else {
                TrackEntity.fromDomain(
                    track = updated,
                    localAudioPath = audioFile.absolutePath,
                    localArtPath = artPath,
                    localLrcPath = lrcPath
                )
            }
            trackDao.upsertTrack(entity)
            _downloadProgress.update { it - track.id }
            updated
        }.onFailure {
            _downloadProgress.update { it - track.id }
        }
    }

    suspend fun deleteDownload(trackId: String) = withContext(Dispatchers.IO) {
        val entity = trackDao.getTrackById(trackId)
        entity?.localAudioPath?.let { File(it).delete() }
        entity?.localArtPath?.let { File(it).delete() }
        entity?.localLrcPath?.let { File(it).delete() }
        trackDao.updateDownloadState(
            id = trackId,
            downloaded = false,
            audioPath = null,
            artPath = null,
            lrcPath = null
        )
    }

    fun getSidecarLrcFile(trackId: String): File = File(lrcDir, "$trackId.lrc")
}
