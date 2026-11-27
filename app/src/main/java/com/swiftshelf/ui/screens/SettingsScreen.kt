package com.swiftshelf.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.swiftshelf.R
import com.swiftshelf.SwiftShelfViewModel
import com.swiftshelf.data.model.AudioOutputMode
import com.swiftshelf.data.model.LibrarySummary
import com.swiftshelf.data.model.ServerProfile
import kotlinx.coroutines.delay
import java.util.Locale

@Composable
fun SettingsScreen(
    servers: List<ServerProfile>,
    activeServer: ServerProfile?,
    itemLimit: Int,
    progressBarColor: String,
    preferredPlaybackSpeed: Float,
    oledBlackoutMinutes: Int,
    skipBackwardSeconds: Int,
    skipForwardSeconds: Int,
    audioOutputMode: AudioOutputMode = AudioOutputMode.AUTO,
    skipSilenceEnabled: Boolean = false,
    speechBoostDb: Int = 0,
    autoPlayNextInSeries: Boolean = true,
    libraries: List<LibrarySummary>,
    selectedLibraryIds: Set<String>,
    onSelectServer: (String) -> Unit,
    onAddServer: () -> Unit,
    onRemoveServer: (String) -> Unit,
    onItemLimitChange: (Int) -> Unit,
    onProgressBarColorChange: (String) -> Unit,
    onPlaybackSpeedChange: (Float) -> Unit,
    onOledBlackoutChange: (Int) -> Unit,
    onSkipBackwardChange: (Int) -> Unit,
    onSkipForwardChange: (Int) -> Unit,
    onAudioOutputModeChange: (AudioOutputMode) -> Unit = {},
    onSkipSilenceChange: (Boolean) -> Unit = {},
    onSpeechBoostChange: (Int) -> Unit = {},
    onAutoPlayNextInSeriesChange: (Boolean) -> Unit = {},
    onLibraryToggle: (String) -> Unit,
    onLogout: () -> Unit,
    onDismiss: () -> Unit
) {
    val firstFocusRequester = remember { FocusRequester() }
    var showColorDialog by remember { mutableStateOf(false) }
    var showLibraryDialog by remember { mutableStateOf(false) }
    var showServerDialog by remember { mutableStateOf(false) }
    var showAudioOutputDialog by remember { mutableStateOf(false) }

    val isPassthrough = audioOutputMode == AudioOutputMode.PASSTHROUGH

    LaunchedEffect(Unit) {
        delay(100)
        try {
            firstFocusRequester.requestFocus()
        } catch (_: IllegalStateException) {
            // Dialog content not attached yet
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.settings),
                style = MaterialTheme.typography.headlineMedium
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Servers management / switcher
                SettingDropdownRow(
                    label = "Servers",
                    value = buildString {
                        append(activeServer?.displayName ?: "None")
                        if (servers.size > 1) append(" (${servers.size})")
                    },
                    onClick = { showServerDialog = true },
                    focusRequester = firstFocusRequester
                )

                SettingDropdownRow(
                    label = "Libraries",
                    value = "${selectedLibraryIds.size} selected",
                    onClick = { showLibraryDialog = true }
                )

                SettingDropdownRow(
                    label = "Audio Output (Soundbar)",
                    value = audioOutputMode.displayName,
                    onClick = { showAudioOutputDialog = true }
                )

                SettingToggleRow(
                    label = "Skip Silence",
                    subtitle = if (isPassthrough) "Bypassed in Passthrough mode" else "Trim long pauses during narration",
                    checked = skipSilenceEnabled && !isPassthrough,
                    enabled = !isPassthrough,
                    onToggle = { onSkipSilenceChange(!skipSilenceEnabled) }
                )

                val boostPresets = listOf(0, 3, 6, 9)
                SettingRow(
                    label = "Speech Boost",
                    value = when {
                        isPassthrough -> "Bypassed"
                        speechBoostDb <= 0 -> "Off"
                        else -> "+${speechBoostDb}dB"
                    },
                    enabled = !isPassthrough,
                    onDecrease = {
                        val idx = boostPresets.indexOf(speechBoostDb).takeIf { it >= 0 } ?: 0
                        if (idx > 0) onSpeechBoostChange(boostPresets[idx - 1])
                    },
                    onIncrease = {
                        val idx = boostPresets.indexOf(speechBoostDb).takeIf { it >= 0 } ?: 0
                        if (idx < boostPresets.lastIndex) onSpeechBoostChange(boostPresets[idx + 1])
                    }
                )

                SettingToggleRow(
                    label = "Auto-Play Next in Series",
                    subtitle = "Advance automatically when a book finishes",
                    checked = autoPlayNextInSeries,
                    enabled = true,
                    onToggle = { onAutoPlayNextInSeriesChange(!autoPlayNextInSeries) }
                )

                SettingRow(
                    label = "Default Playback Speed",
                    value = "${String.format(Locale.US, "%.1f", preferredPlaybackSpeed)}×",
                    onDecrease = {
                        onPlaybackSpeedChange(SwiftShelfViewModel.roundSpeed(preferredPlaybackSpeed - 0.1f))
                    },
                    onIncrease = {
                        onPlaybackSpeedChange(SwiftShelfViewModel.roundSpeed(preferredPlaybackSpeed + 0.1f))
                    }
                )

                val oledPresets = listOf(0, 1, 3, 5, 10)
                SettingRow(
                    label = "OLED Screen Off",
                    value = if (oledBlackoutMinutes <= 0) "Off" else "${oledBlackoutMinutes}m",
                    onDecrease = {
                        val idx = oledPresets.indexOf(oledBlackoutMinutes).takeIf { it >= 0 } ?: 3
                        if (idx > 0) onOledBlackoutChange(oledPresets[idx - 1])
                    },
                    onIncrease = {
                        val idx = oledPresets.indexOf(oledBlackoutMinutes).takeIf { it >= 0 } ?: 3
                        if (idx < oledPresets.lastIndex) onOledBlackoutChange(oledPresets[idx + 1])
                    }
                )

                val skipBackPresets = listOf(5, 10, 15, 30, 45, 60)
                SettingRow(
                    label = "Skip Back",
                    value = "${skipBackwardSeconds}s",
                    onDecrease = {
                        val idx = skipBackPresets.indexOf(skipBackwardSeconds).takeIf { it >= 0 } ?: 1
                        if (idx > 0) onSkipBackwardChange(skipBackPresets[idx - 1])
                    },
                    onIncrease = {
                        val idx = skipBackPresets.indexOf(skipBackwardSeconds).takeIf { it >= 0 } ?: 1
                        if (idx < skipBackPresets.lastIndex) onSkipBackwardChange(skipBackPresets[idx + 1])
                    }
                )

                val skipForwardPresets = listOf(10, 15, 30, 45, 60)
                SettingRow(
                    label = "Skip Forward",
                    value = "${skipForwardSeconds}s",
                    onDecrease = {
                        val idx = skipForwardPresets.indexOf(skipForwardSeconds).takeIf { it >= 0 } ?: 2
                        if (idx > 0) onSkipForwardChange(skipForwardPresets[idx - 1])
                    },
                    onIncrease = {
                        val idx = skipForwardPresets.indexOf(skipForwardSeconds).takeIf { it >= 0 } ?: 2
                        if (idx < skipForwardPresets.lastIndex) onSkipForwardChange(skipForwardPresets[idx + 1])
                    }
                )

                SettingRow(
                    label = "Carousel Items",
                    value = itemLimit.toString(),
                    onDecrease = { if (itemLimit > 5) onItemLimitChange(itemLimit - 5) },
                    onIncrease = { if (itemLimit < 50) onItemLimitChange(itemLimit + 5) }
                )

                SettingColorRow(
                    label = "Progress Bar Color",
                    value = progressBarColor,
                    color = getColorForName(progressBarColor),
                    onClick = { showColorDialog = true }
                )
            }
        },
        confirmButton = {
            var doneFocused by remember { mutableStateOf(false) }
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.onFocusChanged { doneFocused = it.isFocused },
                border = if (doneFocused) BorderStroke(2.dp, Color.White) else null
            ) {
                Text("Done")
            }
        },
        dismissButton = {
            var logoutFocused by remember { mutableStateOf(false) }
            TextButton(
                onClick = onLogout,
                modifier = Modifier.onFocusChanged { logoutFocused = it.isFocused },
                colors = ButtonDefaults.textButtonColors(
                    contentColor = MaterialTheme.colorScheme.error
                ),
                border = if (logoutFocused) BorderStroke(2.dp, MaterialTheme.colorScheme.error) else null
            ) {
                Text(if (servers.size > 1) "Logout All" else stringResource(R.string.logout))
            }
        }
    )

    if (showAudioOutputDialog) {
        AlertDialog(
            onDismissRequest = { showAudioOutputDialog = false },
            title = { Text("Soundbar / Audio Output") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AudioOutputMode.entries.forEach { mode ->
                        var itemFocused by remember { mutableStateOf(false) }
                        val isSelected = mode == audioOutputMode
                        Surface(
                            onClick = {
                                onAudioOutputModeChange(mode)
                                showAudioOutputDialog = false
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .onFocusChanged { itemFocused = it.isFocused },
                            color = when {
                                itemFocused -> MaterialTheme.colorScheme.primaryContainer
                                isSelected -> MaterialTheme.colorScheme.secondaryContainer
                                else -> MaterialTheme.colorScheme.surfaceVariant
                            },
                            border = if (itemFocused) BorderStroke(2.dp, Color.White) else null,
                            shape = MaterialTheme.shapes.medium
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = mode.displayName,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = mode.subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (isSelected) {
                                    Icon(
                                        Icons.Default.Check,
                                        contentDescription = "Selected",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAudioOutputDialog = false }) {
                    Text("Close")
                }
            }
        )
    }

    if (showServerDialog) {
        ServerSwitcherDialog(
            servers = servers,
            activeServerId = activeServer?.id,
            onSelectServer = { serverId ->
                showServerDialog = false
                onDismiss()
                onSelectServer(serverId)
            },
            onAddServer = {
                showServerDialog = false
                onDismiss()
                onAddServer()
            },
            onRemoveServer = onRemoveServer,
            onDismiss = { showServerDialog = false }
        )
    }

    if (showColorDialog) {
        val colorOptions = listOf("Yellow", "Red", "Green", "Blue", "Purple", "Orange", "Pink", "Teal")
        AlertDialog(
            onDismissRequest = { showColorDialog = false },
            title = { Text("Progress Bar Color") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    colorOptions.chunked(2).forEach { rowColors ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowColors.forEach { colorName ->
                                var itemFocused by remember { mutableStateOf(false) }
                                Surface(
                                    onClick = {
                                        onProgressBarColorChange(colorName)
                                        showColorDialog = false
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .onFocusChanged { itemFocused = it.isFocused },
                                    color = when {
                                        itemFocused -> MaterialTheme.colorScheme.primaryContainer
                                        colorName == progressBarColor -> MaterialTheme.colorScheme.secondaryContainer
                                        else -> MaterialTheme.colorScheme.surfaceVariant
                                    },
                                    border = if (itemFocused) BorderStroke(2.dp, Color.White) else null,
                                    shape = MaterialTheme.shapes.medium
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(20.dp)
                                                .clip(CircleShape)
                                                .background(getColorForName(colorName))
                                        )
                                        Text(
                                            text = colorName,
                                            style = MaterialTheme.typography.bodyMedium,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (colorName == progressBarColor) {
                                            Icon(
                                                Icons.Default.Check,
                                                contentDescription = "Selected",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                            if (rowColors.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showColorDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showLibraryDialog) {
        AlertDialog(
            onDismissRequest = { showLibraryDialog = false },
            title = { Text("Select Libraries") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (libraries.isEmpty()) {
                        Text(
                            text = "No libraries available",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        libraries.forEach { library ->
                            val isSelected = selectedLibraryIds.contains(library.id)
                            var itemFocused by remember { mutableStateOf(false) }
                            Surface(
                                onClick = { onLibraryToggle(library.id) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .onFocusChanged { itemFocused = it.isFocused },
                                color = when {
                                    itemFocused -> MaterialTheme.colorScheme.primaryContainer
                                    isSelected -> MaterialTheme.colorScheme.secondaryContainer
                                    else -> MaterialTheme.colorScheme.surface
                                },
                                border = if (itemFocused) BorderStroke(2.dp, Color.White) else null,
                                shape = MaterialTheme.shapes.medium
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Checkbox(
                                        checked = isSelected,
                                        onCheckedChange = null
                                    )
                                    Text(
                                        text = library.name,
                                        style = MaterialTheme.typography.bodyLarge,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showLibraryDialog = false }) {
                    Text("Done")
                }
            }
        )
    }
}

@Composable
private fun SettingToggleRow(
    label: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    Surface(
        onClick = onToggle,
        enabled = enabled,
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { isFocused = it.isFocused },
        color = if (isFocused) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (enabled) 1f else 0.45f),
        border = if (isFocused) BorderStroke(2.dp, Color.White) else null,
        shape = MaterialTheme.shapes.small
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.5f)
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (enabled) 0.85f else 0.5f)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Switch(
                checked = checked,
                onCheckedChange = null,
                enabled = enabled
            )
        }
    }
}

@Composable
private fun SettingRow(
    label: String,
    value: String,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
    enabled: Boolean = true,
    focusRequester: FocusRequester? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.5f)
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            StepperIconButton(
                icon = Icons.Default.Remove,
                contentDescription = "Decrease",
                enabled = enabled,
                onClick = onDecrease,
                modifier = focusRequester?.let { Modifier.focusRequester(it) } ?: Modifier
            )

            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.5f),
                modifier = Modifier.widthIn(min = 66.dp),
                textAlign = TextAlign.Center
            )

            StepperIconButton(
                icon = Icons.Default.Add,
                contentDescription = "Increase",
                enabled = enabled,
                onClick = onIncrease
            )
        }
    }
}

@Composable
private fun StepperIconButton(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isFocused by remember { mutableStateOf(false) }

    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .size(38.dp)
            .onFocusChanged { isFocused = it.isFocused },
        shape = CircleShape,
        color = when {
            !enabled -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
            isFocused -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.surfaceVariant
        },
        border = if (isFocused && enabled) BorderStroke(2.dp, Color.White) else null
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = when {
                    !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                    isFocused -> MaterialTheme.colorScheme.onPrimary
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun SettingDropdownRow(
    label: String,
    value: String,
    onClick: () -> Unit,
    focusRequester: FocusRequester? = null
) {
    var isFocused by remember { mutableStateOf(false) }
    Surface(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .then(focusRequester?.let { Modifier.focusRequester(it) } ?: Modifier)
            .onFocusChanged { isFocused = it.isFocused },
        color = if (isFocused) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        border = if (isFocused) BorderStroke(2.dp, Color.White) else null,
        shape = MaterialTheme.shapes.small
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Icon(
                    Icons.Default.ArrowDropDown,
                    contentDescription = "Select"
                )
            }
        }
    }
}

@Composable
private fun SettingColorRow(
    label: String,
    value: String,
    color: Color,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    Surface(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { isFocused = it.isFocused },
        color = if (isFocused) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        border = if (isFocused) BorderStroke(2.dp, Color.White) else null,
        shape = MaterialTheme.shapes.small
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(color)
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Icon(
                    Icons.Default.ArrowDropDown,
                    contentDescription = "Select"
                )
            }
        }
    }
}

private fun getColorForName(name: String): Color {
    return when (name) {
        "Yellow" -> Color.Yellow
        "Red" -> Color.Red
        "Green" -> Color.Green
        "Blue" -> Color.Blue
        "Purple" -> Color(0xFFBB86FC)
        "Orange" -> Color(0xFFFF9800)
        "Pink" -> Color(0xFFE91E63)
        "Teal" -> Color(0xFF009688)
        else -> Color.Yellow
    }
}
