package com.example.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.ChatTurn
import com.example.ai.ModelRouter
import com.example.core.ContextBuilder
import com.example.core.DeviceActionCommand
import com.example.core.DeviceActionController
import com.example.core.DeviceActionResult
import com.example.core.FastCommandParser
import com.example.core.IntentDetector
import com.example.core.PolicyEngine
import com.example.core.PreferencesStore
import com.example.core.SecureCredentialVault
import com.example.core.UserPreferences
import com.example.data.AiProviderEntity
import com.example.data.AuditLogEntity
import com.example.data.ConversationEntity
import com.example.data.CreativeItemEntity
import com.example.data.FileIndexEntity
import com.example.data.MemoryEntity
import com.example.data.MessageEntity
import com.example.data.PairedDeviceEntity
import com.example.data.RoohuDatabase
import com.example.data.RoohuRepository
import com.example.data.TaskEntity
import com.example.data.WorkflowEntity
import com.example.service.RoohuWakeService
import com.example.voice.VoiceInputState
import com.example.voice.VoiceManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.security.SecureRandom
import java.util.UUID

private const val TAG = "RoohuViewModel"
private const val MAX_ATTACHMENT_BYTES = 20L * 1024L * 1024L // 20 MB blueprint / Gemini limit

data class PendingAttachment(
    val uri: Uri,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val extractedText: String? = null,
    val imageBitmap: Bitmap? = null,
    val pdfBytes: ByteArray? = null,
)

data class PairingCodeSession(
    val code: String,
    val expiresAtMillis: Long,
    val remainingSeconds: Int
)

data class StudioUiState(
    val isLoading: Boolean = false,
    val output: String = "",
    val modelUsed: String = "",
    val error: String? = null
)

class RoohuViewModel(application: Application) : AndroidViewModel(application) {

    private val db = RoohuDatabase.getInstance(application)
    val repository = RoohuRepository(db)
    val vault = SecureCredentialVault(application)
    val preferencesStore = PreferencesStore(application)
    private val modelRouter = ModelRouter(application, vault)
    val voiceManager = VoiceManager(application)
    val deviceActionController = DeviceActionController(application)

    val preferences: StateFlow<UserPreferences> = preferencesStore.state
    val conversations: StateFlow<List<ConversationEntity>> = repository.conversations
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val memories: StateFlow<List<MemoryEntity>> = repository.memories
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val providers: StateFlow<List<AiProviderEntity>> = repository.providers
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val tasks: StateFlow<List<TaskEntity>> = repository.tasks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val workflows: StateFlow<List<WorkflowEntity>> = repository.workflows
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val files: StateFlow<List<FileIndexEntity>> = repository.files
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val devices: StateFlow<List<PairedDeviceEntity>> = repository.devices
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val auditLogs: StateFlow<List<AuditLogEntity>> = repository.auditLogs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val creativeItems: StateFlow<List<CreativeItemEntity>> = repository.creativeItems
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val voiceInputState: StateFlow<VoiceInputState> = voiceManager.inputState
    val isSpeaking: StateFlow<Boolean> = voiceManager.isSpeaking
    val rmsLevel: StateFlow<Float> = voiceManager.rmsLevel
    val voiceProfileLabel: StateFlow<String> = voiceManager.voiceProfileLabel
    val isWakeServiceRunning: StateFlow<Boolean> = RoohuWakeService.isRunning

