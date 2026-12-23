package com.example.ai

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.example.core.SecureCredentialVault
import com.example.core.configureAppCheck
import com.example.core.ensureFirebaseInitialized
import com.example.core.lastFirebaseInitError
import com.example.data.AiProviderEntity
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.util.concurrent.TimeUnit

private const val TAG = "ModelRouter"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val PRIMARY_GEMINI_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_GEMINI_MODEL = "gemini-3.5-flash-lite"

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class ChatTurn(val role: String, val text: String)

data class StreamChunk(
    val deltaText: String,
    val modelUsed: String
)

data class ConnectionTestResult(
    val success: Boolean,
    val message: String
)

class ModelRouter(
    private val context: Context,
    private val vault: SecureCredentialVault
) {

    // Zero body/header logging to prevent accidental credential exposure.
    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in message }
        }
        return false
    }

    private fun buildGeminiModel(
        modelName: String,
        level: ThinkingLevel,
        systemPrompt: String
    ): GenerativeModel {
        val app = ensureFirebaseInitialized(context) ?: run {
            val detail = lastFirebaseInitError ?: "Missing google-services config in this APK."
            throw IllegalStateException("Cloud AI isn't initialized on this build ($detail). Re-install the latest APK or configure a BYOK provider in Model Hub.")
        }
        // Ensure App Check is installed even if a background service or process restart invoked ModelRouter first.
        configureAppCheck(context, null)
        return Firebase.ai(app = app).generativeModel(
            modelName = modelName,
            systemInstruction = content { text(systemPrompt) },
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )
    }

    private suspend fun <T> runGeminiWithFallback(
        preferredModel: String,
        systemPrompt: String,
        block: suspend (GenerativeModel, String) -> T
    ): T {
        val useFastDirectly = preferredModel == FALLBACK_GEMINI_MODEL
        val primaryName = if (useFastDirectly) FALLBACK_GEMINI_MODEL else PRIMARY_GEMINI_MODEL
        val primaryLevel = if (useFastDirectly) ThinkingLevel.MINIMAL else ThinkingLevel.LOW

        val primary = buildGeminiModel(primaryName, primaryLevel, systemPrompt)
        if (useFastDirectly) {
            return withTimeout(FALLBACK_TIMEOUT_MS) { block(primary, primaryName) }
        }

        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary, primaryName) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary Gemini model timed out after ${PRIMARY_TIMEOUT_MS}ms; failing over")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary Gemini model hit transient failure; failing over to $FALLBACK_GEMINI_MODEL")
        }

        val fallback = buildGeminiModel(FALLBACK_GEMINI_MODEL, ThinkingLevel.MINIMAL, systemPrompt)
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback, FALLBACK_GEMINI_MODEL) }
    }

    fun streamCompletion(
        provider: AiProviderEntity,
        selectedModel: String,
        systemPrompt: String,
        history: List<ChatTurn>,
        userPrompt: String,
        imageBitmap: Bitmap? = null,
        pdfBytes: ByteArray? = null,
        pdfMimeType: String? = null
    ): Flow<StreamChunk> = flow {
        when (provider.adapterType) {
            "firebase_gemini" -> {
                val modelLabel = selectedModel.ifBlank { PRIMARY_GEMINI_MODEL }
                val chatHistory: List<Content> = history.takeLast(16).map { turn ->
                    val role = if (turn.role == "assistant") "model" else "user"
                    content(role) { text(turn.text) }
                }

                val hasMedia = imageBitmap != null || (pdfBytes != null && pdfMimeType == "application/pdf")
                val usedModel = runGeminiWithFallback(modelLabel, systemPrompt) { model, activeName ->
                    val promptContent = content("user") {
                        if (imageBitmap != null) {
                            image(imageBitmap)
                        }
                        if (pdfBytes != null && pdfMimeType == "application/pdf") {
                            inlineData(pdfBytes, "application/pdf")
                        }
                        text(userPrompt)
                    }

                    val stream = if (!hasMedia && chatHistory.isNotEmpty()) {
                        model.startChat(history = chatHistory).sendMessageStream(userPrompt)
                    } else if (hasMedia) {
                        model.generateContentStream(promptContent)
                    } else {
                        model.generateContentStream(userPrompt)
                    }

                    stream.collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) {
                            emit(StreamChunk(deltaText = delta, modelUsed = activeName))
                        }
                    }
                    activeName
                }
                Log.d(TAG, "Gemini stream completed via $usedModel")
            }

            else -> {
                val text = executeExternalChat(
                    provider = provider,
                    modelName = selectedModel.ifBlank { provider.selectedModel },
                    systemPrompt = systemPrompt,
                    history = history,
                    userPrompt = userPrompt
                )
                emit(
                    StreamChunk(
                        deltaText = text,
                        modelUsed = "${provider.name} · ${selectedModel.ifBlank { provider.selectedModel }}"
                    )
                )
            }
        }
    }.flowOn(Dispatchers.IO)

    suspend fun generateOnce(
        provider: AiProviderEntity,
        selectedModel: String,
        systemPrompt: String,
        userPrompt: String,
        imageBitmap: Bitmap? = null,
        pdfBytes: ByteArray? = null,
        pdfMimeType: String? = null
    ): Pair<String, String> = withContext(Dispatchers.IO) {
        val sb = StringBuilder()
        var modelUsed = selectedModel.ifBlank { provider.selectedModel }
        streamCompletion(
            provider = provider,
            selectedModel = selectedModel,
            systemPrompt = systemPrompt,
            history = emptyList(),
            userPrompt = userPrompt,
            imageBitmap = imageBitmap,
            pdfBytes = pdfBytes,
            pdfMimeType = pdfMimeType
        ).collect { chunk ->
            sb.append(chunk.deltaText)
            modelUsed = chunk.modelUsed
        }
        val output = sb.toString().trim()
        require(output.isNotEmpty()) { "The selected model returned an empty response." }
        output to modelUsed
    }

    suspend fun testConnection(provider: AiProviderEntity): ConnectionTestResult =
        withContext(Dispatchers.IO) {
            try {
                when (provider.adapterType) {
                    "firebase_gemini" -> {
                        val (reply, used) = generateOnce(
                            provider = provider,
                            selectedModel = provider.selectedModel,
                            systemPrompt = "Reply with only: OK",
                            userPrompt = "Connection check"
                        )
                        ConnectionTestResult(
                            success = reply.isNotBlank(),
                            message = "Connected via $used (App Check verified)."
                        )
                    }

                    "ollama" -> {
                        val base = normalizeBaseUrl(provider.baseUrl, allowHttpLocal = true)
                        val request = Request.Builder()
                            .url("$base/api/tags")
                            .get()
                            .build()
                        httpClient.newCall(request).execute().use { resp ->
                            if (resp.isSuccessful) {
                                val count = runCatching {
                                    JSONObject(resp.body?.string().orEmpty())
                                        .optJSONArray("models")?.length() ?: 0
                                }.getOrDefault(0)
                                ConnectionTestResult(true, "Ollama reachable ($count local models found).")
                            } else {
                                ConnectionTestResult(false, "HTTP ${resp.code}: Check Ollama host URL.")
                            }
                        }
                    }

                    "openai", "openrouter", "llamacpp" -> {
                        val isLocal = provider.adapterType == "llamacpp"
                        val base = normalizeBaseUrl(provider.baseUrl, allowHttpLocal = isLocal)
                        val key = if (provider.credentialRef.isNotBlank()) {
                            vault.readCredential(provider.credentialRef)
                        } else null
                        if (provider.requiresKey && key.isNullOrBlank()) {
                            return@withContext ConnectionTestResult(
                                false,
                                "API key missing. Add a key in Model Hub first."
                            )
                        }
                        val builder = Request.Builder().url("$base/models").get()
                        if (!key.isNullOrBlank()) {
                            builder.addHeader("Authorization", "Bearer $key")
                        }
                        httpClient.newCall(builder.build()).execute().use { resp ->
                            when {
                                resp.isSuccessful -> ConnectionTestResult(
                                    true,
                                    "Endpoint verified (HTTP ${resp.code})."
                                )
                                resp.code == 401 || resp.code == 403 -> ConnectionTestResult(
                                    false,
                                    "Authentication rejected (HTTP ${resp.code}). Verify your API key."
                                )
                                else -> ConnectionTestResult(
                                    false,
                                    "Provider returned HTTP ${resp.code}. Check base URL and model."
                                )
                            }
                        }
                    }

                    "anthropic" -> {
                        val base = normalizeBaseUrl(provider.baseUrl, allowHttpLocal = false)
                        val key = vault.readCredential(provider.credentialRef)
                        if (key.isNullOrBlank()) {
                            return@withContext ConnectionTestResult(
                                false,
                                "Anthropic API key missing. Add a key in Model Hub first."
                            )
                        }
                        val body = JSONObject()
                            .put("model", provider.selectedModel)
                            .put("max_tokens", 8)
                            .put(
                                "messages",
                                JSONArray().put(
                                    JSONObject().put("role", "user").put("content", "ping")
                                )
                            )
                            .toString()
                            .toRequestBody("application/json".toMediaType())
                        val request = Request.Builder()
                            .url("$base/messages")
                            .addHeader("x-api-key", key)
                            .addHeader("anthropic-version", "2023-06-01")
                            .post(body)
                            .build()
                        httpClient.newCall(request).execute().use { resp ->
                            when {
                                resp.isSuccessful -> ConnectionTestResult(true, "Anthropic API verified.")
                                resp.code == 401 || resp.code == 403 -> ConnectionTestResult(
                                    false,
                                    "Authentication rejected (HTTP ${resp.code}). Verify your API key."
                                )
                                else -> ConnectionTestResult(
                                    false,
                                    "Anthropic returned HTTP ${resp.code}. Check model ID."
                                )
                            }
                        }
                    }

                    else -> ConnectionTestResult(false, "Unknown adapter type: ${provider.adapterType}")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Connection test failed for ${provider.id}: ${e.javaClass.simpleName}")
                ConnectionTestResult(
                    success = false,
                    message = e.localizedMessage?.take(180) ?: "Unable to reach provider endpoint."
                )
            }
        }

    private fun normalizeBaseUrl(raw: String, allowHttpLocal: Boolean): String {
        val trimmed = raw.trim().trimEnd('/')
        val uri = URI(trimmed)
        val scheme = uri.scheme?.lowercase() ?: throw IllegalArgumentException("Invalid URL scheme.")
        if (scheme == "http" && !allowHttpLocal) {
            throw IllegalArgumentException("Cloud providers require HTTPS endpoints.")
        }
        if (scheme != "https" && scheme != "http") {
            throw IllegalArgumentException("Only HTTP(S) endpoints are supported.")
        }
        require(!uri.host.isNullOrBlank()) { "Provider URL must include a host." }
        return trimmed
    }

    private fun executeExternalChat(
        provider: AiProviderEntity,
        modelName: String,
        systemPrompt: String,
        history: List<ChatTurn>,
        userPrompt: String
    ): String {
        val isLocal = provider.adapterType == "ollama" || provider.adapterType == "llamacpp"
        val base = normalizeBaseUrl(provider.baseUrl, allowHttpLocal = isLocal)
        val key = if (provider.credentialRef.isNotBlank()) {
            vault.readCredential(provider.credentialRef)
        } else null

        if (provider.requiresKey && key.isNullOrBlank()) {
            throw IllegalStateException(
                "${provider.name} has no API key configured. Open Model Hub to add a key or switch to Gemini (Built-in)."
            )
        }

        return when (provider.adapterType) {
            "anthropic" -> {
                val msgs = JSONArray()
                history.takeLast(12).forEach {
                    msgs.put(JSONObject().put("role", it.role).put("content", it.text))
                }
                msgs.put(JSONObject().put("role", "user").put("content", userPrompt))
                val payload = JSONObject()
                    .put("model", modelName)
                    .put("max_tokens", 1024)
                    .put("system", systemPrompt)
                    .put("messages", msgs)
                val req = Request.Builder()
                    .url("$base/messages")
                    .addHeader("x-api-key", key.orEmpty())
                    .addHeader("anthropic-version", "2023-06-01")
                    .post(payload.toString().toRequestBody("application/json".toMediaType()))
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        throw IllegalStateException("Anthropic HTTP ${resp.code}: Check key and model ID.")
                    }
                    val contentArr = JSONObject(raw).optJSONArray("content")
                    contentArr?.optJSONObject(0)?.optString("text")
                        ?.takeIf { it.isNotBlank() }
                        ?: throw IllegalStateException("Anthropic returned an empty message.")
                }
            }

            "ollama" -> {
                val msgs = JSONArray()
                msgs.put(JSONObject().put("role", "system").put("content", systemPrompt))
                history.takeLast(12).forEach {
                    msgs.put(JSONObject().put("role", it.role).put("content", it.text))
                }
                msgs.put(JSONObject().put("role", "user").put("content", userPrompt))
                val payload = JSONObject()
                    .put("model", modelName)
                    .put("stream", false)
                    .put("messages", msgs)
                val req = Request.Builder()
                    .url("$base/api/chat")
                    .post(payload.toString().toRequestBody("application/json".toMediaType()))
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        throw IllegalStateException("Ollama HTTP ${resp.code}: Verify local host & model tag.")
                    }
                    JSONObject(raw).optJSONObject("message")?.optString("content")
                        ?.takeIf { it.isNotBlank() }
                        ?: throw IllegalStateException("Ollama returned an empty response.")
                }
            }

            else -> {
                val msgs = JSONArray()
                msgs.put(JSONObject().put("role", "system").put("content", systemPrompt))
                history.takeLast(12).forEach {
                    msgs.put(JSONObject().put("role", it.role).put("content", it.text))
                }
                msgs.put(JSONObject().put("role", "user").put("content", userPrompt))
                val payload = JSONObject()
                    .put("model", modelName)
                    .put("messages", msgs)
                val builder = Request.Builder()
                    .url("$base/chat/completions")
                    .post(payload.toString().toRequestBody("application/json".toMediaType()))
                if (!key.isNullOrBlank()) {
                    builder.addHeader("Authorization", "Bearer $key")
                }
                httpClient.newCall(builder.build()).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        throw IllegalStateException("${provider.name} HTTP ${resp.code}: Check key, URL, and model ID.")
                    }
                    val choices = JSONObject(raw).optJSONArray("choices")
                    choices?.optJSONObject(0)?.optJSONObject("message")?.optString("content")
                        ?.takeIf { it.isNotBlank() }
                        ?: throw IllegalStateException("${provider.name} returned an empty response.")
                }
            }
        }
    }
}
