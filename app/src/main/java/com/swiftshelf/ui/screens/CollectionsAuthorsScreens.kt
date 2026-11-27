package com.swiftshelf.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.rememberAsyncImagePainter
import com.swiftshelf.data.model.AuthorDetailsResponse
import com.swiftshelf.data.model.CollectionItem
import com.swiftshelf.data.model.LibraryAuthor
import com.swiftshelf.data.model.LibraryItem
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val BROWSE_GRID_COLUMNS = 4

@Composable
fun CollectionsBrowseScreen(
    libraryName: String?,
    collections: List<CollectionItem>,
    isLoading: Boolean,
    hostUrl: String,
    onCollectionClick: (CollectionItem) -> Unit,
    onRequestOpenDrawer: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val firstFocusRequester = remember { FocusRequester() }
    var focusedCollection by remember(libraryName) { mutableStateOf(collections.firstOrNull()) }

    LaunchedEffect(collections) {
        if (focusedCollection == null || collections.none { it.id == focusedCollection?.id }) {
            focusedCollection = collections.firstOrNull()
        }
        if (collections.isNotEmpty()) {
            delay(100)
            try { firstFocusRequester.requestFocus() } catch (_: IllegalStateException) {}
        }
    }

    val rows = remember(collections) { collections.chunked(BROWSE_GRID_COLUMNS) }

    Box(modifier = modifier.fillMaxSize()) {
        val backdrop = focusedCollection?.books?.firstOrNull()?.let { "$hostUrl/api/items/${it.id}/cover" }
        if (backdrop != null) {
            Image(
                painter = rememberAsyncImagePainter(backdrop),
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
                            listOf(Color.Black.copy(alpha = 0.45f), Color.Black.copy(alpha = 0.8f), Color.Black.copy(alpha = 0.96f))
                        )
                    )
            )
        }

        Column(modifier = Modifier.fillMaxSize().padding(top = 28.dp)) {
            Column(modifier = Modifier.padding(horizontal = 48.dp, vertical = 8.dp)) {
                Text(
                    text = buildString {
                        append("Collections")
                        if (!libraryName.isNullOrBlank()) append(" • $libraryName")
                        if (collections.isNotEmpty()) append(" (${collections.size})")
                    },
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                focusedCollection?.let { col ->
                    val count = col.books?.size ?: 0
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "${col.name} — $count ${if (count == 1) "book" else "books"}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            when {
                isLoading && collections.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Color.White)
                    }
                }

                collections.isEmpty() -> {
                    EmptyTabPrompt("No collections in this library", onRequestOpenDrawer)
                }

                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 48.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(20.dp)
                    ) {
                        itemsIndexed(rows, key = { idx, row -> "col_row_${idx}_${row.firstOrNull()?.id}" }) { rowIndex, rowItems ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                                rowItems.forEachIndexed { colIndex, col ->
                                    var isFocused by remember { mutableStateOf(false) }
                                    val scale by animateFloatAsState(if (isFocused) 1.05f else 1.0f, tween(150), label = "col_scale")
                                    val cover = col.books?.firstOrNull()?.let { "$hostUrl/api/items/${it.id}/cover" }
                                    val bookCount = col.books?.size ?: 0

                                    Surface(
                                        onClick = { onCollectionClick(col) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .scale(scale)
                                            .then(if (rowIndex == 0 && colIndex == 0) Modifier.focusRequester(firstFocusRequester) else Modifier)
                                            .onFocusChanged {
                                                isFocused = it.isFocused
                                                if (it.isFocused) focusedCollection = col
                                            }
                                            .onPreviewKeyEvent { ev ->
                                                if (colIndex == 0 && ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionLeft) {
                                                    onRequestOpenDrawer?.invoke()
                                                    true
                                                } else false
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
                                                if (cover != null) {
                                                    Image(
                                                        painter = rememberAsyncImagePainter(cover),
                                                        contentDescription = col.name,
                                                        modifier = Modifier.fillMaxSize(),
                                                        contentScale = ContentScale.Crop
                                                    )
                                                } else {
                                                    Icon(Icons.Default.CollectionsBookmark, null, tint = Color.White.copy(alpha = 0.5f), modifier = Modifier.size(40.dp))
                                                }
                                                if (bookCount > 0) {
                                                    Surface(
                                                        modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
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
                                            Text(
                                                text = col.name,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (isFocused) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.padding(12.dp)
                                            )
                                        }
                                    }
                                }
                                repeat(BROWSE_GRID_COLUMNS - rowItems.size) { Spacer(modifier = Modifier.weight(1f)) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AuthorsBrowseScreen(
    libraryName: String?,
    authors: List<LibraryAuthor>,
    isLoading: Boolean,
    hostUrl: String,
    onAuthorClick: (LibraryAuthor) -> Unit,
    onRequestOpenDrawer: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val firstFocusRequester = remember { FocusRequester() }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val rows = remember(authors) { authors.chunked(BROWSE_GRID_COLUMNS) }
    val alphabet = remember { listOf("#") + ('A'..'Z').map { it.toString() } }

    LaunchedEffect(authors) {
        if (authors.isNotEmpty()) {
            delay(100)
            try { firstFocusRequester.requestFocus() } catch (_: IllegalStateException) {}
        }
    }

    Column(modifier = modifier.fillMaxSize().padding(top = 28.dp)) {
        Text(
            text = buildString {
                append("Authors")
                if (!libraryName.isNullOrBlank()) append(" • $libraryName")
                if (authors.isNotEmpty()) append(" (${authors.size})")
            },
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            modifier = Modifier.padding(horizontal = 48.dp, vertical = 8.dp)
        )

        // A-Z jump strip for Authors
        if (authors.size > 12) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 48.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                itemsIndexed(alphabet) { idx, letter ->
                    var focused by remember { mutableStateOf(false) }
                    Surface(
                        onClick = {
                            val targetRowIdx = rows.indexOfFirst { row ->
                                row.any { author ->
                                    val firstChar = author.name.trim().firstOrNull()?.uppercaseChar()
                                    if (letter == "#") firstChar == null || !firstChar.isLetter()
                                    else firstChar?.toString() == letter
                                }
                            }
                            if (targetRowIdx >= 0) {
                                scope.launch { listState.animateScrollToItem(targetRowIdx) }
                            }
                        },
                        modifier = Modifier
                            .onFocusChanged { focused = it.isFocused }
                            .onPreviewKeyEvent { ev ->
                                if (idx == 0 && ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionLeft) {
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
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }

        when {
            isLoading && authors.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Color.White)
                }
            }

            authors.isEmpty() -> {
                EmptyTabPrompt("No authors found in this library", onRequestOpenDrawer)
            }

            else -> {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 48.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    itemsIndexed(rows, key = { idx, row -> "author_row_${idx}_${row.firstOrNull()?.id}" }) { rowIndex, rowAuthors ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            rowAuthors.forEachIndexed { colIndex, author ->
                                var isFocused by remember { mutableStateOf(false) }
                                val avatarUrl = author.imagePath?.let { "$hostUrl/api/authors/${author.id}/image" }

                                Surface(
                                    onClick = { onAuthorClick(author) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .then(if (rowIndex == 0 && colIndex == 0) Modifier.focusRequester(firstFocusRequester) else Modifier)
                                        .onFocusChanged { isFocused = it.isFocused }
                                        .onPreviewKeyEvent { ev ->
                                            if (colIndex == 0 && ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionLeft) {
                                                onRequestOpenDrawer?.invoke()
                                                true
                                            } else false
                                        },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isFocused) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                    border = if (isFocused) BorderStroke(2.5.dp, Color.White) else null
                                ) {
                                    Row(
                                        modifier = Modifier.padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(44.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (avatarUrl != null) {
                                                Image(
                                                    painter = rememberAsyncImagePainter(avatarUrl),
                                                    contentDescription = author.name,
                                                    modifier = Modifier.fillMaxSize(),
                                                    contentScale = ContentScale.Crop
                                                )
                                            } else {
                                                Icon(Icons.Default.Person, null, tint = MaterialTheme.colorScheme.primary)
                                            }
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = author.name,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (isFocused) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            author.numBooks?.let { count ->
                                                Text(
                                                    text = "$count ${if (count == 1) "book" else "books"}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = if (isFocused) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f) else MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            repeat(BROWSE_GRID_COLUMNS - rowAuthors.size) { Spacer(modifier = Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CollectionDialog(
    collection: CollectionItem,
    hostUrl: String,
    onDismiss: () -> Unit,
    onBookClick: (LibraryItem) -> Unit
) {
    ItemListPopupDialog(
        title = collection.name,
        description = collection.description,
        books = collection.books.orEmpty(),
        hostUrl = hostUrl,
        onDismiss = onDismiss,
        onBookClick = onBookClick
    )
}

@Composable
fun AuthorDialog(
    author: AuthorDetailsResponse,
    hostUrl: String,
    onDismiss: () -> Unit,
    onBookClick: (LibraryItem) -> Unit
) {
    ItemListPopupDialog(
        title = author.name,
        description = author.description,
        books = author.libraryItems.orEmpty(),
        hostUrl = hostUrl,
        onDismiss = onDismiss,
        onBookClick = onBookClick
    )
}

@Composable
private fun ItemListPopupDialog(
    title: String,
    description: String?,
    books: List<LibraryItem>,
    hostUrl: String,
    onDismiss: () -> Unit,
    onBookClick: (LibraryItem) -> Unit
) {
    val firstFocusRequester = remember { FocusRequester() }
    LaunchedEffect(books) {
        if (books.isNotEmpty()) {
            delay(100)
            try { firstFocusRequester.requestFocus() } catch (_: IllegalStateException) {}
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val coverBackdrop = books.firstOrNull()?.let { "$hostUrl/api/items/${it.id}/cover" }
            if (coverBackdrop != null) {
                Image(
                    painter = rememberAsyncImagePainter(coverBackdrop),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize().blur(50.dp),
                    contentScale = ContentScale.Crop,
                    alpha = 0.3f
                )
            }

            Card(
                modifier = Modifier.fillMaxWidth(0.76f).fillMaxHeight(0.84f),
                shape = RoundedCornerShape(24.dp),
                elevation = CardDefaults.cardElevation(defaultElevation = 16.dp)
            ) {
                Column(modifier = Modifier.padding(32.dp).fillMaxSize()) {
                    Text(text = title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    Text(
                        text = "${books.size} ${if (books.size == 1) "book" else "books"}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                    description?.takeIf { it.isNotBlank() }?.let { desc ->
                        Text(
                            text = desc,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        itemsIndexed(books, key = { idx, item -> "${item.id}_$idx" }) { index, book ->
                            var isFocused by remember { mutableStateOf(false) }
                            val coverUrl = book.media?.coverPath?.let { "$hostUrl/api/items/${book.id}/cover" }

                            Surface(
                                onClick = { onBookClick(book) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(if (index == 0) Modifier.focusRequester(firstFocusRequester) else Modifier)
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
                                    Box(
                                        modifier = Modifier.size(60.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surface),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (coverUrl != null) {
                                            Image(
                                                painter = rememberAsyncImagePainter(coverUrl),
                                                contentDescription = book.media?.metadata?.title,
                                                modifier = Modifier.fillMaxSize(),
                                                contentScale = ContentScale.Crop
                                            )
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = book.media?.metadata?.title ?: "Unknown",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Medium,
                                            color = if (isFocused) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        book.media?.metadata?.getAuthorDisplayName()?.let { auth ->
                                            Text(
                                                text = auth,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = if (isFocused) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    if (book.isFinished) {
                                        Icon(Icons.Default.Check, contentDescription = "Finished", tint = Color(0xFF2ECC71))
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
private fun EmptyTabPrompt(message: String, onOpenDrawer: (() -> Unit)?) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionLeft) {
                    onOpenDrawer?.invoke()
                    true
                } else false
            },
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(text = message, style = MaterialTheme.typography.bodyLarge, color = Color.White.copy(alpha = 0.75f))
            if (onOpenDrawer != null) {
                Button(onClick = onOpenDrawer) { Text("Open Menu") }
            }
        }
    }
}
