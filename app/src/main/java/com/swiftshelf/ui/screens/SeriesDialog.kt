package com.swiftshelf.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.rememberAsyncImagePainter
import com.swiftshelf.data.model.SeriesBookItem
import com.swiftshelf.data.model.SeriesWithBooks
import kotlinx.coroutines.delay

@Composable
fun SeriesDialog(
    series: SeriesWithBooks,
    hostUrl: String,
    onDismiss: () -> Unit,
    onBookClick: (String) -> Unit
) {
    val firstBookFocusRequester = remember { FocusRequester() }
    val sortedBooks = remember(series.books) {
        series.books
            ?.sortedBy { it.media?.metadata?.series?.sequence?.toDoubleOrNull() ?: Double.MAX_VALUE }
            ?: emptyList()
    }

    LaunchedEffect(sortedBooks) {
        if (sortedBooks.isNotEmpty()) {
            delay(100)
            try {
                firstBookFocusRequester.requestFocus()
            } catch (_: IllegalStateException) {
                // Not attached yet
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            val firstBookCover = sortedBooks.firstOrNull()?.let { book ->
                "$hostUrl/api/items/${book.id}/cover"
            }

            if (firstBookCover != null) {
                Image(
                    painter = rememberAsyncImagePainter(firstBookCover),
                    contentDescription = null,
                    modifier = Modifier
                        .fillMaxSize()
                        .blur(50.dp),
                    contentScale = ContentScale.Crop,
                    alpha = 0.3f
                )
            }

            Card(
                modifier = Modifier
                    .fillMaxWidth(0.75f)
                    .fillMaxHeight(0.85f),
                shape = RoundedCornerShape(24.dp),
                elevation = CardDefaults.cardElevation(defaultElevation = 16.dp)
            ) {
                Column(
                    modifier = Modifier
                        .padding(32.dp)
                        .fillMaxSize()
                ) {
                    Text(
                        text = series.name,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold
                    )

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier.padding(vertical = 8.dp)
                    ) {
                        val count = sortedBooks.size
                        if (count > 0) {
                            Text(
                                text = "$count books",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        series.totalDuration?.takeIf { it > 0.0 }?.let { duration ->
                            val hours = (duration / 3600).toInt()
                            val minutes = ((duration % 3600) / 60).toInt()
                            Text(
                                text = "Total: ${hours}h ${minutes}m",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    series.description?.takeIf { it.isNotBlank() }?.let { desc ->
                        Text(
                            text = desc,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 3,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Text(
                        text = "Books in Series",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(bottom = 12.dp)
                    )

                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        itemsIndexed(sortedBooks, key = { _, book -> book.id }) { index, book ->
                            SeriesBookCard(
                                book = book,
                                hostUrl = hostUrl,
                                focusRequester = if (index == 0) firstBookFocusRequester else null,
                                onClick = { onBookClick(book.id) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SeriesBookCard(
    book: SeriesBookItem,
    hostUrl: String,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    val coverUrl = "$hostUrl/api/items/${book.id}/cover"
    val sequence = book.media?.metadata?.series?.sequence

    Surface(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .then(focusRequester?.let { Modifier.focusRequester(it) } ?: Modifier)
            .onFocusChanged { isFocused = it.isFocused },
        shape = RoundedCornerShape(12.dp),
        color = if (isFocused) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        border = if (isFocused) BorderStroke(2.5.dp, Color.White) else null
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            sequence?.let {
                Text(
                    text = "#$it",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.width(44.dp)
                )
            }

            Image(
                painter = rememberAsyncImagePainter(coverUrl),
                contentDescription = book.media?.metadata?.title,
                modifier = Modifier
                    .size(60.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surface),
                contentScale = ContentScale.Crop
            )

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = book.media?.metadata?.title ?: "Unknown",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    color = if (isFocused) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                )

                book.media?.metadata?.authorName?.takeIf { it.isNotBlank() }?.let { author ->
                    Text(
                        text = author,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isFocused) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                book.media?.duration?.takeIf { it > 0.0 }?.let { duration ->
                    val hours = (duration / 3600).toInt()
                    val minutes = ((duration % 3600) / 60).toInt()
                    Text(
                        text = "${hours}h ${minutes}m",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isFocused) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f) else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
