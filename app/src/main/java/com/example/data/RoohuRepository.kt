package com.example.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

class RoohuRepository(private val db: RoohuDatabase) {

    val conversations: Flow<List<ConversationEntity>> = db.conversationDao().observeAll()
    val memories: Flow<List<MemoryEntity>> = db.memoryDao().observeActive()
    val providers: Flow<List<AiProviderEntity>> = db.providerDao().observeAll()
    val tasks: Flow<List<TaskEntity>> = db.taskDao().observeAll()
    val workflows: Flow<List<WorkflowEntity>> = db.workflowDao().observeAll()
    val files: Flow<List<FileIndexEntity>> = db.fileIndexDao().observeAll()
    val devices: Flow<List<PairedDeviceEntity>> = db.deviceDao().observeAll()
    val auditLogs: Flow<List<AuditLogEntity>> = db.auditLogDao().observeRecent()
    val creativeItems: Flow<List<CreativeItemEntity>> = db.creativeDao().observeAll()

    fun observeMessages(conversationId: String): Flow<List<MessageEntity>> =
        db.messageDao().observeByConversation(conversationId)

    suspend fun getMessages(conversationId: String): List<MessageEntity> =
        db.messageDao().getByConversation(conversationId)

    suspend fun getActiveMemoriesSnapshot(): List<MemoryEntity> =
        db.memoryDao().getActiveSnapshot()

    suspend fun ensureSeeded() {
        val existingProviders = db.providerDao().getAllSnapshot()
        if (existingProviders.isEmpty()) {
            db.providerDao().upsertAll(RoohuDatabase.defaultProviders())
        }
        val existingWorkflows = db.workflowDao().getAllSnapshot()
        if (existingWorkflows.isEmpty()) {
            db.workflowDao().upsertAll(RoohuDatabase.defaultWorkflows())
        }
    }

    suspend fun upsertConversation(conversation: ConversationEntity) =
        db.conversationDao().upsert(conversation)

    suspend fun updateConversationMetadata(id: String, title: String, modelLabel: String, updatedAt: Long) =
        db.conversationDao().updateMetadata(id, title, modelLabel, updatedAt)

    suspend fun deleteConversation(id: String) =
        db.conversationDao().deleteById(id)

    suspend fun upsertMessage(message: MessageEntity) =
        db.messageDao().upsert(message)

    suspend fun deleteMessage(id: String) =
        db.messageDao().deleteById(id)

    suspend fun upsertMemory(memory: MemoryEntity) =
        db.memoryDao().upsert(memory)

    suspend fun softDeleteMemory(id: String) =
        db.memoryDao().softDelete(id)

    suspend fun updateProvider(provider: AiProviderEntity) =
        db.providerDao().upsert(provider)

    suspend fun getProvider(id: String): AiProviderEntity? =
        db.providerDao().getById(id)

    suspend fun upsertTask(task: TaskEntity) =
        db.taskDao().upsert(task)

    suspend fun deleteTask(id: String) =
        db.taskDao().deleteById(id)

    suspend fun upsertWorkflow(workflow: WorkflowEntity) =
        db.workflowDao().upsert(workflow)

    suspend fun deleteWorkflow(id: String) =
        db.workflowDao().deleteById(id)

    suspend fun findFileByHash(hash: String): FileIndexEntity? =
        db.fileIndexDao().findByHash(hash)

    suspend fun upsertFile(file: FileIndexEntity) =
        db.fileIndexDao().upsert(file)

    suspend fun deleteFile(id: String) =
        db.fileIndexDao().deleteById(id)

    suspend fun upsertDevice(device: PairedDeviceEntity) =
        db.deviceDao().upsert(device)

    suspend fun revokeDevice(id: String) =
        db.deviceDao().revoke(id)

    suspend fun deleteDevice(id: String) =
        db.deviceDao().deleteById(id)

    suspend fun logAudit(
        actionType: String,
        summary: String,
        approvalStatus: String,
        result: String,
        riskLevel: String = "low"
    ) {
        db.auditLogDao().insert(
            AuditLogEntity(
                actionType = actionType,
                summary = summary,
                approvalStatus = approvalStatus,
                result = result,
                riskLevel = riskLevel
            )
        )
    }

    suspend fun clearAuditLogs() = db.auditLogDao().clearAll()

    suspend fun upsertCreativeItem(item: CreativeItemEntity) =
        db.creativeDao().upsert(item)

    suspend fun deleteCreativeItem(id: String) =
        db.creativeDao().deleteById(id)

    suspend fun clearAllUserData() {
        db.messageDao().clearAll()
        db.conversationDao().clearAll()
        db.memoryDao().clearAll()
        db.taskDao().clearAll()
        db.fileIndexDao().clearAll()
        db.deviceDao().clearAll()
        db.creativeDao().clearAll()
        db.auditLogDao().clearAll()
        db.workflowDao().clearAll()
        db.workflowDao().upsertAll(RoohuDatabase.defaultWorkflows())
        db.providerDao().upsertAll(RoohuDatabase.defaultProviders())
    }

