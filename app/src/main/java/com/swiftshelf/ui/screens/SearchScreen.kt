package com.swiftshelf.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import coil.compose.rememberAsyncImagePainter
import com.swiftshelf.data.model.LibraryItem
import com.swiftshelf.data.model.SearchResponse

@Composable
fun SearchScreen(
    searchQuery: String,
    searchResults: SearchResponse?,
    isSearching: Boolean = false,
    hostUrl: String,
    onSearchQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onItemClick: (LibraryItem) -> Unit,
    onSeriesClick: (String) -> Unit,
    onNarratorClick: (String) -> Unit,
    onRequestOpenDrawer: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(48.dp)
    ) {
        // Search bar row with menu access & explicit Search button for TV remote usability
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onRequestOpenDrawer != null) {
                var menuFocused by remember { mutableStateOf(false) }
                Surface(
                    onClick = onRequestOpenDrawer,
                    modifier = Modifier
                        .size(56.dp)
                        .onFocusChanged { menuFocused = it.isFocused },
                    shape = RoundedCornerShape(12.dp),
                    color = if (menuFocused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                    border = if (menuFocused) BorderStroke(2.5.dp, Color.White) else null
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        Icon(
                            Icons.Default.Menu,
                            contentDescription = "Open Menu",
                            tint = if (menuFocused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                label = { Text("Search") },
                placeholder = { Text("Search for books, narrators, or series...") },
                singleLine = true,
                modifier = Modifier.weight(1f),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearch() })
            )

            var searchBtnFocused by remember { mutableStateOf(false) }
            Button(
                onClick = onSearch,
                enabled = searchQuery.isNotBlank() && !isSearching,
                modifier = Modifier
                    .height(56.dp)
                    .onFocusChanged { searchBtnFocused = it.isFocused },
                border = if (searchBtnFocused) BorderStroke(2.5.dp, Color.White) else null
            ) {
                if (isSearching) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(Icons.Default.Search, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Search")
                }
            }
        }

        // Search results
        if (isSearching && searchResults == null) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        } else {
            searchResults?.let { results ->
                val hasBooks = !results.book.isNullOrEmpty()
                val hasNarrators = !results.narrators.isNullOrEmpty()
                val hasSeries = !results.series.isNullOrEmpty()

                if (!hasBooks && !hasNarrators && !hasSeries) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No results found for \"$searchQuery\"",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.onPreviewKeyEvent { event ->
                            if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionLeft) {
                                onRequestOpenDrawer?.invoke()
                                true
                            } else {
                                false
                            }
                        }
                    ) {
                        if (hasBooks) {
                            item(key = "books_header") {
                                Text(
                                    text = "Books",
                                    style = MaterialTheme.typography.headlineSmall,
                                    modifier = Modifier.padding(vertical = 8.dp)
                                )
                            }

                            items(results.book!!, key = { "book_${it.libraryItem.id}" }) { bookResult ->
                                BookSearchResultCard(
                                    item = bookResult.libraryItem,
                                    hostUrl = hostUrl,
                                    onClick = { onItemClick(bookResult.libraryItem) }
                                )
                            }
                        }

                        if (hasNarrators) {
                            item(key = "narrators_header") {
                                Text(
                                    text = "Narrators",
                                    style = MaterialTheme.typography.headlineSmall,
                                    modifier = Modifier.padding(top = 12.dp, bottom = 8.dp)
                                )
                            }

                            items(results.narrators!!) { narrator ->
                                val narratorName = narrator.name ?: "Unknown"
                                NarratorResultCard(
                                    name = narratorName,
                                    numBooks = narrator.numBooks,
                                    onClick = { if (narrator.name != null) onNarratorClick(narrator.name) }
                                )
                            }
                        }

                        if (hasSeries) {
                            item(key = "series_header") {
                                Text(
                                    text = "Series",
                                    style = MaterialTheme.typography.headlineSmall,
                                    modifier = Modifier.padding(top = 12.dp, bottom = 8.dp)
                                )
                            }

                            items(results.series!!) { seriesResult ->
                                SeriesResultCard(
                                    name = seriesResult.series.name ?: "Unknown",
                                    onClick = { seriesResult.series.id?.let { onSeriesClick(it) } }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NarratorResultCard(
    name: String,
    numBooks: Int?,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }

    Surface(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .onFocusChanged { isFocused = it.isFocused },
        shape = RoundedCornerShape(12.dp),
        color = if (isFocused) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        border = if (isFocused) BorderStroke(2.5.dp, Color.White) else null
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = name,
                style = MaterialTheme.typography.titleMedium,
                color = if (isFocused) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
            )
            numBooks?.let {
                Text(
                    text = "$it books",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isFocused) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f) else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SeriesResultCard(
    name: String,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }

    Surface(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .onFocusChanged { isFocused = it.isFocused },
        shape = RoundedCornerShape(12.dp),
        color = if (isFocused) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        border = if (isFocused) BorderStroke(2.5.dp, Color.White) else null
    ) {
        Text(
            text = name,
            style = MaterialTheme.typography.titleMedium,
            color = if (isFocused) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(16.dp)
        )
    }
}

@Composable
private fun BookSearchResultCard(
    item: LibraryItem,
    hostUrl: String,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    val coverUrl = item.media?.coverPath?.let { "$hostUrl/api/items/${item.id}/cover" }

    Surface(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { isFocused = it.isFocused },
        shape = RoundedCornerShape(12.dp),
        color = if (isFocused) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        border = if (isFocused) BorderStroke(2.5.dp, Color.White) else null
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(80.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surface),
                contentAlignment = Alignment.Center
            ) {
                if (coverUrl != null) {
                    Image(
                        painter = rememberAsyncImagePainter(coverUrl),
                        contentDescription = item.media?.metadata?.title,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                }

                if (item.isFinished) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(4.dp)
                            .size(20.dp)
                            .background(Color(0xFF2ECC71), CircleShape)
                            .border(1.dp, Color.White, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = "Finished",
                            tint = Color.White,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.media?.metadata?.title ?: "Unknown",
                    style = MaterialTheme.typography.titleMedium,
                    color = if (isFocused) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                )

                item.media?.metadata?.getAuthorDisplayName()?.let { author ->
                    Text(
                        text = "by $author",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isFocused) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                item.media?.duration?.takeIf { it > 0.0 }?.let { duration ->
                    val hours = (duration / 3600).toInt()
                    val minutes = ((duration % 3600) / 60).toInt()
                    Text(
                        text = "Duration: ${hours}h ${minutes}m",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isFocused) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f) else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
