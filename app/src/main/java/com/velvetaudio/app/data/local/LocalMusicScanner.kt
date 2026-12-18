package com.velvetaudio.app.data.local

import android.content.ContentUris
import android.content.Context
import android.media.AudioFormat
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.provider.MediaStore
import com.velvetaudio.app.data.local.db.TrackDao
import com.velvetaudio.app.data.local.db.TrackEntity
import com.velvetaudio.app.domain.model.AudioSourceType
import com.velvetaudio.app.domain.model.AudioSpec
import com.velvetaudio.app.domain.model.Track
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LocalMusicScanner @Inject constructor(
    @ApplicationContext private val context: Context,
    private val trackDao: TrackDao
) {
    private val supportedExtensions = setOf("flac", "alac", "wav", "aiff", "aif", "mp3", "m4a")
    private val losslessCodecs = setOf("FLAC", "ALAC", "WAV", "AIFF")

    suspend fun scanLocalAudio(): List<Track> = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.SIZE
        )

        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 OR ${MediaStore.Audio.Media.DISPLAY_NAME} LIKE '%.flac' OR ${MediaStore.Audio.Media.DISPLAY_NAME} LIKE '%.wav' OR ${MediaStore.Audio.Media.DISPLAY_NAME} LIKE '%.alac' OR ${MediaStore.Audio.Media.DISPLAY_NAME} LIKE '%.aiff'"
        val sortOrder = "${MediaStore.Audio.Media.TITLE} ASC"
        val scanned = mutableListOf<Track>()

        runCatching {
            resolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                null,
                sortOrder
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val albumIdCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)

                while (cursor.moveToNext()) {
                    val mediaId = cursor.getLong(idCol)
                    val displayName = cursor.getString(nameCol).orEmpty()
                    val ext = displayName.substringAfterLast('.', "").lowercase()
                    val mime = cursor.getString(mimeCol).orEmpty().lowercase()

                    if (ext !in supportedExtensions && !mime.contains("flac") && !mime.contains("wav") && !mime.contains("alac")) {
                        continue
                    }

                    val contentUri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, mediaId)
                    val albumId = cursor.getLong(albumIdCol)
                    val artUri = ContentUris.withAppendedId(
                        Uri.parse("content://media/external/audio/albumart"),
                        albumId
                    ).toString()

                    val durationMs = cursor.getLong(durationCol).coerceAtLeast(0L)
                    val sizeBytes = cursor.getLong(sizeCol).coerceAtLeast(0L)
                    val spec = probeAudioSpec(contentUri, ext, mime, durationMs, sizeBytes)

                    val trackId = "local_$mediaId"
                    val existing = trackDao.getTrackById(trackId)
                    val track = Track(
                        id = trackId,
                        title = cursor.getString(titleCol)?.takeIf { it.isNotBlank() }
                            ?: displayName.substringBeforeLast('.'),
                        artist = cursor.getString(artistCol)?.takeIf { it != "<unknown>" && it.isNotBlank() }
                            ?: "Unknown Artist",
                        album = cursor.getString(albumCol)?.takeIf { it != "<unknown>" } ?: "Local Audio",
                        albumId = albumId.toString(),
                        durationMs = durationMs,
                        artworkUrl = artUri,
                        localUri = contentUri.toString(),
                        sourceType = AudioSourceType.LOCAL,
                        audioSpec = spec,
                        isLiked = existing?.isLiked ?: false,
                        isDownloaded = true,
                        playedAt = existing?.playedAt ?: 0L
                    )
                    scanned.add(track)
                }
            }
        }

        if (scanned.isNotEmpty()) {
            trackDao.upsertTracks(scanned.map { TrackEntity.fromDomain(it) })
            trackDao.deleteStaleLocalTracks(scanned.map { it.id })
        }
        scanned
    }

    private fun probeAudioSpec(
        uri: Uri,
        ext: String,
        mime: String,
        durationMs: Long,
        sizeBytes: Long
    ): AudioSpec {
        // 1. Direct FLAC STREAMINFO header inspection for exact bit depth & sample rate
        if (ext == "flac" || mime.contains("flac")) {
            context.contentResolver.openInputStream(uri)?.use { input ->
                parseFlacHeader(input, durationMs, sizeBytes)?.let { return it }
            }
        }

        // 2. Direct WAV RIFF/fmt header inspection
        if (ext == "wav" || mime.contains("wav")) {
            context.contentResolver.openInputStream(uri)?.use { input ->
                parseWavHeader(input, durationMs, sizeBytes)?.let { return it }
            }
        }

        // 3. MediaExtractor fallback for ALAC, AIFF, M4A, MP3, etc.
        var sampleRate = 44100
        var channels = 2
        var bitDepth = 16
        var bitrateKbps = if (durationMs > 0) ((sizeBytes * 8) / durationMs).toInt() else 320
        var extractedMime = mime

        val extractor = MediaExtractor()
        runCatching {
            extractor.setDataSource(context, uri, null)
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val trackMime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (trackMime.startsWith("audio/")) {
                    extractedMime = trackMime.lowercase()
                    if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                        sampleRate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    }
                    if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                        channels = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    }
                    if (fmt.containsKey(MediaFormat.KEY_BIT_RATE)) {
                        bitrateKbps = (fmt.getInteger(MediaFormat.KEY_BIT_RATE) / 1000).coerceAtLeast(64)
                    }
                    if (fmt.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                        bitDepth = when (fmt.getInteger(MediaFormat.KEY_PCM_ENCODING)) {
                            AudioFormat.ENCODING_PCM_24BIT_PACKED -> 24
                            AudioFormat.ENCODING_PCM_32BIT, AudioFormat.ENCODING_PCM_FLOAT -> 32
                            else -> 16
                        }
                    }
                    break
                }
            }
        }
        extractor.release()

        val codec = when {
            ext == "flac" || extractedMime.contains("flac") -> "FLAC"
            ext == "alac" || extractedMime.contains("alac") -> "ALAC"
            ext == "wav" || extractedMime.contains("wav") -> "WAV"
            ext == "aiff" || ext == "aif" || extractedMime.contains("aiff") -> "AIFF"
            ext == "mp3" || extractedMime.contains("mpeg") -> "MP3"
            ext == "m4a" || extractedMime.contains("mp4a") -> "AAC"
            else -> ext.uppercase().ifBlank { "PCM" }
        }
        val isLossless = codec in losslessCodecs

        return AudioSpec(
            codec = codec,
            bitrateKbps = bitrateKbps,
            sampleRateHz = sampleRate,
            bitDepth = bitDepth,
            channelCount = channels,
            isLossless = isLossless,
            sourceType = AudioSourceType.LOCAL,
            container = ext.ifBlank { "audio" }
        )
    }

    private fun parseFlacHeader(input: InputStream, durationMs: Long, sizeBytes: Long): AudioSpec? {
        val buf = ByteArray(42)
        val read = input.read(buf)
        if (read < 26) return null
        // Check "fLaC" magic
        if (buf[0] != 'f'.code.toByte() || buf[1] != 'L'.code.toByte() ||
            buf[2] != 'a'.code.toByte() || buf[3] != 'C'.code.toByte()
        ) return null

        // STREAMINFO starts at offset 8 (4 bytes magic + 4 bytes metadata block header)
        // Bytes 18..21 in STREAMINFO (offset 18..21 from file start? Wait:
        // STREAMINFO layout: minBlock(2), maxBlock(2), minFrame(3), maxFrame(3) = 10 bytes -> offset 8+10 = 18!
        // At offset 18: 20 bits sampleRate, 3 bits (channels-1), 5 bits (bps-1), 36 bits totalSamples
        val b0 = buf[18].toInt() and 0xFF
        val b1 = buf[19].toInt() and 0xFF
        val b2 = buf[20].toInt() and 0xFF
        val b3 = buf[21].toInt() and 0xFF

        val sampleRate = (b0 shl 12) or (b1 shl 4) or (b2 ushr 4)
        val channels = ((b2 ushr 1) and 0x07) + 1
        val bitDepth = (((b2 and 0x01) shl 4) or ((b3 ushr 4) and 0x0F)) + 1
        val bitrateKbps = if (durationMs > 0) ((sizeBytes * 8) / durationMs).toInt() else 1411

        return AudioSpec(
            codec = "FLAC",
            bitrateKbps = bitrateKbps,
            sampleRateHz = sampleRate.coerceAtLeast(8000),
            bitDepth = bitDepth.coerceIn(16, 32),
            channelCount = channels.coerceIn(1, 8),
            isLossless = true,
            sourceType = AudioSourceType.LOCAL,
            container = "flac"
        )
    }

    private fun parseWavHeader(input: InputStream, durationMs: Long, sizeBytes: Long): AudioSpec? {
        val buf = ByteArray(44)
        val read = input.read(buf)
        if (read < 36) return null
        val riff = String(buf, 0, 4, Charsets.US_ASCII)
        val wave = String(buf, 8, 4, Charsets.US_ASCII)
        if (riff != "RIFF" || wave != "WAVE") return null

        val channels = (buf[22].toInt() and 0xFF) or ((buf[23].toInt() and 0xFF) shl 8)
        val sampleRate = (buf[24].toInt() and 0xFF) or
            ((buf[25].toInt() and 0xFF) shl 8) or
            ((buf[26].toInt() and 0xFF) shl 16) or
            ((buf[27].toInt() and 0xFF) shl 24)
        val bitDepth = (buf[34].toInt() and 0xFF) or ((buf[35].toInt() and 0xFF) shl 8)
        val bitrateKbps = if (durationMs > 0) ((sizeBytes * 8) / durationMs).toInt()
        else (sampleRate * channels * bitDepth) / 1000

        return AudioSpec(
            codec = "WAV",
            bitrateKbps = bitrateKbps,
            sampleRateHz = sampleRate.coerceAtLeast(8000),
            bitDepth = bitDepth.coerceIn(16, 32),
            channelCount = channels.coerceIn(1, 8),
            isLossless = true,
            sourceType = AudioSourceType.LOCAL,
            container = "wav"
        )
    }
}