    private val _activeConversationId = MutableStateFlow<String?>(null)
    val activeConversationId: StateFlow<String?> = _activeConversationId.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val activeMessages: StateFlow<List<MessageEntity>> = _activeConversationId
        .flatMapLatest { id ->
            if (id == null) flowOf(emptyList()) else repository.observeMessages(id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _isChatStreaming = MutableStateFlow(false)
    val isChatStreaming: StateFlow<Boolean> = _isChatStreaming.asStateFlow()

    private val _chatError = MutableStateFlow<String?>(null)
    val chatError: StateFlow<String?> = _chatError.asStateFlow()

    private val _pendingAttachment = MutableStateFlow<PendingAttachment?>(null)
    val pendingAttachment: StateFlow<PendingAttachment?> = _pendingAttachment.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    private val _testingProviderId = MutableStateFlow<String?>(null)
    val testingProviderId: StateFlow<String?> = _testingProviderId.asStateFlow()

    private val _pairingSession = MutableStateFlow<PairingCodeSession?>(null)
    val pairingSession: StateFlow<PairingCodeSession?> = _pairingSession.asStateFlow()

    private val _codeStudioState = MutableStateFlow(StudioUiState())
    val codeStudioState: StateFlow<StudioUiState> = _codeStudioState.asStateFlow()

    private val _creativeStudioState = MutableStateFlow(StudioUiState())
    val creativeStudioState: StateFlow<StudioUiState> = _creativeStudioState.asStateFlow()

    private val _dailySummaryState = MutableStateFlow(StudioUiState())
    val dailySummaryState: StateFlow<StudioUiState> = _dailySummaryState.asStateFlow()

    private val _analyzingFileId = MutableStateFlow<String?>(null)
    val analyzingFileId: StateFlow<String?> = _analyzingFileId.asStateFlow()

    // Live Voice UI state
    private val _liveUserTranscript = MutableStateFlow("")
    val liveUserTranscript: StateFlow<String> = _liveUserTranscript.asStateFlow()

    private val _liveAssistantReply = MutableStateFlow("")
    val liveAssistantReply: StateFlow<String> = _liveAssistantReply.asStateFlow()

    private val _lastActionResult = MutableStateFlow<DeviceActionResult?>(null)
    val lastActionResult: StateFlow<DeviceActionResult?> = _lastActionResult.asStateFlow()

    private var streamJob: Job? = null
    private var pairingTimerJob: Job? = null
    private val secureRandom = SecureRandom()

    init {
        viewModelScope.launch {
            repository.ensureSeeded()
            // Restore last active chat on app relaunch so history is immediately visible!
            val lastId = preferencesStore.state.value.lastActiveConversationId
            if (!lastId.isNullOrBlank() && db.conversationDao().getById(lastId) != null) {
                _activeConversationId.value = lastId
            }
        }
        viewModelScope.launch {
            preferencesStore.state.collect { prefs ->
                voiceManager.updateVoiceSettings(
                    languageMode = prefs.voiceLanguage,
                    pitch = prefs.voicePitch,
                    rate = prefs.voiceRate
                )
            }
        }
    }

    fun clearToast() {
        _toastMessage.value = null
    }

    fun clearChatError() {
        _chatError.value = null
    }

    fun showMessage(msg: String) {
        _toastMessage.value = msg
    }

    // ---- Navigation / Chat Selection ----

    fun startNewConversation() {
        streamJob?.cancel()
        _isChatStreaming.value = false
        _activeConversationId.value = null
        preferencesStore.update { it.copy(lastActiveConversationId = null) }
        _chatError.value = null
        _pendingAttachment.value = null
    }

    fun selectConversation(id: String) {
        streamJob?.cancel()
        _isChatStreaming.value = false
        _activeConversationId.value = id
        preferencesStore.update { it.copy(lastActiveConversationId = id) }
        _chatError.value = null
    }

    fun deleteConversation(id: String) {
        viewModelScope.launch {
            repository.deleteConversation(id)
            if (_activeConversationId.value == id) {
                _activeConversationId.value = null
                preferencesStore.update { it.copy(lastActiveConversationId = null) }
            }
            _toastMessage.value = "Conversation deleted locally."
        }
    }

    fun activeProvider(): AiProviderEntity {
        val prefs = preferences.value
        return providers.value.firstOrNull { it.id == prefs.activeProviderId }
            ?: providers.value.firstOrNull { it.id == "firebase_gemini" }
            ?: RoohuDatabase.defaultProviders().first()
    }

    fun setActiveProviderAndModel(providerId: String, modelId: String) {
        preferencesStore.update {
            it.copy(activeProviderId = providerId, activeModelId = modelId)
        }
        viewModelScope.launch {
            repository.logAudit(
                actionType = "switch_model",
                summary = "Switched routing to $providerId ($modelId)",
                approvalStatus = "approved",
                result = "ok"
            )
        }
    }

    // ---- Attachments (Chat & Files Module) ----

    fun attachDocument(uri: Uri) {
        viewModelScope.launch {
            loadAttachment(uri)
        }
    }

    fun attachImage(uri: Uri) {
        viewModelScope.launch {
            loadAttachment(uri, forceImage = true)
        }
    }

    fun clearPendingAttachment() {
        _pendingAttachment.value = null
    }

    private suspend fun loadAttachment(uri: Uri, forceImage: Boolean = false) {
        val context = getApplication<Application>()
        withContext(Dispatchers.IO) {
            try {
                val resolver = context.contentResolver
                val mimeType = if (forceImage) {
                    resolver.getType(uri) ?: "image/jpeg"
                } else {
                    resolver.getType(uri) ?: "application/octet-stream"
                }
                val displayName = RoohuRepository.resolveDisplayName(context, uri)
                val sizeBytes = RoohuRepository.resolveFileSize(context, uri)
                if (sizeBytes > MAX_ATTACHMENT_BYTES) {
                    _chatError.value = "File exceeds the 20 MB limit ($displayName)."
                    return@withContext
                }

                val isImage = mimeType.startsWith("image/")
                val isPdf = mimeType == "application/pdf" || displayName.endsWith(".pdf", true)
                val isText = mimeType.startsWith("text/") ||
                    mimeType in setOf("application/json", "application/xml", "application/javascript") ||
                    listOf(".txt", ".md", ".kt", ".py", ".js", ".ts", ".json", ".csv", ".xml", ".html", ".gradle", ".yml", ".yaml")
                        .any { displayName.endsWith(it, true) }

                if (!isImage && !isPdf && !isText) {
                    _chatError.value = "Unsupported format ($mimeType). Select PDF, image, or text/code files."
                    return@withContext
                }

                val bytes = resolver.openInputStream(uri)?.use { input ->
                    val buffer = ByteArrayOutputStream()
                    val data = ByteArray(8192)
                    var total = 0L
                    while (true) {
                        val read = input.read(data)
                        if (read == -1) break
                        total += read
                        if (total > MAX_ATTACHMENT_BYTES) {
                            throw IllegalArgumentException("File exceeds 20 MB limit.")
                        }
                        buffer.write(data, 0, read)
                    }
                    buffer.toByteArray()
                } ?: throw IllegalStateException("Unable to open selected file.")

                val bitmap = if (isImage) decodeScaledBitmap(bytes) else null
                val textContent = if (isText) {
                    String(bytes, Charsets.UTF_8).take(24_000)
                } else null

                _pendingAttachment.value = PendingAttachment(
                    uri = uri,
                    displayName = displayName,
                    mimeType = if (isPdf) "application/pdf" else mimeType,
                    sizeBytes = bytes.size.toLong(),
                    extractedText = textContent,
                    imageBitmap = bitmap,
                    pdfBytes = if (isPdf) bytes else null
                )
                _chatError.value = null
            } catch (e: Exception) {
                Log.e(TAG, "Failed to load attachment", e)
                _chatError.value = e.localizedMessage ?: "Failed to read selected file."
            }
        }
    }

    private fun decodeScaledBitmap(bytes: ByteArray, maxDim: Int = 1280): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / sample > maxDim || bounds.outHeight / sample > maxDim) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }

    // ---- Live Voice & Device Action Control ----

