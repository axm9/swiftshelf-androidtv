package com.swiftshelf.ui.screens

import android.annotation.SuppressLint
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.rememberAsyncImagePainter
import com.swiftshelf.audio.GlobalAudioManager
import com.swiftshelf.data.model.AudioBookmark
import com.swiftshelf.data.model.AudioOutputMode
import com.swiftshelf.data.model.Chapter
import com.swiftshelf.data.model.LibraryItem
import com.swiftshelf.data.model.PodcastEpisode
import kotlinx.coroutines.delay
import java.util.Locale

@OptIn(ExperimentalComposeUiApi::class, ExperimentalLayoutApi::class)
@SuppressLint("UnusedBoxWithConstraintsScope")
@Composable
fun MediaPlayerScreen(
    item: LibraryItem?,
    episode: PodcastEpisode? = null,
    isPlaying: Boolean,
    currentTimeMs: Long,
    durationMs: Long,
    playbackSpeed: Float,
    skipBackwardSeconds: Int = 10,
    skipForwardSeconds: Int = 30,
    oledBlackoutMinutes: Int = 5,
    sleepTimerState: GlobalAudioManager.SleepTimerState = GlobalAudioManager.SleepTimerState.Off,
    loadingStatus: GlobalAudioManager.LoadingStatus = GlobalAudioManager.LoadingStatus.Ready,
    bookmarks: List<AudioBookmark> = emptyList(),
    queue: List<LibraryItem> = emptyList(),
    audioOutputMode: AudioOutputMode = AudioOutputMode.AUTO,
    skipSilenceEnabled: Boolean = false,
    speechBoostDb: Int = 0,
    hostUrl: String,
    onDismiss: () -> Unit,
    onPlayPause: () -> Unit,
    onSkipBackward: () -> Unit,
    onSkipForward: () -> Unit,
    onPreviousTrack: () -> Unit,
    onNextTrack: () -> Unit,
    onSpeedDecrease: () -> Unit,
    onSpeedIncrease: () -> Unit,
    onSeek: (Long) -> Unit,
    onSetSleepTimerMinutes: (Int) -> Unit = {},
    onSetSleepTimerEndOfChapter: () -> Unit = {},
    onCancelSleepTimer: () -> Unit = {},
    onAddBookmark: () -> Unit = {},
    onDeleteBookmark: (AudioBookmark) -> Unit = {},
    onPlayQueuedItem: (LibraryItem) -> Unit = {},
    onRemoveFromQueue: (String) -> Unit = {},
    onClearQueue: () -> Unit = {},
    onAudioOutputModeChange: (AudioOutputMode) -> Unit = {},
    onSkipSilenceToggle: (Boolean) -> Unit = {},
    onSpeechBoostChange: (Int) -> Unit = {}
) {
    if (item == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(color = Color.White)
        }
        return
    }

    val activeChapters = remember(item, episode) {
        episode?.chapters?.takeIf { it.isNotEmpty() } ?: item.media?.chapters.orEmpty()
    }

    val playPauseFocusRequester = remember { FocusRequester() }
    val blackoutFocusRequester = remember { FocusRequester() }
    var showChapterMenu by remember { mutableStateOf(false) }
    var showSleepTimerMenu by remember { mutableStateOf(false) }
    var showBookmarksMenu by remember { mutableStateOf(false) }
    var showQueueMenu by remember { mutableStateOf(false) }
    var showAudioMenu by remember { mutableStateOf(false) }
    var isBlackedOut by remember { mutableStateOf(false) }
    var lastInteractionMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    val anyOverlayOpen = showChapterMenu || showSleepTimerMenu || showBookmarksMenu || showQueueMenu || showAudioMenu

    BackHandler(enabled = true) {
        when {
            isBlackedOut -> {
                isBlackedOut = false
                lastInteractionMs = System.currentTimeMillis()
            }
            showAudioMenu -> showAudioMenu = false
            showQueueMenu -> showQueueMenu = false
            showBookmarksMenu -> showBookmarksMenu = false
            showSleepTimerMenu -> showSleepTimerMenu = false
            showChapterMenu -> showChapterMenu = false
            else -> onDismiss()
        }
    }

    // OLED Burn-in Protection: fade to pure #000000 after configured idle minutes while playing
    LaunchedEffect(
        isPlaying,
        oledBlackoutMinutes,
        lastInteractionMs,
        anyOverlayOpen,
        isBlackedOut
    ) {
        if (isPlaying && oledBlackoutMinutes > 0 && !anyOverlayOpen && !isBlackedOut) {
            delay(oledBlackoutMinutes * 60_000L)
            isBlackedOut = true
        }
    }

    // Move focus appropriately between blackout trap and Play/Pause button
    LaunchedEffect(isBlackedOut, anyOverlayOpen) {
        delay(100)
        try {
            if (isBlackedOut) {
                blackoutFocusRequester.requestFocus()
            } else if (!anyOverlayOpen) {
                playPauseFocusRequester.requestFocus()
            }
        } catch (_: IllegalStateException) {
            // Focus target not attached yet
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown) {
                    // Always allow volume keys to pass straight through without waking OLED blackout
                    if (event.key == Key.VolumeUp || event.key == Key.VolumeDown || event.key == Key.VolumeMute) {
                        return@onPreviewKeyEvent false
                    }

                    // If OLED blackout is active, any navigation/OK/Back key wakes UI safely without triggering actions
                    if (isBlackedOut) {
                        if (event.key == Key.MediaPlayPause || event.key == Key.MediaPlay || event.key == Key.MediaPause) {
                            onPlayPause()
                            return@onPreviewKeyEvent true
                        }
                        isBlackedOut = false
                        lastInteractionMs = System.currentTimeMillis()
                        return@onPreviewKeyEvent true
                    }

                    lastInteractionMs = System.currentTimeMillis()

                    // Direct Shield TV / HDMI-CEC hardware media key handling
                    when (event.key) {
                        Key.MediaPlayPause -> {
                            onPlayPause()
                            true
                        }
                        Key.MediaPlay -> {
                            if (!isPlaying) onPlayPause()
                            true
                        }
                        Key.MediaPause -> {
                            if (isPlaying) onPlayPause()
                            true
                        }
                        Key.MediaFastForward -> {
                            onSkipForward()
                            true
                        }
                        Key.MediaRewind -> {
                            onSkipBackward()
                            true
                        }
                        Key.MediaNext -> {
                            onNextTrack()
                            true
                        }
                        Key.MediaPrevious -> {
                            onPreviousTrack()
                            true
                        }
                        else -> false
                    }
                } else {
                    false
                }
            }
            .focusProperties {
                exit = { FocusRequester.Cancel }
            }
            .focusGroup()
    ) {
        val coverUrl = item.media?.coverPath?.let { "$hostUrl/api/items/${item.id}/cover" }

        Box(modifier = Modifier.fillMaxSize()) {
            if (coverUrl != null) {
                Image(
                    painter = rememberAsyncImagePainter(coverUrl),
                    contentDescription = null,
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black),
                    contentScale = ContentScale.Crop,
                    alpha = 0.18f
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = 0.7f),
                                Color.Black.copy(alpha = 0.9f),
                                Color.Black
                            )
                        )
                    )
            )
        }

        // Main content - centered player
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 32.dp, vertical = 24.dp)
        ) {
            val coverSize = minOf(
                maxHeight * 0.28f,
                maxWidth * 0.20f,
                172.dp
            )

            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                if (coverUrl != null) {
                    Image(
                        painter = rememberAsyncImagePainter(coverUrl),
                        contentDescription = "Cover Art",
                        modifier = Modifier
                            .size(coverSize)
                            .clip(RoundedCornerShape(12.dp)),
                        contentScale = ContentScale.Crop
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Title (Episode title for podcasts, book title for audiobooks)
                val primaryTitle = episode?.title?.takeIf { it.isNotBlank() }
                    ?: item.media?.metadata?.title
                    ?: "Unknown"
                Text(
                    text = primaryTitle,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )

                // Subtitle (Show name for podcasts, author for audiobooks)
                val subtitle = if (episode != null) {
                    item.media?.metadata?.title ?: item.media?.metadata?.getAuthorDisplayName()
                } else {
                    item.media?.metadata?.getAuthorDisplayName()
                }
                subtitle?.takeIf { it.isNotBlank() }?.let { sub ->
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = sub,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.LightGray,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Current chapter name + speed-adjusted chapter time remaining
                val currentChapter = findCurrentChapter(
                    chapters = activeChapters,
                    currentTimeMs = currentTimeMs
                )
                currentChapter?.let { ch ->
                    val chapterRemainingMs = chapterRemainingMs(ch, currentTimeMs, playbackSpeed)
                    val chapterLabel = buildString {
                        append(ch.title ?: "Current Chapter")
                        if (chapterRemainingMs != null && chapterRemainingMs > 0L) {
                            append(" • ")
                            append(formatTime(chapterRemainingMs))
                            append(" left")
                        }
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = chapterLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.Gray,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Status / error banner
                when (loadingStatus) {
                    is GlobalAudioManager.LoadingStatus.Loading,
                    is GlobalAudioManager.LoadingStatus.Buffering -> {
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = if (loadingStatus is GlobalAudioManager.LoadingStatus.Loading) "Loading..." else "Buffering...",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White.copy(alpha = 0.7f)
                            )
                        }
                    }

                    is GlobalAudioManager.LoadingStatus.Error -> {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = loadingStatus.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }

                    else -> Unit
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Interactive D-pad scrubbable progress bar + speed-adjusted time remaining
                InteractiveProgressBar(
                    currentTimeMs = currentTimeMs,
                    durationMs = durationMs,
                    playbackSpeed = playbackSpeed,
                    onSeek = onSeek
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Transport controls
                TransportControls(
                    isPlaying = isPlaying,
                    playbackSpeed = playbackSpeed,
                    skipBackwardSeconds = skipBackwardSeconds,
                    skipForwardSeconds = skipForwardSeconds,
                    playPauseFocusRequester = playPauseFocusRequester,
                    onPlayPause = onPlayPause,
                    onSkipBackward = onSkipBackward,
                    onSkipForward = onSkipForward,
                    onPreviousTrack = onPreviousTrack,
                    onNextTrack = onNextTrack,
                    onSpeedDecrease = onSpeedDecrease,
                    onSpeedIncrease = onSpeedIncrease
                )

                Spacer(modifier = Modifier.height(14.dp))

                // Secondary action pills (wraps cleanly on any TV resolution)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (activeChapters.isNotEmpty()) {
                        PlayerPillButton(
                            icon = Icons.AutoMirrored.Filled.List,
                            label = "Chapters (${activeChapters.size})",
                            isActive = false,
                            onClick = { showChapterMenu = true }
                        )
                    }

                    if (!item.isPodcast) {
                        PlayerPillButton(
                            icon = Icons.Default.Bookmark,
                            label = if (bookmarks.isEmpty()) "Bookmarks" else "Bookmarks (${bookmarks.size})",
                            isActive = bookmarks.isNotEmpty(),
                            onClick = { showBookmarksMenu = true }
                        )
                    }

                    if (queue.isNotEmpty()) {
                        PlayerPillButton(
                            icon = Icons.AutoMirrored.Filled.QueueMusic,
                            label = "Up Next (${queue.size})",
                            isActive = true,
                            onClick = { showQueueMenu = true }
                        )
                    }

                    val audioLabel = when {
                        audioOutputMode == AudioOutputMode.PASSTHROUGH -> "Passthrough"
                        speechBoostDb > 0 && skipSilenceEnabled -> "Audio • +${speechBoostDb}dB"
                        speechBoostDb > 0 -> "Boost +${speechBoostDb}dB"
                        skipSilenceEnabled -> "Skip Silence"
                        audioOutputMode == AudioOutputMode.FORCE_PCM -> "PCM Stereo"
                        else -> "Audio"
                    }
                    val audioActive = audioOutputMode != AudioOutputMode.AUTO ||
                        skipSilenceEnabled ||
                        speechBoostDb > 0
                    PlayerPillButton(
                        icon = Icons.Default.Tune,
                        label = audioLabel,
                        isActive = audioActive,
                        onClick = { showAudioMenu = true }
                    )

                    val sleepLabel = when (sleepTimerState) {
                        is GlobalAudioManager.SleepTimerState.Off -> "Sleep Timer"
                        is GlobalAudioManager.SleepTimerState.Countdown -> "Sleep ${formatTime(sleepTimerState.remainingSeconds * 1000L)}"
                        is GlobalAudioManager.SleepTimerState.EndOfChapter -> "Sleep • End of Ch."
                    }
                    PlayerPillButton(
                        icon = Icons.Default.Bedtime,
                        label = sleepLabel,
                        isActive = sleepTimerState !is GlobalAudioManager.SleepTimerState.Off,
                        onClick = { showSleepTimerMenu = true }
                    )

                    PlayerPillButton(
                        icon = Icons.Default.DarkMode,
                        label = "Screen Off",
                        isActive = false,
                        onClick = { isBlackedOut = true }
                    )
                }
            }
        }

        // Close button in top-right corner
        var closeFocused by remember { mutableStateOf(false) }
        Surface(
            onClick = onDismiss,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(24.dp)
                .size(44.dp)
                .onFocusChanged { closeFocused = it.isFocused },
            shape = CircleShape,
            color = if (closeFocused) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.15f),
            border = if (closeFocused) BorderStroke(2.5.dp, Color.White) else null
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = "Close",
                    tint = Color.White,
                    modifier = Modifier.size(24.dp)
                )
            }
        }

        // Chapter menu overlay
        AnimatedVisibility(
            visible = showChapterMenu,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 }
        ) {
            ChapterMenuOverlay(
                isOpen = showChapterMenu,
                chapters = activeChapters,
                currentTimeMs = currentTimeMs,
                playbackSpeed = playbackSpeed,
                onChapterClick = { chapter ->
                    chapter.start?.let { startTime ->
                        onSeek((startTime * 1000.0).toLong())
                    }
                    showChapterMenu = false
                },
                onDismiss = { showChapterMenu = false }
            )
        }

        // Bookmarks overlay
        AnimatedVisibility(
            visible = showBookmarksMenu,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            BookmarksOverlay(
                isOpen = showBookmarksMenu,
                bookmarks = bookmarks,
                currentTimeMs = currentTimeMs,
                onAddBookmark = onAddBookmark,
                onJumpToBookmark = { bookmark ->
                    onSeek((bookmark.time * 1000.0).toLong())
                    showBookmarksMenu = false
                },
                onDeleteBookmark = onDeleteBookmark,
                onDismiss = { showBookmarksMenu = false }
            )
        }

        // Up Next Queue overlay
        AnimatedVisibility(
            visible = showQueueMenu,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            QueueOverlay(
                isOpen = showQueueMenu,
                queue = queue,
                hostUrl = hostUrl,
                onPlayItem = { queued ->
                    showQueueMenu = false
                    onPlayQueuedItem(queued)
                },
                onRemoveItem = onRemoveFromQueue,
                onClearQueue = {
                    onClearQueue()
                    showQueueMenu = false
                },
                onDismiss = { showQueueMenu = false }
            )
        }

        // Soundbar & Audio Enhancement overlay
        AnimatedVisibility(
            visible = showAudioMenu,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            AudioEnhancementOverlay(
                isOpen = showAudioMenu,
                audioOutputMode = audioOutputMode,
                skipSilenceEnabled = skipSilenceEnabled,
                speechBoostDb = speechBoostDb,
                onAudioOutputModeChange = onAudioOutputModeChange,
                onSkipSilenceToggle = onSkipSilenceToggle,
                onSpeechBoostChange = onSpeechBoostChange,
                onDismiss = { showAudioMenu = false }
            )
        }

        // Sleep Timer overlay
        AnimatedVisibility(
            visible = showSleepTimerMenu,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            SleepTimerOverlay(
                isOpen = showSleepTimerMenu,
                currentState = sleepTimerState,
                hasChapters = activeChapters.isNotEmpty(),
                onSelectMinutes = { mins ->
                    onSetSleepTimerMinutes(mins)
                    showSleepTimerMenu = false
                },
                onSelectEndOfChapter = {
                    onSetSleepTimerEndOfChapter()
                    showSleepTimerMenu = false
                },
                onCancelTimer = {
                    onCancelSleepTimer()
                    showSleepTimerMenu = false
                },
                onDismiss = { showSleepTimerMenu = false }
            )
        }

        // Pure #000000 OLED Blackout Screen (zero pixels lit to prevent burn-in)
        AnimatedVisibility(
            visible = isBlackedOut,
            enter = fadeIn(tween(600)),
            exit = fadeOut(tween(250))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .focusRequester(blackoutFocusRequester)
                    .focusable()
            )
        }
    }
}

