package com.swiftshelf.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.rememberAsyncImagePainter
import com.swiftshelf.data.model.SeriesWithBooks
import kotlinx.coroutines.delay

private const val SERIES_GRID_COLUMNS = 4

@Composable
fun SeriesBrowseScreen(
    libraryName: String?,
    seriesList: List<SeriesWithBooks>,
    totalSeriesCount: Int,
    hasMoreSeries: Boolean,
    isLoading: Boolean,
    hostUrl: String,
    onSeriesClick: (SeriesWithBooks) -> Unit,
    onLoadMore: () -> Unit,
    onRequestOpenDrawer: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val firstFocusRequester = remember { FocusRequester() }
    var focusedSeries by remember(libraryName) { mutableStateOf<SeriesWithBooks?>(seriesList.firstOrNull()) }

    LaunchedEffect(seriesList) {
        if (focusedSeries == null || seriesList.none { it.id == focusedSeries?.id }) {
            focusedSeries = seriesList.firstOrNull()
        }
        if (seriesList.isNotEmpty()) {
            delay(100)
            try {
                firstFocusRequester.requestFocus()
            } catch (_: IllegalStateException) {
                // Not attached yet
            }
        }
    }

    val rows = remember(seriesList) { seriesList.chunked(SERIES_GRID_COLUMNS) }

    Box(modifier = modifier.fillMaxSize()) {
        // Atmospheric backdrop from focused series' first book
        val backdropCover = focusedSeries?.books?.firstOrNull()?.let { book ->
            "$hostUrl/api/items/${book.id}/cover"
        }
        if (backdropCover != null) {
            Image(
                painter = rememberAsyncImagePainter(backdropCover),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                alpha = 0.28f
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = 0.45f),
                                Color.Black.copy(alpha = 0.8f),
                                Color.Black.copy(alpha = 0.96f)
                            )
                        )
                    )
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 28.dp)
        ) {
            // Header
            Column(modifier = Modifier.padding(horizontal = 48.dp, vertical = 8.dp)) {
                Text(
                    text = buildString {
                        append("Series")
                        if (!libraryName.isNullOrBlank()) append(" • $libraryName")
                        val count = maxOf(totalSeriesCount, seriesList.size)
                        if (count > 0) append(" ($count)")
                    },
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )

                focusedSeries?.let { series ->
                    val bookCount = series.books?.size ?: 0
                    val durText = series.totalDuration?.takeIf { it > 0.0 }?.let { dur ->
                        val h = (dur / 3600).toInt()
                        val m = ((dur % 3600) / 60).toInt()
                        " • ${h}h ${m}m total"
                    }.orEmpty()
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "${series.name} — $bookCount ${if (bookCount == 1) "book" else "books"}$durText",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            when {
                isLoading && seriesList.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Color.White)
                    }
                }

                seriesList.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .onPreviewKeyEvent { event ->
                                if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionLeft) {
                                    onRequestOpenDrawer?.invoke()
                                    true
                                } else {
                                    false
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Text(
                                text = "No series found in this library",
                                style = MaterialTheme.typography.bodyLarge,
                                color = Color.White.copy(alpha = 0.75f)
                            )
                            if (onRequestOpenDrawer != null) {
                                Button(onClick = onRequestOpenDrawer) {
                                    Text("Open Menu")
                                }
                            }
                        }
                    }
                }

                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 48.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(20.dp)
                    ) {
                        itemsIndexed(
                            items = rows,
                            key = { rowIdx, row -> "series_row_${rowIdx}_${row.firstOrNull()?.id}" }
                        ) { rowIndex, rowSeries ->
                            if (hasMoreSeries && !isLoading && rowIndex >= rows.lastIndex - 2) {
                                LaunchedEffect(rowIndex, seriesList.size) {
                                    onLoadMore()
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(18.dp)
                            ) {
                                rowSeries.forEachIndexed { colIndex, series ->
                                    SeriesGridCard(
                                        series = series,
                                        hostUrl = hostUrl,
                                        isFirstColumn = colIndex == 0,
                                        focusRequester = if (rowIndex == 0 && colIndex == 0) firstFocusRequester else null,
                                        onNavigateLeft = onRequestOpenDrawer,
                                        onFocused = {
                                            focusedSeries = series
                                            if (hasMoreSeries && !isLoading && rowIndex >= rows.lastIndex - 2) {
                                                onLoadMore()
                                            }
                                        },
                                        onClick = { onSeriesClick(series) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }

                                repeat(SERIES_GRID_COLUMNS - rowSeries.size) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }

                        if (hasMoreSeries) {
                            item(key = "series_load_more") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 12.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (isLoading) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(24.dp),
                                            color = Color.White
                                        )
                                    } else {
                                        OutlinedButton(onClick = onLoadMore) {
                                            Text("Load More Series", color = Color.White)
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
}

@Composable
private fun SeriesGridCard(
    series: SeriesWithBooks,
    hostUrl: String,
    isFirstColumn: Boolean,
    focusRequester: FocusRequester?,
    onNavigateLeft: (() -> Unit)?,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isFocused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.05f else 1.0f,
        animationSpec = tween(150),
        label = "series_card_scale"
    )
    val coverUrl = series.books?.firstOrNull()?.let { "$hostUrl/api/items/${it.id}/cover" }
    val bookCount = series.books?.size ?: 0

    Surface(
        onClick = onClick,
        modifier = modifier
            .scale(scale)
            .then(focusRequester?.let { Modifier.focusRequester(it) } ?: Modifier)
            .onFocusChanged {
                isFocused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .onPreviewKeyEvent { event ->
                if (isFirstColumn && event.type == KeyEventType.KeyDown && event.key == Key.DirectionLeft) {
                    onNavigateLeft?.invoke()
                    true
                } else {
                    false
                }
            },
        shape = RoundedCornerShape(12.dp),
        color = if (isFocused) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        border = if (isFocused) BorderStroke(3.dp, Color.White) else null
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.35f)
                    .background(Color.Black.copy(alpha = 0.35f)),
                contentAlignment = Alignment.Center
            ) {
                if (coverUrl != null) {
                    Image(
                        painter = rememberAsyncImagePainter(coverUrl),
                        contentDescription = series.name,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                }

                // Book count badge
                if (bookCount > 0) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp),
                        shape = RoundedCornerShape(10.dp),
                        color = Color.Black.copy(alpha = 0.72f)
                    ) {
                        Text(
                            text = "$bookCount ${if (bookCount == 1) "book" else "books"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            Column(modifier = Modifier.padding(12.dp)) {
                Text(
                    text = series.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isFocused) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