    fun runLiveVoiceCommand(rawText: String) {
        val clean = rawText.trim()
        if (clean.isEmpty()) return
        voiceManager.cancelListening()
        _liveUserTranscript.value = clean
        sendChatMessage(rawPrompt = clean, overrideAttachment = null, isLiveVoice = true)
    }

    fun clearLastAction() {
        _lastActionResult.value = null
    }

    fun toggleWakeService(enable: Boolean) {
        val app = getApplication<Application>()
        preferencesStore.update { it.copy(wakeWordEnabled = enable) }
        if (enable) {
            RoohuWakeService.start(app)
            _toastMessage.value = "Hands-free \"Roohu\" wake listening is ON."
            viewModelScope.launch {
                repository.logAudit(
                    actionType = "wake_service",
                    summary = "Enabled always-on \"Roohu\" wake listener",
                    approvalStatus = "approved",
                    result = "active"
                )
            }
        } else {
            RoohuWakeService.stop(app)
            _toastMessage.value = "Background wake listening stopped."
            viewModelScope.launch {
                repository.logAudit(
                    actionType = "wake_service",
                    summary = "Stopped always-on \"Roohu\" wake listener",
                    approvalStatus = "approved",
                    result = "stopped"
                )
            }
        }
    }

    fun testVoiceSample(langCode: String) {
        val sample = when (langCode) {
            "hi" -> "Namaste ji! Main hoon Roohu — aapki pyaari AI dost. Bataiye aaj kya dhoom machaayein?"
            "ur" -> "Assalam-o-Alaikum! Main hoon Roohu, aapki meethi aur thodi si shararti AI dost. Hukum kijiye!"
            else -> "Hey there! I'm Roohu — your warm, slightly witty AI companion. What shall we tackle first?"
        }
        voiceManager.speak(sample, forceLangCode = langCode)
    }

    fun clearAuditLogs() {
        viewModelScope.launch {
            repository.clearAuditLogs()
            _toastMessage.value = "App action history cleared."
        }
    }

    private fun buildActionReply(
        command: DeviceActionCommand,
        result: DeviceActionResult,
        langMode: String
    ): String {
        val lang = when (langMode) {
            "hi", "ur", "en" -> langMode
            else -> "en"
        }
        if (!result.success) {
            return when (lang) {
                "hi" -> "Oops, yeh kaam abhi nahi ho paaya: ${result.summary}. Thoda aur try karein?"
                "ur" -> "Maaf kijiye, yeh kaam abhi mukammal na ho saka: ${result.summary}."
                else -> "Oops, couldn't pull that off just yet — ${result.summary}. ${result.detail}".trim()
            }
        }
        return when (command) {
            is DeviceActionCommand.SwitchLanguage -> when (command.langCode) {
                "hi" -> "Bilkul ji! Ab hum Hindi mein baat karenge, bilkul wahi pyaari aawaaz ke saath."
                "ur" -> "Ji zaroor! Ab hum Urdu mein guftagu karenge, bilkul wahi apni meethi aawaaz ke saath."
                "en" -> "Switching smoothly to English — same voice, same charm!"
                else -> "Auto mode is on! Speak English, Hindi, or Urdu and I'll switch effortlessly."
            }
            is DeviceActionCommand.ToggleFlashlight -> when (lang) {
                "hi" -> if (command.turnOn) "Lejiye, roshni kar di! Flashlight on hai." else "Flashlight band kar di ji, ab sukoon se aaram."
                "ur" -> if (command.turnOn) "Lijiye, roshni ho gayi! Flashlight on hai." else "Flashlight band kar di hai."
                else -> if (command.turnOn) "Let there be light! Flashlight is on." else "Lights out — flashlight is off."
            }
            is DeviceActionCommand.OpenApp -> when (lang) {
                "hi" -> "Ji, ${result.summary.removePrefix("Opening ").trim()} khol rahi hoon!"
                "ur" -> "Ji, ${result.summary.removePrefix("Opening ").trim()} khol rahi hoon."
                else -> "${result.summary} for you — enjoy!"
            }
            is DeviceActionCommand.WebSearch -> when (lang) {
                "hi" -> "Abhi browser mein search kar rahi hoon: ${command.query}."
                "ur" -> "Abhi browser mein talaash kar rahi hoon: ${command.query}."
                else -> "On it! Searching the web for \"${command.query}\"."
            }
            is DeviceActionCommand.PlayYouTube -> when (lang) {
                "hi" -> "YouTube pe '${command.query}' nikaal rahi hoon — maze lo!"
                "ur" -> "YouTube par '${command.query}' khol rahi hoon."
                else -> "Queueing up \"${command.query}\" on YouTube!"
            }
            is DeviceActionCommand.SendMessage -> when (lang) {
                "hi" -> "Message draft ready hai! Bas ek baar confirm karke send kar dein."
                "ur" -> "Paigham ka draft tayyar hai! Ek baar tasdeeq kar ke bhej dein."
                else -> "Drafted your message and opened the composer — just tap send when ready!"
            }
            is DeviceActionCommand.DialCall -> when (lang) {
                "hi" -> "Dialer khol diya hai — tap karke call mila lijiye!"
                "ur" -> "Dialer khol diya hai — call milane ke liye tap karein."
                else -> "Opened the dialer for you — tap Call to connect!"
            }
            else -> result.summary + if (result.detail.isNotBlank()) " — ${result.detail}" else ""
        }
    }

    // ---- Streaming AI Chat ----