@Composable
private fun PlayerPillButton(
    icon: ImageVector,
    label: String,
    isActive: Boolean,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    OutlinedButton(
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = when {
                focused -> MaterialTheme.colorScheme.primary
                isActive -> MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
                else -> Color.Transparent
            },
            contentColor = Color.White
        ),
        border = BorderStroke(
            width = if (focused) 2.5.dp else 1.dp,
            color = when {
                focused -> Color.White
                isActive -> MaterialTheme.colorScheme.primary
                else -> Color.White.copy(alpha = 0.45f)
            }
        ),
        modifier = Modifier
            .height(38.dp)
            .onFocusChanged { focused = it.isFocused }
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(17.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun InteractiveProgressBar(
    currentTimeMs: Long,
    durationMs: Long,
    playbackSpeed: Float,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    var isFocused by remember { mutableStateOf(false) }
    val progress = if (durationMs > 0L) {
        (currentTimeMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    val seekStepMs = remember(durationMs) {
        if (durationMs in 1L..300_000L) (durationMs / 20L).coerceAtLeast(5_000L) else 30_000L
    }

    val adjustedRemainingMs = if (durationMs > currentTimeMs) {
        ((durationMs - currentTimeMs) / playbackSpeed.coerceAtLeast(0.5f)).toLong()
    } else {
        0L
    }

    Column(
        modifier = modifier.fillMaxWidth(0.72f),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .then(
                    if (isFocused) {
                        Modifier
                            .border(2.dp, Color.White, RoundedCornerShape(8.dp))
                            .background(Color.White.copy(alpha = 0.08f))
                    } else {
                        Modifier
                    }
                )
                .padding(horizontal = 8.dp, vertical = 10.dp)
                .onFocusChanged { isFocused = it.isFocused }
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown && durationMs > 0L) {
                        when (event.key) {
                            Key.DirectionLeft -> {
                                onSeek((currentTimeMs - seekStepMs).coerceAtLeast(0L))
                                true
                            }

                            Key.DirectionRight -> {
                                onSeek((currentTimeMs + seekStepMs).coerceAtMost(durationMs))
                                true
                            }

                            else -> false
                        }
                    } else {
                        false
                    }
                }
                .focusable()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (isFocused) 10.dp else 8.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(Color.White.copy(alpha = 0.25f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(progress)
                        .clip(RoundedCornerShape(5.dp))
                        .background(if (isFocused) Color.White else MaterialTheme.colorScheme.primary)
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = formatTime(currentTimeMs),
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.75f)
            )

            Text(
                text = when {
                    isFocused -> "◀ / ▶ Seek ±${seekStepMs / 1000}s"
                    durationMs > 0L -> buildString {
                        append("-")
                        append(formatTime(adjustedRemainingMs))
                        append(" left")
                        if (kotlin.math.abs(playbackSpeed - 1.0f) > 0.05f) {
                            append(String.format(Locale.US, " (%.1f×)", playbackSpeed))
                        }
                    }
                    else -> ""
                },
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = if (isFocused) 0.9f else 0.65f)
            )

            Text(
                text = formatTime(durationMs),
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.75f)
            )
        }
    }
}

