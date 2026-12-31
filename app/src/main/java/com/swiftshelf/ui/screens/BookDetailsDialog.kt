package com.swiftshelf.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.rememberAsyncImagePainter
import com.swiftshelf.data.model.Chapter
import com.swiftshelf.data.model.LibraryItem
import com.swiftshelf.data.model.PodcastEpisode
import com.swiftshelf.data.model.UserMediaProgress
import com.swiftshelf.data.model.progressFraction
import kotlinx.coroutines.delay
import java.util.Locale

@Composable
fun BookDetailsDialog(
    item: LibraryItem,
    hostUrl: String,
    episodeProgressMap: Map<String, UserMediaProgress> = emptyMap(),
    onDismiss: () -> Unit,
    onPlayClick: (() -> Unit)? = null,
    onPlayFromChapter: ((Double) -> Unit)? = null,
    onPlayEpisode: ((PodcastEpisode) -> Unit)? = null,
    onReadClick: (() -> Unit)? = null,
    onAddToQueue: (() -> Unit)? = null,
    onToggleFinished: (() -> Unit)? = null,
    onSeriesClick: ((String) -> Unit)? = null,
    onAuthorClick: ((authorId: String?, authorName: String?) -> Unit)? = null
) {
    val primaryActionFocusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        delay(100)
        try {
            primaryActionFocusRequester.requestFocus()
        } catch (_: IllegalStateException) {
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val coverUrl = item.media?.coverPath?.let { "$hostUrl/api/items/${item.id}/cover" }

            if (coverUrl != null) {
                Image(
                    painter = rememberAsyncImagePainter(coverUrl),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize().blur(50.dp),
                    contentScale = ContentScale.Crop,
                    alpha = 0.3f
                )
            }

            Card(
                modifier = Modifier.fillMaxWidth(0.82f).fillMaxHeight(0.86f),
                shape = RoundedCornerShape(24.dp),
                elevation = CardDefaults.cardElevation(defaultElevation = 16.dp)
            ) {
                Row(modifier = Modifier.padding(34.dp).fillMaxSize()) {
                    // Cover art
                    Box(
                        modifier = Modifier
                            .size(210.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center
                    ) {
                        if (coverUrl != null) {
                            Image(
                                painter = rememberAsyncImagePainter(coverUrl),
                                contentDescription = item.media?.metadata?.title,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Fit
                            )
                        }

                        if (item.isFinished) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(8.dp)
                                    .size(30.dp)
                                    .background(Color(0xFF2ECC71), CircleShape)
                                    .border(2.dp, Color.White, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.Check, contentDescription = "Finished", tint = Color.White, modifier = Modifier.size(18.dp))
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(30.dp))

                    Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        val chapters = item.media?.chapters.orEmpty()
                        val episodes = remember(item.media?.episodes) {
                            item.media?.episodes?.sortedByDescending { it.publishedAt ?: 0L }.orEmpty()
                        }

                        val listState = rememberLazyListState()
                        val hasChapterTable = !(item.isPodcast && episodes.isNotEmpty()) &&
                            chapters.isNotEmpty() && onPlayFromChapter != null
                        // Keep the column labels in view once the in-list header (item 1) scrolls away
                        val pinTableHeader by remember {
                            derivedStateOf { listState.firstVisibleItemIndex > 1 }
                        }
                        if (hasChapterTable && pinTableHeader) {
                            ChapterTableHeader(horizontalPadding = 12.dp, titleInset = 44.dp)
                            HorizontalDivider(color = Color.White.copy(alpha = 0.2f))
                        }

                        LazyColumn(
                            state = listState,
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            item(key = "metadata_header") {
                                Column {
                                    Text(
                                        text = item.media?.metadata?.title ?: "Unknown",
                                        style = MaterialTheme.typography.headlineLarge,
                                        fontWeight = FontWeight.Bold
                                    )

                                    Spacer(modifier = Modifier.height(10.dp))

                                    // Clickable Series & Author pills
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        item.media?.metadata?.series?.firstOrNull()?.let { series ->
                                            val seriesLabel = buildString {
                                                append(series.name ?: "")
                                                series.sequence?.let { append(" #$it") }
                                            }
                                            if (seriesLabel.isNotBlank()) {
                                                ClickableMetaPill(
                                                    label = seriesLabel,
                                                    accent = true,
                                                    enabled = !series.id.isNullOrBlank() && onSeriesClick != null,
                                                    onClick = { series.id?.let { onSeriesClick?.invoke(it) } }
                                                )
                                            }
                                        }

                                        val firstAuthorObj = item.media?.metadata?.authors?.firstOrNull()
                                        val authorDisplay = item.media?.metadata?.getAuthorDisplayName()
                                        if (!authorDisplay.isNullOrBlank()) {
                                            ClickableMetaPill(
                                                label = "by $authorDisplay",
                                                accent = false,
                                                enabled = onAuthorClick != null,
                                                onClick = { onAuthorClick?.invoke(firstAuthorObj?.id, authorDisplay) }
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(12.dp))

                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        if (item.isPodcast) {
                                            Text(
                                                text = "${episodes.size} ${if (episodes.size == 1) "episode" else "episodes"}",
                                                style = MaterialTheme.typography.bodyLarge
                                            )
                                        } else {
                                            item.media?.duration?.takeIf { it > 0.0 }?.let { duration ->
                                                val hours = (duration / 3600).toInt()
                                                val minutes = ((duration % 3600) / 60).toInt()
                                                Text(text = "Duration: ${hours}h ${minutes}m", style = MaterialTheme.typography.bodyLarge)
                                            }
                                        }

                                        val fraction = item.userMediaProgress?.progressFraction() ?: 0.0
                                        if (item.isFinished) {
                                            Surface(
                                                shape = RoundedCornerShape(12.dp),
                                                color = Color(0xFF2ECC71).copy(alpha = 0.2f),
                                                border = BorderStroke(1.dp, Color(0xFF2ECC71))
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Icon(Icons.Default.Check, null, tint = Color(0xFF2ECC71), modifier = Modifier.size(14.dp))
                                                    Text("Finished", style = MaterialTheme.typography.labelMedium, color = Color(0xFF2ECC71))
                                                }
                                            }
                                        } else if (fraction > 0.0) {
                                            Text(
                                                text = "${(fraction * 100).toInt()}% listened",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }

                                    item.media?.metadata?.narrators?.takeIf { it.isNotEmpty() }?.let { narrators ->
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = "Narrated by: ${narrators.joinToString(", ")}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }

                                    item.media?.metadata?.description?.takeIf { it.isNotBlank() }?.let { description ->
                                        Spacer(modifier = Modifier.height(14.dp))
                                        Text(
                                            text = description,
                                            style = MaterialTheme.typography.bodyMedium,
                                            maxLines = 5,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    if (item.isPodcast && episodes.isNotEmpty()) {
                                        Spacer(modifier = Modifier.height(18.dp))
                                        Text(
                                            text = "Episodes (${episodes.size})",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(bottom = 6.dp)
                                        )
                                    } else if (chapters.isNotEmpty() && onPlayFromChapter != null) {
                                        Spacer(modifier = Modifier.height(18.dp))
                                        Text(
                                            text = "Chapters (${chapters.size})",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(bottom = 6.dp)
                                        )
                                    }
                                }
                            }

                            if (item.isPodcast && episodes.isNotEmpty() && onPlayEpisode != null) {
                                itemsIndexed(episodes, key = { idx, ep -> "${ep.id}_$idx" }) { index, ep ->
                                    EpisodeRow(
                                        episode = ep,
                                        progress = episodeProgressMap[ep.id],
                                        focusRequester = if (index == 0) primaryActionFocusRequester else null,
                                        onClick = { onPlayEpisode(ep) }
                                    )
                                }
                            } else if (chapters.isNotEmpty() && onPlayFromChapter != null) {
                                item(key = "chapter_table_header") {
                                    ChapterTableHeader(horizontalPadding = 12.dp, titleInset = 44.dp)
                                }
                                itemsIndexed(chapters) { index, chapter ->
                                    ChapterRow(
                                        index = index + 1,
                                        chapter = chapter,
                                        onClick = { chapter.start?.let { onPlayFromChapter(it) } }
                                    )
                                }
                            }
                        }

                        if (!item.isPodcast) {
                            Spacer(modifier = Modifier.height(18.dp))

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                if (onPlayClick != null) {
                                    var playFocused by remember { mutableStateOf(false) }
                                    Button(
                                        onClick = onPlayClick,
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(52.dp)
                                            .focusRequester(primaryActionFocusRequester)
                                            .onFocusChanged { playFocused = it.isFocused },
                                        border = if (playFocused) BorderStroke(3.dp, Color.White) else null
                                    ) {
                                        Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(26.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Play", style = MaterialTheme.typography.titleMedium)
                                    }
                                }

                                if (onReadClick != null) {
                                    var readFocused by remember { mutableStateOf(false) }
                                    val readMod = Modifier
                                        .weight(1f)
                                        .height(52.dp)
                                        .then(if (onPlayClick == null) Modifier.focusRequester(primaryActionFocusRequester) else Modifier)
                                        .onFocusChanged { readFocused = it.isFocused }

                                    if (onPlayClick == null) {
                                        Button(
                                            onClick = onReadClick,
                                            modifier = readMod,
                                            border = if (readFocused) BorderStroke(3.dp, Color.White) else null
                                        ) {
                                            Icon(Icons.Default.Book, null, modifier = Modifier.size(24.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Read", style = MaterialTheme.typography.titleMedium)
                                        }
                                    } else {
                                        OutlinedButton(
                                            onClick = onReadClick,
                                            modifier = readMod,
                                            border = BorderStroke(if (readFocused) 3.dp else 1.dp, if (readFocused) Color.White else MaterialTheme.colorScheme.outline)
                                        ) {
                                            Icon(Icons.Default.Book, null, modifier = Modifier.size(22.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Read", style = MaterialTheme.typography.titleSmall)
                                        }
                                    }
                                }

                                if (onAddToQueue != null && item.hasAudio) {
                                    var queueFocused by remember { mutableStateOf(false) }
                                    OutlinedButton(
                                        onClick = onAddToQueue,
                                        modifier = Modifier.height(52.dp).onFocusChanged { queueFocused = it.isFocused },
                                        border = BorderStroke(if (queueFocused) 3.dp else 1.dp, if (queueFocused) Color.White else MaterialTheme.colorScheme.outline)
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.PlaylistAdd, null, modifier = Modifier.size(22.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Queue", style = MaterialTheme.typography.titleSmall)
                                    }
                                }

                                if (onToggleFinished != null) {
                                    var finishFocused by remember { mutableStateOf(false) }
                                    OutlinedButton(
                                        onClick = onToggleFinished,
                                        modifier = Modifier.height(52.dp).onFocusChanged { finishFocused = it.isFocused },
                                        border = BorderStroke(
                                            if (finishFocused) 3.dp else 1.dp,
                                            when {
                                                finishFocused -> Color.White
                                                item.isFinished -> Color(0xFF2ECC71)
                                                else -> MaterialTheme.colorScheme.outline
                                            }
                                        )
                                    ) {
                                        Icon(
                                            imageVector = if (item.isFinished) Icons.Default.RestartAlt else Icons.Default.CheckCircle,
                                            contentDescription = null,
                                            tint = if (item.isFinished) Color(0xFF2ECC71) else MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.size(22.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(if (item.isFinished) "Reset" else "Finish", style = MaterialTheme.typography.titleSmall)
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
private fun ClickableMetaPill(
    label: String,
    accent: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.onFocusChanged { focused = it.isFocused },
        shape = RoundedCornerShape(12.dp),
        color = when {
            focused -> MaterialTheme.colorScheme.primary
            accent -> MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
            else -> MaterialTheme.colorScheme.surfaceVariant
        },
        border = if (focused) BorderStroke(2.dp, Color.White) else null
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall,
            color = when {
                focused -> MaterialTheme.colorScheme.onPrimary
                accent -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun EpisodeRow(
    episode: PodcastEpisode,
    progress: UserMediaProgress?,
    focusRequester: FocusRequester?,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    val isFinished = progress?.isFinished == true || (progress?.progress ?: 0.0) >= 1.0
    val frac = progress?.progressFraction() ?: 0.0

    Surface(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .then(focusRequester?.let { Modifier.focusRequester(it) } ?: Modifier)
            .onFocusChanged { isFocused = it.isFocused },
        shape = RoundedCornerShape(10.dp),
        color = if (isFocused) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
        border = if (isFocused) BorderStroke(2.dp, Color.White) else null
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = episode.title ?: "Episode",
                    style = MaterialTheme.typography.titleSmall,
                    color = if (isFocused) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val meta = buildString {
                    episode.pubDate?.takeIf { it.isNotBlank() }?.let { append(it.take(16)) }
                    if (episode.resolvedDuration > 0.0) {
                        if (isNotEmpty()) append(" • ")
                        append(formatDuration(episode.resolvedDuration.toLong()))
                    }
                    if (!isFinished && frac > 0.0) {
                        append(" • ${(frac * 100).toInt()}%")
                    }
                }
                if (meta.isNotEmpty()) {
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isFocused) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (isFinished) {
                Icon(Icons.Default.Check, contentDescription = "Finished", tint = Color(0xFF2ECC71), modifier = Modifier.size(20.dp))
            } else {
                Icon(
                    Icons.Default.PlayArrow,
                    contentDescription = "Play episode",
                    tint = if (isFocused) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun ChapterRow(
    index: Int,
    chapter: Chapter,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().onFocusChanged { isFocused = it.isFocused },
        shape = RoundedCornerShape(8.dp),
        color = if (isFocused) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        border = if (isFocused) BorderStroke(2.dp, Color.White) else null
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "$index.",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isFocused) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.width(32.dp)
                )
                Text(
                    text = chapter.title ?: "Chapter $index",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (isFocused) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            ChapterTimeCells(
                chapter = chapter,
                color = if (isFocused) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun formatDuration(seconds: Long): String {
    val hours = seconds / 3600
    val minutes = (seconds % 3600) / 60
    val secs = seconds % 60
    return if (hours > 0) String.format(Locale.US, "%d:%02d:%02d", hours, minutes, secs)
    else String.format(Locale.US, "%d:%02d", minutes, secs)
}
