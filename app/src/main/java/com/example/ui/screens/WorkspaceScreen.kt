package com.example.ui.screens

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.CreativeItemEntity
import com.example.data.FileIndexEntity
import com.example.data.TaskEntity
import com.example.ui.components.ApprovalDialog
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.PanelCard
import com.example.ui.components.StatusPill
import com.example.ui.components.SubScreenTopBar
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import com.example.viewmodel.StudioUiState

@Composable
fun WorkspaceScreen(
    initialTab: Int,
    activeProviderLabel: String,
    files: List<FileIndexEntity>,
    analyzingFileId: String?,
    codeState: StudioUiState,
    creativeState: StudioUiState,
    creativeItems: List<CreativeItemEntity>,
    tasks: List<TaskEntity>,
    dailySummaryState: StudioUiState,
    onBack: () -> Unit,
    onPickFile: (android.net.Uri) -> Unit,
    onAnalyzeFile: (FileIndexEntity) -> Unit,
    onDeleteFile: (String) -> Unit,
    onRunCode: (mode: String, language: String, prompt: String) -> Unit,
    onRunCreative: (mode: String, prompt: String) -> Unit,
    onDeleteCreative: (String) -> Unit,
    onAddTask: (title: String, due: String) -> Unit,
    onToggleTask: (TaskEntity) -> Unit,
    onDeleteTask: (String) -> Unit,
    onGenerateDailySummary: () -> Unit,
    onShowToast: (String) -> Unit,
) {
    BackHandler(onBack = onBack)
    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 3)) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
        ) {
            SubScreenTopBar(
                title = "Workspace",
                subtitle = "Files · Code · Creative · Daily",
                onBack = onBack
            )

            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = MaterialTheme.colorScheme.background
            ) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Files") })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Code") })
                Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("Creative") })
                Tab(selected = selectedTab == 3, onClick = { selectedTab = 3 }, text = { Text("Daily") })
            }

            when (selectedTab) {
                0 -> FilesTab(
                    files = files,
                    analyzingFileId = analyzingFileId,
                    activeProviderLabel = activeProviderLabel,
                    onPickFile = onPickFile,
                    onAnalyzeFile = onAnalyzeFile,
                    onDeleteFile = onDeleteFile
                )
                1 -> CodeTab(
                    state = codeState,
                    onRunCode = onRunCode,
                    onShowToast = onShowToast
                )
                2 -> CreativeTab(
                    state = creativeState,
                    items = creativeItems,
                    onRunCreative = onRunCreative,
                    onDeleteItem = onDeleteCreative,
                    onShowToast = onShowToast
                )
                3 -> DailyTab(
                    tasks = tasks,
                    summaryState = dailySummaryState,
                    onAddTask = onAddTask,
                    onToggleTask = onToggleTask,
                    onDeleteTask = onDeleteTask,
                    onGenerateSummary = onGenerateDailySummary
                )
            }
        }
    }
}

@Composable
private fun FilesTab(
    files: List<FileIndexEntity>,
    analyzingFileId: String?,
    activeProviderLabel: String,
    onPickFile: (android.net.Uri) -> Unit,
    onAnalyzeFile: (FileIndexEntity) -> Unit,
    onDeleteFile: (String) -> Unit
) {
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onPickFile(uri)
    }
    var pendingAnalyze by remember { mutableStateOf<FileIndexEntity?>(null) }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            PanelCard(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest) {
                Text(
                    "Explicit file selection (PDF, TXT, MD, code, JSON, images up to 20 MB). SHA-256 hashes detect duplicates locally.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = {
                        filePicker.launch(arrayOf("application/pdf", "text/*", "image/*", "application/json", "application/xml"))
                    },
                    modifier = Modifier.testTag("files_pick_button")
                ) {
                    Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Select & Index File")
                }
            }
        }

        if (files.isEmpty()) {
            item {
                EmptyStatePanel(
                    icon = Icons.Rounded.Description,
                    title = "No indexed files",
                    message = "Pick specific documents or images to inspect locally and summarize with explicit cloud consent."
                )
            }
        } else {
            items(files, key = { it.id }) { file ->
                val isAnalyzing = analyzingFileId == file.id
                PanelCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(file.displayName, style = MaterialTheme.typography.titleSmall)
                            Text(
                                "${formatBytes(file.sizeBytes)} · SHA-256 ${file.sha256Hash.take(10)}…",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        StatusPill(
                            file.indexState.uppercase(),
                            when (file.indexState) {
                                "summarized" -> StatusSuccess
                                "duplicate" -> StatusWarning
                                else -> MaterialTheme.colorScheme.secondary
                            }
                        )
                    }
                    if (file.summary.isNotBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(file.summary, style = MaterialTheme.typography.bodyMedium)
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { pendingAnalyze = file },
                            enabled = !isAnalyzing
                        ) {
                            if (isAnalyzing) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (file.summary.isBlank()) "Analyze with AI" else "Re-analyze")
                        }
                        IconButton(onClick = { onDeleteFile(file.id) }) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = stringResource(R.string.cd_delete),
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        }
    }

    pendingAnalyze?.let { f ->
        ApprovalDialog(
            title = "Analyze file with AI?",
            description = "Selected file '${f.displayName}' will be sent for summarization.",
            destinationOrImpact = "Destination: $activeProviderLabel",
            confirmLabel = "Consent & Analyze",
            onConfirm = {
                pendingAnalyze = null
                onAnalyzeFile(f)
            },
            onDismiss = { pendingAnalyze = null }
        )
    }
}

