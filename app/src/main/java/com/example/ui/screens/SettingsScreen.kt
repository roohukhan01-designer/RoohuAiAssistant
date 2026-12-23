package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.core.UserPreferences
import com.example.ui.components.PanelCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.SubScreenTopBar
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning

@Composable
fun SettingsScreen(
    preferences: UserPreferences,
    voiceProfileLabel: String,
    isWakeServiceRunning: Boolean,
    onBack: () -> Unit,
    onUpdatePrefs: ((UserPreferences) -> UserPreferences) -> Unit,
    onToggleWakeService: (Boolean) -> Unit,
    onTestVoice: (String) -> Unit,
    onExportBackup: (android.net.Uri) -> Unit,
    onImportBackup: (android.net.Uri) -> Unit,
    onClearAllData: () -> Unit,
    onShowToast: (String) -> Unit,
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    var showEraseDialog by remember { mutableStateOf(false) }
    var displayNameDraft by remember(preferences.displayName) { mutableStateOf(preferences.displayName) }

    val hasMicPerm = ContextCompat.checkSelfPermission(
        context, Manifest.permission.RECORD_AUDIO
    ) == PackageManager.PERMISSION_GRANTED

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) onExportBackup(uri)
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onImportBackup(uri)
    }

    val wakePermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val micOk = grants[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (micOk) onToggleWakeService(true)
        else onShowToast("Microphone permission is required for hands-free \"Roohu\" wake.")
    }

    fun requestWakeToggle(enable: Boolean) {
        if (!enable) {
            onToggleWakeService(false)
            return
        }
        val perms = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (perms.all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }) {
            onToggleWakeService(true)
        } else {
            wakePermLauncher.launch(perms.toTypedArray())
        }
    }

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
                title = "Settings & Privacy",
                subtitle = "Local-first controls, permissions & backup",
                onBack = onBack
            )

            LazyColumn(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    SectionHeader(title = "Profile (local only)")
                    PanelCard {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = displayNameDraft,
                                onValueChange = { displayNameDraft = it },
                                label = { Text("Display name") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            Button(onClick = {
                                onUpdatePrefs { it.copy(displayName = displayNameDraft) }
                            }) { Text("Save") }
                        }
                    }
                }

                item {
                    SectionHeader(title = "Permission policy level")
                    PanelCard {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(
                                1 to "L1 Read-only",
                                2 to "L2 Assisted",
                                3 to "L3 Approved"
                            ).forEach { (lvl, label) ->
                                FilterChip(
                                    selected = preferences.permissionLevel == lvl,
                                    onClick = { onUpdatePrefs { it.copy(permissionLevel = lvl) } },
                                    label = { Text(label) }
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = when (preferences.permissionLevel) {
                                1 -> "Blocks all AI/workflow data mutations. Summaries and Q&A only."
                                3 -> "Runs explicitly allowlisted actions with audit logging and confirmation."
                                else -> "Prepares drafts and requires explicit approval before changing data."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                item {
                    SectionHeader(title = "Appearance & behavior")
                    PanelCard(contentPadding = 12.dp) {
                        SettingSwitchRow(
                            title = "Graphite dark theme",
                            subtitle = "Matches the blueprint #171820 palette",
                            checked = preferences.darkTheme,
                            onChange = { v -> onUpdatePrefs { it.copy(darkTheme = v) } }
                        )
                        SettingSwitchRow(
                            title = "Include approved memory in chat",
                            subtitle = "Shows which memories were used per response",
                            checked = preferences.sendMemoryContext,
                            onChange = { v -> onUpdatePrefs { it.copy(sendMemoryContext = v) } }
                        )
                        SettingSwitchRow(
                            title = "Spoken AI responses (TTS)",
                            subtitle = "Read completed assistant replies aloud",
                            checked = preferences.ttsEnabled,
                            onChange = { v -> onUpdatePrefs { it.copy(ttsEnabled = v) } }
                        )
                        SettingSwitchRow(
                            title = "Reduced motion",
                            subtitle = "Disables pulsing core animation",
                            checked = preferences.reducedMotion,
                            onChange = { v -> onUpdatePrefs { it.copy(reducedMotion = v) } }
                        )
                    }
                }

                item {
                    SectionHeader(title = "Voice & Persona Studio")
                    PanelCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Locked voice profile", style = MaterialTheme.typography.titleSmall)
                            StatusPill(voiceProfileLabel, MaterialTheme.colorScheme.secondary)
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            "Uses one consistent voice timbre with locked pitch & cadence when switching seamlessly between English, Hindi & Urdu.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text("Spoken language", style = MaterialTheme.typography.labelLarge)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                "auto" to "Auto",
                                "en" to "English",
                                "hi" to "Hindi",
                                "ur" to "Urdu"
                            ).forEach { (code, label) ->
                                FilterChip(
                                    selected = preferences.voiceLanguage == code,
                                    onClick = { onUpdatePrefs { it.copy(voiceLanguage = code) } },
                                    label = { Text(label) },
                                    modifier = Modifier.testTag("settings_lang_$code")
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("Personality style", style = MaterialTheme.typography.labelLarge)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                "sweet_warm" to "Sweet & Warm",
                                "playful_witty" to "Playful & Witty",
                                "calm_clear" to "Calm & Clear"
                            ).forEach { (code, label) ->
                                FilterChip(
                                    selected = preferences.voiceStyle == code,
                                    onClick = { onUpdatePrefs { it.copy(voiceStyle = code) } },
                                    label = { Text(label) },
                                    modifier = Modifier.testTag("settings_style_$code")
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            "Pitch: ${"%.2f".format(preferences.voicePitch)}x",
                            style = MaterialTheme.typography.labelMedium
                        )
                        Slider(
                            value = preferences.voicePitch,
                            onValueChange = { v -> onUpdatePrefs { it.copy(voicePitch = v) } },
                            valueRange = 0.85f..1.25f
                        )
                        Text(
                            "Speed: ${"%.2f".format(preferences.voiceRate)}x",
                            style = MaterialTheme.typography.labelMedium
                        )
                        Slider(
                            value = preferences.voiceRate,
                            onValueChange = { v -> onUpdatePrefs { it.copy(voiceRate = v) } },
                            valueRange = 0.78f..1.2f
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text("Preview same voice across languages", style = MaterialTheme.typography.labelLarge)
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { onTestVoice("en") },
                                modifier = Modifier.weight(1f).testTag("settings_test_en")
                            ) { Text("Test EN") }
                            OutlinedButton(
                                onClick = { onTestVoice("hi") },
                                modifier = Modifier.weight(1f).testTag("settings_test_hi")
                            ) { Text("Test HI") }
                            OutlinedButton(
                                onClick = { onTestVoice("ur") },
                                modifier = Modifier.weight(1f).testTag("settings_test_ur")
                            ) { Text("Test UR") }
                        }
                    }
                }

                item {
                    SectionHeader(title = "Background assistant & quick access")
                    PanelCard(contentPadding = 12.dp) {
                        SettingSwitchRow(
                            title = "Always-on \"Roohu\" wake",
                            subtitle = "Foreground microphone listener with persistent notification (Talk Now & Stop controls)",
                            checked = isWakeServiceRunning,
                            onChange = { requestWakeToggle(it) }
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            "Quick Settings tile: Swipe down from the top of your screen, edit tiles, and add \"Ask Roohu\" to wake Live Voice over any app without opening the launcher.\n\nAndroid safety: SMS, WhatsApp drafts, and Calls open pre-filled system screens for one-tap confirmation — no silent unauthorized actions.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                item {
                    SectionHeader(title = "Runtime permissions")
                    PanelCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text("Microphone (Voice & Wake)", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    if (isWakeServiceRunning) "Active with visible foreground notification"
                                    else "Used only when talking or wake toggle is enabled",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            StatusPill(
                                if (hasMicPerm) "GRANTED" else "ASK ON TAP",
                                if (hasMicPerm) StatusSuccess else StatusWarning
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Storage scanning", style = MaterialTheme.typography.titleSmall)
                            StatusPill("DISABLED (PICKER)", StatusSuccess)
                        }
                    }
                }

                item {
                    SectionHeader(title = "Backup & recovery")
                    PanelCard {
                        Text(
                            "Exports conversations, memories, tasks, and workflows as JSON. API keys in Android Keystore are strictly excluded.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { exportLauncher.launch("roohu_ai_os_backup.json") },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("settings_export_backup")
                            ) { Text("Export JSON") }
                            OutlinedButton(
                                onClick = { importLauncher.launch(arrayOf("application/json")) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("settings_import_backup")
                            ) { Text("Restore JSON") }
                        }
                    }
                }

                item {
                    SectionHeader(title = "Data reset")
                    PanelCard(borderColor = StatusError.copy(alpha = 0.5f)) {
                        Text(
                            "Erase all local Room records and Android Keystore provider keys on this device.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = { showEraseDialog = true },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = StatusError),
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Clear all local data") }
                    }
                }

                item {
                    SectionHeader(title = "Release 1.0 status")
                    PanelCard(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest) {
                        Text("Roohu AI OS · v1.0", style = MaterialTheme.typography.titleSmall)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            "Working: Persistent Room chat & app-action history, streaming Gemini AI via Firebase AI Logic with App Check & failover, Roohu Live animated voice assistant, foreground \"Roohu\" wake service, Quick Settings tile, real Android device intents (apps, browser, WhatsApp/SMS composer, dialer, alarms, timers, torch, settings), locked EN/HI/UR warm voice profile, BYOK Keystore adapters, Memory, SAF Files, Code/Creative/Daily, Automate workflows, and JSON backup/restore.\n\nScope note: Cross-device live relay sync requires a companion Windows desktop service.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }

    if (showEraseDialog) {
        AlertDialog(
            onDismissRequest = { showEraseDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Erase all local data?") },
            text = {
                Text(
                    "This permanently deletes local chats, memories, tasks, indexed file metadata, workflows, and stored Keystore API keys.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showEraseDialog = false
                        onClearAllData()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StatusError)
                ) { Text("Erase everything") }
            },
            dismissButton = {
                TextButton(onClick = { showEraseDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