    fun sendChatMessage(
        rawPrompt: String,
        overrideAttachment: PendingAttachment? = null,
        isLiveVoice: Boolean = false
    ) {
        val prompt = rawPrompt.trim()
        val attachment = overrideAttachment ?: _pendingAttachment.value
        if (prompt.isEmpty() && attachment == null) return
        if (_isChatStreaming.value) return

        val effectivePrompt = if (prompt.isBlank() && attachment != null) {
            "Analyze and summarize the attached file: ${attachment.displayName}"
        } else prompt

        _chatError.value = null
        _pendingAttachment.value = null
        _liveUserTranscript.value = effectivePrompt
        _liveAssistantReply.value = ""
        voiceManager.stopSpeaking()

        val prefs = preferences.value
        val provider = activeProvider()
        val selectedModel = prefs.activeModelId.ifBlank { provider.selectedModel }
        val intent = IntentDetector.detect(effectivePrompt, attachment != null)

        streamJob = viewModelScope.launch {
            _isChatStreaming.value = true
            var activeConvIdForError: String? = null
            var placeholderIdForError: String? = null
            try {
                val convId = _activeConversationId.value ?: run {
                    val newId = UUID.randomUUID().toString()
                    val title = effectivePrompt.replace('\n', ' ').take(44)
                        .ifBlank { attachment?.displayName ?: "New Chat" }
                    repository.upsertConversation(
                        ConversationEntity(
                            id = newId,
                            title = title,
                            modelLabel = selectedModel
                        )
                    )
                    _activeConversationId.value = newId
                    preferencesStore.update { it.copy(lastActiveConversationId = newId) }
                    newId
                }
                activeConvIdForError = convId

                val userMsg = MessageEntity(
                    conversationId = convId,
                    role = "user",
                    content = effectivePrompt,
                    attachmentName = attachment?.displayName,
                    attachmentMime = attachment?.mimeType,
                    intentLabel = intent.label,
                    status = "complete"
                )
                repository.upsertMessage(userMsg)

                // Instant local device action path (open app, browser search, WhatsApp/SMS, dial, alarm, timer, torch, settings, language)
                val parsedCommand = if (attachment == null) FastCommandParser.parse(effectivePrompt) else null
                if (parsedCommand != null) {
                    val result = when (parsedCommand) {
                        is DeviceActionCommand.SwitchLanguage -> {
                            preferencesStore.update { it.copy(voiceLanguage = parsedCommand.langCode) }
                            deviceActionController.execute(parsedCommand)
                        }
                        is DeviceActionCommand.CreateTask -> {
                            repository.upsertTask(
                                TaskEntity(
                                    title = parsedCommand.title,
                                    dueAtLabel = parsedCommand.due
                                )
                            )
                            deviceActionController.execute(parsedCommand)
                        }
                        is DeviceActionCommand.SaveMemory -> {
                            repository.upsertMemory(
                                MemoryEntity(
                                    content = parsedCommand.content,
                                    category = parsedCommand.category,
                                    sourceRef = "Voice command"
                                )
                            )
                            deviceActionController.execute(parsedCommand)
                        }
                        else -> deviceActionController.execute(parsedCommand)
                    }

                    val targetLang = if (parsedCommand is DeviceActionCommand.SwitchLanguage) {
                        parsedCommand.langCode
                    } else prefs.voiceLanguage

                    val replyText = buildActionReply(parsedCommand, result, targetLang)
                    _lastActionResult.value = result
                    _liveAssistantReply.value = replyText

                    repository.logAudit(
                        actionType = result.actionType,
                        summary = result.summary,
                        approvalStatus = if (result.success) "approved" else "blocked",
                        result = result.detail.ifBlank { if (result.success) "executed" else "failed" }.take(140)
                    )

                    val actionReplyMsg = MessageEntity(
                        conversationId = convId,
                        role = "assistant",
                        content = replyText,
                        intentLabel = "Device Action",
                        modelUsed = "Roohu OS Action",
                        status = "complete",
                        createdAt = System.currentTimeMillis() + 1
                    )
                    repository.upsertMessage(actionReplyMsg)

                    val existingTitle = db.conversationDao().getById(convId)?.title
                        ?: effectivePrompt.take(44)
                    repository.updateConversationMetadata(
                        id = convId,
                        title = existingTitle,
                        modelLabel = "Roohu Action",
                        updatedAt = System.currentTimeMillis()
                    )

                    if (isLiveVoice || prefs.ttsEnabled) {
                        voiceManager.speak(
                            replyText,
                            forceLangCode = if (targetLang in setOf("en", "hi", "ur")) targetLang else null
                        )
                    }
                    return@launch
                }

                // Normal Gemini streaming path
                val existingHistory = repository.getMessages(convId)
                    .filter { it.id != userMsg.id && it.status == "complete" && (it.role == "user" || it.role == "assistant") }
                    .map { ChatTurn(it.role, it.content) }

                val approvedMemories = repository.getActiveMemoriesSnapshot()
                val builtContext = ContextBuilder.build(
                    userPrompt = effectivePrompt,
                    approvedMemories = approvedMemories,
                    includeMemories = prefs.sendMemoryContext,
                    permissionLevel = prefs.permissionLevel,
                    attachmentContext = attachment?.extractedText,
                    voiceLanguage = prefs.voiceLanguage,
                    voiceStyle = prefs.voiceStyle,
                    isLiveVoice = isLiveVoice
                )

                val memLabel = if (builtContext.usedMemories.isNotEmpty()) {
                    "${builtContext.usedMemories.size} saved ${if (builtContext.usedMemories.size == 1) "memory" else "memories"} used"
                } else null

                val assistantId = UUID.randomUUID().toString()
                placeholderIdForError = assistantId
                val placeholder = MessageEntity(
                    id = assistantId,
                    conversationId = convId,
                    role = "assistant",
                    content = "",
                    memoryRefsLabel = memLabel,
                    intentLabel = intent.label,
                    modelUsed = selectedModel,
                    status = "streaming",
                    createdAt = System.currentTimeMillis() + 1
                )
                repository.upsertMessage(placeholder)

                val buffer = StringBuilder()
                var usedModel = selectedModel

                modelRouter.streamCompletion(
                    provider = provider,
                    selectedModel = selectedModel,
                    systemPrompt = builtContext.systemPrompt,
                    history = existingHistory,
                    userPrompt = effectivePrompt,
                    imageBitmap = attachment?.imageBitmap,
                    pdfBytes = attachment?.pdfBytes,
                    pdfMimeType = attachment?.mimeType
                ).collect { chunk ->
                    buffer.append(chunk.deltaText)
                    usedModel = chunk.modelUsed
                    val partial = buffer.toString()
                    _liveAssistantReply.value = partial
                    repository.upsertMessage(
                        placeholder.copy(
                            content = partial,
                            modelUsed = usedModel,
                            status = "streaming"
                        )
                    )
                }

                val finalContent = buffer.toString().trim()
                if (finalContent.isEmpty()) {
                    val emptyMsg = "The model returned an empty response. Try again or switch providers in Model Hub."
                    _liveAssistantReply.value = emptyMsg
                    repository.upsertMessage(placeholder.copy(content = emptyMsg, status = "error"))
                    _chatError.value = "Model returned an empty response."
                } else {
                    _liveAssistantReply.value = finalContent
                    repository.upsertMessage(
                        placeholder.copy(
                            content = finalContent,
                            modelUsed = usedModel,
                            status = "complete"
                        )
                    )
                    val existingTitle = db.conversationDao().getById(convId)?.title
                        ?: effectivePrompt.take(44)
                    // Use UPDATE metadata instead of REPLACE so foreign-key CASCADE never deletes messages!
                    repository.updateConversationMetadata(
                        id = convId,
                        title = existingTitle,
                        modelLabel = usedModel,
                        updatedAt = System.currentTimeMillis()
                    )
                    if (isLiveVoice || prefs.ttsEnabled) {
                        voiceManager.speak(finalContent)
                    }
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Chat timed out", e)
                val msg = "Request timed out. Please retry or try Gemini 3.5 Flash-Lite."
                _chatError.value = msg
                finalizeErrorMessage(activeConvIdForError, placeholderIdForError, msg)
            } catch (e: CancellationException) {
                finalizeCancelledMessage(activeConvIdForError, placeholderIdForError)
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Chat request failed", e)
                val errText = e.localizedMessage ?: "AI request failed. Check connectivity and provider settings."
                _chatError.value = errText
                finalizeErrorMessage(activeConvIdForError, placeholderIdForError, "Error: $errText")
            } finally {
                _isChatStreaming.value = false
            }
        }
    }

    private suspend fun finalizeErrorMessage(convId: String?, msgId: String?, errorText: String) {
        if (convId == null || msgId == null) return
        runCatching {
            val target = repository.getMessages(convId).firstOrNull { it.id == msgId }
            if (target != null && target.status == "streaming") {
                val content = if (target.content.isNotBlank()) target.content else errorText
                val nextStatus = if (target.content.isNotBlank()) "complete" else "error"
                repository.upsertMessage(target.copy(content = content, status = nextStatus))
            }
        }
    }

    private suspend fun finalizeCancelledMessage(convId: String?, msgId: String?) {
        if (convId == null || msgId == null) return
        runCatching {
            val target = repository.getMessages(convId).firstOrNull { it.id == msgId }
            if (target != null && target.status == "streaming") {
                if (target.content.isNotBlank()) {
                    repository.upsertMessage(target.copy(status = "complete"))
                } else {
                    repository.deleteMessage(target.id)
                }
            }
        }
    }

    fun retryLastPrompt() {
        val convId = _activeConversationId.value ?: return
        viewModelScope.launch {
            val msgs = repository.getMessages(convId)
            val lastUser = msgs.lastOrNull { it.role == "user" } ?: return@launch
            val lastMsg = msgs.lastOrNull()
            if (lastMsg != null && lastMsg.status == "error") {
                repository.deleteMessage(lastMsg.id)
            }
            sendChatMessage(lastUser.content)
        }
    }

    fun cancelStreaming() {
        streamJob?.cancel()
        _isChatStreaming.value = false
    }

    // ---- Memory CRUD ----

    fun saveMemory(content: String, category: String, sourceRef: String = "Manual entry") {
        val clean = content.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            repository.upsertMemory(
                MemoryEntity(
                    content = clean,
                    category = category,
                    consentStatus = "approved",
                    sourceRef = sourceRef
                )
            )
            repository.logAudit(
                actionType = "create_memory",
                summary = "Saved [$category] memory from $sourceRef",
                approvalStatus = "approved",
                result = "saved"
            )
            _toastMessage.value = "Saved to approved memory."
        }
    }

