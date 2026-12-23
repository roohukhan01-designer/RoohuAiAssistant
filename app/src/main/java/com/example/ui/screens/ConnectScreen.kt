package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.UserPreferences
import com.example.data.PairedDeviceEntity
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.PanelCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.SubScreenTopBar
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import com.example.viewmodel.PairingCodeSession

@Composable
fun ConnectScreen(
    preferences: UserPreferences,
    devices: List<PairedDeviceEntity>,
    pairingSession: PairingCodeSession?,
    onBack: () -> Unit,
    onGenerateCode: () -> Unit,
    onConfirmPair: (name: String, platform: String, code: String) -> Unit,
    onRevokeDevice: (PairedDeviceEntity) -> Unit,
    onUpdateSyncPrefs: (conv: Boolean, mem: Boolean, tasks: Boolean) -> Unit,
    onShowToast: (String) -> Unit,
) {
    BackHandler(onBack = onBack)
    val clipboard = LocalClipboardManager.current
    var showConfirmPair by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
        ) {
            SubScreenTopBar(
                title = "Connect",
                subtitle = "Short-lived pairing & sync category controls",
                onBack = onBack
            )

            LazyColumn(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    PanelCard(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest) {
                        Text(
                            text = "Honest sync status: This Android build implements the single-use pairing code generator, revocable credential registry, and sync category filters. Live Windows ↔ Android relay transfer requires pairing with the companion desktop service.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Short-lived pairing token card
                item {
                    SectionHeader(title = "Device pairing")
                    PanelCard {
                        if (pairingSession == null) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Rounded.QrCode2,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(32.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Pair a companion device", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "Generate a 2-minute, single-use 6-digit code. Tokens cannot be reused.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            Button(
                                onClick = onGenerateCode,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("generate_pairing_code_button")
                            ) {
                                Text("Generate pairing code")
                            }
                        } else {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                StatusPill("EXPIRES IN ${pairingSession.remainingSeconds}S", MaterialTheme.colorScheme.primary)
                                Spacer(modifier = Modifier.height(10.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = pairingSession.code.chunked(3).joinToString(" "),
                                        fontFamily = JetBrainsMonoFamily,
                                        fontSize = 32.sp,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    IconButton(onClick = {
                                        clipboard.setText(AnnotatedString(pairingSession.code))
                                        onShowToast("Pairing code copied.")
                                    }) {
                                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy pairing code")
                                    }
                                }
                                Spacer(modifier = Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(onClick = onGenerateCode) { Text("Regenerate") }
                                    Button(onClick = { showConfirmPair = true }) { Text("Confirm Pairing") }
                                }
                            }
                        }
                    }
                }

                // Selective sync categories
                item {
                    SectionHeader(title = "Selective sync categories")
                    PanelCard(contentPadding = 12.dp) {
                        SyncToggleRow(
                            label = "Conversations",
                            checked = preferences.syncConversations,
                            onChange = { onUpdateSyncPrefs(it, preferences.syncMemories, preferences.syncTasks) }
                        )
                        SyncToggleRow(
                            label = "Approved memories",
                            checked = preferences.syncMemories,
                            onChange = { onUpdateSyncPrefs(preferences.syncConversations, it, preferences.syncTasks) }
                        )
                        SyncToggleRow(
                            label = "Tasks & reminders",
                            checked = preferences.syncTasks,
                            onChange = { onUpdateSyncPrefs(preferences.syncConversations, preferences.syncMemories, it) }
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Provider API keys are never synced to paired devices. Conflicts are flagged explicitly rather than silently overwritten.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                item { SectionHeader(title = "Paired devices (${devices.size})") }

                if (devices.isEmpty()) {
                    item {
                        EmptyStatePanel(
                            icon = Icons.Rounded.Devices,
                            title = "No paired devices yet",
                            message = "Generate a short-lived pairing code above to register a Windows or Android companion."
                        )
                    }
                } else {
                    items(devices, key = { it.id }) { dev ->
                        val isPaired = dev.pairingState == "paired"
                        PanelCard(contentPadding = 14.dp) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (dev.platform == "Windows") Icons.Rounded.DesktopWindows else Icons.Rounded.Devices,
                                    contentDescription = null,
                                    tint = if (isPaired) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(26.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(dev.deviceName, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "${dev.platform} · ${dev.tokenId} · ${formatShortTime(dev.lastSeenAt)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                StatusPill(
                                    if (isPaired) "PAIRED" else "REVOKED",
                                    if (isPaired) StatusSuccess else StatusError
                                )
                                if (isPaired) {
                                    IconButton(onClick = { onRevokeDevice(dev) }) {
                                        Icon(
                                            Icons.Rounded.Block,
                                            contentDescription = "Revoke device",
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showConfirmPair && pairingSession != null) {
        ConfirmPairDialog(
            expectedHint = "Enter active 6-digit code",
            onDismiss = { showConfirmPair = false },
            onConfirm = { name, platform, code ->
                showConfirmPair = false
                onConfirmPair(name, platform, code)
            }
        )
    }
}

@Composable
private fun SyncToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun ConfirmPairDialog(
    expectedHint: String,
    onDismiss: () -> Unit,
    onConfirm: (name: String, platform: String, code: String) -> Unit
) {
    var name by remember { mutableStateOf("Windows Workstation") }
    var platform by remember { mutableStateOf("Windows") }
    var code by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("Confirm device pairing") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Device name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Windows", "Android").forEach { p ->
                        FilterChip(selected = platform == p, onClick = { platform = p }, label = { Text(p) })
                    }
                }
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it },
                    label = { Text(expectedHint) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(name, platform, code) },
                enabled = code.trim().length == 6
            ) { Text("Pair") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
