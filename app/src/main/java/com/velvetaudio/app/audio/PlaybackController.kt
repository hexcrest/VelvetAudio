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
import com.velvetaudio.app.di.DynamicProxySelector
import com.velvetaudio.app.domain.model.AudioSourceType
import com.velvetaudio.app.domain.model.Track
import com.velvetaudio.app.social.ListenTogetherManager
import com.velvetaudio.app.social.RemoteSyncEvent
import com.velvetaudio.app.social.SocialIntegrationsManager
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
    private val audioDeviceMonitor: AudioDeviceMonitor,
    private val listenTogetherManager: ListenTogetherManager,
    private val socialIntegrationsManager: SocialIntegrationsManager,
    private val proxySelector: DynamicProxySelector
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
    private var retriedTrackId: String? = null
    private val shuffleHistory = ArrayDeque<Int>()
    @Volatile private var pendingSeekTargetMs: Long = -1L
    @Volatile private var pendingSeekUntilMs: Long = 0L

    init {
        connectService()
        observeSpeedPitchAndProxy()
        observeRemoteListenTogether()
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

    private fun observeSpeedPitchAndProxy() {
        scope.launch {
            preferences.playbackPreferences.collect { prefs ->
                controller?.playbackParameters = PlaybackParameters(prefs.playbackSpeed, prefs.playbackPitch)
            }
        }
        scope.launch {
            preferences.proxySettings.collect { proxy ->
                proxySelector.currentProxy = proxy
            }
        }
    }

    private fun observeRemoteListenTogether() {
        scope.launch {
            listenTogetherManager.events.collect { ev ->
                if (ev is RemoteSyncEvent.ApplyRoomState) {
                    val tolerance = preferences.listenTogetherSettings.first().syncToleranceMs
                    val st = _state.value
                    val incomingTrack = ev.queue.getOrNull(ev.currentIndex)
                    val sameTrack = st.currentTrack?.id == incomingTrack?.id && st.queue.size == ev.queue.size

                    if (!sameTrack && incomingTrack != null) {
                        _state.update {
                            it.copy(
                                queue = ev.queue,
                                currentIndex = ev.currentIndex,
                                currentTrack = incomingTrack
                            )
                        }
                        playIndexInternal(
                            index = ev.currentIndex,
                            isCrossfade = false,
                            initialSeekMs = ev.targetPositionMs,
                            autoPlay = ev.isPlaying,
                            fromRemoteSync = true
                        )
                    } else {
                        val mc = controller ?: return@collect
                        if (listenTogetherManager.shouldCorrectDrift(mc.currentPosition, ev.targetPositionMs, tolerance)) {
                            mc.seekTo(ev.targetPositionMs.coerceAtLeast(0L))
                        }
                        if (ev.isPlaying && !mc.isPlaying) mc.play()
                        else if (!ev.isPlaying && mc.isPlaying) mc.pause()
                    }
                }
            }
        }
    }

    private fun attachListener(mc: MediaController) {
        mc.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _state.update { it.copy(isPlaying = isPlaying) }
                val st = _state.value
                st.currentTrack?.let { tr ->
                    socialIntegrationsManager.onTrackStarted(tr, mc.currentPosition, st.durationMs, isPlaying)
                }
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

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                val st = _state.value
                val track = st.currentTrack
                if (track != null && retriedTrackId != track.id && st.currentIndex in st.queue.indices) {
                    retriedTrackId = track.id
                    ytRepository.invalidateStreamCache(track.id)
                    playIndexInternal(
                        index = st.currentIndex,
                        isCrossfade = false,
                        initialSeekMs = st.positionMs,
                        autoPlay = true
                    )
                    return
                }
                val detail = error.cause?.let { "${it.javaClass.simpleName}: ${it.message}" }
                    ?: error.localizedMessage
                    ?: error.errorCodeName
                _state.update {
                    it.copy(
                        isBuffering = false,
                        isPlaying = false,
                        errorMessage = "Playback error ($detail)"
                    )
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val mediaId = mediaItem?.mediaId
                val st = _state.value
                // Note: playIndexInternal loads a single MediaItem into ExoPlayer, so mc.currentMediaItemIndex is 0.
                // Never overwrite currentTrack/currentIndex with queue[0]; resolve by mediaId instead.
                if (!mediaId.isNullOrBlank()) {
                    if (st.currentTrack?.id == mediaId) {
                        val dur = mc.duration
                        if (dur > 0L) {
                            _state.update { it.copy(durationMs = dur) }
                        }
                        return
                    }
                    val matchedIdx = st.queue.indexOfFirst { it.id == mediaId }
                    if (matchedIdx >= 0) {
                        val track = st.queue[matchedIdx]
                        _state.update {
                            it.copy(
                                currentTrack = track,
                                currentIndex = matchedIdx,
                                durationMs = mc.duration.coerceAtLeast(track.durationMs)
                            )
                        }
                    }
                }
            }
        })
    }

    fun playQueue(tracks: List<Track>, startIndex: Int = 0, shuffle: Boolean? = null) {
        if (tracks.isEmpty()) return
        val safeIdx = startIndex.coerceIn(0, tracks.lastIndex)
        shuffleHistory.clear()
        _state.update {
            it.copy(
                queue = tracks,
                currentIndex = safeIdx,
                currentTrack = tracks[safeIdx],
                shuffleEnabled = shuffle ?: it.shuffleEnabled,
                errorMessage = null
            )
        }
        playIndexInternal(safeIdx, isCrossfade = false)
    }

    fun playTrack(track: Track) {
        playQueue(listOf(track), 0)
    }

    fun addToQueue(track: Track) {
        val wasEmpty = _state.value.queue.isEmpty()
        if (wasEmpty) {
            playTrack(track)
        } else {
            _state.update { st -> st.copy(queue = st.queue + track) }
            broadcastPartySync()
        }
    }

    fun togglePlayPause() {
        val mc = controller ?: return
        if (mc.isPlaying) {
            mc.pause()
            broadcastPartySync(isPlayingOverride = false)
        } else {
            if ((mc.mediaItemCount == 0 || mc.playbackState == Player.STATE_IDLE) && _state.value.currentTrack != null) {
                playIndexInternal(
                    index = _state.value.currentIndex.coerceAtLeast(0),
                    isCrossfade = false,
                    initialSeekMs = _state.value.positionMs
                )
            } else {
                mc.play()
                broadcastPartySync(isPlayingOverride = true)
            }
        }
    }

    fun seekTo(positionMs: Long) {
        val mc = controller
        val dur = _state.value.durationMs
        val maxPos = if (dur > 1000L) dur - 250L else Long.MAX_VALUE
        val clamped = positionMs.coerceIn(0L, maxPos)
        pendingSeekTargetMs = clamped
        pendingSeekUntilMs = System.currentTimeMillis() + 1600L
        if (mc != null) {
            mc.volume = 1f
            if (mc.playbackState == Player.STATE_IDLE && _state.value.currentTrack != null) {
                playIndexInternal(
                    index = _state.value.currentIndex.coerceAtLeast(0),
                    isCrossfade = false,
                    initialSeekMs = clamped
                )
                return
            }
            mc.seekTo(clamped)
            if (mc.playbackState == Player.STATE_ENDED) {
                mc.play()
            }
        }
        _state.update { it.copy(positionMs = clamped) }
        broadcastPartySync(positionOverride = clamped)
    }

    fun skipNext() {
        val st = _state.value
        val nextIdx = pickNextIndex(st) ?: return
        if (st.currentIndex in st.queue.indices) {
            shuffleHistory.addLast(st.currentIndex)
            while (shuffleHistory.size > 50) shuffleHistory.removeFirst()
        }
        playIndexInternal(nextIdx, isCrossfade = false)
    }

    fun skipPrevious() {
        val mc = controller
        if (mc != null && mc.currentPosition > 3500L) {
            seekTo(0L)
            return
        }
        val st = _state.value
        if (st.queue.isEmpty()) return
        val prevIdx = if (st.shuffleEnabled && shuffleHistory.isNotEmpty()) {
            shuffleHistory.removeLast()
        } else {
            st.currentIndex - 1
        }
        if (prevIdx in st.queue.indices) {
            playIndexInternal(prevIdx, isCrossfade = false)
        } else {
            seekTo(0L)
        }
    }

    private fun pickNextIndex(st: PlaybackUiState): Int? {
        if (st.queue.isEmpty()) return null
        if (st.shuffleEnabled && st.queue.size > 1) {
            val recent = shuffleHistory.takeLast(minOf(4, st.queue.size - 1)).toSet()
            val candidates = st.queue.indices.filter { it != st.currentIndex && it !in recent }
                .ifEmpty { st.queue.indices.filter { it != st.currentIndex } }
            return candidates.randomOrNull()
        }
        val sequential = st.currentIndex + 1
        return when {
            sequential in st.queue.indices -> sequential
            st.repeatMode == Player.REPEAT_MODE_ALL -> 0
            else -> null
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

    private fun playIndexInternal(
        index: Int,
        isCrossfade: Boolean,
        initialSeekMs: Long = 0L,
        autoPlay: Boolean = true,
        fromRemoteSync: Boolean = false
    ) {
        val st = _state.value
        val track = st.queue.getOrNull(index) ?: return
        crossfadeTriggeredForId = null
        pendingSeekTargetMs = if (initialSeekMs > 0L) initialSeekMs else -1L
        pendingSeekUntilMs = if (initialSeekMs > 0L) System.currentTimeMillis() + 2500L else 0L

        resolveJob?.cancel()
        resolveJob = scope.launch {
            _state.update {
                it.copy(
                    currentIndex = index,
                    currentTrack = track,
                    isBuffering = true,
                    positionMs = initialSeekMs,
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

            val genericArtist = track.artist.isBlank() ||
                track.artist.equals("Song", ignoreCase = true) ||
                track.artist.equals("Video", ignoreCase = true) ||
                track.artist.equals("YouTube Music", ignoreCase = true)
            val enrichedTrack = track.copy(
                artist = if (genericArtist && !resolved.resolvedArtist.isNullOrBlank()) resolved.resolvedArtist else track.artist,
                durationMs = if (track.durationMs <= 0L && resolved.resolvedDurationMs > 0L) resolved.resolvedDurationMs else track.durationMs,
                audioSpec = resolved.audioSpec
            )
            _state.update { current ->
                val updatedQueue = current.queue.toMutableList().apply {
                    if (index in indices) set(index, enrichedTrack)
                }
                current.copy(
                    currentTrack = enrichedTrack,
                    queue = updatedQueue
                )
            }

            if (!fromRemoteSync) {
                broadcastPartySync(isPlayingOverride = autoPlay, positionOverride = initialSeekMs)
            }

            socialIntegrationsManager.onTrackStarted(enrichedTrack, initialSeekMs, enrichedTrack.durationMs, autoPlay)

            launch(Dispatchers.IO) {
                val existing = trackDao.getTrackById(enrichedTrack.id)
                val now = System.currentTimeMillis()
                if (existing != null) {
                    trackDao.updatePlayedAt(enrichedTrack.id, now)
                } else {
                    trackDao.upsertTrack(TrackEntity.fromDomain(enrichedTrack.copy(playedAt = now)))
                }
            }

            val dspState = preferences.dspSettings.first()
            val bitPerfectRequested = dspState.bitPerfectEnabled &&
                enrichedTrack.sourceType == AudioSourceType.LOCAL &&
                enrichedTrack.audioSpec.isLossless
            audioDeviceMonitor.applyPreferredMixerAttributes(
                trackSampleRateHz = enrichedTrack.audioSpec.sampleRateHz,
                trackBitDepth = enrichedTrack.audioSpec.bitDepth,
                bitPerfectRequested = bitPerfectRequested
            )

            var mc = controller
            if (mc == null) {
                var waited = 0
                while (mc == null && waited < 3000) {
                    delay(50L)
                    waited += 50
                    mc = controller
                }
            }
            if (mc == null) {
                _state.update { it.copy(isBuffering = false, errorMessage = "Audio service not ready") }
                return@launch
            }
            val item = buildMediaItem(enrichedTrack, resolved.url)

            val prefs = preferences.playbackPreferences.first()
            val crossfadeSec = if (prefs.automixEnabled) prefs.crossfadeDurationSec else 0
            if (isCrossfade && crossfadeSec > 0) {
                mc.volume = 0f
                mc.setMediaItem(item)
                mc.prepare()
                if (initialSeekMs > 0L) mc.seekTo(initialSeekMs)
                if (autoPlay) mc.play()
                runFadeIn(mc, crossfadeSec)
            } else {
                fadeInJob?.cancel()
                mc.volume = 1f
                mc.setMediaItem(item)
                mc.prepare()
                if (initialSeekMs > 0L) mc.seekTo(initialSeekMs)
                if (autoPlay) mc.play() else mc.pause()
            }
        }
    }

    private fun broadcastPartySync(
        isPlayingOverride: Boolean? = null,
        positionOverride: Long? = null
    ) {
        val st = _state.value
        val pos = positionOverride ?: controller?.currentPosition ?: st.positionMs
        val playing = isPlayingOverride ?: controller?.isPlaying ?: st.isPlaying
        listenTogetherManager.broadcastPlaybackChange(
            currentTrack = st.currentTrack,
            queue = st.queue,
            currentIndex = st.currentIndex,
            positionMs = pos,
            isPlaying = playing
        )
    }

    private fun runFadeIn(mc: MediaController, durationSec: Int) {
        fadeInJob?.cancel()
        fadeInJob = scope.launch {
            val steps = (durationSec * 20).coerceIn(10, 240)
            val stepDelay = (durationSec * 1000L) / steps
            for (i in 1..steps) {
                val t = i.toFloat() / steps.toFloat()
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
                    val rawPos = mc.currentPosition.coerceAtLeast(0L)
                    val now = System.currentTimeMillis()
                    val pos = if (pendingSeekTargetMs >= 0L && now < pendingSeekUntilMs) {
                        if (kotlin.math.abs(rawPos - pendingSeekTargetMs) <= 2200L) {
                            pendingSeekTargetMs = -1L
                            rawPos
                        } else {
                            pendingSeekTargetMs
                        }
                    } else {
                        pendingSeekTargetMs = -1L
                        rawPos
                    }
                    val dur = mc.duration.coerceAtLeast(0L)
                    val resolvedDur = if (dur > 0) dur else (_state.value.currentTrack?.durationMs ?: 0L)
                    val playingNow = mc.isPlaying || mc.playWhenReady
                    _state.update {
                        it.copy(
                            positionMs = pos,
                            durationMs = resolvedDur,
                            isPlaying = mc.isPlaying
                        )
                    }
                    _state.value.currentTrack?.let { tr ->
                        socialIntegrationsManager.onPlaybackProgress(tr, pos, resolvedDur, mc.isPlaying)
                    }
                    if (playingNow) {
                        checkAutoMixCrossfade(mc, pos, dur)
                    }
                }
                delay(80L)
            }
        }
    }

    private suspend fun checkAutoMixCrossfade(mc: MediaController, posMs: Long, durMs: Long) {
        if (!mc.isPlaying || durMs <= 15_000L) return
        val prefs = preferences.playbackPreferences.first()
        if (!prefs.automixEnabled || prefs.crossfadeDurationSec <= 0) return
        val crossfadeSec = prefs.crossfadeDurationSec

        val st = _state.value
        val current = st.currentTrack ?: return
        if (st.repeatMode == Player.REPEAT_MODE_ONE) return
        val nextIdx = pickNextIndex(st) ?: return

        val windowMs = crossfadeSec * 1000L
        val remainingMs = durMs - posMs
        if (remainingMs in 150L..windowMs) {
            val progress = 1f - (remainingMs.toFloat() / windowMs.toFloat())
            mc.volume = cos(progress * Math.PI / 2.0).toFloat().coerceIn(0.05f, 1f)
            if (remainingMs <= 450L && crossfadeTriggeredForId != current.id) {
                crossfadeTriggeredForId = current.id
                if (st.currentIndex in st.queue.indices) {
                    shuffleHistory.addLast(st.currentIndex)
                    while (shuffleHistory.size > 50) shuffleHistory.removeFirst()
                }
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