@Composable
private fun TransportControls(
    isPlaying: Boolean,
    playbackSpeed: Float,
    skipBackwardSeconds: Int,
    skipForwardSeconds: Int,
    playPauseFocusRequester: FocusRequester,
    onPlayPause: () -> Unit,
    onSkipBackward: () -> Unit,
    onSkipForward: () -> Unit,
    onPreviousTrack: () -> Unit,
    onNextTrack: () -> Unit,
    onSpeedDecrease: () -> Unit,
    onSpeedIncrease: () -> Unit
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TransportButton(
            onClick = onPreviousTrack,
            icon = Icons.Default.SkipPrevious,
            contentDescription = "Previous Chapter"
        )

        val backIcon = when (skipBackwardSeconds) {
            5 -> Icons.Default.Replay5
            10 -> Icons.Default.Replay10
            30 -> Icons.Default.Replay30
            else -> null
        }
        TransportButton(
            onClick = onSkipBackward,
            icon = backIcon,
            text = if (backIcon == null) "-${skipBackwardSeconds}" else null,
            contentDescription = "Skip Back $skipBackwardSeconds seconds"
        )

        var playPauseFocused by remember { mutableStateOf(false) }
        Surface(
            onClick = onPlayPause,
            modifier = Modifier
                .size(58.dp)
                .focusRequester(playPauseFocusRequester)
                .onFocusChanged { playPauseFocused = it.isFocused },
            shape = CircleShape,
            color = if (playPauseFocused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primary.copy(alpha = 0.8f),
            border = if (playPauseFocused) BorderStroke(3.dp, Color.White) else null
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxSize()
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = if (isPlaying) "Pause" else "Play",
                    modifier = Modifier.size(30.dp),
                    tint = Color.White
                )
            }
        }

        val forwardIcon = when (skipForwardSeconds) {
            5 -> Icons.Default.Forward5
            10 -> Icons.Default.Forward10
            30 -> Icons.Default.Forward30
            else -> null
        }
        TransportButton(
            onClick = onSkipForward,
            icon = forwardIcon,
            text = if (forwardIcon == null) "+${skipForwardSeconds}" else null,
            contentDescription = "Skip Forward $skipForwardSeconds seconds"
        )

        TransportButton(
            onClick = onNextTrack,
            icon = Icons.Default.SkipNext,
            contentDescription = "Next Chapter"
        )

        Spacer(modifier = Modifier.width(16.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            TransportButton(
                onClick = onSpeedDecrease,
                text = "−",
                contentDescription = "Decrease Speed"
            )

            Text(
                text = String.format(Locale.US, "%.1fx", playbackSpeed),
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White,
                modifier = Modifier.width(48.dp),
                textAlign = TextAlign.Center
            )

            TransportButton(
                onClick = onSpeedIncrease,
                text = "+",
                contentDescription = "Increase Speed"
            )
        }
    }
}

