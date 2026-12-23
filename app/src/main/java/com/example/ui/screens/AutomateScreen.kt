package com.example.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AuditLogEntity
import com.example.data.WorkflowEntity
import com.example.ui.components.ApprovalDialog
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.PanelCard
import com.example.ui.components.StatusPill
import com.example.ui.components.SubScreenTopBar
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning

@Composable
fun AutomateScreen(
    workflows: List<WorkflowEntity>,
    auditLogs: List<AuditLogEntity>,
    currentPermissionLevel: Int,
    onBack: () -> Unit,
    onAddWorkflow: (name: String, triggerType: String, actionType: String, actionSpec: String, permissionLevel: Int) -> Unit,
    onToggleWorkflow: (WorkflowEntity) -> Unit,
    onDeleteWorkflow: (String) -> Unit,
    onApproveRun: (WorkflowEntity) -> Unit,
    onRejectRun: (WorkflowEntity) -> Unit,
) {
    BackHandler(onBack = onBack)
    var selectedTab by remember { mutableIntStateOf(0) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var pendingApproval by remember { mutableStateOf<WorkflowEntity?>(null) }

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
                title = "Automate",
                subtitle = "Approved workflows & audit trail · Policy L$currentPermissionLevel",
                onBack = onBack,
                actions = {
                    IconButton(
                        onClick = { showCreateDialog = true },
                        modifier = Modifier.testTag("automate_add_button")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Create workflow")
                    }
                }
            )

            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = MaterialTheme.colorScheme.background
            ) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Workflows") })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Audit Log (${auditLogs.size})") })
            }

            if (selectedTab == 0) {
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        PanelCard(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest) {
                            Text(
                                text = "Release 1.0 runs typed, allowlisted actions with explicit approval previews. Background OS triggers and shell commands are intentionally disabled for safety.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (workflows.isEmpty()) {
                        item {
                            EmptyStatePanel(
                                icon = Icons.Rounded.AccountTree,
                                title = "No workflows yet",
                                message = "Create a typed workflow such as Quick Task Capture or Daily Summary Briefing.",
                                actionLabel = "Create workflow",
                                onAction = { showCreateDialog = true }
                            )
                        }
                    } else {
                        items(workflows, key = { it.id }) { wf ->
                            val statusColor = when (wf.lastRunStatus) {
                                "completed" -> StatusSuccess
                                "blocked", "rejected" -> StatusError
                                else -> StatusWarning
                            }
                            PanelCard {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(wf.name, style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            "${wf.triggerType} → ${wf.actionType}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.secondary
                                        )
                                    }
                                    Switch(
                                        checked = wf.enabled,
                                        onCheckedChange = { onToggleWorkflow(wf) }
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    wf.actionSpec,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        StatusPill("L${wf.permissionLevel}", MaterialTheme.colorScheme.primary)
                                        StatusPill(
                                            if (wf.runCount == 0) wf.lastRunStatus.uppercase() else "${wf.runCount} RUNS",
                                            statusColor
                                        )
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(onClick = { onDeleteWorkflow(wf.id) }) {
                                            Icon(
                                                Icons.Rounded.DeleteOutline,
                                                contentDescription = stringResource(R.string.cd_delete),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        Button(
                                            onClick = { pendingApproval = wf },
                                            enabled = wf.enabled,
                                            modifier = Modifier.testTag("run_wf_${wf.id}")
                                        ) {
                                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Preview & Run")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (auditLogs.isEmpty()) {
                        item {
                            EmptyStatePanel(
                                icon = Icons.Rounded.History,
                                title = "Audit log is empty",
                                message = "Every model switch, memory save, provider test, pairing event, and workflow decision is recorded here."
                            )
                        }
                    } else {
                        items(auditLogs, key = { it.id }) { log ->
                            val color = when (log.approvalStatus) {
                                "approved", "automatic_read" -> StatusSuccess
                                "blocked", "rejected" -> StatusError
                                else -> StatusWarning
                            }
                            PanelCard(contentPadding = 12.dp) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    StatusPill(log.actionType.uppercase(), MaterialTheme.colorScheme.secondary)
                                    StatusPill(log.approvalStatus.uppercase(), color)
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(log.summary, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    "${formatShortTime(log.timestamp)} · result: ${log.result} · risk: ${log.riskLevel}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    pendingApproval?.let { wf ->
        ApprovalDialog(
            title = "Approve '${wf.name}'?",
            description = "Review this typed action before execution:",
            destinationOrImpact = "Action: ${wf.actionType}\nPayload: ${wf.actionSpec}\nActive policy: Level $currentPermissionLevel",
            confirmLabel = "Approve & Run",
            onConfirm = {
                pendingApproval = null
                onApproveRun(wf)
            },
            onDismiss = {
                pendingApproval = null
                onRejectRun(wf)
            }
        )
    }

    if (showCreateDialog) {
        CreateWorkflowDialog(
            onDismiss = { showCreateDialog = false },
            onSave = { name, trigger, action, spec, level ->
                onAddWorkflow(name, trigger, action, spec, level)
                showCreateDialog = false
            }
        )
    }
}

@Composable
private fun CreateWorkflowDialog(
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, Int) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var actionType by remember { mutableStateOf("create_task") }
    var spec by remember { mutableStateOf("") }
    var level by remember { mutableIntStateOf(2) }
    val actions = listOf("create_task", "create_memory", "daily_briefing")

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("New typed workflow") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Workflow name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    actions.forEach { act ->
                        FilterChip(
                            selected = actionType == act,
                            onClick = { actionType = act },
                            label = { Text(act) }
                        )
                    }
                }
                OutlinedTextField(
                    value = spec,
                    onValueChange = { spec = it },
                    label = { Text("Action text / payload") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(1, 2, 3).forEach { lvl ->
                        FilterChip(
                            selected = level == lvl,
                            onClick = { level = lvl },
                            label = { Text("L$lvl") }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(name, "Manual", actionType, spec, level) },
                enabled = name.isNotBlank() && spec.isNotBlank()
            ) { Text("Create") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