@Composable
private fun CodeTab(
    state: StudioUiState,
    onRunCode: (mode: String, language: String, prompt: String) -> Unit,
    onShowToast: (String) -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var mode by remember { mutableStateOf("Explain") }
    var language by remember { mutableStateOf("Kotlin") }
    var prompt by remember { mutableStateOf("") }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf("Explain", "Generate", "Debug", "Document").forEach { m ->
                    FilterChip(selected = mode == m, onClick = { mode = m }, label = { Text(m) })
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf("Kotlin", "Python", "TypeScript", "SQL", "C#").forEach { l ->
                    FilterChip(selected = language == l, onClick = { language = l }, label = { Text(l) })
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedTextField(
                value = prompt,
                onValueChange = { prompt = it },
                label = { Text("Paste code or describe what to build") },
                minLines = 4,
                maxLines = 8,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(10.dp))
            Button(
                onClick = { onRunCode(mode, language, prompt) },
                enabled = prompt.isNotBlank() && !state.isLoading,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (state.isLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text("Run Roohu Code ($mode)")
            }
        }

        if (state.error != null) {
            item {
                PanelCard(borderColor = MaterialTheme.colorScheme.error) {
                    Text(state.error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        if (state.output.isNotBlank()) {
            item {
                PanelCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusPill(state.modelUsed.ifBlank { "AI OUTPUT" }, MaterialTheme.colorScheme.secondary)
                        IconButton(onClick = {
                            clipboard.setText(AnnotatedString(state.output))
                            onShowToast("Code output copied.")
                        }) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = stringResource(R.string.cd_copy))
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = state.output,
                        fontFamily = JetBrainsMonoFamily,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
private fun CreativeTab(
    state: StudioUiState,
    items: List<CreativeItemEntity>,
    onRunCreative: (mode: String, prompt: String) -> Unit,
    onDeleteItem: (String) -> Unit,
    onShowToast: (String) -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var mode by remember { mutableStateOf("Draft") }
    var prompt by remember { mutableStateOf("") }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf("Draft", "Prompt Craft", "Brainstorm", "Refine").forEach { m ->
                    FilterChip(selected = mode == m, onClick = { mode = m }, label = { Text(m) })
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = prompt,
                onValueChange = { prompt = it },
                label = { Text("What would you like to write or design?") },
                minLines = 3,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(10.dp))
            Button(
                onClick = { onRunCreative(mode, prompt) },
                enabled = prompt.isNotBlank() && !state.isLoading,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (state.isLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text("Generate & Save to Library")
            }
        }

        if (state.error != null) {
            item {
                PanelCard(borderColor = MaterialTheme.colorScheme.error) {
                    Text(state.error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        if (items.isNotEmpty()) {
            items(items, key = { it.id }) { item ->
                PanelCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusPill(item.category.uppercase(), MaterialTheme.colorScheme.primary)
                        Row {
                            IconButton(onClick = {
                                clipboard.setText(AnnotatedString(item.outputText))
                                onShowToast("Copied draft.")
                            }) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = stringResource(R.string.cd_copy), modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = { onDeleteItem(item.id) }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.cd_delete), modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(item.title, style = MaterialTheme.typography.titleSmall)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        item.outputText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun DailyTab(
    tasks: List<TaskEntity>,
    summaryState: StudioUiState,
    onAddTask: (title: String, due: String) -> Unit,
    onToggleTask: (TaskEntity) -> Unit,
    onDeleteTask: (String) -> Unit,
    onGenerateSummary: () -> Unit
) {
    var title by remember { mutableStateOf("") }
    var due by remember { mutableStateOf("") }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            PanelCard {
                Text("Add task", style = MaterialTheme.typography.titleSmall)
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    placeholder = { Text("Task title") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("daily_task_input")
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = due,
                        onValueChange = { due = it },
                        placeholder = { Text("Due (optional)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            onAddTask(title, due)
                            title = ""
                            due = ""
                        },
                        enabled = title.isNotBlank(),
                        modifier = Modifier.testTag("daily_task_add_button")
                    ) { Text("Add") }
                }
            }
        }

        item {
            OutlinedButton(
                onClick = onGenerateSummary,
                enabled = !summaryState.isLoading,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (summaryState.isLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(8.dp))
                } else {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text("Generate AI Daily Summary")
            }
        }

        if (summaryState.output.isNotBlank()) {
            item {
                PanelCard(borderColor = MaterialTheme.colorScheme.secondary) {
                    StatusPill(summaryState.modelUsed.ifBlank { "DAILY BRIEFING" }, MaterialTheme.colorScheme.secondary)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(summaryState.output, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        if (summaryState.error != null) {
            item {
                PanelCard(borderColor = MaterialTheme.colorScheme.error) {
                    Text(summaryState.error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        if (tasks.isEmpty()) {
            item {
                EmptyStatePanel(
                    icon = Icons.Rounded.CalendarToday,
                    title = "No tasks yet",
                    message = "Add tasks above to track your day locally and generate grounded AI daily summaries."
                )
            }
        } else {
            items(tasks, key = { it.id }) { task ->
                val done = task.status == "done"
                PanelCard(contentPadding = 12.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { onToggleTask(task) }) {
                            Icon(
                                imageVector = if (done) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                                contentDescription = if (done) "Mark task open" else "Mark task done",
                                tint = if (done) StatusSuccess else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = task.title,
                                style = MaterialTheme.typography.bodyLarge,
                                textDecoration = if (done) TextDecoration.LineThrough else TextDecoration.None,
                                color = if (done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                            )
                            if (task.dueAtLabel.isNotBlank()) {
                                Text(
                                    task.dueAtLabel,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }
                        }
                        IconButton(onClick = { onDeleteTask(task.id) }) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = stringResource(R.string.cd_delete),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}
