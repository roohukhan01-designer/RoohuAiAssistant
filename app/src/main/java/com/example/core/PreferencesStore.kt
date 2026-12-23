package com.example.core

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class UserPreferences(
    val displayName: String = "Roohu User",
    val activeProviderId: String = "firebase_gemini",
    val activeModelId: String = "gemini-4-hydrogen",
    val routingMode: String = "balanced", // balanced | speed | local_first
    val permissionLevel: Int = 2, // 1=Read-only, 2=Assisted, 3=Approved automation
    val sendMemoryContext: Boolean = true,
    val ttsEnabled: Boolean = true,
    val darkTheme: Boolean = true,
    val reducedMotion: Boolean = false,
    val syncConversations: Boolean = true,
    val syncMemories: Boolean = true,
    val syncTasks: Boolean = false,
    // Voice, persona, language & background assistant prefs
    val voiceLanguage: String = "auto", // auto | en | hi | ur
    val voiceStyle: String = "sweet_warm", // sweet_warm | playful_witty | calm_clear
    val voicePitch: Float = 1.07f,
    val voiceRate: Float = 0.95f,
    val wakeWordEnabled: Boolean = false,
    val floatingBubbleEnabled: Boolean = false,
    val lastActiveConversationId: String? = null,
)

class PreferencesStore(context: Context) {
    private val prefs = context.getSharedPreferences("roohu_user_prefs", Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(load())
    val state: StateFlow<UserPreferences> = _state.asStateFlow()

    private fun load(): UserPreferences = UserPreferences(
        displayName = prefs.getString("display_name", "Roohu User") ?: "Roohu User",
        activeProviderId = prefs.getString("active_provider_id", "firebase_gemini")
            ?: "firebase_gemini",
        activeModelId = prefs.getString("active_model_id", "gemini-4-hydrogen")
            ?: "gemini-4-hydrogen",
        routingMode = prefs.getString("routing_mode", "balanced") ?: "balanced",
        permissionLevel = prefs.getInt("permission_level", 2).coerceIn(1, 3),
        sendMemoryContext = prefs.getBoolean("send_memory_context", true),
        ttsEnabled = prefs.getBoolean("tts_enabled", true),
        darkTheme = prefs.getBoolean("dark_theme", true),
        reducedMotion = prefs.getBoolean("reduced_motion", false),
        syncConversations = prefs.getBoolean("sync_conversations", true),
        syncMemories = prefs.getBoolean("sync_memories", true),
        syncTasks = prefs.getBoolean("sync_tasks", false),
        voiceLanguage = prefs.getString("voice_language", "auto") ?: "auto",
        voiceStyle = prefs.getString("voice_style", "sweet_warm") ?: "sweet_warm",
        voicePitch = prefs.getFloat("voice_pitch", 1.07f).coerceIn(0.8f, 1.3f),
        voiceRate = prefs.getFloat("voice_rate", 0.95f).coerceIn(0.75f, 1.25f),
        wakeWordEnabled = prefs.getBoolean("wake_word_enabled", false),
        floatingBubbleEnabled = prefs.getBoolean("floating_bubble_enabled", false),
        lastActiveConversationId = prefs.getString("last_active_conversation_id", null),
    )

    fun update(transform: (UserPreferences) -> UserPreferences) {
        val next = transform(_state.value)
        _state.value = next
        prefs.edit()
            .putString("display_name", next.displayName.trim().ifBlank { "Roohu User" })
            .putString("active_provider_id", next.activeProviderId)
            .putString("active_model_id", next.activeModelId)
            .putString("routing_mode", next.routingMode)
            .putInt("permission_level", next.permissionLevel.coerceIn(1, 3))
            .putBoolean("send_memory_context", next.sendMemoryContext)
            .putBoolean("tts_enabled", next.ttsEnabled)
            .putBoolean("dark_theme", next.darkTheme)
            .putBoolean("reduced_motion", next.reducedMotion)
            .putBoolean("sync_conversations", next.syncConversations)
            .putBoolean("sync_memories", next.syncMemories)
            .putBoolean("sync_tasks", next.syncTasks)
            .putString("voice_language", next.voiceLanguage)
            .putString("voice_style", next.voiceStyle)
            .putFloat("voice_pitch", next.voicePitch.coerceIn(0.8f, 1.3f))
            .putFloat("voice_rate", next.voiceRate.coerceIn(0.75f, 1.25f))
            .putBoolean("wake_word_enabled", next.wakeWordEnabled)
            .putBoolean("floating_bubble_enabled", next.floatingBubbleEnabled)
            .putString("last_active_conversation_id", next.lastActiveConversationId)
            .apply()
    }

    fun reset() {
        prefs.edit().clear().apply()
        _state.value = UserPreferences()
    }
}
