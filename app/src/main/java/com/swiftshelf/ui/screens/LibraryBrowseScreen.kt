package com.swiftshelf.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import kotlinx.coroutines.launch
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.rememberAsyncImagePainter
import com.swiftshelf.data.model.LibraryFilterOption
import com.swiftshelf.data.model.LibraryItem
import com.swiftshelf.data.model.LibrarySortOption
import com.swiftshelf.data.model.progressFraction

private const val FULL_LIBRARY_COLUMNS = 5

@Composable
fun LibraryBrowseScreen(
    serverName: String? = null,
    libraryName: String?,
    libraryMediaType: String?,
    firstItemFocusRequester: FocusRequester? = null,
    recentItems: List<LibraryItem>,
    continueListeningItems: List<LibraryItem>,
    allLibraryItems: List<LibraryItem> = emptyList(),
    totalLibraryItemCount: Int = 0,
    hasMoreLibraryItems: Boolean = false,
    isLoadingMoreItems: Boolean = false,
    sortOption: LibrarySortOption = LibrarySortOption.TITLE_ASC,
    filterOption: LibraryFilterOption = LibraryFilterOption.ALL,
    isLoading: Boolean = false,
    hostUrl: String,
    progressBarColor: String = "Yellow",
    onItemClick: (LibraryItem) -> Unit,
    onSortOptionChange: (LibrarySortOption) -> Unit = {},
    onFilterOptionChange: (LibraryFilterOption) -> Unit = {},
    onLoadMoreItems: () -> Unit = {},
    onRequestOpenDrawer: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    if (libraryName == null) {
        EmptyStateWithMenuAction(
            message = "Select a library from the menu",
            onOpenMenu = onRequestOpenDrawer,
            modifier = modifier
        )
        return
    }

    val fallbackFirstItem = continueListeningItems.firstOrNull()
        ?: recentItems.firstOrNull()
        ?: allLibraryItems.firstOrNull()

    var focusedItem by remember(libraryName, serverName) {
        mutableStateOf<LibraryItem?>(fallbackFirstItem)
    }

    LaunchedEffect(libraryName, serverName, recentItems, continueListeningItems, allLibraryItems) {
        val allIds = (
            continueListeningItems.asSequence() +
                recentItems.asSequence() +
                allLibraryItems.asSequence()
            ).map { it.id }.toSet()

        if (focusedItem == null || focusedItem?.id !in allIds) {
            focusedItem = continueListeningItems.firstOrNull()
                ?: recentItems.firstOrNull()
                ?: allLibraryItems.firstOrNull()
        }
    }

    val allEmpty = recentItems.isEmpty() && continueListeningItems.isEmpty() && allLibraryItems.isEmpty()
    val fullLibraryRows = remember(allLibraryItems) {
        allLibraryItems.chunked(FULL_LIBRARY_COLUMNS)
    }

    Box(modifier = modifier.fillMaxSize()) {
        // Full-screen atmospheric backdrop
        focusedItem?.let { item ->
            val coverUrl = item.media?.coverPath?.let { "$hostUrl/api/items/${item.id}/cover" }
            if (coverUrl != null) {
                Image(
                    painter = rememberAsyncImagePainter(coverUrl),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    alpha = 0.35f
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = 0.35f),
                                Color.Black.copy(alpha = 0.72f),
                                Color.Black.copy(alpha = 0.96f)
                            )
                        )
                    )
            )
        }

        when {
            isLoading && allEmpty -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = Color.White)
                }
            }

            allEmpty -> {
                EmptyStateWithMenuAction(
                    message = "No items found in $libraryName",
                    onOpenMenu = onRequestOpenDrawer,
                    modifier = Modifier.fillMaxSize()
                )
            }

            else -> {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Hero info panel (top ~38%)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(0.38f)
                            .padding(start = 48.dp, end = 48.dp, top = 22.dp, bottom = 8.dp),
                        contentAlignment = Alignment.BottomStart
                    ) {
                        focusedItem?.let { item ->
                            AnimatedContent(
                                targetState = item,
                                transitionSpec = {
                                    fadeIn(tween(300)) togetherWith fadeOut(tween(200))
                                },
                                label = "hero_content",
                                modifier = Modifier.fillMaxWidth(0.68f)
                            ) { animatedItem ->
                                val author = animatedItem.media?.metadata?.getAuthorDisplayName() ?: "Unknown Author"
                                val year = animatedItem.media?.metadata?.publishedYear.orEmpty()
                                val durationSec = animatedItem.media?.duration ?: 0.0
                                val durationHours = (durationSec / 3600).toInt()
                                val durationMins = ((durationSec % 3600) / 60).toInt()
                                val durationText = when {
                                    durationSec <= 0.0 && animatedItem.hasEbook -> "Ebook"
                                    durationHours > 0 -> "${durationHours}h ${durationMins}m"
                                    else -> "${durationMins}m"
                                }

                                Column(
                                    verticalArrangement = Arrangement.Bottom,
                                    horizontalAlignment = Alignment.Start
                                ) {
                                    Text(
                                        text = buildString {
                                            if (!serverName.isNullOrBlank()) {
                                                append(serverName.uppercase())
                                                append(" • ")
                                            }
                                            append(libraryName.uppercase())
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )

                                    Spacer(modifier = Modifier.height(4.dp))

                                    Text(
                                        text = animatedItem.media?.metadata?.title ?: "Unknown Title",
                                        style = MaterialTheme.typography.headlineMedium,
                                        color = Color.White,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )

                                    Spacer(modifier = Modifier.height(4.dp))

                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Text(
                                            text = buildString {
                                                append(author)
                                                if (year.isNotEmpty()) append(" • $year")
                                                append(" • $durationText")
                                            },
                                            style = MaterialTheme.typography.labelLarge,
                                            color = Color.White.copy(alpha = 0.78f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )

                                        if (animatedItem.isFinished) {
                                            Surface(
                                                shape = RoundedCornerShape(12.dp),
                                                color = FinishedGreen.copy(alpha = 0.22f),
                                                border = BorderStroke(1.dp, FinishedGreen)
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.Check,
                                                        contentDescription = null,
                                                        tint = FinishedGreen,
                                                        modifier = Modifier.size(13.dp)
                                                    )
                                                    Text(
                                                        text = "Finished",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = FinishedGreen
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    animatedItem.media?.metadata?.description?.takeIf { it.isNotBlank() }?.let { desc ->
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = desc,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = Color.White.copy(alpha = 0.8f),
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Scrollable rows: Continue Listening, Recently Added, and Full Library Grid
                    val firstFocusGoesToContinue = continueListeningItems.isNotEmpty()
                    val firstFocusGoesToRecent = !firstFocusGoesToContinue && recentItems.isNotEmpty()
                    val firstFocusGoesToFull = !firstFocusGoesToContinue && !firstFocusGoesToRecent

                    val listState = rememberLazyListState()
                    val scrollScope = rememberCoroutineScope()
                    val gridStartItemIndex = (if (continueListeningItems.isNotEmpty()) 1 else 0) +
                        (if (recentItems.isNotEmpty()) 1 else 0) + 1 // +1 for full_library_header

                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(0.62f),
                        contentPadding = PaddingValues(top = 6.dp, bottom = 36.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        if (continueListeningItems.isNotEmpty()) {
                            item(key = "continue_listening_section") {
                                CarouselRow(
                                    title = "Continue Listening",
                                    items = continueListeningItems,
                                    hostUrl = hostUrl,
                                    progressBarColor = progressBarColor,
                                    firstItemFocusRequester = if (firstFocusGoesToContinue) firstItemFocusRequester else null,
                                    onItemClick = onItemClick,
                                    onItemFocused = { focusedItem = it },
                                    onRequestOpenDrawer = onRequestOpenDrawer
                                )
                            }
                        }

                        if (recentItems.isNotEmpty()) {
                            item(key = "recent_items_section") {
                                CarouselRow(
                                    title = "Recently Added",
                                    items = recentItems,
                                    hostUrl = hostUrl,
                                    progressBarColor = progressBarColor,
                                    firstItemFocusRequester = if (firstFocusGoesToRecent) firstItemFocusRequester else null,
                                    onItemClick = onItemClick,
                                    onItemFocused = { focusedItem = it },
                                    onRequestOpenDrawer = onRequestOpenDrawer
                                )
                            }
                        }

                        // Full Library header + Sort, Filter & A-Z Quick-Jump selectors
                        if (allLibraryItems.isNotEmpty() || totalLibraryItemCount > 0 || filterOption != LibraryFilterOption.ALL) {
                            item(key = "full_library_header") {
                                FullLibraryHeader(
                                    totalCount = maxOf(totalLibraryItemCount, allLibraryItems.size),
                                    loadedCount = allLibraryItems.size,
                                    selectedSort = sortOption,
                                    selectedFilter = filterOption,
                                    showAlphabetJump = sortOption == LibrarySortOption.TITLE_ASC || sortOption == LibrarySortOption.AUTHOR_ASC,
                                    onSortSelected = onSortOptionChange,
                                    onFilterSelected = onFilterOptionChange,
                                    onJumpToLetter = { letter ->
                                        val rowIdx = fullLibraryRows.indexOfFirst { row ->
                                            row.any { book ->
                                                val keyText = when (sortOption) {
                                                    LibrarySortOption.AUTHOR_ASC -> book.media?.metadata?.getAuthorDisplayName().orEmpty()
                                                    else -> book.media?.metadata?.title.orEmpty()
                                                        .replace(Regex("^(The|A|An)\\s+", RegexOption.IGNORE_CASE), "")
                                                }.trim()
                                                val ch = keyText.firstOrNull()?.uppercaseChar()
                                                if (letter == "#") ch == null || !ch.isLetter()
                                                else ch?.toString() == letter
                                            }
                                        }
                                        if (rowIdx >= 0) {
                                            scrollScope.launch {
                                                listState.animateScrollToItem(gridStartItemIndex + rowIdx)
                                            }
                                        } else if (hasMoreLibraryItems) {
                                            onLoadMoreItems()
                                        }
                                    },
                                    onRequestOpenDrawer = onRequestOpenDrawer
                                )
                            }

                            if (fullLibraryRows.isEmpty()) {
                                item(key = "full_library_filter_empty") {
                                    Text(
                                        text = "No loaded books match \"${filterOption.displayName}\".",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = Color.White.copy(alpha = 0.7f),
                                        modifier = Modifier.padding(horizontal = 48.dp, vertical = 16.dp)
                                    )
                                }
                            }

                            itemsIndexed(
                                items = fullLibraryRows,
                                key = { rowIdx, row -> "grid_row_${rowIdx}_${row.firstOrNull()?.id}" }
                            ) { rowIndex, rowItems ->
                                // Auto-paginate when the user approaches the bottom of the grid
                                if (hasMoreLibraryItems && !isLoadingMoreItems && rowIndex >= fullLibraryRows.lastIndex - 2) {
                                    LaunchedEffect(rowIndex, allLibraryItems.size) {
                                        onLoadMoreItems()
                                    }
                                }

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 48.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    rowItems.forEachIndexed { colIndex, item ->
                                        val isFirstGridItem = firstFocusGoesToFull && rowIndex == 0 && colIndex == 0
                                        LibraryItemCard(
                                            item = item,
                                            hostUrl = hostUrl,
                                            isEbook = item.isEbookOnly,
                                            progressBarColor = progressBarColor,
                                            onClick = { onItemClick(item) },
                                            isFirst = colIndex == 0,
                                            onNavigateLeft = onRequestOpenDrawer,
                                            focusRequester = if (isFirstGridItem) firstItemFocusRequester else null,
                                            onFocusChanged = { focused ->
                                                if (focused) {
                                                    focusedItem = item
                                                    if (hasMoreLibraryItems && !isLoadingMoreItems && rowIndex >= fullLibraryRows.lastIndex - 2) {
                                                        onLoadMoreItems()
                                                    }
                                                }
                                            },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }

                                    // Fill remaining columns on the last row so cards keep uniform width
                                    repeat(FULL_LIBRARY_COLUMNS - rowItems.size) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }

                            if (hasMoreLibraryItems) {
                                item(key = "full_library_load_more") {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 12.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (isLoadingMoreItems) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(20.dp),
                                                    strokeWidth = 2.dp,
                                                    color = Color.White
                                                )
                                                Text(
                                                    text = "Loading more books...",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = Color.White.copy(alpha = 0.8f)
                                                )
                                            }
                                        } else {
                                            var loadMoreFocused by remember { mutableStateOf(false) }
                                            OutlinedButton(
                                                onClick = onLoadMoreItems,
                                                modifier = Modifier.onFocusChanged { loadMoreFocused = it.isFocused },
                                                border = BorderStroke(
                                                    width = if (loadMoreFocused) 2.5.dp else 1.dp,
                                                    color = if (loadMoreFocused) Color.White else Color.White.copy(alpha = 0.5f)
                                                ),
                                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                                            ) {
                                                Text("Load More (${allLibraryItems.size} / $totalLibraryItemCount)")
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
}

@Composable
private fun FullLibraryHeader(
    totalCount: Int,
    loadedCount: Int,
    selectedSort: LibrarySortOption,
    selectedFilter: LibraryFilterOption,
    showAlphabetJump: Boolean,
    onSortSelected: (LibrarySortOption) -> Unit,
    onFilterSelected: (LibraryFilterOption) -> Unit,
    onJumpToLetter: (String) -> Unit,
    onRequestOpenDrawer: (() -> Unit)?
) {
    val alphabet = remember { listOf("#") + ('A'..'Z').map { it.toString() } }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 48.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = when {
                    selectedFilter != LibraryFilterOption.ALL ->
                        "Full Library • ${selectedFilter.displayName} ($loadedCount)"
                    totalCount > 0 -> "Full Library ($totalCount)"
                    else -> "Full Library ($loadedCount)"
                },
                style = MaterialTheme.typography.titleMedium,
                color = Color.White.copy(alpha = 0.95f)
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LibrarySortOption.entries.forEachIndexed { index, option ->
                    HeaderChip(
                        label = option.displayName,
                        isSelected = option == selectedSort,
                        onNavigateLeft = if (index == 0) onRequestOpenDrawer else null,
                        onClick = { onSortSelected(option) }
                    )
                }
            }
        }

        // Quick filter pills: All / Unfinished / In Progress / Finished
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LibraryFilterOption.entries.forEachIndexed { index, option ->
                HeaderChip(
                    label = option.displayName,
                    isSelected = option == selectedFilter,
                    onNavigateLeft = if (index == 0) onRequestOpenDrawer else null,
                    onClick = { onFilterSelected(option) }
                )
            }
        }

        // A-Z Quick-Jump Strip when sorted alphabetically
        if (showAlphabetJump && loadedCount > 10) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                itemsIndexed(alphabet) { index, letter ->
                    var focused by remember { mutableStateOf(false) }
                    Surface(
                        onClick = { onJumpToLetter(letter) },
                        modifier = Modifier
                            .onFocusChanged { focused = it.isFocused }
                            .onPreviewKeyEvent { event ->
                                if (index == 0 && event.type == KeyEventType.KeyDown && event.key == Key.DirectionLeft) {
                                    onRequestOpenDrawer?.invoke()
                                    true
                                } else false
                            },
                        shape = RoundedCornerShape(8.dp),
                        color = if (focused) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.1f),
                        border = if (focused) BorderStroke(1.5.dp, Color.White) else null
                    ) {
                        Text(
                            text = letter,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (focused) MaterialTheme.colorScheme.onPrimary else Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HeaderChip(
    label: String,
    isSelected: Boolean,
    onNavigateLeft: (() -> Unit)?,
    onClick: () -> Unit
) {
    var chipFocused by remember { mutableStateOf(false) }
    Surface(
        onClick = onClick,
        modifier = Modifier
            .onFocusChanged { chipFocused = it.isFocused }
            .onPreviewKeyEvent { event ->
                if (onNavigateLeft != null && event.type == KeyEventType.KeyDown && event.key == Key.DirectionLeft) {
                    onNavigateLeft.invoke()
                    true
                } else {
                    false
                }
            },
        shape = RoundedCornerShape(16.dp),
        color = when {
            chipFocused -> MaterialTheme.colorScheme.primary
            isSelected -> MaterialTheme.colorScheme.primaryContainer
            else -> Color.White.copy(alpha = 0.12f)
        },
        border = if (chipFocused) BorderStroke(2.dp, Color.White) else null
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = when {
                chipFocused -> MaterialTheme.colorScheme.onPrimary
                isSelected -> MaterialTheme.colorScheme.onPrimaryContainer
                else -> Color.White.copy(alpha = 0.85f)
            },
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun CarouselRow(
    title: String,
    items: List<LibraryItem>,
    hostUrl: String,
    progressBarColor: String,
    firstItemFocusRequester: FocusRequester?,
    onItemClick: (LibraryItem) -> Unit,
    onItemFocused: (LibraryItem) -> Unit,
    onRequestOpenDrawer: (() -> Unit)?
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = Color.White.copy(alpha = 0.9f),
            modifier = Modifier.padding(horizontal = 48.dp, vertical = 4.dp)
        )

        LazyRow(
            contentPadding = PaddingValues(horizontal = 48.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            itemsIndexed(items, key = { index, item -> "${title}_${item.id}_$index" }) { index, item ->
                LibraryItemCard(
                    item = item,
                    hostUrl = hostUrl,
                    isEbook = item.isEbookOnly,
                    progressBarColor = progressBarColor,
                    onClick = { onItemClick(item) },
                    isFirst = index == 0,
                    onNavigateLeft = onRequestOpenDrawer,
                    focusRequester = if (index == 0) firstItemFocusRequester else null,
                    onFocusChanged = { focused ->
                        if (focused) onItemFocused(item)
                    },
                    modifier = Modifier.width(150.dp)
                )
            }
        }
    }
}

@Composable
private fun EmptyStateWithMenuAction(
    message: String,
    onOpenMenu: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val buttonFocusRequester = remember { FocusRequester() }
    var isFocused by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        try {
            buttonFocusRequester.requestFocus()
        } catch (_: IllegalStateException) {
            // Not attached yet
        }
    }

    Box(
        modifier = modifier
            .background(MaterialTheme.colorScheme.background)
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionLeft) {
                    onOpenMenu?.invoke()
                    true
                } else {
                    false
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (onOpenMenu != null) {
                Button(
                    onClick = onOpenMenu,
                    modifier = Modifier
                        .focusRequester(buttonFocusRequester)
                        .onFocusChanged { isFocused = it.isFocused },
                    border = if (isFocused) BorderStroke(2.dp, Color.White) else null
                ) {
                    Text("Open Menu")
                }
            }
        }
    }
}

@Composable
fun LibraryItemCard(
    item: LibraryItem,
    hostUrl: String,
    isEbook: Boolean = false,
    progressBarColor: String = "Yellow",
    onClick: () -> Unit,
    isFirst: Boolean = false,
    onNavigateLeft: (() -> Unit)? = null,
    focusRequester: FocusRequester? = null,
    onFocusChanged: ((Boolean) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var isFocused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.07f else 1.0f,
        animationSpec = tween(durationMillis = 150),
        label = "card_focus_scale"
    )
    val coverAspectRatio = if (isEbook) 2f / 3f else 1f

    Surface(
        onClick = onClick,
        modifier = modifier
            .aspectRatio(coverAspectRatio)
            .scale(scale)
            .then(focusRequester?.let { Modifier.focusRequester(it) } ?: Modifier)
            .onFocusChanged { focusState ->
                isFocused = focusState.isFocused
                onFocusChanged?.invoke(focusState.isFocused)
            }
            .onPreviewKeyEvent { event ->
                if (
                    isFirst &&
                    event.type == KeyEventType.KeyDown &&
                    event.key == Key.DirectionLeft
                ) {
                    onNavigateLeft?.invoke()
                    true
                } else {
                    false
                }
            },
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = if (isFocused) BorderStroke(3.dp, Color.White) else null
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            val coverUrl = item.media?.coverPath?.let { "$hostUrl/api/items/${item.id}/cover" }
            val scaleMode = if (isEbook) ContentScale.Fit else ContentScale.Crop

            if (coverUrl != null) {
                Image(
                    painter = rememberAsyncImagePainter(coverUrl),
                    contentDescription = item.media?.metadata?.title,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = scaleMode
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = item.media?.metadata?.title ?: "Unknown",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            val isFinished = item.isFinished
            val progressFraction = if (isFinished) {
                1f
            } else {
                item.userMediaProgress?.progressFraction()?.toFloat() ?: 0f
            }

            if (isFinished) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(26.dp)
                        .background(FinishedGreen, CircleShape)
                        .border(1.5.dp, Color.White, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = "Finished",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            if (progressFraction > 0f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(5.dp)
                        .background(Color.Black.copy(alpha = 0.45f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progressFraction.coerceIn(0f, 1f))
                            .fillMaxHeight()
                            .background(
                                if (isFinished) FinishedGreen else getProgressBarColor(progressBarColor)
                            )
                    )
                }
            }
        }
    }
}

private val FinishedGreen = Color(0xFF2ECC71)

private fun getProgressBarColor(colorName: String): Color {
    return when (colorName) {
        "Red" -> Color.Red
        "Green" -> Color.Green
        "Blue" -> Color.Blue
        "Yellow" -> Color.Yellow
        "Purple" -> Color(0xFFBB86FC)
        "Orange" -> Color(0xFFFF9800)
        "Pink" -> Color(0xFFE91E63)
        "Teal" -> Color(0xFF009688)
        else -> Color.Yellow
    }
}
