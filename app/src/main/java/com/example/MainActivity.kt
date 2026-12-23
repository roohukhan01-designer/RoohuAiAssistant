package com.example

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.core.configureAppCheck
import com.example.service.EXTRA_INITIAL_COMMAND
import com.example.service.EXTRA_OPEN_LIVE_VOICE
import com.example.ui.screens.AutomateScreen
import com.example.ui.screens.ConnectScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.IntelligenceScreen
import com.example.ui.screens.LiveVoiceScreen
import com.example.ui.screens.MemoryScreen
import com.example.ui.screens.ModelHubScreen
import com.example.ui.screens.MoreScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.WorkspaceScreen
import com.example.ui.theme.RoohuTheme
import com.example.viewmodel.RoohuViewModel
import kotlinx.coroutines.flow.MutableStateFlow

private data class LaunchVoiceRequest(
    val id: Long = System.currentTimeMillis(),
    val initialCommand: String? = null
)

private sealed interface AppRoute {
    data object Home : AppRoute
    data object Intelligence : AppRoute
    data object Memory : AppRoute
    data object More : AppRoute
    data object LiveVoice : AppRoute
    data object History : AppRoute
    data object ModelHub : AppRoute
    data object Automate : AppRoute
    data object Connect : AppRoute
    data class Workspace(val tab: Int = 0) : AppRoute
    data object Settings : AppRoute
}

