package com.example.ui.screens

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Workspaces
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.components.PanelCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.StatusSuccess

@Composable
fun MoreScreen(
    providerSummary: String,
    conversationCount: Int,
    auditLogCount: Int,
    workflowCount: Int,
    pairedDeviceCount: Int,
    fileCount: Int,
    openTaskCount: Int,
    permissionLevel: Int,
    isWakeServiceRunning: Boolean,
    onOpenLiveVoice: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenModelHub: () -> Unit,
    onOpenAutomate: () -> Unit,
    onOpenConnect: () -> Unit,
    onOpenWorkspace: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text(
                    text = "More",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Providers, automation, device sync, workspace & controls",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            item { SectionHeader(title = "Assistant & History") }

            item {
                ModuleNavCard(
                    title = "Roohu Live Voice",
                    subtitle = "Hands-free \"Roohu\" wake, animated orb, EN/HI/UR & phone actions",
                    badge = if (isWakeServiceRunning) "WAKE ON" else "LIVE READY",
                    badgeColor = if (isWakeServiceRunning) StatusSuccess else MaterialTheme.colorScheme.primary,
                    icon = Icons.Rounded.GraphicEq,
                    testTag = "more_live_voice",
                    onClick = onOpenLiveVoice
                )
            }
            item {
                ModuleNavCard(
                    title = "History (Chats & Actions)",
                    subtitle = "Search all saved conversations and device/app actions",
                    badge = "$conversationCount CHATS · $auditLogCount ACTIONS",
                    badgeColor = MaterialTheme.colorScheme.secondary,
                    icon = Icons.Rounded.History,
                    testTag = "more_history",
                    onClick = onOpenHistory
                )
            }

            item { SectionHeader(title = "Core modules") }

            item {
                ModuleNavCard(
                    title = "Model Hub",
                    subtitle = "Configure AI providers, Keystore API keys & test connectivity",
                    badge = providerSummary,
                    badgeColor = StatusSuccess,
                    icon = Icons.Rounded.Hub,
                    testTag = "more_model_hub",
                    onClick = onOpenModelHub
                )
            }
            item {
                ModuleNavCard(
                    title = "Automate",
                    subtitle = "Typed workflows, approval gates & live audit log",
                    badge = "$workflowCount WORKFLOWS",
                    badgeColor = MaterialTheme.colorScheme.primary,
                    icon = Icons.Rounded.AccountTree,
                    testTag = "more_automate",
                    onClick = onOpenAutomate
                )
            }
            item {
                ModuleNavCard(
                    title = "Connect",
                    subtitle = "Android ↔ Windows pairing codes, sync toggles & device revocation",
                    badge = if (pairedDeviceCount == 0) "LOCAL ONLY" else "$pairedDeviceCount PAIRED",
                    badgeColor = MaterialTheme.colorScheme.secondary,
                    icon = Icons.Rounded.Devices,
                    testTag = "more_connect",
                    onClick = onOpenConnect
                )
            }
            item {
                ModuleNavCard(
                    title = "Workspace",
                    subtitle = "Files, Code studio, Creative library & Daily tasks",
                    badge = "$fileCount FILES · $openTaskCount TASKS",
                    badgeColor = MaterialTheme.colorScheme.secondary,
                    icon = Icons.Rounded.Workspaces,
                    testTag = "more_workspace",
                    onClick = onOpenWorkspace
                )
            }

            item { SectionHeader(title = "System") }

            item {
                ModuleNavCard(
                    title = "Settings & Privacy",
                    subtitle = "Permissions, appearance, backup export/restore & release status",
                    badge = "LEVEL $permissionLevel",
                    badgeColor = MaterialTheme.colorScheme.primary,
                    icon = Icons.Rounded.Settings,
                    testTag = "more_settings",
                    onClick = onOpenSettings
                )
            }
        }
    }
}

@Composable
private fun ModuleNavCard(
    title: String,
    subtitle: String,
    badge: String,
    badgeColor: Color,
    icon: ImageVector,
    testTag: String,
    onClick: () -> Unit
) {
    PanelCard(
        modifier = Modifier.testTag(testTag),
        onClick = onClick,
        contentPadding = 14.dp
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))
                StatusPill(text = badge, color = badgeColor)
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