    /**
     * Exports local workspace data as JSON. Provider API keys are strictly excluded.
     */
    suspend fun exportBackupJson(): String = withContext(Dispatchers.IO) {
        val root = JSONObject()
        root.put("format", "roohu-ai-os-backup")
        root.put("version", 1)
        root.put("exportedAt", System.currentTimeMillis())
        root.put("note", "API credentials are intentionally excluded for security.")

        val convArr = JSONArray()
        db.conversationDao().getAllSnapshot().forEach { c ->
            convArr.put(
                JSONObject()
                    .put("id", c.id)
                    .put("title", c.title)
                    .put("modelLabel", c.modelLabel)
                    .put("createdAt", c.createdAt)
                    .put("updatedAt", c.updatedAt)
            )
        }
        root.put("conversations", convArr)

        val msgArr = JSONArray()
        db.messageDao().getAllSnapshot().forEach { m ->
            msgArr.put(
                JSONObject()
                    .put("id", m.id)
                    .put("conversationId", m.conversationId)
                    .put("role", m.role)
                    .put("content", m.content)
                    .put("attachmentName", m.attachmentName ?: "")
                    .put("intentLabel", m.intentLabel ?: "")
                    .put("modelUsed", m.modelUsed ?: "")
                    .put("status", m.status)
                    .put("createdAt", m.createdAt)
            )
        }
        root.put("messages", msgArr)

        val memArr = JSONArray()
        db.memoryDao().getActiveSnapshot().forEach { m ->
            memArr.put(
                JSONObject()
                    .put("id", m.id)
                    .put("content", m.content)
                    .put("category", m.category)
                    .put("consentStatus", m.consentStatus)
                    .put("sourceRef", m.sourceRef)
                    .put("createdAt", m.createdAt)
                    .put("updatedAt", m.updatedAt)
            )
        }
        root.put("memories", memArr)

        val taskArr = JSONArray()
        db.taskDao().getAllSnapshot().forEach { t ->
            taskArr.put(
                JSONObject()
                    .put("id", t.id)
                    .put("title", t.title)
                    .put("notes", t.notes)
                    .put("dueAtLabel", t.dueAtLabel)
                    .put("status", t.status)
                    .put("createdAt", t.createdAt)
            )
        }
        root.put("tasks", taskArr)

        val wfArr = JSONArray()
        db.workflowDao().getAllSnapshot().forEach { w ->
            wfArr.put(
                JSONObject()
                    .put("id", w.id)
                    .put("name", w.name)
                    .put("triggerType", w.triggerType)
                    .put("triggerSpec", w.triggerSpec)
                    .put("actionType", w.actionType)
                    .put("actionSpec", w.actionSpec)
                    .put("permissionLevel", w.permissionLevel)
                    .put("enabled", w.enabled)
            )
        }
        root.put("workflows", wfArr)

        root.toString(2)
    }

    suspend fun importBackupJson(rawJson: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val root = JSONObject(rawJson)
            require(root.optString("format") == "roohu-ai-os-backup") {
                "Unsupported backup format. Expected a Roohu AI OS JSON export."
            }
            var importedCount = 0

            val convArr = root.optJSONArray("conversations") ?: JSONArray()
            for (i in 0 until convArr.length()) {
                val obj = convArr.getJSONObject(i)
                val id = obj.optString("id").ifBlank { continue }
                db.conversationDao().upsert(
                    ConversationEntity(
                        id = id,
                        title = obj.optString("title", "Imported chat").take(120),
                        modelLabel = obj.optString("modelLabel", "Gemini"),
                        createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                        updatedAt = obj.optLong("updatedAt", System.currentTimeMillis())
                    )
                )
                importedCount++
            }

            val msgArr = root.optJSONArray("messages") ?: JSONArray()
            for (i in 0 until msgArr.length()) {
                val obj = msgArr.getJSONObject(i)
                val id = obj.optString("id").ifBlank { continue }
                val convId = obj.optString("conversationId").ifBlank { continue }
                db.messageDao().upsert(
                    MessageEntity(
                        id = id,
                        conversationId = convId,
                        role = obj.optString("role", "user"),
                        content = obj.optString("content", ""),
                        attachmentName = obj.optString("attachmentName").ifBlank { null },
                        intentLabel = obj.optString("intentLabel").ifBlank { null },
                        modelUsed = obj.optString("modelUsed").ifBlank { null },
                        status = obj.optString("status", "complete"),
                        createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                    )
                )
            }

            val memArr = root.optJSONArray("memories") ?: JSONArray()
            for (i in 0 until memArr.length()) {
                val obj = memArr.getJSONObject(i)
                val id = obj.optString("id").ifBlank { continue }
                db.memoryDao().upsert(
                    MemoryEntity(
                        id = id,
                        content = obj.optString("content", ""),
                        category = obj.optString("category", "Fact"),
                        consentStatus = obj.optString("consentStatus", "approved"),
                        sourceRef = obj.optString("sourceRef", "Imported backup"),
                        createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                        updatedAt = obj.optLong("updatedAt", System.currentTimeMillis()),
                        isDeleted = false
                    )
                )
                importedCount++
            }

            val taskArr = root.optJSONArray("tasks") ?: JSONArray()
            for (i in 0 until taskArr.length()) {
                val obj = taskArr.getJSONObject(i)
                val id = obj.optString("id").ifBlank { continue }
                db.taskDao().upsert(
                    TaskEntity(
                        id = id,
                        title = obj.optString("title", "Task").take(200),
                        notes = obj.optString("notes", ""),
                        dueAtLabel = obj.optString("dueAtLabel", ""),
                        status = obj.optString("status", "open"),
                        createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                    )
                )
                importedCount++
            }

            "Restored $importedCount records safely (credentials excluded)."
        }
    }

    companion object {
        fun sha256Hex(bytes: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            return digest.joinToString("") { "%02x".format(it) }
        }

        fun resolveDisplayName(context: Context, uri: Uri): String {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) return cursor.getString(idx) ?: "selected_file"
                    }
                }
            return uri.lastPathSegment?.substringAfterLast('/') ?: "selected_file"
        }

        fun resolveFileSize(context: Context, uri: Uri): Long {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (idx >= 0) return cursor.getLong(idx)
                    }
                }
            return 0L
        }
    }
}