private data class NavTab(
    val label: String,
    val route: AppRoute,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val TOP_LEVEL_TABS = listOf(
    NavTab("Home", AppRoute.Home, Icons.Filled.Home, Icons.Outlined.Home, "nav_home"),
    NavTab("AI", AppRoute.Intelligence, Icons.Filled.AutoAwesome, Icons.Outlined.AutoAwesome, "nav_ai"),
    NavTab("Memory", AppRoute.Memory, Icons.Filled.Memory, Icons.Outlined.Memory, "nav_memory"),
    NavTab("More", AppRoute.More, Icons.Filled.GridView, Icons.Outlined.GridView, "nav_more"),
)

class MainActivity : ComponentActivity() {

    private val voiceLaunchRequest = MutableStateFlow<LaunchVoiceRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check with launch intent before any UI, ViewModels, or AI calls.
        configureAppCheck(this, intent)
        handleIncomingVoiceIntent(intent)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        setContent {
            val viewModel: RoohuViewModel = viewModel()
            val preferences by viewModel.preferences.collectAsStateWithLifecycle()

            LaunchedEffect(preferences.darkTheme) {
                val style = if (preferences.darkTheme) {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }

            RoohuTheme(darkTheme = preferences.darkTheme) {
                RoohuAppShell(
                    viewModel = viewModel,
                    voiceLaunchFlow = voiceLaunchRequest,
                    onConsumeVoiceLaunch = { voiceLaunchRequest.value = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingVoiceIntent(intent)
    }

    private fun handleIncomingVoiceIntent(intent: Intent?) {
        if (intent == null) return
        val action = intent.action
        val wantsLive = intent.getBooleanExtra(EXTRA_OPEN_LIVE_VOICE, false) ||
            action == Intent.ACTION_ASSIST ||
            action == Intent.ACTION_VOICE_COMMAND
        if (wantsLive) {
            val cmd = intent.getStringExtra(EXTRA_INITIAL_COMMAND)
            voiceLaunchRequest.value = LaunchVoiceRequest(
                id = System.nanoTime(),
                initialCommand = cmd
            )
            // Clear one-shot extras so config changes don't replay the command
            intent.removeExtra(EXTRA_OPEN_LIVE_VOICE)
            intent.removeExtra(EXTRA_INITIAL_COMMAND)
        }
    }
}

@Composable
private fun RoohuAppShell(
    viewModel: RoohuViewModel,
    voiceLaunchFlow: MutableStateFlow<LaunchVoiceRequest?>,
    onConsumeVoiceLaunch: () -> Unit
) {
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val conversations by viewModel.conversations.collectAsStateWithLifecycle()
    val activeConversationId by viewModel.activeConversationId.collectAsStateWithLifecycle()
    val activeMessages by viewModel.activeMessages.collectAsStateWithLifecycle()
    val memories by viewModel.memories.collectAsStateWithLifecycle()
    val providers by viewModel.providers.collectAsStateWithLifecycle()
    val tasks by viewModel.tasks.collectAsStateWithLifecycle()
    val workflows by viewModel.workflows.collectAsStateWithLifecycle()
    val files by viewModel.files.collectAsStateWithLifecycle()
    val devices by viewModel.devices.collectAsStateWithLifecycle()
    val auditLogs by viewModel.auditLogs.collectAsStateWithLifecycle()
    val creativeItems by viewModel.creativeItems.collectAsStateWithLifecycle()
    val isChatStreaming by viewModel.isChatStreaming.collectAsStateWithLifecycle()
    val chatError by viewModel.chatError.collectAsStateWithLifecycle()
    val pendingAttachment by viewModel.pendingAttachment.collectAsStateWithLifecycle()
    val toastMessage by viewModel.toastMessage.collectAsStateWithLifecycle()
    val testingProviderId by viewModel.testingProviderId.collectAsStateWithLifecycle()
    val pairingSession by viewModel.pairingSession.collectAsStateWithLifecycle()
    val voiceInputState by viewModel.voiceInputState.collectAsStateWithLifecycle()
    val isSpeaking by viewModel.isSpeaking.collectAsStateWithLifecycle()
    val rmsLevel by viewModel.rmsLevel.collectAsStateWithLifecycle()
    val voiceProfileLabel by viewModel.voiceProfileLabel.collectAsStateWithLifecycle()
    val isWakeServiceRunning by viewModel.isWakeServiceRunning.collectAsStateWithLifecycle()
    val liveUserTranscript by viewModel.liveUserTranscript.collectAsStateWithLifecycle()
    val liveAssistantReply by viewModel.liveAssistantReply.collectAsStateWithLifecycle()
    val lastActionResult by viewModel.lastActionResult.collectAsStateWithLifecycle()
    val codeStudioState by viewModel.codeStudioState.collectAsStateWithLifecycle()
    val creativeStudioState by viewModel.creativeStudioState.collectAsStateWithLifecycle()
    val dailySummaryState by viewModel.dailySummaryState.collectAsStateWithLifecycle()
    val analyzingFileId by viewModel.analyzingFileId.collectAsStateWithLifecycle()
    val incomingVoice by voiceLaunchFlow.collectAsStateWithLifecycle()

    var currentRoute by remember { mutableStateOf<AppRoute>(AppRoute.Home) }
    var previousTab by remember { mutableStateOf<AppRoute>(AppRoute.More) }
    var autoTriggerVoice by remember { mutableStateOf(false) }
    var lastWorkspaceTab by remember { mutableIntStateOf(0) }

    LaunchedEffect(incomingVoice?.id) {
        val req = incomingVoice ?: return@LaunchedEffect
        viewModel.voiceManager.playWakeChime()
        if (currentRoute is AppRoute.Home || currentRoute is AppRoute.Intelligence || currentRoute is AppRoute.Memory || currentRoute is AppRoute.More) {
            previousTab = currentRoute
        }
        currentRoute = AppRoute.LiveVoice
        val cmd = req.initialCommand
        if (!cmd.isNullOrBlank()) {
            viewModel.runLiveVoiceCommand(cmd)
        }
        onConsumeVoiceLaunch()
    }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(toastMessage) {
        val msg = toastMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearToast()
        }
    }

    val activeProvider = remember(providers, preferences.activeProviderId) {
        viewModel.activeProvider()
    }

    val isTopLevel = currentRoute is AppRoute.Home ||
        currentRoute is AppRoute.Intelligence ||
        currentRoute is AppRoute.Memory ||
        currentRoute is AppRoute.More

    fun navigateTopLevel(tab: AppRoute) {
        currentRoute = tab
        if (tab !is AppRoute.More) previousTab = tab
    }

    fun openSubScreen(route: AppRoute, fromTab: AppRoute = currentRoute) {
        if (fromTab is AppRoute.Home || fromTab is AppRoute.Intelligence || fromTab is AppRoute.Memory || fromTab is AppRoute.More) {
            previousTab = fromTab
        }
        currentRoute = route
    }

    fun popSubScreen() {
        currentRoute = previousTab
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .imePadding(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useRail && isTopLevel) {
                    androidx.compose.foundation.layout.Column {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                            windowInsets = WindowInsets.navigationBars
                        ) {
                            TOP_LEVEL_TABS.forEach { tab ->
                                val selected = currentRoute == tab.route
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { navigateTopLevel(tab.route) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = tab.label
                                        )
                                    },
                                    label = { Text(tab.label) },
                                    modifier = Modifier.testTag(tab.testTag)
                                )
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail && isTopLevel) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                        modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                    ) {
                        TOP_LEVEL_TABS.forEach { tab ->
                            val selected = currentRoute == tab.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTopLevel(tab.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                    VerticalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                }

                Box(modifier = Modifier.weight(1f)) {
                    when (val route = currentRoute) {
                        AppRoute.Home -> HomeScreen(
                            preferences = preferences,
                            activeProvider = activeProvider,
                            conversations = conversations,
                            memoryCount = memories.size,
                            tasks = tasks,
                            devices = devices,
                            isWakeServiceRunning = isWakeServiceRunning,
                            onOpenNewChat = {
                                viewModel.startNewConversation()
                                currentRoute = AppRoute.Intelligence
                            },
                            onOpenVoiceChat = {
                                openSubScreen(AppRoute.LiveVoice, AppRoute.Home)
                            },
                            onOpenConversation = { id ->
                                viewModel.selectConversation(id)
                                currentRoute = AppRoute.Intelligence
                            },
                            onOpenHistory = { openSubScreen(AppRoute.History, AppRoute.Home) },
                            onOpenMemory = { currentRoute = AppRoute.Memory },
                            onOpenModelHub = { openSubScreen(AppRoute.ModelHub, AppRoute.Home) },
                            onOpenWorkspaceTab = { tab ->
                                lastWorkspaceTab = tab
                                openSubScreen(AppRoute.Workspace(tab), AppRoute.Home)
                            },
                            onOpenConnect = { openSubScreen(AppRoute.Connect, AppRoute.Home) },
                            onOpenSettings = { openSubScreen(AppRoute.Settings, AppRoute.Home) }
                        )

                        AppRoute.Intelligence -> IntelligenceScreen(
                            preferences = preferences,
                            providers = providers,
                            activeProvider = activeProvider,
                            conversations = conversations,
                            activeConversationId = activeConversationId,
                            messages = activeMessages,
                            isStreaming = isChatStreaming,
                            chatError = chatError,
                            pendingAttachment = pendingAttachment,
                            voiceInputState = voiceInputState,
                            isSpeaking = isSpeaking,
                            autoTriggerVoice = autoTriggerVoice,
                            onConsumeAutoVoice = { autoTriggerVoice = false },
                            onSendMessage = { viewModel.sendChatMessage(it) },
                            onCancelStreaming = { viewModel.cancelStreaming() },
                            onRetry = { viewModel.retryLastPrompt() },
                            onClearError = { viewModel.clearChatError() },
                            onNewChat = { viewModel.startNewConversation() },
                            onSelectConversation = { viewModel.selectConversation(it) },
                            onDeleteConversation = { viewModel.deleteConversation(it) },
                            onSwitchModel = { pid, mid -> viewModel.setActiveProviderAndModel(pid, mid) },
                            onAttachDocument = { viewModel.attachDocument(it) },
                            onAttachImage = { viewModel.attachImage(it) },
                            onClearAttachment = { viewModel.clearPendingAttachment() },
                            onSaveMessageAsMemory = { content, source ->
                                viewModel.saveMemory(content, "Note", source)
                            },
                            onStartVoice = { cb -> viewModel.voiceManager.startListening(cb) },
                            onCancelVoice = { viewModel.voiceManager.cancelListening() },
                            onClearVoiceError = { viewModel.voiceManager.clearError() },
                            onToggleTts = {
                                viewModel.preferencesStore.update { it.copy(ttsEnabled = !it.ttsEnabled) }
                            },
                            onSpeakText = { viewModel.voiceManager.speak(it) },
                            onStopSpeaking = { viewModel.voiceManager.stopSpeaking() },
                            onShowToast = { viewModel.showMessage(it) }
                        )

                        AppRoute.Memory -> MemoryScreen(
                            memories = memories,
                            onAddMemory = { content, cat -> viewModel.saveMemory(content, cat, "Manual entry") },
                            onUpdateMemory = { mem, content, cat -> viewModel.updateMemory(mem, content, cat) },
                            onToggleConsent = { viewModel.toggleMemoryConsent(it) },
                            onDeleteMemory = { viewModel.deleteMemory(it) }
                        )

                        AppRoute.More -> MoreScreen(
                            providerSummary = "${providers.count { it.enabled }} ACTIVE",
                            conversationCount = conversations.size,
                            auditLogCount = auditLogs.size,
                            workflowCount = workflows.size,
                            pairedDeviceCount = devices.count { it.pairingState == "paired" },
                            fileCount = files.size,
                            openTaskCount = tasks.count { it.status == "open" },
                            permissionLevel = preferences.permissionLevel,
                            isWakeServiceRunning = isWakeServiceRunning,
                            onOpenLiveVoice = { openSubScreen(AppRoute.LiveVoice, AppRoute.More) },
                            onOpenHistory = { openSubScreen(AppRoute.History, AppRoute.More) },
                            onOpenModelHub = { openSubScreen(AppRoute.ModelHub, AppRoute.More) },
                            onOpenAutomate = { openSubScreen(AppRoute.Automate, AppRoute.More) },
                            onOpenConnect = { openSubScreen(AppRoute.Connect, AppRoute.More) },
                            onOpenWorkspace = { openSubScreen(AppRoute.Workspace(lastWorkspaceTab), AppRoute.More) },
                            onOpenSettings = { openSubScreen(AppRoute.Settings, AppRoute.More) }
                        )

                        AppRoute.LiveVoice -> LiveVoiceScreen(
                            preferences = preferences,
                            voiceInputState = voiceInputState,
                            rmsLevel = rmsLevel,
                            isThinking = isChatStreaming,
                            isSpeaking = isSpeaking,
                            isWakeServiceRunning = isWakeServiceRunning,
                            voiceProfileLabel = voiceProfileLabel,
                            lastUserTranscript = liveUserTranscript,
                            lastAssistantReply = liveAssistantReply,
                            aiError = chatError,
                            lastActionResult = lastActionResult,
                            onClose = {
                                viewModel.voiceManager.cancelListening()
                                popSubScreen()
                            },
                            onOpenTextChat = {
                                viewModel.voiceManager.cancelListening()
                                currentRoute = AppRoute.Intelligence
                            },
                            onStartListening = {
                                viewModel.voiceManager.startListening { transcript ->
                                    viewModel.runLiveVoiceCommand(transcript)
                                }
                            },
                            onCancelListening = { viewModel.voiceManager.cancelListening() },
                            onStopSpeaking = { viewModel.voiceManager.stopSpeaking() },
                            onRunDirectCommand = { viewModel.runLiveVoiceCommand(it) },
                            onSelectLanguage = { lang ->
                                viewModel.preferencesStore.update { it.copy(voiceLanguage = lang) }
                                viewModel.testVoiceSample(lang)
                            },
                            onToggleWakeService = { viewModel.toggleWakeService(it) },
                            onShowToast = { viewModel.showMessage(it) }
                        )

                        AppRoute.History -> HistoryScreen(
                            conversations = conversations,
                            auditLogs = auditLogs,
                            onBack = { popSubScreen() },
                            onOpenConversation = { id ->
                                viewModel.selectConversation(id)
                                currentRoute = AppRoute.Intelligence
                            },
                            onDeleteConversation = { viewModel.deleteConversation(it) },
                            onClearActionLogs = { viewModel.clearAuditLogs() }
                        )

                        AppRoute.ModelHub -> ModelHubScreen(
                            providers = providers,
                            activeProviderId = preferences.activeProviderId,
                            testingProviderId = testingProviderId,
                            vault = viewModel.vault,
                            onBack = { popSubScreen() },
                            onActivateProvider = { pid, mid -> viewModel.setActiveProviderAndModel(pid, mid) },
                            onSaveConfig = { prov, url, model, key, enabled ->
                                viewModel.saveProviderConfig(prov, url, model, key, enabled)
                            },
                            onRemoveKey = { viewModel.removeProviderKey(it) },
                            onTestConnection = { viewModel.testProviderConnection(it) }
                        )

                        AppRoute.Automate -> AutomateScreen(
                            workflows = workflows,
                            auditLogs = auditLogs,
                            currentPermissionLevel = preferences.permissionLevel,
                            onBack = { popSubScreen() },
                            onAddWorkflow = { n, tr, act, sp, lvl -> viewModel.addWorkflow(n, tr, act, sp, lvl) },
                            onToggleWorkflow = { viewModel.toggleWorkflow(it) },
                            onDeleteWorkflow = { viewModel.deleteWorkflow(it) },
                            onApproveRun = { viewModel.executeApprovedWorkflow(it) },
                            onRejectRun = { viewModel.recordWorkflowRejection(it) }
                        )

                        AppRoute.Connect -> ConnectScreen(
                            preferences = preferences,
                            devices = devices,
                            pairingSession = pairingSession,
                            onBack = { popSubScreen() },
                            onGenerateCode = { viewModel.generatePairingCode() },
                            onConfirmPair = { n, p, c -> viewModel.confirmPairDevice(n, p, c) },
                            onRevokeDevice = { viewModel.revokeDevice(it) },
                            onUpdateSyncPrefs = { c, m, t ->
                                viewModel.preferencesStore.update {
                                    it.copy(syncConversations = c, syncMemories = m, syncTasks = t)
                                }
                            },
                            onShowToast = { viewModel.showMessage(it) }
                        )

                        is AppRoute.Workspace -> WorkspaceScreen(
                            initialTab = route.tab,
                            activeProviderLabel = "${activeProvider.name} (${preferences.activeModelId})",
                            files = files,
                            analyzingFileId = analyzingFileId,
                            codeState = codeStudioState,
                            creativeState = creativeStudioState,
                            creativeItems = creativeItems,
                            tasks = tasks,
                            dailySummaryState = dailySummaryState,
                            onBack = { popSubScreen() },
                            onPickFile = { viewModel.indexPickedFile(it) },
                            onAnalyzeFile = { viewModel.analyzeIndexedFile(it) },
                            onDeleteFile = { viewModel.deleteIndexedFile(it) },
                            onRunCode = { m, l, p -> viewModel.runCodeStudio(m, l, p) },
                            onRunCreative = { m, p -> viewModel.runCreativeStudio(m, p) },
                            onDeleteCreative = { viewModel.deleteCreativeItem(it) },
                            onAddTask = { title, due -> viewModel.addTask(title, dueAtLabel = due) },
                            onToggleTask = { viewModel.toggleTask(it) },
                            onDeleteTask = { viewModel.deleteTask(it) },
                            onGenerateDailySummary = { viewModel.generateDailySummary() },
                            onShowToast = { viewModel.showMessage(it) }
                        )

                        AppRoute.Settings -> SettingsScreen(
                            preferences = preferences,
                            voiceProfileLabel = voiceProfileLabel,
                            isWakeServiceRunning = isWakeServiceRunning,
                            onBack = { popSubScreen() },
                            onUpdatePrefs = { viewModel.preferencesStore.update(it) },
                            onToggleWakeService = { viewModel.toggleWakeService(it) },
                            onTestVoice = { viewModel.testVoiceSample(it) },
                            onExportBackup = { viewModel.exportBackupToUri(it) },
                            onImportBackup = { viewModel.importBackupFromUri(it) },
                            onClearAllData = { viewModel.clearAllLocalData() },
                            onShowToast = { viewModel.showMessage(it) }
                        )
                    }
                }
            }
        }
    }
}
