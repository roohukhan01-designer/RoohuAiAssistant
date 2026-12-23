package com.example.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

@Entity(tableName = "conversations")
data class ConversationEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val title: String,
    val modelLabel: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "messages",
    foreignKeys = [
        ForeignKey(
            entity = ConversationEntity::class,
            parentColumns = ["id"],
            childColumns = ["conversationId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("conversationId")]
)
data class MessageEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val conversationId: String,
    val role: String, // user | assistant | system
    val content: String,
    val attachmentName: String? = null,
    val attachmentMime: String? = null,
    val memoryRefsLabel: String? = null, // comma-separated snippets/categories used
    val intentLabel: String? = null,
    val modelUsed: String? = null,
    val status: String = "complete", // complete | streaming | error
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "memories")
data class MemoryEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val content: String,
    val category: String = "Fact", // Preference | Fact | Project | Note
    val consentStatus: String = "approved", // approved | paused
    val sourceRef: String = "Manual entry",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val isDeleted: Boolean = false,
)

@Entity(tableName = "ai_providers")
data class AiProviderEntity(
    @PrimaryKey val id: String,
    val name: String,
    val adapterType: String, // firebase_gemini | openai | anthropic | openrouter | ollama | llamacpp
    val baseUrl: String,
    val credentialRef: String, // Empty for firebase_gemini or local keyless runtimes
    val selectedModel: String,
    val capabilities: String, // Text,Vision,Streaming,Local
    val privacyMode: String, // Cloud (App Check) | Cloud (BYOK) | Local Network
    val costTier: String, // Included | BYOK Metered | Local Hardware
    val requiresKey: Boolean,
    val enabled: Boolean,
    val lastTestStatus: String = "untested", // untested | ok | failed | ready
    val lastTestMessage: String = "",
    val lastTestAt: Long = 0L,
)

@Entity(tableName = "tasks")
data class TaskEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val title: String,
    val notes: String = "",
    val dueAtLabel: String = "",
    val status: String = "open", // open | done
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "workflows")
data class WorkflowEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val name: String,
    val triggerType: String, // Manual | Daily Schedule | New File
    val triggerSpec: String,
    val actionType: String, // create_task | daily_briefing | create_memory | export_backup
    val actionSpec: String,
    val permissionLevel: Int = 2,
    val enabled: Boolean = true,
    val lastRunStatus: String = "never", // never | completed | blocked | rejected
    val lastRunAt: Long = 0L,
    val runCount: Int = 0,
)

@Entity(tableName = "file_index")
data class FileIndexEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val displayName: String,
    val uriString: String,
    val mimeType: String,
    val sizeBytes: Long,
    val sha256Hash: String,
    val extractedText: String,
    val summary: String = "",
    val indexState: String = "indexed", // indexed | summarized | duplicate | unsupported
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "paired_devices")
data class PairedDeviceEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val deviceName: String,
    val platform: String, // Windows | Android
    val pairingState: String, // paired | revoked
    val tokenId: String,
    val lastSeenAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "audit_logs")
data class AuditLogEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val actionType: String,
    val summary: String,
    val approvalStatus: String, // approved | rejected | blocked | automatic_read
    val result: String,
    val riskLevel: String = "low", // low | medium | high
    val timestamp: Long = System.currentTimeMillis(),
)

@Entity(tableName = "creative_items")
data class CreativeItemEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val title: String,
    val prompt: String,
    val outputText: String,
    val category: String = "Draft", // Draft | Prompt | Brainstorm | Code Note
    val createdAt: Long = System.currentTimeMillis(),
)
