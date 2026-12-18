package com.velvetaudio.app.audio

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.velvetaudio.app.data.local.VelvetPreferences
import com.velvetaudio.app.data.local.db.TrackDao
import com.velvetaudio.app.data.local.db.TrackEntity
import com.velvetaudio.app.data.remote.innertube.YouTubeMusicRepository
import com.velvetaudio.app.domain.model.AudioSourceType
import com.velvetaudio.app.domain.model.AudioSpec
import com.velvetaudio.app.domain.model.Track
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.cos
import kotlin.math.sin

data class PlaybackUiState(
    val currentTrack: Track? = null,
    val queue: List<Track> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val sleepTimerRemainingMs: Long? = null,
    val errorMessage: String? = null
)

@Singleton
class PlaybackController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val ytRepository: YouTubeMusicRepository,
    private val trackDao: TrackDao,
    private val preferences: VelvetPreferences,
    private val audioDeviceMonitor: AudioDeviceMonitor
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(PlaybackUiState())
    val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    private var controller: MediaController? = null
    private var positionJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var resolveJob: Job? = null
    private var crossfadeTriggeredForId: String? = null
    private var fadeInJob: Job? = null

    init {
        connectService()
        observeSpeedPitch()
    }

    private fun connectService() {
        val token = SessionToken(context, ComponentName(context, VelvetPlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener(
            {
                runCatching {
                    val mc = future.get()
                    controller = mc
                    attachListener(mc)
                    startPositionTicker()
                }
            },
            ContextCompat.getMainExecutor(context)
        )
    }

    private fun observeSpeedPitch() {
        scope.launch {
            preferences.playbackPreferences.collect { prefs ->
                controller?.playbackParameters = PlaybackParameters(prefs.playbackSpeed, prefs.playbackPitch)
            }
        }
    }

    private fun attachListener(mc: MediaController) {
        mc.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _state.update { it.copy(isPlaying = isPlaying) }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                val buffering = playbackState == Player.STATE_BUFFERING
                _state.update {
                    it.copy(
                        isBuffering = buffering,
                        durationMs = mc.duration.coerceAtLeast(0L)
                    )
                }
                if (playbackState == Player.STATE_ENDED) {
                    onTrackEnded()
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val idx = mc.currentMediaItemIndex
                val queue = _state.value.queue
                val track = queue.getOrNull(idx)
                _state.update {
                    it.copy(
                        currentTrack = track,
                        currentIndex = idx,
                        durationMs = mc.duration.coerceAtLeast(track?.durationMs ?: 0L)
                    )
                }
            }
        })
    }

    fun playQueue(tracks: List<Track>, startIndex: Int = 0) {
        if (tracks.isEmpty()) return
        val safeIdx = startIndex.coerceIn(0, tracks.lastIndex)
        _state.update {
            it.copy(
                queue = tracks,
                currentIndex = safeIdx,
                currentTrack = tracks[safeIdx],
                errorMessage = null
            )
        }
        playIndexInternal(safeIdx, isCrossfade = false)
    }

    fun playTrack(track: Track) {
        playQueue(listOf(track), 0)
    }

    fun addToQueue(track: Track) {
        _state.update { st ->
            if (st.queue.isEmpty()) {
                st
            } else {
                st.copy(queue = st.queue + track)
            }
        }
        if (_state.value.queue.isEmpty()) {
            playTrack(track)
        }
    }

    fun togglePlayPause() {
        val mc = controller ?: return
        if (mc.isPlaying) {
            mc.pause()
        } else {
            if (mc.mediaItemCount == 0 && _state.value.currentTrack != null) {
                playIndexInternal(_state.value.currentIndex.coerceAtLeast(0), isCrossfade = false)
            } else {
                mc.play()
            }
        }
    }

    fun seekTo(positionMs: Long) {
        controller?.seekTo(positionMs.coerceAtLeast(0L))
        _state.update { it.copy(positionMs = positionMs.coerceAtLeast(0L)) }
    }

    fun skipNext() {
        val st = _state.value
        if (st.queue.isEmpty()) return
        val nextIdx = if (st.shuffleEnabled && st.queue.size > 1) {
            (st.queue.indices - st.currentIndex).random()
        } else {
            st.currentIndex + 1
        }
        if (nextIdx in st.queue.indices) {
            playIndexInternal(nextIdx, isCrossfade = false)
        } else if (st.repeatMode == Player.REPEAT_MODE_ALL) {
            playIndexInternal(0, isCrossfade = false)
        }
    }

    fun skipPrevious() {
        val mc = controller
        if (mc != null && mc.currentPosition > 3500L) {
            seekTo(0L)
            return
        }
        val st = _state.value
        if (st.queue.isEmpty()) return
        val prevIdx = st.currentIndex - 1
        if (prevIdx in st.queue.indices) {
            playIndexInternal(prevIdx, isCrossfade = false)
        } else {
            seekTo(0L)
        }
    }

    fun toggleShuffle() {
        _state.update { it.copy(shuffleEnabled = !it.shuffleEnabled) }
    }

    fun cycleRepeatMode() {
        val next = when (_state.value.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        _state.update { it.copy(repeatMode = next) }
    }

    fun startSleepTimer(minutes: Int) {
        sleepTimerJob?.cancel()
        if (minutes <= 0) {
            _state.update { it.copy(sleepTimerRemainingMs = null) }
            return
        }
        sleepTimerJob = scope.launch {
            var remaining = minutes * 60_000L
            while (remaining > 0 && isActive) {
                _state.update { it.copy(sleepTimerRemainingMs = remaining) }
                delay(1000L)
                remaining -= 1000L
            }
            _state.update { it.copy(sleepTimerRemainingMs = null) }
            controller?.pause()
        }
    }

    fun clearError() {
        _state.update { it.copy(errorMessage = null) }
    }

    private fun onTrackEnded() {
        val st = _state.value
        if (st.repeatMode == Player.REPEAT_MODE_ONE) {
            playIndexInternal(st.currentIndex.coerceAtLeast(0), isCrossfade = false)
        } else {
            skipNext()
        }
    }

    private fun playIndexInternal(index: Int, isCrossfade: Boolean) {
        val st = _state.value
        val track = st.queue.getOrNull(index) ?: return
        crossfadeTriggeredForId = null

        resolveJob?.cancel()
        resolveJob = scope.launch {
            _state.update {
                it.copy(
                    currentIndex = index,
                    currentTrack = track,
                    isBuffering = true,
                    positionMs = 0L,
                    errorMessage = null
                )
            }

            val resolved = ytRepository.resolveStream(track)
            if (resolved == null) {
                _state.update {
                    it.copy(
                        isBuffering = false,
                        errorMessage = "Could not load stream for ${track.title}"
                    )
                }
                return@launch
            }

            val enrichedTrack = track.copy(audioSpec = resolved.audioSpec)
            _state.update { current ->
                val updatedQueue = current.queue.toMutableList().apply {
                    if (index in indices) set(index, enrichedTrack)
                }
                current.copy(
                    currentTrack = enrichedTrack,
                    queue = updatedQueue
                )
            }

            // Persist in Room history
            launch(Dispatchers.IO) {
                val existing = trackDao.getTrackById(enrichedTrack.id)
                val now = System.currentTimeMillis()
                if (existing != null) {
                    trackDao.updatePlayedAt(enrichedTrack.id, now)
                } else {
                    trackDao.upsertTrack(
                        TrackEntity.fromDomain(enrichedTrack.copy(playedAt = now))
                    )
                }
            }

            // Apply Bit-Perfect / mixer attributes for USB-C DAC when playing Hi-Res local or streaming
            val dspState = preferences.dspSettings.first()
            val bitPerfectRequested = dspState.bitPerfectEnabled &&
                enrichedTrack.sourceType == AudioSourceType.LOCAL &&
                enrichedTrack.audioSpec.isLossless
            audioDeviceMonitor.applyPreferredMixerAttributes(
                trackSampleRateHz = enrichedTrack.audioSpec.sampleRateHz,
                trackBitDepth = enrichedTrack.audioSpec.bitDepth,
                bitPerfectRequested = bitPerfectRequested
            )

            val mc = controller ?: return@launch
            val item = buildMediaItem(enrichedTrack, resolved.url)

            val crossfadeSec = preferences.playbackPreferences.first().crossfadeDurationSec
            if (isCrossfade && crossfadeSec > 0) {
                mc.volume = 0f
                mc.setMediaItem(item)
                mc.prepare()
                mc.play()
                runFadeIn(mc, crossfadeSec)
            } else {
                fadeInJob?.cancel()
                mc.volume = 1f
                mc.setMediaItem(item)
                mc.prepare()
                mc.play()
            }
        }
    }

    private fun runFadeIn(mc: MediaController, durationSec: Int) {
        fadeInJob?.cancel()
        fadeInJob = scope.launch {
            val steps = (durationSec * 20).coerceIn(10, 240)
            val stepDelay = (durationSec * 1000L) / steps
            for (i in 1..steps) {
                val t = i.toFloat() / steps.toFloat()
                // Equal-power fade-in curve
                mc.volume = sin(t * Math.PI / 2.0).toFloat().coerceIn(0f, 1f)
                delay(stepDelay)
            }
            mc.volume = 1f
        }
    }

    private fun startPositionTicker() {
        positionJob?.cancel()
        positionJob = scope.launch {
            while (isActive) {
                val mc = controller
                if (mc != null) {
                    val pos = mc.currentPosition.coerceAtLeast(0L)
                    val dur = mc.duration.coerceAtLeast(0L)
                    _state.update {
                        it.copy(
                            positionMs = pos,
                            durationMs = if (dur > 0) dur else (it.currentTrack?.durationMs ?: 0L),
                            isPlaying = mc.isPlaying
                        )
                    }
                    checkAutoMixCrossfade(mc, pos, dur)
                }
                delay(80L)
            }
        }
    }

    private suspend fun checkAutoMixCrossfade(mc: MediaController, posMs: Long, durMs: Long) {
        if (!mc.isPlaying || durMs <= 15_000L) return
        val crossfadeSec = preferences.playbackPreferences.first().crossfadeDurationSec
        if (crossfadeSec <= 0) return

        val st = _state.value
        val current = st.currentTrack ?: return
        val hasNext = st.currentIndex + 1 < st.queue.size || st.repeatMode == Player.REPEAT_MODE_ALL
        if (!hasNext || st.repeatMode == Player.REPEAT_MODE_ONE) return

        val windowMs = crossfadeSec * 1000L
        val remainingMs = durMs - posMs
        if (remainingMs in 150L..windowMs) {
            val progress = 1f - (remainingMs.toFloat() / windowMs.toFloat())
            // Smooth equal-power fade-out of outgoing track
            mc.volume = cos(progress * Math.PI / 2.0).toFloat().coerceIn(0.05f, 1f)
            if (remainingMs <= 450L && crossfadeTriggeredForId != current.id) {
                crossfadeTriggeredForId = current.id
                val nextIdx = if (st.currentIndex + 1 < st.queue.size) st.currentIndex + 1 else 0
                playIndexInternal(nextIdx, isCrossfade = true)
            }
        }
    }

    private fun buildMediaItem(track: Track, streamUrl: String): MediaItem {
        val extras = Bundle().apply {
            putString("AUDIO_SPEC_BADGE", track.audioSpec.displayBadge())
        }
        val metadata = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setAlbumTitle(track.album.ifBlank { null })
            .setArtworkUri(track.artworkUrl?.let { Uri.parse(it) })
            .setExtras(extras)
            .build()

        return MediaItem.Builder()
            .setMediaId(track.id)
            .setUri(streamUrl)
            .setMediaMetadata(metadata)
            .build()
    }
}