    fun updateMemory(memory: MemoryEntity, newContent: String, newCategory: String) {
        val clean = newContent.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            repository.upsertMemory(
                memory.copy(
                    content = clean,
                    category = newCategory,
                    updatedAt = System.currentTimeMillis()
                )
            )
            _toastMessage.value = "Memory updated."
        }
    }

    fun toggleMemoryConsent(memory: MemoryEntity) {
        viewModelScope.launch {
            val next = if (memory.consentStatus == "approved") "paused" else "approved"
            repository.upsertMemory(
                memory.copy(consentStatus = next, updatedAt = System.currentTimeMillis())
            )
            _toastMessage.value = if (next == "approved") {
                "Memory enabled for AI context."
            } else {
                "Memory paused — excluded from AI context."
            }
        }
    }

    fun deleteMemory(id: String) {
        viewModelScope.launch {
            repository.softDeleteMemory(id)
            repository.logAudit(
                actionType = "delete_memory",
                summary = "Deleted saved memory (removed from retrieval)",
                approvalStatus = "approved",
                result = "deleted"
            )
            _toastMessage.value = "Memory deleted."
        }
    }

    // ---- Model Hub & Vault ----

    fun saveProviderConfig(
        provider: AiProviderEntity,
        baseUrl: String,
        modelId: String,
        newApiKey: String?,
        enabled: Boolean
    ) {
        viewModelScope.launch {
            if (!newApiKey.isNullOrBlank() && provider.credentialRef.isNotBlank()) {
                val ok = vault.saveCredential(provider.credentialRef, newApiKey)
                if (!ok) {
                    _toastMessage.value = "Could not encrypt API key in Android Keystore."
                    return@launch
                }
            }
            val updated = provider.copy(
                baseUrl = baseUrl.trim(),
                selectedModel = modelId.trim().ifBlank { provider.selectedModel },
                enabled = enabled
            )
            repository.updateProvider(updated)
            _toastMessage.value = "${provider.name} configuration saved securely."
        }
    }

    fun removeProviderKey(provider: AiProviderEntity) {
        if (provider.credentialRef.isBlank()) return
        vault.removeCredential(provider.credentialRef)
        viewModelScope.launch {
            repository.updateProvider(
                provider.copy(
                    lastTestStatus = "untested",
                    lastTestMessage = "API key removed from Keystore vault."
                )
            )
            _toastMessage.value = "API key deleted from Keystore."
        }
    }

    fun testProviderConnection(provider: AiProviderEntity) {
        if (_testingProviderId.value != null) return
        _testingProviderId.value = provider.id
        viewModelScope.launch {
            val result = modelRouter.testConnection(provider)
            repository.updateProvider(
                provider.copy(
                    lastTestStatus = if (result.success) "ok" else "failed",
                    lastTestMessage = result.message,
                    lastTestAt = System.currentTimeMillis()
                )
            )
            repository.logAudit(
                actionType = "test_provider",
                summary = "Tested ${provider.name}: ${if (result.success) "OK" else "Failed"}",
                approvalStatus = "approved",
                result = result.message.take(120)
            )
            _testingProviderId.value = null
            _toastMessage.value = result.message
        }
    }

    // ---- Tasks / Daily ----

    fun addTask(title: String, notes: String = "", dueAtLabel: String = "") {
        val clean = title.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            repository.upsertTask(
                TaskEntity(title = clean, notes = notes.trim(), dueAtLabel = dueAtLabel.trim())
            )
            repository.logAudit(
                actionType = "create_task",
                summary = "Created task: $clean",
                approvalStatus = "approved",
                result = "saved"
            )
            _toastMessage.value = "Task added."
        }
    }

    fun toggleTask(task: TaskEntity) {
        viewModelScope.launch {
            val next = if (task.status == "done") "open" else "done"
            repository.upsertTask(task.copy(status = next))
        }
    }

    fun deleteTask(id: String) {
        viewModelScope.launch {
            repository.deleteTask(id)
        }
    }

    fun generateDailySummary() {
        val openTasks = tasks.value.filter { it.status == "open" }
        val approvedMemories = memories.value.filter { it.consentStatus == "approved" }
        val provider = activeProvider()
        val modelId = preferences.value.activeModelId.ifBlank { provider.selectedModel }

        viewModelScope.launch {
            _dailySummaryState.value = StudioUiState(isLoading = true)
            try {
                val prompt = buildString {
                    appendLine("Create a concise, practical daily briefing based ONLY on this local user data:")
                    appendLine("Open tasks (${openTasks.size}):")
                    if (openTasks.isEmpty()) {
                        appendLine("- No open tasks saved yet.")
                    } else {
                        openTasks.forEach { appendLine("- ${it.title}${if (it.dueAtLabel.isNotBlank()) " (due: ${it.dueAtLabel})" else ""}") }
                    }
                    appendLine("Recent approved memories (${approvedMemories.size}):")
                    approvedMemories.take(5).forEach { appendLine("- [${it.category}] ${it.content}") }
                    appendLine("Provide: 1) Top focus, 2) Quick wins, 3) One realistic suggestion.")
                }
                val (output, used) = modelRouter.generateOnce(
                    provider = provider,
                    selectedModel = modelId,
                    systemPrompt = "You are Roohu Daily, a calm, practical personal planner. Never invent fake tasks.",
                    userPrompt = prompt
                )
                _dailySummaryState.value = StudioUiState(output = output, modelUsed = used)
                repository.logAudit("daily_briefing", "Generated daily summary via $used", "automatic_read", "ok")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _dailySummaryState.value = StudioUiState(error = e.localizedMessage ?: "Summary failed.")
            }
        }
    }

    // ---- Workflows / Automate ----

    fun addWorkflow(
        name: String,
        triggerType: String,
        actionType: String,
        actionSpec: String,
        permissionLevel: Int
    ) {
        if (name.isBlank() || actionSpec.isBlank()) return
        viewModelScope.launch {
            repository.upsertWorkflow(
                WorkflowEntity(
                    name = name.trim(),
                    triggerType = triggerType,
                    triggerSpec = "Manual trigger in Release 1.0",
                    actionType = actionType,
                    actionSpec = actionSpec.trim(),
                    permissionLevel = permissionLevel.coerceIn(1, 3),
                    enabled = true
                )
            )
            _toastMessage.value = "Workflow saved."
        }
    }

    fun toggleWorkflow(wf: WorkflowEntity) {
        viewModelScope.launch {
            repository.upsertWorkflow(wf.copy(enabled = !wf.enabled))
        }
    }

    fun deleteWorkflow(id: String) {
        viewModelScope.launch {
            repository.deleteWorkflow(id)
        }
    }

    fun executeApprovedWorkflow(wf: WorkflowEntity) {
        val decision = PolicyEngine.evaluate(wf.actionType, preferences.value.permissionLevel)
        viewModelScope.launch {
            if (!decision.allowed) {
                repository.upsertWorkflow(
                    wf.copy(lastRunStatus = "blocked", lastRunAt = System.currentTimeMillis())
                )
                repository.logAudit(wf.actionType, "Blocked '${wf.name}': ${decision.reason}", "blocked", "denied", decision.riskLevel)
                _toastMessage.value = decision.reason
                return@launch
            }

            when (wf.actionType) {
                "create_task" -> {
                    repository.upsertTask(TaskEntity(title = wf.actionSpec, notes = "Created by workflow: ${wf.name}"))
                }
                "create_memory" -> {
                    repository.upsertMemory(
                        MemoryEntity(content = wf.actionSpec, category = "Project", sourceRef = "Workflow: ${wf.name}")
                    )
                }
                "daily_briefing" -> {
                    generateDailySummary()
                }
            }

            repository.upsertWorkflow(
                wf.copy(
                    lastRunStatus = "completed",
                    lastRunAt = System.currentTimeMillis(),
                    runCount = wf.runCount + 1
                )
            )
            repository.logAudit(
                actionType = wf.actionType,
                summary = "Executed '${wf.name}' (${wf.actionSpec.take(60)})",
                approvalStatus = "approved",
                result = "completed",
                riskLevel = decision.riskLevel
            )
            _toastMessage.value = "Workflow '${wf.name}' executed."
        }
    }

    fun recordWorkflowRejection(wf: WorkflowEntity) {
        viewModelScope.launch {
            repository.upsertWorkflow(wf.copy(lastRunStatus = "rejected", lastRunAt = System.currentTimeMillis()))
            repository.logAudit(wf.actionType, "Rejected execution of '${wf.name}'", "rejected", "cancelled")
        }
    }

    // ---- Connect / Pairing ----

    fun generatePairingCode() {
        val code = "%06d".format(secureRandom.nextInt(1_000_000))
        val expiresAt = System.currentTimeMillis() + 120_000L
        pairingTimerJob?.cancel()
        pairingTimerJob = viewModelScope.launch {
            while (true) {
                val rem = ((expiresAt - System.currentTimeMillis()) / 1000L).toInt().coerceAtLeast(0)
                if (rem <= 0) {
                    _pairingSession.value = null
                    break
                }
                _pairingSession.value = PairingCodeSession(code, expiresAt, rem)
                delay(1000L)
            }
        }
        viewModelScope.launch {
            repository.logAudit("pairing_code", "Generated 2-minute single-use pairing code", "approved", "active")
        }
    }

    fun confirmPairDevice(deviceName: String, platform: String, enteredCode: String) {
        val session = _pairingSession.value
        if (session == null || enteredCode.trim() != session.code) {
            _toastMessage.value = "Pairing code invalid or expired. Generate a fresh code."
            return
        }
        pairingTimerJob?.cancel()
        _pairingSession.value = null // Single-use token consumed!
        viewModelScope.launch {
            val tokenId = "dev_${UUID.randomUUID().toString().take(8)}"
            repository.upsertDevice(
                PairedDeviceEntity(
                    deviceName = deviceName.trim().ifBlank { "$platform Companion" },
                    platform = platform,
                    pairingState = "paired",
                    tokenId = tokenId
                )
            )
            repository.logAudit(
                actionType = "pair_device",
                summary = "Paired $platform device '$deviceName' ($tokenId)",
                approvalStatus = "approved",
                result = "paired"
            )
            _toastMessage.value = "Device paired locally. Companion sync relay required for live transfer."
        }
    }

    fun revokeDevice(device: PairedDeviceEntity) {
        viewModelScope.launch {
            repository.revokeDevice(device.id)
            repository.logAudit(
                actionType = "revoke_device",
                summary = "Revoked credentials for '${device.deviceName}'",
                approvalStatus = "approved",
                result = "revoked"
            )
            _toastMessage.value = "Device credential revoked."
        }
    }

    // ---- Files Module ----

    fun indexPickedFile(uri: Uri) {
        val context = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val displayName = RoohuRepository.resolveDisplayName(context, uri)
                val mimeType = context.contentResolver.getType(uri) ?: "application/octet-stream"
                val sizeBytes = RoohuRepository.resolveFileSize(context, uri)
                if (sizeBytes > MAX_ATTACHMENT_BYTES) {
                    _toastMessage.value = "File exceeds 20 MB limit."
                    return@launch
                }
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: throw IllegalStateException("Could not open file.")
                if (bytes.size > MAX_ATTACHMENT_BYTES) {
                    _toastMessage.value = "File exceeds 20 MB limit."
                    return@launch
                }
                val hash = RoohuRepository.sha256Hex(bytes)
                val duplicate = repository.findFileByHash(hash)
                val isText = mimeType.startsWith("text/") ||
                    listOf(".txt", ".md", ".kt", ".py", ".js", ".ts", ".json", ".csv", ".xml")
                        .any { displayName.endsWith(it, true) }
                val extracted = if (isText) String(bytes, Charsets.UTF_8).take(16_000) else ""
                val state = when {
                    duplicate != null -> "duplicate"
                    isText || mimeType == "application/pdf" || mimeType.startsWith("image/") -> "indexed"
                    else -> "unsupported"
                }

                repository.upsertFile(
                    FileIndexEntity(
                        displayName = displayName,
                        uriString = uri.toString(),
                        mimeType = mimeType,
                        sizeBytes = bytes.size.toLong(),
                        sha256Hash = hash,
                        extractedText = extracted,
                        indexState = state
                    )
                )
                _toastMessage.value = if (duplicate != null) {
                    "Duplicate detected (matches ${duplicate.displayName})."
                } else {
                    "Indexed $displayName locally."
                }
            } catch (e: Exception) {
                Log.e(TAG, "File indexing failed", e)
                _toastMessage.value = e.localizedMessage ?: "Failed to index file."
            }
        }
    }

    fun analyzeIndexedFile(file: FileIndexEntity) {
        val context = getApplication<Application>()
        val provider = activeProvider()
        val modelId = preferences.value.activeModelId.ifBlank { provider.selectedModel }
        _analyzingFileId.value = file.id
        viewModelScope.launch {
            try {
                var bitmap: Bitmap? = null
                var pdfBytes: ByteArray? = null
                var textContent = file.extractedText
                if (file.mimeType.startsWith("image/") || file.mimeType == "application/pdf") {
                    withContext(Dispatchers.IO) {
                        val uri = Uri.parse(file.uriString)
                        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        if (bytes != null) {
                            if (file.mimeType.startsWith("image/")) {
                                bitmap = decodeScaledBitmap(bytes)
                            } else {
                                pdfBytes = bytes
                            }
                        }
                    }
                }
                val ctx = ContextBuilder.build(
                    userPrompt = "Summarize this file accurately.",
                    approvedMemories = emptyList(),
                    includeMemories = false,
                    permissionLevel = 1,
                    attachmentContext = textContent.takeIf { it.isNotBlank() }
                )
                val (summary, used) = modelRouter.generateOnce(
                    provider = provider,
                    selectedModel = modelId,
                    systemPrompt = ctx.systemPrompt,
                    userPrompt = "Summarize '${file.displayName}' clearly with key points and any notable details.",
                    imageBitmap = bitmap,
                    pdfBytes = pdfBytes,
                    pdfMimeType = file.mimeType
                )
                repository.upsertFile(file.copy(summary = summary, indexState = "summarized"))
                repository.logAudit("summarize_file", "Analyzed '${file.displayName}' via $used", "approved", "ok")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _toastMessage.value = e.localizedMessage ?: "File analysis failed. Re-pick the file if URI permission expired."
            } finally {
                _analyzingFileId.value = null
            }
        }
    }

    fun deleteIndexedFile(id: String) {
        viewModelScope.launch {
            repository.deleteFile(id)
            _toastMessage.value = "Removed from local file index."
        }
    }

    // ---- Code Studio ----

    fun runCodeStudio(mode: String, language: String, prompt: String) {
        val clean = prompt.trim()
        if (clean.isEmpty()) return
        val provider = activeProvider()
        val modelId = preferences.value.activeModelId.ifBlank { provider.selectedModel }
        viewModelScope.launch {
            _codeStudioState.value = StudioUiState(isLoading = true)
            try {
                val (output, used) = modelRouter.generateOnce(
                    provider = provider,
                    selectedModel = modelId,
                    systemPrompt = "You are Roohu Code, a precise senior software engineer. Respond cleanly in $language with concise explanations and safe, production-quality code.",
                    userPrompt = "Task: $mode ($language)\n\n$clean"
                )
                _codeStudioState.value = StudioUiState(output = output, modelUsed = used)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _codeStudioState.value = StudioUiState(error = e.localizedMessage ?: "Code request failed.")
            }
        }
    }

    // ---- Creative Studio ----

    fun runCreativeStudio(mode: String, prompt: String) {
        val clean = prompt.trim()
        if (clean.isEmpty()) return
        val provider = activeProvider()
        val modelId = preferences.value.activeModelId.ifBlank { provider.selectedModel }
        viewModelScope.launch {
            _creativeStudioState.value = StudioUiState(isLoading = true)
            try {
                val (output, used) = modelRouter.generateOnce(
                    provider = provider,
                    selectedModel = modelId,
                    systemPrompt = "You are Roohu Creative, a sharp writing and prompt-design assistant. Produce clean, ready-to-use output.",
                    userPrompt = "Mode: $mode\n\n$clean"
                )
                _creativeStudioState.value = StudioUiState(output = output, modelUsed = used)
                repository.upsertCreativeItem(
                    CreativeItemEntity(
                        title = clean.take(48),
                        prompt = clean,
                        outputText = output,
                        category = mode
                    )
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _creativeStudioState.value = StudioUiState(error = e.localizedMessage ?: "Creative request failed.")
            }
        }
    }

    fun deleteCreativeItem(id: String) {
        viewModelScope.launch {
            repository.deleteCreativeItem(id)
        }
    }

    // ---- Backup & Restore ----

    fun exportBackupToUri(uri: Uri) {
        val context = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val json = repository.exportBackupJson()
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(json.toByteArray(Charsets.UTF_8))
                } ?: throw IllegalStateException("Could not open export destination.")
                repository.logAudit("export_backup", "Exported credential-free JSON backup", "approved", "completed")
                _toastMessage.value = "Backup exported (API keys excluded)."
            } catch (e: Exception) {
                _toastMessage.value = e.localizedMessage ?: "Backup export failed."
            }
        }
    }

    fun importBackupFromUri(uri: Uri) {
        val context = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val raw = context.contentResolver.openInputStream(uri)?.use {
                    String(it.readBytes(), Charsets.UTF_8)
                } ?: throw IllegalStateException("Could not read backup file.")
                val res = repository.importBackupJson(raw)
                res.onSuccess { msg ->
                    repository.logAudit("restore_backup", msg, "approved", "completed")
                    _toastMessage.value = msg
                }.onFailure { err ->
                    _toastMessage.value = err.localizedMessage ?: "Invalid backup file."
                }
            } catch (e: Exception) {
                _toastMessage.value = e.localizedMessage ?: "Restore failed."
            }
        }
    }

    fun clearAllLocalData() {
        viewModelScope.launch {
            streamJob?.cancel()
            RoohuWakeService.stop(getApplication())
            _activeConversationId.value = null
            _liveUserTranscript.value = ""
            _liveAssistantReply.value = ""
            _lastActionResult.value = null
            repository.clearAllUserData()
            vault.clearAll()
            preferencesStore.reset()
            _toastMessage.value = "All local data and stored keys erased."
        }
    }

    override fun onCleared() {
        super.onCleared()
        pairingTimerJob?.cancel()
        voiceManager.release()
    }
}
