package com.swiftshelf.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.swiftshelf.data.model.ServerProfile
import kotlinx.coroutines.delay

@Composable
fun ServerSwitcherDialog(
    servers: List<ServerProfile>,
    activeServerId: String?,
    onSelectServer: (String) -> Unit,
    onAddServer: () -> Unit,
    onRemoveServer: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val firstFocusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        delay(100)
        try {
            firstFocusRequester.requestFocus()
        } catch (_: IllegalStateException) {
            // Not attached yet
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.Default.Dns, contentDescription = null)
                Text("Servers", style = MaterialTheme.typography.headlineSmall)
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .widthIn(min = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (servers.isEmpty()) {
                    Text(
                        text = "No saved servers",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    servers.forEachIndexed { index, server ->
                        val isActive = server.id == activeServerId
                        ServerProfileRow(
                            server = server,
                            isActive = isActive,
                            focusRequester = if (index == 0) firstFocusRequester else null,
                            onSelect = {
                                onSelectServer(server.id)
                                onDismiss()
                            },
                            onRemove = { onRemoveServer(server.id) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                var addFocused by remember { mutableStateOf(false) }
                Button(
                    onClick = {
                        onDismiss()
                        onAddServer()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .then(if (servers.isEmpty()) Modifier.focusRequester(firstFocusRequester) else Modifier)
                        .onFocusChanged { addFocused = it.isFocused },
                    border = if (addFocused) BorderStroke(2.5.dp, Color.White) else null
                ) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Add Server")
                }
            }
        },
        confirmButton = {
            var closeFocused by remember { mutableStateOf(false) }
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.onFocusChanged { closeFocused = it.isFocused },
                border = if (closeFocused) BorderStroke(2.dp, Color.White) else null
            ) {
                Text("Close")
            }
        }
    )
}

@Composable
private fun ServerProfileRow(
    server: ServerProfile,
    isActive: Boolean,
    focusRequester: FocusRequester?,
    onSelect: () -> Unit,
    onRemove: () -> Unit
) {
    var rowFocused by remember { mutableStateOf(false) }
    var deleteFocused by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            onClick = onSelect,
            modifier = Modifier
                .weight(1f)
                .then(focusRequester?.let { Modifier.focusRequester(it) } ?: Modifier)
                .onFocusChanged { rowFocused = it.isFocused },
            shape = RoundedCornerShape(10.dp),
            color = when {
                rowFocused -> MaterialTheme.colorScheme.primaryContainer
                isActive -> MaterialTheme.colorScheme.secondaryContainer
                else -> MaterialTheme.colorScheme.surfaceVariant
            },
            border = if (rowFocused) BorderStroke(2.dp, Color.White) else null
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = server.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = buildString {
                            append(server.hostUrl)
                            server.username?.takeIf { it.isNotBlank() }?.let { append(" • $it") }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (isActive) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(
                        Icons.Default.Check,
                        contentDescription = "Active Server",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        Surface(
            onClick = onRemove,
            modifier = Modifier
                .size(44.dp)
                .onFocusChanged { deleteFocused = it.isFocused },
            shape = RoundedCornerShape(10.dp),
            color = if (deleteFocused) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.surfaceVariant,
            border = if (deleteFocused) BorderStroke(2.dp, Color.White) else null
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                Icon(
                    Icons.Default.Delete,
                    contentDescription = "Remove ${server.displayName}",
                    tint = if (deleteFocused) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