@Composable
private fun TransportButton(
    onClick: () -> Unit,
    icon: ImageVector? = null,
    text: String? = null,
    contentDescription: String,
    modifier: Modifier = Modifier
) {
    var isFocused by remember { mutableStateOf(false) }

    Surface(
        onClick = onClick,
        modifier = modifier
            .size(44.dp)
            .onFocusChanged { isFocused = it.isFocused },
        shape = CircleShape,
        color = if (isFocused) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.2f),
        border = if (isFocused) BorderStroke(2.5.dp, Color.White) else null
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.fillMaxSize()
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = contentDescription,
                    modifier = Modifier.size(22.dp),
                    tint = Color.White
                )
            } else if (text != null) {
                Text(
                    text = text,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
        }
    }
}

@Composable
private fun BookmarksOverlay(
    isOpen: Boolean,
    bookmarks: List<AudioBookmark>,
    currentTimeMs: Long,
    onAddBookmark: () -> Unit,
    onJumpToBookmark: (AudioBookmark) -> Unit,
    onDeleteBookmark: (AudioBookmark) -> Unit,
    onDismiss: () -> Unit
) {
    val addFocusRequester = remember { FocusRequester() }

    PlayerOverlay(isOpen = isOpen, initialFocusRequester = addFocusRequester) {
        Card(
            modifier = Modifier.width(620.dp).heightIn(max = 560.dp),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1A1A1A))
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OverlayHeader(
                    icon = Icons.Default.Bookmark,
                    title = "Bookmarks",
                    onDismiss = onDismiss
                )

                HorizontalDivider(color = Color.White.copy(alpha = 0.2f))

                var addFocused by remember { mutableStateOf(false) }
                Button(
                    onClick = onAddBookmark,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .focusRequester(addFocusRequester)
                        .onFocusChanged { addFocused = it.isFocused },
                    border = if (addFocused) BorderStroke(2.5.dp, Color.White) else null
                ) {
                    Icon(Icons.Default.BookmarkAdd, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Save Bookmark at ${formatTime(currentTimeMs)}")
                }

                if (bookmarks.isEmpty()) {
                    Text(
                        text = "No bookmarks yet for this audiobook. Saved bookmarks sync with your Audiobookshelf server.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.65f),
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f, fill = false)
                    ) {
                        itemsIndexed(bookmarks, key = { idx, b -> "${b.libraryItemId}_${b.time}_$idx" }) { _, bookmark ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                var jumpFocused by remember { mutableStateOf(false) }
                                Surface(
                                    onClick = { onJumpToBookmark(bookmark) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .onFocusChanged { jumpFocused = it.isFocused },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (jumpFocused) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.08f),
                                    border = if (jumpFocused) BorderStroke(2.dp, Color.White) else null
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = bookmark.title.ifBlank { "Bookmark" },
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Text(
                                            text = formatTimeSeconds(bookmark.time),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = if (jumpFocused) Color.White else MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }

                                var delFocused by remember { mutableStateOf(false) }
                                Surface(
                                    onClick = { onDeleteBookmark(bookmark) },
                                    modifier = Modifier
                                        .size(44.dp)
                                        .onFocusChanged { delFocused = it.isFocused },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (delFocused) MaterialTheme.colorScheme.error else Color.White.copy(alpha = 0.08f),
                                    border = if (delFocused) BorderStroke(2.dp, Color.White) else null
                                ) {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                        Icon(Icons.Default.Delete, contentDescription = "Delete bookmark", tint = Color.White, modifier = Modifier.size(20.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QueueOverlay(
    isOpen: Boolean,
    queue: List<LibraryItem>,
    hostUrl: String,
    onPlayItem: (LibraryItem) -> Unit,
    onRemoveItem: (String) -> Unit,
    onClearQueue: () -> Unit,
    onDismiss: () -> Unit
) {
    val firstFocusRequester = remember { FocusRequester() }

    PlayerOverlay(isOpen = isOpen, initialFocusRequester = firstFocusRequester) {
        Card(
            modifier = Modifier.width(620.dp).heightIn(max = 560.dp),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1A1A1A))
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OverlayHeader(
                    icon = Icons.AutoMirrored.Filled.QueueMusic,
                    title = "Up Next Queue (${queue.size})",
                    closeFocusRequester = if (queue.isEmpty()) firstFocusRequester else null,
                    onDismiss = onDismiss
                )

                HorizontalDivider(color = Color.White.copy(alpha = 0.2f))

                if (queue.isEmpty()) {
                    Text(
                        text = "Your Up Next queue is empty. Open any audiobook and select Queue to line it up.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.65f)
                    )
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f, fill = false)
                    ) {
                        itemsIndexed(queue, key = { idx, item -> "${item.id}_$idx" }) { index, queuedItem ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                var focused by remember { mutableStateOf(false) }
                                val cover = queuedItem.media?.coverPath?.let { "$hostUrl/api/items/${queuedItem.id}/cover" }
                                Surface(
                                    onClick = { onPlayItem(queuedItem) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .then(if (index == 0) Modifier.focusRequester(firstFocusRequester) else Modifier)
                                        .onFocusChanged { focused = it.isFocused },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (focused) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.08f),
                                    border = if (focused) BorderStroke(2.dp, Color.White) else null
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (cover != null) {
                                            Image(
                                                painter = rememberAsyncImagePainter(cover),
                                                contentDescription = null,
                                                modifier = Modifier.size(44.dp).clip(RoundedCornerShape(6.dp)),
                                                contentScale = ContentScale.Crop
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = queuedItem.media?.metadata?.title ?: "Unknown",
                                                style = MaterialTheme.typography.bodyLarge,
                                                color = Color.White,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            queuedItem.media?.metadata?.getAuthorDisplayName()?.let { auth ->
                                                Text(
                                                    text = auth,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = Color.White.copy(alpha = 0.7f),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }

                                var removeFocused by remember { mutableStateOf(false) }
                                Surface(
                                    onClick = { onRemoveItem(queuedItem.id) },
                                    modifier = Modifier
                                        .size(44.dp)
                                        .onFocusChanged { removeFocused = it.isFocused },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (removeFocused) MaterialTheme.colorScheme.error else Color.White.copy(alpha = 0.08f),
                                    border = if (removeFocused) BorderStroke(2.dp, Color.White) else null
                                ) {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                        Icon(Icons.Default.Close, contentDescription = "Remove", tint = Color.White, modifier = Modifier.size(20.dp))
                                    }
                                }
                            }
                        }
                    }

                    var clearFocused by remember { mutableStateOf(false) }
                    OutlinedButton(
                        onClick = onClearQueue,
                        modifier = Modifier
                            .align(Alignment.End)
                            .onFocusChanged { clearFocused = it.isFocused },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                        border = BorderStroke(if (clearFocused) 2.dp else 1.dp, if (clearFocused) Color.White else Color.White.copy(alpha = 0.4f))
                    ) {
                        Text("Clear Queue")
                    }
                }
            }
        }
    }
}

@Composable
private fun AudioEnhancementOverlay(
    isOpen: Boolean,
    audioOutputMode: AudioOutputMode,
    skipSilenceEnabled: Boolean,
    speechBoostDb: Int,
    onAudioOutputModeChange: (AudioOutputMode) -> Unit,
    onSkipSilenceToggle: (Boolean) -> Unit,
    onSpeechBoostChange: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val firstFocusRequester = remember { FocusRequester() }
    val isPassthrough = audioOutputMode == AudioOutputMode.PASSTHROUGH

    PlayerOverlay(isOpen = isOpen, initialFocusRequester = firstFocusRequester) {
        Card(
            modifier = Modifier.width(560.dp),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1A1A1A))
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OverlayHeader(
                    icon = Icons.Default.Tune,
                    title = "Soundbar & Audio",
                    onDismiss = onDismiss
                )

                HorizontalDivider(color = Color.White.copy(alpha = 0.2f))

                Text(
                    text = "Soundbar / HDMI Output Mode",
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White.copy(alpha = 0.75f)
                )

                AudioOutputMode.entries.forEachIndexed { idx, mode ->
                    var focused by remember { mutableStateOf(false) }
                    val selected = mode == audioOutputMode
                    Surface(
                        onClick = { onAudioOutputModeChange(mode) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (idx == 0) Modifier.focusRequester(firstFocusRequester) else Modifier)
                            .onFocusChanged { focused = it.isFocused },
                        shape = RoundedCornerShape(10.dp),
                        color = when {
                            focused -> MaterialTheme.colorScheme.primary
                            selected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
                            else -> Color.White.copy(alpha = 0.07f)
                        },
                        border = if (focused) BorderStroke(2.dp, Color.White) else null
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(mode.displayName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = Color.White)
                                Text(mode.subtitle, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.72f))
                            }
                            if (selected) {
                                Icon(Icons.Default.Check, contentDescription = "Selected", tint = Color.White, modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))
                HorizontalDivider(color = Color.White.copy(alpha = 0.15f))

                if (isPassthrough) {
                    Text(
                        text = "Silence Skipping & Speech Boost are automatically bypassed in Passthrough / Direct mode so your soundbar receives the untouched stream.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFFFD54F)
                    )
                }

                // Skip Silence toggle
                var skipFocused by remember { mutableStateOf(false) }
                Surface(
                    onClick = { if (!isPassthrough) onSkipSilenceToggle(!skipSilenceEnabled) },
                    enabled = !isPassthrough,
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { skipFocused = it.isFocused },
                    shape = RoundedCornerShape(10.dp),
                    color = when {
                        skipFocused -> MaterialTheme.colorScheme.primary
                        skipSilenceEnabled && !isPassthrough -> MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
                        else -> Color.White.copy(alpha = if (isPassthrough) 0.03f else 0.07f)
                    },
                    border = if (skipFocused) BorderStroke(2.dp, Color.White) else null
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Skip Silence", style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = if (isPassthrough) 0.45f else 1f))
                            Text("Shorten long pauses in narration", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = if (isPassthrough) 0.35f else 0.7f))
                        }
                        Text(
                            text = when {
                                isPassthrough -> "Bypassed"
                                skipSilenceEnabled -> "ON"
                                else -> "OFF"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = if (skipSilenceEnabled && !isPassthrough) Color(0xFF2ECC71) else Color.White.copy(alpha = 0.7f)
                        )
                    }
                }

                // Speech Volume Boost presets
                Text(
                    text = "Speech Volume Boost",
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White.copy(alpha = if (isPassthrough) 0.4f else 0.75f)
                )

                val boostOptions = listOf(0, 3, 6, 9)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    boostOptions.forEach { db ->
                        var focused by remember { mutableStateOf(false) }
                        val selected = !isPassthrough && speechBoostDb == db
                        Surface(
                            onClick = { if (!isPassthrough) onSpeechBoostChange(db) },
                            enabled = !isPassthrough,
                            modifier = Modifier
                                .weight(1f)
                                .onFocusChanged { focused = it.isFocused },
                            shape = RoundedCornerShape(10.dp),
                            color = when {
                                focused -> MaterialTheme.colorScheme.primary
                                selected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                                else -> Color.White.copy(alpha = if (isPassthrough) 0.03f else 0.08f)
                            },
                            border = if (focused) BorderStroke(2.dp, Color.White) else null
                        ) {
                            Box(
                                modifier = Modifier.padding(vertical = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (db == 0) "Off" else "+${db} dB",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Color.White.copy(alpha = if (isPassthrough) 0.4f else 1f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Full-screen scrim behind a player menu. Keeps D-pad focus inside the menu while it is open, and
 * takes it back if the focused row disappears (e.g. a deleted bookmark).
 *
 * The trap must open as soon as the menu starts closing: a trap that still holds focus during the
 * exit animation rejects the player's own focus request, and focus is then lost with the menu.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun PlayerOverlay(
    isOpen: Boolean,
    initialFocusRequester: FocusRequester,
    content: @Composable BoxScope.() -> Unit
) {
    var hasFocus by remember { mutableStateOf(false) }

    LaunchedEffect(isOpen, hasFocus) {
        if (isOpen && !hasFocus) {
            delay(100)
            try {
                initialFocusRequester.requestFocus()
            } catch (_: IllegalStateException) {
                // Focus target not attached yet
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.78f))
            .onFocusChanged { hasFocus = it.hasFocus }
            .focusProperties {
                exit = { if (isOpen) FocusRequester.Cancel else FocusRequester.Default }
            }
            .focusGroup(),
        contentAlignment = Alignment.Center,
        content = content
    )
}

@Composable
private fun OverlayHeader(
    icon: ImageVector,
    title: String,
    closeFocusRequester: FocusRequester? = null,
    onDismiss: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(icon, contentDescription = null, tint = Color.White)
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                color = Color.White
            )
        }

        var closeFocused by remember { mutableStateOf(false) }
        Surface(
            onClick = onDismiss,
            modifier = Modifier
                .size(36.dp)
                .then(closeFocusRequester?.let { Modifier.focusRequester(it) } ?: Modifier)
                .onFocusChanged { closeFocused = it.isFocused },
            shape = CircleShape,
            color = if (closeFocused) MaterialTheme.colorScheme.primary else Color.Transparent,
            border = if (closeFocused) BorderStroke(2.dp, Color.White) else null
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White)
            }
        }
    }
}

@Composable
private fun SleepTimerOverlay(
    isOpen: Boolean,
    currentState: GlobalAudioManager.SleepTimerState,
    hasChapters: Boolean,
    onSelectMinutes: (Int) -> Unit,
    onSelectEndOfChapter: () -> Unit,
    onCancelTimer: () -> Unit,
    onDismiss: () -> Unit
) {
    val firstFocusRequester = remember { FocusRequester() }
    val minuteOptions = listOf(15, 30, 45, 60)

    PlayerOverlay(isOpen = isOpen, initialFocusRequester = firstFocusRequester) {
        Card(
            modifier = Modifier.width(440.dp),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1A1A1A))
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OverlayHeader(
                    icon = Icons.Default.Bedtime,
                    title = "Sleep Timer",
                    onDismiss = onDismiss
                )

                HorizontalDivider(color = Color.White.copy(alpha = 0.2f))
                Spacer(modifier = Modifier.height(4.dp))

                SleepTimerOptionRow(
                    label = "Off",
                    isSelected = currentState is GlobalAudioManager.SleepTimerState.Off,
                    focusRequester = firstFocusRequester,
                    onClick = onCancelTimer
                )

                minuteOptions.forEach { mins ->
                    SleepTimerOptionRow(
                        label = "$mins minutes",
                        isSelected = false,
                        focusRequester = null,
                        onClick = { onSelectMinutes(mins) }
                    )
                }

                if (hasChapters) {
                    SleepTimerOptionRow(
                        label = "End of current chapter",
                        isSelected = currentState is GlobalAudioManager.SleepTimerState.EndOfChapter,
                        focusRequester = null,
                        onClick = onSelectEndOfChapter
                    )
                }
            }
        }
    }
}

