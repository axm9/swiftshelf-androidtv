package com.swiftshelf.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.swiftshelf.data.model.LibrarySummary
import kotlinx.coroutines.delay

@Composable
fun LibrarySelectionScreen(
    libraries: List<LibrarySummary>,
    selectedLibraryIds: Set<String>,
    onLibraryToggle: (String) -> Unit,
    onContinue: () -> Unit
) {
    val firstLibraryFocusRequester = remember { FocusRequester() }

    LaunchedEffect(libraries) {
        if (libraries.isNotEmpty()) {
            delay(100)
            try {
                firstLibraryFocusRequester.requestFocus()
            } catch (_: IllegalStateException) {
                // Not attached yet
            }
        }
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Card(
            modifier = Modifier
                .width(700.dp)
                .heightIn(max = 600.dp)
                .padding(48.dp),
            elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
        ) {
            Column(
                modifier = Modifier
                    .padding(32.dp)
                    .fillMaxWidth()
            ) {
                Text(
                    text = "Select Libraries",
                    style = MaterialTheme.typography.headlineMedium,
                    modifier = Modifier.padding(bottom = 24.dp)
                )

                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(libraries, key = { _, lib -> lib.id }) { index, library ->
                        LibrarySelectionRow(
                            library = library,
                            isSelected = selectedLibraryIds.contains(library.id),
                            focusRequester = if (index == 0) firstLibraryFocusRequester else null,
                            onToggle = { onLibraryToggle(library.id) }
                        )
                    }
                }

                var continueFocused by remember { mutableStateOf(false) }
                Button(
                    onClick = onContinue,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 24.dp)
                        .height(56.dp)
                        .onFocusChanged { continueFocused = it.isFocused },
                    enabled = selectedLibraryIds.isNotEmpty(),
                    border = if (continueFocused) BorderStroke(2.5.dp, Color.White) else null
                ) {
                    Text("Continue", style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}

@Composable
private fun LibrarySelectionRow(
    library: LibrarySummary,
    isSelected: Boolean,
    focusRequester: FocusRequester?,
    onToggle: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }

    Surface(
        onClick = onToggle,
        modifier = Modifier
            .fillMaxWidth()
            .then(focusRequester?.let { Modifier.focusRequester(it) } ?: Modifier)
            .onFocusChanged { isFocused = it.isFocused },
        color = when {
            isFocused -> MaterialTheme.colorScheme.primaryContainer
            isSelected -> MaterialTheme.colorScheme.secondaryContainer
            else -> MaterialTheme.colorScheme.surfaceVariant
        },
        border = if (isFocused) BorderStroke(2.5.dp, Color.White) else null,
        shape = MaterialTheme.shapes.medium
    ) {
        Row(
            modifier = Modifier
                .padding(16.dp)
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = isSelected,
                onCheckedChange = null
            )

            Spacer(modifier = Modifier.width(16.dp))

            Column {
                Text(
                    text = library.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (isFocused) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                )
                if (!library.mediaType.isNullOrBlank()) {
                    Text(
                        text = library.mediaType,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isFocused) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
