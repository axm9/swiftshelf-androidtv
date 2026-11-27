package com.swiftshelf.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.swiftshelf.R
import com.swiftshelf.data.model.ServerProfile
import com.swiftshelf.data.network.RetrofitClient
import kotlinx.coroutines.delay

enum class AuthType(val displayName: String) {
    API_KEY("API Key"),
    USERNAME_PASSWORD("Username / Password")
}

@Composable
fun LoginScreen(
    serverName: String,
    hostUrl: String,
    autoDefaultLocalPort: Boolean,
    apiKey: String,
    username: String,
    password: String,
    authType: AuthType,
    isLoading: Boolean,
    isAddingServer: Boolean,
    savedServers: List<ServerProfile>,
    activeServerId: String?,
    errorMessage: String?,
    onServerNameChange: (String) -> Unit,
    onHostUrlChange: (String) -> Unit,
    onAutoDefaultLocalPortChange: (Boolean) -> Unit,
    onApiKeyChange: (String) -> Unit,
    onUsernameChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onAuthTypeChange: (AuthType) -> Unit,
    onConnectClick: () -> Unit,
    onCancelAddServer: () -> Unit,
    onSwitchSavedServer: (String) -> Unit,
    onRemoveSavedServer: (String) -> Unit
) {
    var showAuthTypeDialog by remember { mutableStateOf(false) }
    var showSavedServersDialog by remember { mutableStateOf(false) }
    val initialFocusRequester = remember { FocusRequester() }

    if (isAddingServer) {
        BackHandler(enabled = !isLoading) {
            onCancelAddServer()
        }
    }

    LaunchedEffect(Unit) {
        delay(100)
        try {
            initialFocusRequester.requestFocus()
        } catch (_: IllegalStateException) {
            // Not attached yet
        }
    }

    val resolvedPreviewUrl = remember(hostUrl, autoDefaultLocalPort) {
        RetrofitClient.normalizeHostUrl(hostUrl, autoDefaultLocalPort)
    }

    // Positioned at TopCenter in a compact landscape card (~300dp tall) so the entire form
    // stays cleanly above the Android TV on-screen keyboard with zero scroll/pan jitter.
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 20.dp, start = 24.dp, end = 24.dp),
        contentAlignment = Alignment.TopCenter
    ) {
        Card(
            modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth(),
            elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
        ) {
            Column(
                modifier = Modifier
                    .padding(horizontal = 24.dp, vertical = 18.dp)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Header row: Title + Auth Type dropdown + Saved Servers button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isAddingServer) "Add Server" else "SwiftShelf",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (savedServers.isNotEmpty() && !isAddingServer) {
                            var switchFocused by remember { mutableStateOf(false) }
                            OutlinedButton(
                                onClick = { showSavedServersDialog = true },
                                enabled = !isLoading,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .height(38.dp)
                                    .onFocusChanged { switchFocused = it.isFocused },
                                border = BorderStroke(
                                    width = if (switchFocused) 2.5.dp else 1.dp,
                                    color = if (switchFocused) Color.White else MaterialTheme.colorScheme.outline
                                )
                            ) {
                                Icon(Icons.Default.Dns, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Servers (${savedServers.size})", style = MaterialTheme.typography.labelLarge)
                            }
                        }

                        var authTypeFocused by remember { mutableStateOf(false) }
                        Surface(
                            onClick = { if (!isLoading) showAuthTypeDialog = true },
                            modifier = Modifier
                                .height(38.dp)
                                .focusRequester(initialFocusRequester)
                                .onFocusChanged { authTypeFocused = it.isFocused },
                            shape = MaterialTheme.shapes.small,
                            color = if (authTypeFocused) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                            border = if (authTypeFocused) BorderStroke(2.dp, Color.White) else null
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = authType.displayName,
                                    style = MaterialTheme.typography.labelLarge
                                )
                                Icon(
                                    Icons.Default.ArrowDropDown,
                                    contentDescription = "Select auth type",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                // Row 1: Server Name (optional) + Host URL side by side
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedTextField(
                        value = serverName,
                        onValueChange = onServerNameChange,
                        label = { Text("Server Name (optional)") },
                        placeholder = { Text("Home NAS") },
                        singleLine = true,
                        modifier = Modifier.weight(0.36f),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        enabled = !isLoading
                    )

                    OutlinedTextField(
                        value = hostUrl,
                        onValueChange = onHostUrlChange,
                        label = { Text(stringResource(R.string.host_url)) },
                        placeholder = { Text("192.168.1.50 or https://abs.example.com") },
                        singleLine = true,
                        modifier = Modifier.weight(0.64f),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Uri,
                            autoCorrectEnabled = false,
                            imeAction = ImeAction.Next
                        ),
                        enabled = !isLoading
                    )
                }

                // Fixed-height row: auto :13378 toggle + single-line URL preview (never changes height while typing)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(34.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    var localPortToggleFocused by remember { mutableStateOf(false) }
                    Surface(
                        onClick = { if (!isLoading) onAutoDefaultLocalPortChange(!autoDefaultLocalPort) },
                        modifier = Modifier
                            .fillMaxHeight()
                            .onFocusChanged { localPortToggleFocused = it.isFocused },
                        shape = MaterialTheme.shapes.small,
                        color = if (localPortToggleFocused) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        border = if (localPortToggleFocused) BorderStroke(2.dp, Color.White) else null
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Checkbox(
                                checked = autoDefaultLocalPort,
                                onCheckedChange = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "Auto :${RetrofitClient.DEFAULT_ABS_PORT} for local IPs",
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1
                            )
                        }
                    }

                    Text(
                        text = if (resolvedPreviewUrl.isNotEmpty()) {
                            "→ $resolvedPreviewUrl"
                        } else {
                            "Local IPs default to http://…:${RetrofitClient.DEFAULT_ABS_PORT}"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }

                // Row 2: Credentials (single row for both API Key and Username/Password)
                when (authType) {
                    AuthType.API_KEY -> {
                        OutlinedTextField(
                            value = apiKey,
                            onValueChange = onApiKeyChange,
                            label = { Text(stringResource(R.string.api_key)) },
                            placeholder = { Text("Your API Key") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth(),
                            keyboardOptions = KeyboardOptions(
                                autoCorrectEnabled = false,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(
                                onDone = { if (!isLoading) onConnectClick() }
                            ),
                            enabled = !isLoading
                        )
                    }

                    AuthType.USERNAME_PASSWORD -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            OutlinedTextField(
                                value = username,
                                onValueChange = onUsernameChange,
                                label = { Text("Username") },
                                placeholder = { Text("Your username") },
                                singleLine = true,
                                modifier = Modifier.weight(0.45f),
                                keyboardOptions = KeyboardOptions(
                                    autoCorrectEnabled = false,
                                    imeAction = ImeAction.Next
                                ),
                                enabled = !isLoading
                            )
                            OutlinedTextField(
                                value = password,
                                onValueChange = onPasswordChange,
                                label = { Text("Password") },
                                placeholder = { Text("Your password") },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                modifier = Modifier.weight(0.55f),
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Password,
                                    autoCorrectEnabled = false,
                                    imeAction = ImeAction.Done
                                ),
                                keyboardActions = KeyboardActions(
                                    onDone = { if (!isLoading) onConnectClick() }
                                ),
                                enabled = !isLoading
                            )
                        }
                    }
                }

                // Error line (only shown on error, capped to 2 lines)
                if (errorMessage != null) {
                    Text(
                        text = errorMessage,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                val canConnect = when (authType) {
                    AuthType.API_KEY -> hostUrl.isNotBlank() && apiKey.isNotBlank()
                    AuthType.USERNAME_PASSWORD -> hostUrl.isNotBlank() && username.isNotBlank() && password.isNotBlank()
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (isAddingServer) {
                        var cancelFocused by remember { mutableStateOf(false) }
                        OutlinedButton(
                            onClick = onCancelAddServer,
                            enabled = !isLoading,
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .onFocusChanged { cancelFocused = it.isFocused },
                            border = BorderStroke(
                                width = if (cancelFocused) 2.5.dp else 1.dp,
                                color = if (cancelFocused) Color.White else MaterialTheme.colorScheme.outline
                            )
                        ) {
                            Text("Cancel", style = MaterialTheme.typography.titleMedium)
                        }
                    }

                    var connectFocused by remember { mutableStateOf(false) }
                    Button(
                        onClick = onConnectClick,
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .onFocusChanged { connectFocused = it.isFocused },
                        enabled = !isLoading && canConnect,
                        border = if (connectFocused) BorderStroke(2.5.dp, Color.White) else null
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp
                            )
                        } else {
                            Text(stringResource(R.string.connect), style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            }
        }
    }

    if (showAuthTypeDialog) {
        AlertDialog(
            onDismissRequest = { showAuthTypeDialog = false },
            title = { Text("Authentication Method") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AuthType.entries.forEach { type ->
                        var itemFocused by remember { mutableStateOf(false) }
                        Surface(
                            onClick = {
                                onAuthTypeChange(type)
                                showAuthTypeDialog = false
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .onFocusChanged { itemFocused = it.isFocused },
                            color = when {
                                itemFocused -> MaterialTheme.colorScheme.primaryContainer
                                type == authType -> MaterialTheme.colorScheme.secondaryContainer
                                else -> MaterialTheme.colorScheme.surface
                            },
                            border = if (itemFocused) BorderStroke(2.dp, Color.White) else null,
                            shape = MaterialTheme.shapes.medium
                        ) {
                            Text(
                                text = type.displayName,
                                modifier = Modifier.padding(16.dp),
                                style = MaterialTheme.typography.bodyLarge
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAuthTypeDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showSavedServersDialog) {
        ServerSwitcherDialog(
            servers = savedServers,
            activeServerId = activeServerId,
            onSelectServer = onSwitchSavedServer,
            onAddServer = { showSavedServersDialog = false },
            onRemoveServer = onRemoveSavedServer,
            onDismiss = { showSavedServersDialog = false }
        )
    }
}