@Composable
private fun SleepTimerOptionRow(
    label: String,
    isSelected: Boolean,
    focusRequester: FocusRequester?,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    Surface(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .then(focusRequester?.let { Modifier.focusRequester(it) } ?: Modifier)
            .onFocusChanged { focused = it.isFocused },
        shape = RoundedCornerShape(10.dp),
        color = when {
            focused -> MaterialTheme.colorScheme.primary
            isSelected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)
            else -> Color.White.copy(alpha = 0.07f)
        },
        border = if (focused) BorderStroke(2.dp, Color.White) else null
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = Color.White
            )
            if (isSelected) {
                Icon(Icons.Default.Check, contentDescription = "Active", tint = Color.White)
            }
        }
    }
}

@Composable
private fun ChapterMenuOverlay(
    isOpen: Boolean,
    chapters: List<Chapter>,
    currentTimeMs: Long,
    playbackSpeed: Float,
    onChapterClick: (Chapter) -> Unit,
    onDismiss: () -> Unit
) {
    val currentTimeSeconds = currentTimeMs / 1000.0
    // Open on the chapter that is playing, with a little context above it
    val initialIndex = remember {
        chapters.indexOfLast { (it.start ?: 0.0) <= currentTimeSeconds }.coerceAtLeast(0)
    }
    val initialFocusRequester = remember { FocusRequester() }
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = (initialIndex - 2).coerceAtLeast(0)
    )

    PlayerOverlay(isOpen = isOpen, initialFocusRequester = initialFocusRequester) {
        Card(
            modifier = Modifier
                .padding(vertical = 24.dp)
                .width(620.dp)
                .heightIn(max = 580.dp),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1A1A1A))
        ) {
            Column(modifier = Modifier.padding(24.dp)) {
                OverlayHeader(
                    icon = Icons.AutoMirrored.Filled.List,
                    title = "Chapters",
                    onDismiss = onDismiss
                )

                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = Color.White.copy(alpha = 0.2f))
                Spacer(modifier = Modifier.height(12.dp))

                LazyColumn(
                    state = listState,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    itemsIndexed(chapters) { index, chapter ->
                        val chapterStart = chapter.start ?: 0.0
                        val chapterEnd = chapter.end ?: Double.MAX_VALUE
                        val isCurrentChapter = currentTimeSeconds >= chapterStart && currentTimeSeconds < chapterEnd

                        ChapterMenuItem(
                            chapter = chapter,
                            index = index + 1,
                            isCurrentChapter = isCurrentChapter,
                            remainingMs = if (isCurrentChapter) {
                                chapterRemainingMs(chapter, currentTimeMs, playbackSpeed)
                            } else {
                                null
                            },
                            focusRequester = if (index == initialIndex) initialFocusRequester else null,
                            onClick = { onChapterClick(chapter) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChapterMenuItem(
    chapter: Chapter,
    index: Int,
    isCurrentChapter: Boolean,
    remainingMs: Long?,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }

    // Only the focused row is filled. The playing chapter is marked by an icon and colored text, so
    // the two can't be mistaken for each other.
    val accentColor = when {
        isFocused -> MaterialTheme.colorScheme.onPrimary
        isCurrentChapter -> MaterialTheme.colorScheme.primary
        else -> Color.White
    }
    val secondaryColor = if (isFocused || isCurrentChapter) accentColor else Color.LightGray

    Surface(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .then(focusRequester?.let { Modifier.focusRequester(it) } ?: Modifier)
            .onFocusChanged { isFocused = it.isFocused },
        shape = RoundedCornerShape(8.dp),
        color = if (isFocused) MaterialTheme.colorScheme.primary else Color.Transparent,
        border = if (isFocused) BorderStroke(2.dp, Color.White) else null
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Box(modifier = Modifier.width(32.dp)) {
                    if (isCurrentChapter) {
                        Icon(
                            imageVector = Icons.Default.GraphicEq,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(22.dp)
                        )
                    } else {
                        Text(
                            text = "$index",
                            style = MaterialTheme.typography.bodyMedium,
                            color = secondaryColor
                        )
                    }
                }

                Column {
                    Text(
                        text = chapter.title ?: "Chapter $index",
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontWeight = if (isCurrentChapter) FontWeight.Bold else FontWeight.Normal
                        ),
                        color = accentColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    if (isCurrentChapter) {
                        Text(
                            text = if (remainingMs != null && remainingMs > 0L) {
                                "Now Playing • ${formatTime(remainingMs)} left"
                            } else {
                                "Now Playing"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = accentColor
                        )
                    }
                }
            }

            // Chapter length, as on the book details page
            chapter.end?.let { end ->
                Text(
                    text = formatTimeSeconds(end - (chapter.start ?: 0.0)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = secondaryColor
                )
            }
        }
    }
}

private fun formatTime(milliseconds: Long): String {
    val totalSeconds = (milliseconds / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%d:%02d", minutes, seconds)
    }
}

private fun formatTimeSeconds(seconds: Double): String {
    val totalSeconds = seconds.toLong().coerceAtLeast(0L)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val secs = totalSeconds % 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, secs)
    } else {
        String.format(Locale.US, "%d:%02d", minutes, secs)
    }
}

/** Listening time left in [chapter] at the current speed, or null if the chapter has no end time. */
private fun chapterRemainingMs(chapter: Chapter, currentTimeMs: Long, playbackSpeed: Float): Long? =
    chapter.end?.let { endSec ->
        val rawMs = ((endSec * 1000.0).toLong() - currentTimeMs).coerceAtLeast(0L)
        (rawMs / playbackSpeed.coerceAtLeast(0.5f)).toLong()
    }

private fun findCurrentChapter(chapters: List<Chapter>?, currentTimeMs: Long): Chapter? {
    if (chapters.isNullOrEmpty()) return null
    val currentTimeSeconds = currentTimeMs / 1000.0
    return chapters.find { chapter ->
        val start = chapter.start ?: 0.0
        val end = chapter.end ?: Double.MAX_VALUE
        currentTimeSeconds >= start && currentTimeSeconds < end
    }
}
