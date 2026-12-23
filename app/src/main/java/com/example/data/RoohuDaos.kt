package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

import androidx.room.Upsert

@Dao
interface ConversationDao {
    @Query("SELECT * FROM conversations ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<ConversationEntity>>

    @Query("SELECT * FROM conversations WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): ConversationEntity?

    // CRITICAL: @Upsert compiles to INSERT ... ON CONFLICT DO UPDATE so it NEVER triggers
    // DELETE + ON DELETE CASCADE on child MessageEntity rows (unlike OnConflictStrategy.REPLACE).
    @Upsert
    suspend fun upsert(conversation: ConversationEntity)

    @Query("UPDATE conversations SET title = :title, modelLabel = :modelLabel, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateMetadata(id: String, title: String, modelLabel: String, updatedAt: Long)

    @Query("DELETE FROM conversations WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM conversations")
    suspend fun clearAll()

    @Query("SELECT * FROM conversations")
    suspend fun getAllSnapshot(): List<ConversationEntity>
}

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY createdAt ASC")
    fun observeByConversation(conversationId: String): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY createdAt ASC")
    suspend fun getByConversation(conversationId: String): List<MessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(message: MessageEntity)

    @Query("DELETE FROM messages WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM messages")
    suspend fun clearAll()

    @Query("SELECT * FROM messages")
    suspend fun getAllSnapshot(): List<MessageEntity>
}

@Dao
interface MemoryDao {
    @Query("SELECT * FROM memories WHERE isDeleted = 0 ORDER BY updatedAt DESC")
    fun observeActive(): Flow<List<MemoryEntity>>

    @Query("SELECT * FROM memories WHERE isDeleted = 0 ORDER BY updatedAt DESC")
    suspend fun getActiveSnapshot(): List<MemoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(memory: MemoryEntity)

    @Query("UPDATE memories SET isDeleted = 1, updatedAt = :now WHERE id = :id")
    suspend fun softDelete(id: String, now: Long = System.currentTimeMillis())

    @Query("DELETE FROM memories WHERE id = :id")
    suspend fun hardDelete(id: String)

    @Query("DELETE FROM memories")
    suspend fun clearAll()
}

@Dao
interface ProviderDao {
    @Query("SELECT * FROM ai_providers ORDER BY CASE WHEN id = 'firebase_gemini' THEN 0 ELSE 1 END, name ASC")
    fun observeAll(): Flow<List<AiProviderEntity>>

    @Query("SELECT * FROM ai_providers")
    suspend fun getAllSnapshot(): List<AiProviderEntity>

    @Query("SELECT * FROM ai_providers WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): AiProviderEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(providers: List<AiProviderEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(provider: AiProviderEntity)

    @Update
    suspend fun update(provider: AiProviderEntity)
}

@Dao
interface TaskDao {
    @Query("SELECT * FROM tasks ORDER BY CASE WHEN status = 'open' THEN 0 ELSE 1 END, createdAt DESC")
    fun observeAll(): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks")
    suspend fun getAllSnapshot(): List<TaskEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(task: TaskEntity)

    @Query("DELETE FROM tasks WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM tasks")
    suspend fun clearAll()
}

@Dao
interface WorkflowDao {
    @Query("SELECT * FROM workflows ORDER BY name ASC")
    fun observeAll(): Flow<List<WorkflowEntity>>

    @Query("SELECT * FROM workflows")
    suspend fun getAllSnapshot(): List<WorkflowEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(workflow: WorkflowEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(workflows: List<WorkflowEntity>)

    @Query("DELETE FROM workflows WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM workflows")
    suspend fun clearAll()
}

@Dao
interface FileIndexDao {
    @Query("SELECT * FROM file_index ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<FileIndexEntity>>

    @Query("SELECT * FROM file_index WHERE sha256Hash = :hash LIMIT 1")
    suspend fun findByHash(hash: String): FileIndexEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(file: FileIndexEntity)

    @Query("DELETE FROM file_index WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM file_index")
    suspend fun clearAll()
}

@Dao
interface DeviceDao {
    @Query("SELECT * FROM paired_devices ORDER BY lastSeenAt DESC")
    fun observeAll(): Flow<List<PairedDeviceEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(device: PairedDeviceEntity)

    @Query("UPDATE paired_devices SET pairingState = 'revoked', lastSeenAt = :now WHERE id = :id")
    suspend fun revoke(id: String, now: Long = System.currentTimeMillis())

    @Query("DELETE FROM paired_devices WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM paired_devices")
    suspend fun clearAll()
}

@Dao
interface AuditLogDao {
    @Query("SELECT * FROM audit_logs ORDER BY timestamp DESC LIMIT 200")
    fun observeRecent(): Flow<List<AuditLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(log: AuditLogEntity)

    @Query("DELETE FROM audit_logs")
    suspend fun clearAll()
}

@Dao
interface CreativeDao {
    @Query("SELECT * FROM creative_items ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<CreativeItemEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: CreativeItemEntity)

    @Query("DELETE FROM creative_items WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM creative_items")
    suspend fun clearAll()
}
