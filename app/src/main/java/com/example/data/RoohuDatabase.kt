package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        ConversationEntity::class,
        MessageEntity::class,
        MemoryEntity::class,
        AiProviderEntity::class,
        TaskEntity::class,
        WorkflowEntity::class,
        FileIndexEntity::class,
        PairedDeviceEntity::class,
        AuditLogEntity::class,
        CreativeItemEntity::class,
    ],
    version = 1,
    exportSchema = false
)
abstract class RoohuDatabase : RoomDatabase() {
    abstract fun conversationDao(): ConversationDao
    abstract fun messageDao(): MessageDao
    abstract fun memoryDao(): MemoryDao
    abstract fun providerDao(): ProviderDao
    abstract fun taskDao(): TaskDao
    abstract fun workflowDao(): WorkflowDao
    abstract fun fileIndexDao(): FileIndexDao
    abstract fun deviceDao(): DeviceDao
    abstract fun auditLogDao(): AuditLogDao
    abstract fun creativeDao(): CreativeDao

    companion object {
        @Volatile
        private var INSTANCE: RoohuDatabase? = null

        fun getInstance(context: Context): RoohuDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    RoohuDatabase::class.java,
                    "roohu_ai_os.db"
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }

        fun defaultProviders(): List<AiProviderEntity> = listOf(
            AiProviderEntity(
                id = "firebase_gemini",
                name = "Gemini (Built-in)",
                adapterType = "firebase_gemini",
                baseUrl = "Firebase AI Logic",
                credentialRef = "",
                selectedModel = "gemini-4-hydrogen",
                capabilities = "Text,Vision,Streaming,Failover",
                privacyMode = "Cloud (App Check)",
                costTier = "Included (No Key)",
                requiresKey = false,
                enabled = true,
                lastTestStatus = "ready",
                lastTestMessage = "Configured via Firebase AI Logic & App Check"
            ),
            AiProviderEntity(
                id = "openai",
                name = "OpenAI API",
                adapterType = "openai",
                baseUrl = "https://api.openai.com/v1",
                credentialRef = "cred_openai",
                selectedModel = "gpt-4o-mini",
                capabilities = "Text,Vision,Streaming",
                privacyMode = "Cloud (BYOK)",
                costTier = "BYOK Metered",
                requiresKey = true,
                enabled = false,
                lastTestStatus = "untested",
                lastTestMessage = "Add an API key in Model Hub to test"
            ),
            AiProviderEntity(
                id = "anthropic",
                name = "Anthropic API",
                adapterType = "anthropic",
                baseUrl = "https://api.anthropic.com/v1",
                credentialRef = "cred_anthropic",
                selectedModel = "claude-3-5-sonnet-latest",
                capabilities = "Text,Writing,Reasoning",
                privacyMode = "Cloud (BYOK)",
                costTier = "BYOK Metered",
                requiresKey = true,
                enabled = false,
                lastTestStatus = "untested",
                lastTestMessage = "Add an API key in Model Hub to test"
            ),
            AiProviderEntity(
                id = "openrouter",
                name = "OpenRouter",
                adapterType = "openrouter",
                baseUrl = "https://openrouter.ai/api/v1",
                credentialRef = "cred_openrouter",
                selectedModel = "google/gemini-2.5-flash",
                capabilities = "Multi-model,Text,Routing",
                privacyMode = "Cloud (BYOK)",
                costTier = "BYOK Metered",
                requiresKey = true,
                enabled = false,
                lastTestStatus = "untested",
                lastTestMessage = "Add an API key in Model Hub to test"
            ),
            AiProviderEntity(
                id = "ollama",
                name = "Ollama (Local / Desktop)",
                adapterType = "ollama",
                baseUrl = "http://10.0.2.2:11434",
                credentialRef = "",
                selectedModel = "llama3.2",
                capabilities = "Text,Local,Offline",
                privacyMode = "Local Network",
                costTier = "Local Hardware",
                requiresKey = false,
                enabled = false,
                lastTestStatus = "untested",
                lastTestMessage = "Requires a reachable Ollama host on LAN/desktop"
            ),
            AiProviderEntity(
                id = "llamacpp",
                name = "llama.cpp Server",
                adapterType = "llamacpp",
                baseUrl = "http://10.0.2.2:8080/v1",
                credentialRef = "cred_llamacpp",
                selectedModel = "local-model",
                capabilities = "Text,Local,OpenAI-Compat",
                privacyMode = "Local Network",
                costTier = "Local Hardware",
                requiresKey = false,
                enabled = false,
                lastTestStatus = "untested",
                lastTestMessage = "Compatible with local llama.cpp HTTP server"
            ),
        )

        fun defaultWorkflows(): List<WorkflowEntity> = listOf(
            WorkflowEntity(
                id = "wf_daily_briefing",
                name = "Daily Summary Briefing",
                triggerType = "Manual",
                triggerSpec = "Run from Automate or Daily",
                actionType = "daily_briefing",
                actionSpec = "Summarize open tasks and approved project memories",
                permissionLevel = 1,
                enabled = true
            ),
            WorkflowEntity(
                id = "wf_task_capture",
                name = "Quick Task Capture",
                triggerType = "Manual",
                triggerSpec = "User confirms task title",
                actionType = "create_task",
                actionSpec = "Review pending notes and follow-ups",
                permissionLevel = 2,
                enabled = true
            ),
        )
    }
}
