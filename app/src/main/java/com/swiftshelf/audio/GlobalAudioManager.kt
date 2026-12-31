package com.swiftshelf.audio

import android.content.Context
import android.content.Intent
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Format
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioCapabilities
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import com.swiftshelf.data.model.AudioOutputMode
import com.swiftshelf.data.model.LibraryItem
import com.swiftshelf.data.model.PodcastEpisode
import com.swiftshelf.data.network.RetrofitClient
import com.swiftshelf.data.repository.AudiobookRepository
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

@OptIn(UnstableApi::class)
class GlobalAudioManager(
    context: Context,
    private val repository: AudiobookRepository,
    hostUrl: String,
    initialPlaybackSpeed: Float = 1.0f,
    initialSkipBackwardSeconds: Int = DEFAULT_SKIP_BACKWARD_SECONDS,
    initialSkipForwardSeconds: Int = DEFAULT_SKIP_FORWARD_SECONDS,
    initialAudioOutputMode: AudioOutputMode = AudioOutputMode.AUTO,
    initialSkipSilenceEnabled: Boolean = false,
    initialSpeechBoostDb: Int = 0,
    private val onProgressSynced: (() -> Unit)? = null,
    private val onBookFinished: ((LibraryItem) -> Unit)? = null
) {

    private val appContext = context.applicationContext
    private val normalizedHostUrl = RetrofitClient.normalizeHostUrl(hostUrl, autoDefaultLocalPort = false)

    private var player: ExoPlayer? = null
    private var mediaSession: MediaSession? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var silenceMonitor: SilenceMonitorAudioProcessor? = null

    private val scope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())
    private var loadJob: Job? = null
    private var uiProgressJob: Job? = null
    private var sessionSyncJob: Job? = null
    private var periodicProgressSyncJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var silenceWatchdogJob: Job? = null
    private var stallRecoveryJob: Job? = null
    private var errorRetryJob: Job? = null
    private var errorRetriesThisItem: Int = 0

    // Silence watchdog / diagnostics state
    private var lastSilenceRecoveryAtMs: Long = 0L
    private var silenceRecoveriesThisItem: Int = 0
    private var lastLoggedChapterIndex: Int = -1

    // Configurable audio / soundbar / skip preferences
    private var skipBackwardSeconds: Int = initialSkipBackwardSeconds.coerceIn(5, 120)
    private var skipForwardSeconds: Int = initialSkipForwardSeconds.coerceIn(5, 120)
    private var audioOutputMode: AudioOutputMode = initialAudioOutputMode
    private var skipSilenceEnabled: Boolean = initialSkipSilenceEnabled
    private var speechBoostDb: Int = initialSpeechBoostDb.coerceIn(0, 12)

    // Smart rewind on resume after long pause
    private var lastPausedAtMs: Long = 0L

    // Session management (canonical ABS flow)
    private var currentSessionId: String? = null
    private var isStartingSession = false
    private var lastSessionSyncTime = 0L

    private data class PlayableTrack(
        val index: Int,
        val startOffsetSeconds: Double,
        val durationSeconds: Double,
        val title: String,
        val contentUrl: String
    )

    private var playableTracks: List<PlayableTrack> = emptyList()
    private var currentTrackStartOffsetSeconds: Double = 0.0
    private var totalBookDurationMs: Long = 0L
    private var pendingResumeSeconds: Double? = null

    // State flows
    private val _currentItem = MutableStateFlow<LibraryItem?>(null)
    val currentItem: StateFlow<LibraryItem?> = _currentItem.asStateFlow()

    private val _currentEpisode = MutableStateFlow<PodcastEpisode?>(null)
    val currentEpisode: StateFlow<PodcastEpisode?> = _currentEpisode.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _currentTime = MutableStateFlow(0L)
    val currentTime: StateFlow<Long> = _currentTime.asStateFlow()

    private val _duration = MutableStateFlow(0L)
    val duration: StateFlow<Long> = _duration.asStateFlow()

    private val _playbackSpeed = MutableStateFlow(initialPlaybackSpeed)
    val playbackSpeed: StateFlow<Float> = _playbackSpeed.asStateFlow()

    private val _currentTrackIndex = MutableStateFlow(0)
    val currentTrackIndex: StateFlow<Int> = _currentTrackIndex.asStateFlow()

    private val _currentTrackTitle = MutableStateFlow<String?>(null)
    val currentTrackTitle: StateFlow<String?> = _currentTrackTitle.asStateFlow()

    private val _loadingStatus = MutableStateFlow<LoadingStatus>(LoadingStatus.Idle)
    val loadingStatus: StateFlow<LoadingStatus> = _loadingStatus.asStateFlow()

    private val _sleepTimerState = MutableStateFlow<SleepTimerState>(SleepTimerState.Off)
    val sleepTimerState: StateFlow<SleepTimerState> = _sleepTimerState.asStateFlow()

    init {
        initializePlayer()
    }

    private fun buildRenderersFactory(): DefaultRenderersFactory {
        val mode = audioOutputMode
        val monitor = SilenceMonitorAudioProcessor()
        silenceMonitor = monitor
        return object : DefaultRenderersFactory(appContext) {
            @Suppress("DEPRECATION")
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink {
                val builder = if (mode == AudioOutputMode.FORCE_PCM) {
                    // Omit context so AudioCapabilitiesReceiver does not expose HDMI passthrough formats;
                    // strictly forces 2-channel PCM output to prevent soundbar HDMI handshake pops.
                    DefaultAudioSink.Builder()
                        .setAudioCapabilities(AudioCapabilities.DEFAULT_AUDIO_CAPABILITIES)
                } else {
                    DefaultAudioSink.Builder(context)
                }
                return builder
                    .setAudioProcessors(arrayOf<AudioProcessor>(monitor))
                    .setEnableFloatOutput(false)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .build()
            }
        }
    }

    private fun initializePlayer() {
        val dataSourceFactory = OkHttpDataSource.Factory(RetrofitClient.getOkHttpClient())
        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
            .build()

        val exoPlayer = ExoPlayer.Builder(appContext, buildRenderersFactory())
            .setMediaSourceFactory(mediaSourceFactory)
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setSeekBackIncrementMs(skipBackwardSeconds * 1000L)
            .setSeekForwardIncrementMs(skipForwardSeconds * 1000L)
            .build()

        applyAudioPipelinePreferences(exoPlayer)
        exoPlayer.setPlaybackSpeed(_playbackSpeed.value)

        exoPlayer.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                Log.d(AUDIO_TAG, "state=${stateName(state)} pos=${formatAbs(computeAbsoluteTimeMs())} playWhenReady=${exoPlayer.playWhenReady}")
                when (state) {
                    Player.STATE_READY -> {
                        if (totalBookDurationMs <= 0L) {
                            val playerDur = exoPlayer.duration
                            if (playerDur != C.TIME_UNSET && playerDur > 0L) {
                                totalBookDurationMs = playerDur
                                _duration.value = playerDur
                            }
                        }
                        attachLoudnessEnhancer(exoPlayer.audioSessionId)
                        _loadingStatus.value = LoadingStatus.Ready
                    }

                    Player.STATE_BUFFERING -> {
                        _loadingStatus.value = LoadingStatus.Buffering
                    }

                    Player.STATE_ENDED -> {
                        handlePlaybackEnded()
                    }
                }
            }

            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                attachLoudnessEnhancer(audioSessionId)
            }

            override fun onPlayerError(error: PlaybackException) {
                Log.e(AUDIO_TAG, "player error at ${formatAbs(computeAbsoluteTimeMs())} track=${exoPlayer.currentMediaItemIndex}: ${error.errorCodeName}", error)
                if (tryRecoverFromNetworkError(error)) return
                _loadingStatus.value = LoadingStatus.Error(
                    error.localizedMessage ?: "Playback error (${error.errorCodeName})"
                )
            }

            override fun onIsPlayingChanged(isPlayingNow: Boolean) {
                val wasPlaying = _isPlaying.value
                _isPlaying.value = isPlayingNow

                if (isPlayingNow && !wasPlaying) {
                    stallRecoveryJob?.cancel()
                    stallRecoveryJob = null
                    lastSessionSyncTime = System.currentTimeMillis()
                    lastPausedAtMs = 0L
                    startBackgroundPlaybackService()
                    startProgressTracking()
                    if (currentSessionId == null && !isStartingSession) {
                        startPlaybackSessionOnly()
                    }
                } else if (!isPlayingNow && wasPlaying) {
                    stopProgressTracking()
                    if (exoPlayer.playWhenReady && exoPlayer.playbackState != Player.STATE_ENDED) {
                        // Not a pause: the player is buffering or audio focus is suppressing it.
                        // Keep the Audiobookshelf session open. Closing it here used to end and
                        // restart the server session on every short rebuffer.
                        Log.w(
                            AUDIO_TAG,
                            "stalled at ${formatAbs(computeAbsoluteTimeMs())} state=${stateName(exoPlayer.playbackState)} " +
                                "suppression=${exoPlayer.playbackSuppressionReason}"
                        )
                        syncSessionNow()
                        scheduleStallRecovery()
                    } else if (exoPlayer.playbackState != Player.STATE_ENDED) {
                        closeSessionForPause()
                    }
                }
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                // Paused while already stalled: onIsPlayingChanged won't fire again, so close here.
                if (!playWhenReady && !_isPlaying.value && currentSessionId != null) {
                    closeSessionForPause()
                }
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int
            ) {
                if (reason == Player.DISCONTINUITY_REASON_SEEK || reason == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT) {
                    silenceMonitor?.resetSilence()
                }
                Log.d(
                    AUDIO_TAG,
                    "discontinuity reason=$reason item ${oldPosition.mediaItemIndex}@${oldPosition.positionMs}ms -> " +
                        "${newPosition.mediaItemIndex}@${newPosition.positionMs}ms"
                )
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                updateCurrentTrackInfo()
                Log.i(AUDIO_TAG, "track transition -> index=${exoPlayer.currentMediaItemIndex} reason=$reason")
            }
        })

        exoPlayer.addAnalyticsListener(object : AnalyticsListener {
            override fun onAudioInputFormatChanged(
                eventTime: AnalyticsListener.EventTime,
                format: Format,
                decoderReuseEvaluation: DecoderReuseEvaluation?
            ) {
                Log.i(
                    AUDIO_TAG,
                    "audio format at ${formatAbs(computeAbsoluteTimeMs())}: ${format.sampleMimeType} codecs=${format.codecs} " +
                        "rate=${format.sampleRate} channels=${format.channelCount} pcm=${format.pcmEncoding} " +
                        "reuse=${decoderReuseEvaluation?.result}"
                )
            }

            override fun onAudioDecoderInitialized(
                eventTime: AnalyticsListener.EventTime,
                decoderName: String,
                initializedTimestampMs: Long,
                initializationDurationMs: Long
            ) {
                Log.i(AUDIO_TAG, "audio decoder initialized: $decoderName")
            }

            override fun onAudioUnderrun(
                eventTime: AnalyticsListener.EventTime,
                bufferSize: Int,
                bufferSizeMs: Long,
                elapsedSinceLastFeedMs: Long
            ) {
                Log.w(
                    AUDIO_TAG,
                    "audio underrun at ${formatAbs(computeAbsoluteTimeMs())} bufferMs=$bufferSizeMs sinceLastFeedMs=$elapsedSinceLastFeedMs"
                )
            }

            override fun onAudioSinkError(eventTime: AnalyticsListener.EventTime, audioSinkError: Exception) {
                Log.e(AUDIO_TAG, "audio sink error at ${formatAbs(computeAbsoluteTimeMs())}", audioSinkError)
            }

            override fun onAudioCodecError(eventTime: AnalyticsListener.EventTime, audioCodecError: Exception) {
                Log.e(AUDIO_TAG, "audio codec error at ${formatAbs(computeAbsoluteTimeMs())}", audioCodecError)
            }

            override fun onPlaybackSuppressionReasonChanged(
                eventTime: AnalyticsListener.EventTime,
                playbackSuppressionReason: Int
            ) {
                Log.i(AUDIO_TAG, "playback suppression reason=$playbackSuppressionReason")
            }
        })

        player = exoPlayer
        val session = MediaSession.Builder(appContext, exoPlayer)
            .setId("swiftshelf_${System.nanoTime()}")
            .build()
        mediaSession = session
        PlaybackSessionBridge.activeSession = session
    }

    /**
     * Multi-file books switch to a new file at each chapter. If the player is still stuck loading
     * after [STALL_RECOVERY_AFTER_MS], reload at the same spot. A seek isn't enough: it keeps waiting
     * on the hung request, while stop + prepare drops it and opens a new one. Both keep the position
     * and the play/pause state.
     */
    private fun scheduleStallRecovery() {
        stallRecoveryJob?.cancel()
        stallRecoveryJob = scope.launch {
            delay(STALL_RECOVERY_AFTER_MS)
            val p = player ?: return@launch
            if (p.playWhenReady && !p.isPlaying && p.playbackState == Player.STATE_BUFFERING) {
                val absMs = computeAbsoluteTimeMs()
                Log.w(AUDIO_TAG, "still loading after ${STALL_RECOVERY_AFTER_MS}ms at ${formatAbs(absMs)} track=${p.currentMediaItemIndex}; reloading")
                p.stop()
                p.prepare()
                scheduleStallRecovery()
            }
        }
    }

    /** Retries a failed file load (for example at a file switch) a few times before showing an error. */
    private fun tryRecoverFromNetworkError(error: PlaybackException): Boolean {
        val p = player ?: return false
        val isNetworkError = error.errorCode in 2000..2999
        if (!isNetworkError || errorRetriesThisItem >= MAX_ERROR_RETRIES_PER_ITEM || playableTracks.isEmpty()) {
            return false
        }
        errorRetriesThisItem++
        Log.w(AUDIO_TAG, "retrying after network error (#$errorRetriesThisItem) at ${formatAbs(computeAbsoluteTimeMs())}")
        _loadingStatus.value = LoadingStatus.Buffering
        errorRetryJob?.cancel()
        errorRetryJob = scope.launch {
            delay(2_000L)
            val current = player ?: return@launch
            if (current !== p) return@launch
            // Read the position now, not when the error happened: the user may have seeked since.
            val absMs = computeAbsoluteTimeMs()
            // playWhenReady is untouched, so this resumes only if the user hasn't paused.
            current.prepare()
            seekToAbsoluteTime(absMs / 1000.0)
        }
        return true
    }

    private fun closeSessionForPause() {
        stallRecoveryJob?.cancel()
        stallRecoveryJob = null
        lastPausedAtMs = System.currentTimeMillis()
        val snapshot = captureSyncSnapshot() ?: return
        currentSessionId = null
        scope.launch {
            closeAndSyncSnapshot(snapshot, isFinished = false)
        }
    }

    private fun startBackgroundPlaybackService() {
        try {
            appContext.startService(Intent(appContext, PlaybackService::class.java))
        } catch (e: Exception) {
            Log.w(TAG, "Could not start PlaybackService: ${e.message}")
        }
    }

    private fun applyAudioPipelinePreferences(exoPlayer: ExoPlayer) {
        val isPassthrough = audioOutputMode == AudioOutputMode.PASSTHROUGH
        val offloadPrefs = if (isPassthrough) {
            TrackSelectionParameters.AudioOffloadPreferences.Builder()
                .setAudioOffloadMode(TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_ENABLED)
                .setIsGaplessSupportRequired(false)
                .setIsSpeedChangeSupportRequired(false)
                .build()
        } else {
            TrackSelectionParameters.AudioOffloadPreferences.Builder()
                .setAudioOffloadMode(TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED)
                .build()
        }

        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
            .buildUpon()
            .setAudioOffloadPreferences(offloadPrefs)
            .build()

        // Software DSP (silence skip & loudness enhancer) cannot run on raw HDMI passthrough bitstreams
        exoPlayer.skipSilenceEnabled = skipSilenceEnabled && !isPassthrough
        attachLoudnessEnhancer(exoPlayer.audioSessionId)
    }

    private fun attachLoudnessEnhancer(audioSessionId: Int) {
        releaseLoudnessEnhancer()
        val isPassthrough = audioOutputMode == AudioOutputMode.PASSTHROUGH
        if (isPassthrough || speechBoostDb <= 0 || audioSessionId == C.AUDIO_SESSION_ID_UNSET || audioSessionId <= 0) {
            return
        }
        try {
            loudnessEnhancer = LoudnessEnhancer(audioSessionId).apply {
                setTargetGain(speechBoostDb * 100) // 1 dB = 100 millibels
                enabled = true
            }
        } catch (e: Exception) {
            Log.w(TAG, "LoudnessEnhancer unavailable for session $audioSessionId: ${e.message}")
            loudnessEnhancer = null
        }
    }

    private fun releaseLoudnessEnhancer() {
        try {
            loudnessEnhancer?.release()
        } catch (_: Exception) {
        } finally {
            loudnessEnhancer = null
        }
    }

    fun setAudioOutputMode(mode: AudioOutputMode) {
        if (audioOutputMode == mode) return
        audioOutputMode = mode

        // Rebuild ExoPlayer with the new AudioSink & resume seamlessly at current timestamp
        val activeItem = _currentItem.value
        val activeEpisode = _currentEpisode.value
        val wasPlaying = _isPlaying.value
        val currentSec = computeAbsoluteTimeMs() / 1000.0
        val currentTracks = playableTracks

        stopProgressTracking()
        releaseLoudnessEnhancer()
        PlaybackSessionBridge.activeSession = null
        mediaSession?.release()
        mediaSession = null
        player?.release()
        player = null

        initializePlayer()

        if (activeItem != null && currentTracks.isNotEmpty()) {
            playableTracks = currentTracks
            val mediaItems = buildMediaItems(activeItem, activeEpisode, currentTracks)
            player?.setMediaItems(mediaItems)
            player?.prepare()
            seekToAbsoluteTime(currentSec)
            if (wasPlaying) {
                player?.play()
            }
        }
    }

    fun setSkipSilenceEnabled(enabled: Boolean) {
        skipSilenceEnabled = enabled
        player?.let { applyAudioPipelinePreferences(it) }
    }

    fun setSpeechBoostDb(db: Int) {
        speechBoostDb = db.coerceIn(0, 12)
        player?.let { attachLoudnessEnhancer(it.audioSessionId) }
    }

    fun updateSkipIntervals(backwardSeconds: Int, forwardSeconds: Int) {
        skipBackwardSeconds = backwardSeconds.coerceIn(5, 120)
        skipForwardSeconds = forwardSeconds.coerceIn(5, 120)
    }

    fun setSleepTimerMinutes(minutes: Int) {
        cancelSleepTimer()
        if (minutes <= 0) return

        val totalSeconds = minutes * 60L
        _sleepTimerState.value = SleepTimerState.Countdown(totalSeconds)
        sleepTimerJob = scope.launch {
            var remaining = totalSeconds
            while (isActive && remaining > SLEEP_FADE_SECONDS) {
                _sleepTimerState.value = SleepTimerState.Countdown(remaining)
                delay(1000L)
                remaining--
            }
            if (isActive) {
                fadeOutAndPause(remaining.coerceAtLeast(1L))
            }
        }
    }

    fun setSleepTimerEndOfChapter() {
        cancelSleepTimer()
        _sleepTimerState.value = SleepTimerState.EndOfChapter

        sleepTimerJob = scope.launch {
            val startPosMs = computeAbsoluteTimeMs()
            val targetEndMs = resolveCurrentChapterEndMs(startPosMs)
            if (targetEndMs == null) {
                _sleepTimerState.value = SleepTimerState.Off
                return@launch
            }

            while (isActive) {
                val currentMs = computeAbsoluteTimeMs()
                val speed = _playbackSpeed.value.coerceAtLeast(0.5f)
                val realRemainingMs = ((targetEndMs - currentMs) / speed).toLong()
                if (realRemainingMs <= SLEEP_FADE_SECONDS * 1000L) {
                    val fadeSec = (realRemainingMs / 1000L).coerceIn(1L, SLEEP_FADE_SECONDS)
                    fadeOutAndPause(fadeSec)
                    break
                }
                delay(500L)
            }
        }
    }

    fun cancelSleepTimer() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        player?.volume = 1.0f
        _sleepTimerState.value = SleepTimerState.Off
    }

    private suspend fun fadeOutAndPause(fadeSeconds: Long) {
        val steps = (fadeSeconds * 4).toInt().coerceAtLeast(4)
        val stepDelayMs = (fadeSeconds * 1000L) / steps
        for (step in steps downTo 1) {
            if (!isPlaying.value) break
            val countdownSec = ((step * stepDelayMs) / 1000L).coerceAtLeast(1L)
            if (_sleepTimerState.value is SleepTimerState.Countdown) {
                _sleepTimerState.value = SleepTimerState.Countdown(countdownSec)
            }
            player?.volume = (step.toFloat() / steps.toFloat()).coerceIn(0.05f, 1.0f)
            delay(stepDelayMs)
        }
        player?.pause()
        player?.volume = 1.0f
        _sleepTimerState.value = SleepTimerState.Off
    }

    private fun resolveCurrentChapterEndMs(currentMs: Long): Long? {
        val chapters = (_currentEpisode.value?.chapters ?: _currentItem.value?.media?.chapters)
            ?.filter { it.start != null && it.end != null }
            ?.sortedBy { it.start!! }
        if (!chapters.isNullOrEmpty()) {
            val currentSec = currentMs / 1000.0
            val active = chapters.firstOrNull { currentSec >= (it.start ?: 0.0) && currentSec < (it.end ?: 0.0) }
                ?: chapters.firstOrNull { (it.end ?: 0.0) > currentSec }
            active?.end?.let { return (it * 1000.0).toLong() }
        }
        return totalBookDurationMs.takeIf { it > currentMs }
    }

    fun loadItem(
        item: LibraryItem,
        episode: PodcastEpisode? = null,
        autoPlay: Boolean = true,
        startTimeSeconds: Double? = null,
        playbackSpeedOverride: Float? = null
    ) {
        loadJob?.cancel()
        loadJob = scope.launch {
            try {
                _loadingStatus.value = LoadingStatus.Loading
                stopAndCloseSession()

                playbackSpeedOverride?.let { speed ->
                    setPlaybackSpeed(speed)
                }

                val detailsResult = repository.getItemDetails(item.id)
                val fullItem = detailsResult.getOrNull() ?: item
                val effectiveEpisode = episode?.let { ep ->
                    fullItem.media?.episodes?.firstOrNull { it.id == ep.id } ?: ep
                }

                val deviceId = getDeviceId()
                val session = repository.startPlaybackSession(
                    itemId = fullItem.id,
                    deviceId = deviceId,
                    model = Build.MODEL,
                    deviceName = Build.DEVICE,
                    episodeId = effectiveEpisode?.id
                ).getOrNull()

                if (session != null) {
                    currentSessionId = session.id
                    lastSessionSyncTime = System.currentTimeMillis()
                }

                val effectiveItem = if (
                    fullItem.media?.chapters.isNullOrEmpty() && !session?.chapters.isNullOrEmpty()
                ) {
                    fullItem.copy(media = fullItem.media?.copy(chapters = session?.chapters))
                } else {
                    fullItem
                }

                val builtTracks = buildPlayableTracks(effectiveItem, effectiveEpisode, session?.audioTracks)
                if (builtTracks.isEmpty()) {
                    currentSessionId = null
                    _loadingStatus.value = LoadingStatus.Error("No playable audio tracks found")
                    return@launch
                }

                playableTracks = builtTracks
                silenceRecoveriesThisItem = 0
                errorRetriesThisItem = 0
                lastSilenceRecoveryAtMs = 0L
                lastLoggedChapterIndex = -1
                logSessionInfo(session, builtTracks, effectiveItem)
                _currentItem.value = effectiveItem
                _currentEpisode.value = effectiveEpisode

                val totalSeconds = session?.duration?.takeIf { it > 0.0 }
                    ?: effectiveEpisode?.resolvedDuration?.takeIf { it > 0.0 }
                    ?: effectiveItem.media?.duration?.takeIf { it > 0.0 }
                    ?: builtTracks.sumOf { it.durationSeconds }
                totalBookDurationMs = (totalSeconds * 1000.0).toLong().coerceAtLeast(0L)
                _duration.value = totalBookDurationMs

                val mediaItems = buildMediaItems(effectiveItem, effectiveEpisode, builtTracks)
                player?.setMediaItems(mediaItems)
                player?.prepare()

                val resumeSec = when {
                    startTimeSeconds != null -> startTimeSeconds.coerceAtLeast(0.0)
                    else -> {
                        val progress = repository.getProgress(effectiveItem.id, effectiveEpisode?.id).getOrNull()
                            ?: if (effectiveEpisode == null) effectiveItem.userMediaProgress else null
                        val savedTime = session?.currentTime?.takeIf { it > 0.0 }
                            ?: progress?.currentTime
                            ?: 0.0
                        val finished = progress?.isFinished == true
                        if (!finished && savedTime > 5.0) {
                            (savedTime - 5.0).coerceAtLeast(0.0)
                        } else {
                            0.0
                        }
                    }
                }

                pendingResumeSeconds = resumeSec.takeIf { it > 0.0 }
                _currentTime.value = (resumeSec * 1000.0).toLong()
                updateCurrentTrackInfo()
                _loadingStatus.value = LoadingStatus.Ready

                if (autoPlay) {
                    play()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to load item", e)
                _loadingStatus.value = LoadingStatus.Error(e.message ?: "Failed to load audio")
            }
        }
    }

    private fun buildPlayableTracks(
        item: LibraryItem,
        episode: PodcastEpisode?,
        sessionTracks: List<com.swiftshelf.data.model.PlaybackTrack>?
    ): List<PlayableTrack> {
        if (!sessionTracks.isNullOrEmpty()) {
            var runningOffset = 0.0
            return sessionTracks
                .sortedBy { it.index ?: Int.MAX_VALUE }
                .mapIndexed { idx, track ->
                    val offset = track.startOffset ?: runningOffset
                    val dur = track.duration ?: 0.0
                    runningOffset = offset + dur
                    PlayableTrack(
                        index = track.index ?: idx,
                        startOffsetSeconds = offset,
                        durationSeconds = dur,
                        title = track.title ?: episode?.title ?: "Track ${idx + 1}",
                        contentUrl = resolveTrackUrl(track.contentUrl)
                    )
                }
        }

        // Podcast episode direct audioFile fallback
        val epFile = episode?.audioFile
        if (epFile?.ino != null) {
            return listOf(
                PlayableTrack(
                    index = 0,
                    startOffsetSeconds = 0.0,
                    durationSeconds = episode.resolvedDuration,
                    title = episode.title ?: epFile.fileName ?: "Episode",
                    contentUrl = "$normalizedHostUrl/api/items/${item.id}/file/${epFile.ino}"
                )
            )
        }

        val itemTracks = item.media?.tracks
        if (!itemTracks.isNullOrEmpty()) {
            var runningOffset = 0.0
            return itemTracks
                .sortedBy { it.index ?: Int.MAX_VALUE }
                .mapIndexedNotNull { idx, track ->
                    val rawUrl = track.contentUrl ?: return@mapIndexedNotNull null
                    val offset = track.startOffset ?: runningOffset
                    val dur = track.duration ?: 0.0
                    runningOffset = offset + dur
                    PlayableTrack(
                        index = track.index ?: idx,
                        startOffsetSeconds = offset,
                        durationSeconds = dur,
                        title = track.title ?: "Track ${idx + 1}",
                        contentUrl = resolveTrackUrl(rawUrl)
                    )
                }
        }

        val audioFiles = item.media?.audioFiles
        if (!audioFiles.isNullOrEmpty()) {
            var runningOffset = 0.0
            return audioFiles
                .sortedBy { it.index ?: Int.MAX_VALUE }
                .mapIndexedNotNull { idx, audioFile ->
                    val ino = audioFile.ino ?: return@mapIndexedNotNull null
                    val offset = runningOffset
                    val dur = audioFile.duration ?: 0.0
                    runningOffset += dur
                    PlayableTrack(
                        index = audioFile.index ?: idx,
                        startOffsetSeconds = offset,
                        durationSeconds = dur,
                        title = audioFile.fileName ?: audioFile.metadata?.filename ?: "Track ${idx + 1}",
                        contentUrl = "$normalizedHostUrl/api/items/${item.id}/file/$ino"
                    )
                }
        }

        return emptyList()
    }

    private fun resolveTrackUrl(contentUrl: String): String {
        return if (
            contentUrl.startsWith("http://", ignoreCase = true) ||
            contentUrl.startsWith("https://", ignoreCase = true)
        ) {
            contentUrl
        } else {
            "$normalizedHostUrl/${contentUrl.trimStart('/')}"
        }
    }

    private fun buildMediaItems(
        item: LibraryItem,
        episode: PodcastEpisode?,
        tracks: List<PlayableTrack>
    ): List<MediaItem> {
        val primaryTitle = episode?.title ?: item.media?.metadata?.title
        val artist = if (episode != null) {
            item.media?.metadata?.title ?: item.media?.metadata?.getAuthorDisplayName()
        } else {
            item.media?.metadata?.getAuthorDisplayName()
        }
        val album = item.media?.metadata?.series?.firstOrNull()?.name ?: item.media?.metadata?.title
        val artworkUri = item.media?.coverPath?.let {
            Uri.parse("$normalizedHostUrl/api/items/${item.id}/cover")
        }

        return tracks.map { track ->
            MediaItem.Builder()
                .setUri(Uri.parse(track.contentUrl))
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(primaryTitle ?: track.title)
                        .setDisplayTitle(track.title)
                        .setArtist(artist)
                        .setAlbumTitle(album)
                        .setArtworkUri(artworkUri)
                        .build()
                )
                .build()
        }
    }

    private fun updateCurrentTrackInfo() {
        val p = player ?: return
        val index = p.currentMediaItemIndex
        _currentTrackIndex.value = index
        if (index in playableTracks.indices) {
            val track = playableTracks[index]
            currentTrackStartOffsetSeconds = track.startOffsetSeconds
            _currentTrackTitle.value = track.title
        } else {
            currentTrackStartOffsetSeconds = 0.0
            _currentTrackTitle.value = p.currentMediaItem?.mediaMetadata?.displayTitle?.toString()
        }
    }

    private fun computeAbsoluteTimeMs(): Long {
        val p = player ?: return _currentTime.value
        val trackPositionMs = p.currentPosition.coerceAtLeast(0L)
        return if (playableTracks.isNotEmpty()) {
            ((currentTrackStartOffsetSeconds * 1000.0) + trackPositionMs).toLong()
        } else {
            trackPositionMs
        }
    }

    fun play() {
        if (pendingResumeSeconds != null) {
            seekToAbsoluteTime(pendingResumeSeconds!!)
            pendingResumeSeconds = null
        } else if (lastPausedAtMs > 0L) {
            val pausedDuration = System.currentTimeMillis() - lastPausedAtMs
            if (pausedDuration >= SMART_REWIND_THRESHOLD_MS) {
                val targetMs = (computeAbsoluteTimeMs() - SMART_REWIND_MS).coerceAtLeast(0L)
                seekTo(targetMs)
            }
            lastPausedAtMs = 0L
        }
        player?.volume = 1.0f
        player?.setPlaybackSpeed(_playbackSpeed.value)
        player?.play()
    }

    fun pause() {
        player?.pause()
    }

    fun stop() {
        scope.launch {
            stopAndCloseSession()
        }
    }

    private suspend fun stopAndCloseSession() {
        // A pending retry belongs to the old book; it must not touch the next one.
        errorRetryJob?.cancel()
        errorRetryJob = null
        stallRecoveryJob?.cancel()
        stallRecoveryJob = null
        cancelSleepTimer()
        val snapshot = captureSyncSnapshot()
        currentSessionId = null
        lastPausedAtMs = 0L
        stopProgressTracking()
        player?.stop()
        player?.clearMediaItems()
        playableTracks = emptyList()
        currentTrackStartOffsetSeconds = 0.0
        totalBookDurationMs = 0L
        pendingResumeSeconds = null
        _currentItem.value = null
        _currentEpisode.value = null
        _isPlaying.value = false
        _currentTime.value = 0L
        _duration.value = 0L
        _currentTrackIndex.value = 0
        _currentTrackTitle.value = null

        if (snapshot != null) {
            closeAndSyncSnapshot(snapshot, isFinished = false)
        }
    }

    fun seekTo(positionMs: Long) {
        val clampedMs = if (totalBookDurationMs > 0L) {
            positionMs.coerceIn(0L, totalBookDurationMs)
        } else {
            positionMs.coerceAtLeast(0L)
        }
        seekToAbsoluteTime(clampedMs / 1000.0)
        _currentTime.value = clampedMs
    }

    private fun seekToAbsoluteTime(absoluteSeconds: Double) {
        val p = player ?: return
        val clampedSeconds = absoluteSeconds.coerceAtLeast(0.0)

        if (playableTracks.size <= 1) {
            p.seekTo((clampedSeconds * 1000.0).toLong())
            return
        }

        var targetTrackIndex = playableTracks.lastIndex
        var timeWithinTrackSeconds = 0.0

        for ((index, track) in playableTracks.withIndex()) {
            val trackStart = track.startOffsetSeconds
            val trackEnd = trackStart + track.durationSeconds
            if (clampedSeconds < trackEnd || index == playableTracks.lastIndex) {
                targetTrackIndex = index
                timeWithinTrackSeconds = (clampedSeconds - trackStart).coerceAtLeast(0.0)
                break
            }
        }

        currentTrackStartOffsetSeconds = playableTracks[targetTrackIndex].startOffsetSeconds
        val targetPositionMs = (timeWithinTrackSeconds * 1000.0).toLong()
        if (targetTrackIndex != p.currentMediaItemIndex) {
            p.seekTo(targetTrackIndex, targetPositionMs)
        } else {
            p.seekTo(targetPositionMs)
        }
        updateCurrentTrackInfo()
    }

    fun skipForward(seconds: Int = skipForwardSeconds) {
        seekTo(computeAbsoluteTimeMs() + seconds * 1000L)
    }

    fun skipBackward(seconds: Int = skipBackwardSeconds) {
        seekTo((computeAbsoluteTimeMs() - seconds * 1000L).coerceAtLeast(0L))
    }

    fun nextTrack() {
        val chapters = (_currentEpisode.value?.chapters ?: _currentItem.value?.media?.chapters)
            ?.filter { it.start != null }
            ?.sortedBy { it.start!! }

        if (!chapters.isNullOrEmpty()) {
            val currentSec = computeAbsoluteTimeMs() / 1000.0
            val nextChapter = chapters.firstOrNull { (it.start ?: 0.0) > currentSec + 0.5 }
            if (nextChapter?.start != null) {
                seekTo((nextChapter.start * 1000.0).toLong())
                return
            }
        }

        player?.let { if (it.hasNextMediaItem()) it.seekToNextMediaItem() }
    }

    fun previousTrack() {
        val chapters = (_currentEpisode.value?.chapters ?: _currentItem.value?.media?.chapters)
            ?.filter { it.start != null }
            ?.sortedBy { it.start!! }

        if (!chapters.isNullOrEmpty()) {
            val currentSec = computeAbsoluteTimeMs() / 1000.0
            val currentChapterIndex = chapters.indexOfLast { (it.start ?: 0.0) <= currentSec + 0.5 }
            if (currentChapterIndex >= 0) {
                val currentStart = chapters[currentChapterIndex].start ?: 0.0
                val targetChapter = if (currentSec - currentStart > 3.0 || currentChapterIndex == 0) {
                    chapters[currentChapterIndex]
                } else {
                    chapters[currentChapterIndex - 1]
                }
                targetChapter.start?.let { start ->
                    seekTo((start * 1000.0).toLong())
                    return
                }
            }
        }

        player?.let {
            if (it.currentPosition > 3000L || !it.hasPreviousMediaItem()) {
                it.seekTo(0L)
            } else {
                it.seekToPreviousMediaItem()
            }
        }
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 3.0f)
        _playbackSpeed.value = clamped
        player?.setPlaybackSpeed(clamped)
    }

    private fun startProgressTracking() {
        stopProgressTracking()

        uiProgressJob = scope.launch {
            while (isActive) {
                _currentTime.value = computeAbsoluteTimeMs()
                logChapterCrossing(_currentTime.value)
                if (totalBookDurationMs > 0L) {
                    _duration.value = totalBookDurationMs
                } else {
                    val d = player?.duration ?: C.TIME_UNSET
                    if (d != C.TIME_UNSET && d > 0L) {
                        totalBookDurationMs = d
                        _duration.value = d
                    }
                }
                delay(250)
            }
        }

        sessionSyncJob = scope.launch {
            while (isActive) {
                delay(SESSION_SYNC_INTERVAL_MS)
                syncSessionNow()
            }
        }

        periodicProgressSyncJob = scope.launch {
            while (isActive) {
                delay(PROGRESS_SYNC_INTERVAL_MS)
                syncProgressNow()
            }
        }

        silenceWatchdogJob = scope.launch {
            while (isActive) {
                delay(1_000L)
                checkForStuckSilence()
            }
        }
    }

    /**
     * Some m4b files change audio settings (for example mono to stereo, or a different sample rate)
     * part-way through, usually at a chapter edge. The decoder then keeps running but outputs
     * silence until it is reset by a seek, which matches "rewinding brings the sound back".
     * This watches for a long run of decoded silence while playing and does that seek for the user.
     */
    private fun checkForStuckSilence() {
        val p = player ?: return
        val monitor = silenceMonitor ?: return
        if (!p.isPlaying) return
        val silentMs = monitor.silentDurationMs
        if (silentMs < SILENCE_RECOVERY_AFTER_MS) return

        val now = System.currentTimeMillis()
        val absMs = computeAbsoluteTimeMs()
        if (now - lastSilenceRecoveryAtMs < SILENCE_RECOVERY_COOLDOWN_MS) {
            Log.w(AUDIO_TAG, "still silent ${silentMs}ms at ${formatAbs(absMs)} after a recovery; leaving it (file may be silent here)")
            monitor.resetSilence()
            return
        }
        if (silenceRecoveriesThisItem >= SILENCE_MAX_RECOVERIES_PER_ITEM) {
            monitor.resetSilence()
            return
        }

        lastSilenceRecoveryAtMs = now
        silenceRecoveriesThisItem++
        Log.w(
            AUDIO_TAG,
            "decoded audio silent for ${silentMs}ms at ${formatAbs(absMs)} (chapter ${currentChapterIndex(absMs)}); " +
                "re-seeking to reset the decoder (recovery #$silenceRecoveriesThisItem)"
        )
        monitor.resetSilence()
        val targetMs = (absMs - SILENCE_RECOVERY_REWIND_MS).coerceAtLeast(0L)
        seekToAbsoluteTime(targetMs / 1000.0)
        _currentTime.value = targetMs
    }

    private fun currentChapterIndex(absMs: Long): Int {
        val chapters = (_currentEpisode.value?.chapters ?: _currentItem.value?.media?.chapters)
            ?.filter { it.start != null }
            ?.sortedBy { it.start!! }
            ?: return -1
        val sec = absMs / 1000.0
        return chapters.indexOfLast { (it.start ?: 0.0) <= sec }
    }

    private fun logChapterCrossing(absMs: Long) {
        val idx = currentChapterIndex(absMs)
        if (idx < 0 || idx == lastLoggedChapterIndex) return
        if (lastLoggedChapterIndex >= 0) {
            val monitor = silenceMonitor
            Log.i(
                AUDIO_TAG,
                "chapter ${lastLoggedChapterIndex} -> $idx at ${formatAbs(absMs)} " +
                    "lastPeak=${monitor?.lastPeak} silentMs=${monitor?.silentDurationMs}"
            )
        }
        lastLoggedChapterIndex = idx
    }

    private fun logSessionInfo(
        session: com.swiftshelf.data.model.PlaybackSessionResponse?,
        tracks: List<PlayableTrack>,
        item: LibraryItem
    ) {
        Log.i(
            AUDIO_TAG,
            "loaded item=${item.id} session=${session?.id} playMethod=${session?.playMethod} " +
                "mediaPlayer=${session?.mediaPlayer} tracks=${tracks.size} chapters=${item.media?.chapters?.size ?: 0} " +
                "outputMode=$audioOutputMode skipSilence=$skipSilenceEnabled speechBoostDb=$speechBoostDb"
        )
        session?.audioTracks?.forEach { t ->
            val path = t.contentUrl.substringBefore('?')
            Log.i(AUDIO_TAG, "  track ${t.index} mime=${t.mimeType} start=${t.startOffset} dur=${t.duration} path=$path")
        }
    }

    private fun stateName(state: Int): String = when (state) {
        Player.STATE_IDLE -> "IDLE"
        Player.STATE_BUFFERING -> "BUFFERING"
        Player.STATE_READY -> "READY"
        Player.STATE_ENDED -> "ENDED"
        else -> state.toString()
    }

    private fun formatAbs(ms: Long): String {
        val total = ms / 1000L
        return "%d:%02d:%02d".format(total / 3600L, (total % 3600L) / 60L, total % 60L)
    }

    private fun stopProgressTracking() {
        uiProgressJob?.cancel()
        uiProgressJob = null
        sessionSyncJob?.cancel()
        sessionSyncJob = null
        periodicProgressSyncJob?.cancel()
        periodicProgressSyncJob = null
        silenceWatchdogJob?.cancel()
        silenceWatchdogJob = null
    }

    private data class SyncSnapshot(
        val sessionId: String?,
        val itemId: String,
        val episodeId: String?,
        val currentTimeSeconds: Double,
        val durationSeconds: Double,
        val deltaSeconds: Double
    )

    private fun captureSyncSnapshot(): SyncSnapshot? {
        val item = _currentItem.value ?: return null
        val episode = _currentEpisode.value
        val currentSec = computeAbsoluteTimeMs() / 1000.0
        val durationSec = (totalBookDurationMs / 1000.0).takeIf { it > 0.0 }
            ?: episode?.resolvedDuration?.takeIf { it > 0.0 }
            ?: item.media?.duration?.takeIf { it > 0.0 }
            ?: 0.0
        val now = System.currentTimeMillis()
        val deltaSec = if (lastSessionSyncTime > 0L) {
            ((now - lastSessionSyncTime) / 1000.0).coerceAtLeast(0.0)
        } else {
            0.0
        }
        lastSessionSyncTime = now
        return SyncSnapshot(
            sessionId = currentSessionId,
            itemId = item.id,
            episodeId = episode?.id,
            currentTimeSeconds = currentSec,
            durationSeconds = durationSec,
            deltaSeconds = deltaSec
        )
    }

    private suspend fun closeAndSyncSnapshot(snapshot: SyncSnapshot, isFinished: Boolean) {
        if (snapshot.sessionId != null) {
            repository.closeSession(
                sessionId = snapshot.sessionId,
                currentTime = if (snapshot.durationSeconds > 0.0) {
                    if (isFinished) snapshot.durationSeconds else snapshot.currentTimeSeconds
                } else null,
                timeListened = if (snapshot.durationSeconds > 0.0) snapshot.deltaSeconds else null,
                duration = snapshot.durationSeconds.takeIf { it > 0.0 }
            )
        }
        if (snapshot.durationSeconds > 0.0) {
            repository.updateProgress(
                libraryItemId = snapshot.itemId,
                duration = snapshot.durationSeconds,
                currentTime = if (isFinished) snapshot.durationSeconds else snapshot.currentTimeSeconds,
                isFinished = isFinished,
                episodeId = snapshot.episodeId
            )
            withContext(Dispatchers.Main.immediate) {
                onProgressSynced?.invoke()
            }
        }
    }

    private fun syncProgressNow() {
        val snapshot = captureSyncSnapshot() ?: return
        if (snapshot.durationSeconds <= 0.0) return
        scope.launch {
            repository.updateProgress(
                libraryItemId = snapshot.itemId,
                duration = snapshot.durationSeconds,
                currentTime = snapshot.currentTimeSeconds,
                isFinished = false,
                episodeId = snapshot.episodeId
            )
        }
    }

    private fun handlePlaybackEnded() {
        val p = player
        if (p != null && p.hasNextMediaItem()) {
            p.seekToNextMediaItem()
            return
        }

        val finishedItem = _currentItem.value
        val wasEpisode = _currentEpisode.value != null
        cancelSleepTimer()
        stopProgressTracking()
        val snapshot = captureSyncSnapshot() ?: return
        currentSessionId = null
        scope.launch {
            closeAndSyncSnapshot(snapshot, isFinished = true)
            if (finishedItem != null && !wasEpisode) {
                withContext(Dispatchers.Main.immediate) {
                    onBookFinished?.invoke(finishedItem)
                }
            }
        }
    }

    private fun startPlaybackSessionOnly() {
        val item = _currentItem.value ?: return
        val episodeId = _currentEpisode.value?.id
        isStartingSession = true
        scope.launch {
            try {
                val result = repository.startPlaybackSession(
                    itemId = item.id,
                    deviceId = getDeviceId(),
                    model = Build.MODEL,
                    deviceName = Build.DEVICE,
                    episodeId = episodeId
                )
                result.onSuccess { response ->
                    if (_currentItem.value?.id == item.id && _isPlaying.value) {
                        currentSessionId = response.id
                        lastSessionSyncTime = System.currentTimeMillis()
                    }
                }.onFailure { error ->
                    Log.e(TAG, "Failed to start playback session: ${error.message}")
                }
            } finally {
                isStartingSession = false
            }
        }
    }

    private fun syncSessionNow() {
        val sessionId = currentSessionId ?: return
        val snapshot = captureSyncSnapshot() ?: return
        if (snapshot.durationSeconds <= 0.0) return

        scope.launch {
            repository.syncSession(
                sessionId = sessionId,
                currentTime = snapshot.currentTimeSeconds,
                timeListened = snapshot.deltaSeconds,
                duration = snapshot.durationSeconds
            ).onFailure { error ->
                Log.e(TAG, "Session sync failed: ${error.message}")
            }
        }
    }

    private fun getDeviceId(): String {
        return try {
            Settings.Secure.getString(
                appContext.contentResolver,
                Settings.Secure.ANDROID_ID
            ) ?: "android-tv-device"
        } catch (_: Exception) {
            "android-tv-device"
        }
    }

    fun release() {
        val snapshot = captureSyncSnapshot()
        currentSessionId = null
        cancelSleepTimer()
        loadJob?.cancel()
        errorRetryJob?.cancel()
        stallRecoveryJob?.cancel()
        stopProgressTracking()
        releaseLoudnessEnhancer()

        if (PlaybackSessionBridge.activeSession == mediaSession) {
            PlaybackSessionBridge.activeSession = null
        }
        mediaSession?.release()
        mediaSession = null
        player?.release()
        player = null
        try {
            appContext.stopService(Intent(appContext, PlaybackService::class.java))
        } catch (_: Exception) {
        }
        scope.cancel()

        if (snapshot != null) {
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                try {
                    if (snapshot.sessionId != null) {
                        repository.closeSession(
                            sessionId = snapshot.sessionId,
                            currentTime = snapshot.currentTimeSeconds.takeIf { snapshot.durationSeconds > 0.0 },
                            timeListened = snapshot.deltaSeconds.takeIf { snapshot.durationSeconds > 0.0 },
                            duration = snapshot.durationSeconds.takeIf { it > 0.0 }
                        )
                    }
                    if (snapshot.durationSeconds > 0.0) {
                        repository.updateProgress(
                            libraryItemId = snapshot.itemId,
                            duration = snapshot.durationSeconds,
                            currentTime = snapshot.currentTimeSeconds,
                            isFinished = false,
                            episodeId = snapshot.episodeId
                        )
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Final progress sync failed during release: ${e.message}")
                }
            }
        }
    }

    sealed class LoadingStatus {
        data object Idle : LoadingStatus()
        data object Loading : LoadingStatus()
        data object Buffering : LoadingStatus()
        data object Ready : LoadingStatus()
        data class Error(val message: String) : LoadingStatus()
    }

    sealed class SleepTimerState {
        data object Off : SleepTimerState()
        data class Countdown(val remainingSeconds: Long) : SleepTimerState()
        data object EndOfChapter : SleepTimerState()
    }

    companion object {
        private const val TAG = "GlobalAudioManager"
        /** Filter logcat with this tag to see playback diagnostics. */
        private const val AUDIO_TAG = "SwiftShelfAudio"
        private const val SILENCE_RECOVERY_AFTER_MS = 6_000L
        private const val SILENCE_RECOVERY_COOLDOWN_MS = 30_000L
        private const val SILENCE_RECOVERY_REWIND_MS = 2_000L
        private const val SILENCE_MAX_RECOVERIES_PER_ITEM = 50
        private const val STALL_RECOVERY_AFTER_MS = 12_000L
        private const val MAX_ERROR_RETRIES_PER_ITEM = 20
        private const val SESSION_SYNC_INTERVAL_MS = 15_000L
        private const val PROGRESS_SYNC_INTERVAL_MS = 90_000L
        private const val SLEEP_FADE_SECONDS = 5L
        private const val SMART_REWIND_THRESHOLD_MS = 120_000L
        private const val SMART_REWIND_MS = 5_000L
        const val DEFAULT_SKIP_BACKWARD_SECONDS = 10
        const val DEFAULT_SKIP_FORWARD_SECONDS = 30
    }
}
