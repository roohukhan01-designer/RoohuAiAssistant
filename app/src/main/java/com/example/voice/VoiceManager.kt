package com.example.voice

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.example.service.RoohuWakeService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

sealed interface VoiceInputState {
    data object Idle : VoiceInputState
    data object Listening : VoiceInputState
    data class Partial(val text: String) : VoiceInputState
    data class Error(val message: String) : VoiceInputState
}

/**
 * Sweet, consistent multilingual voice manager (English / Hindi / Urdu).
 * Locks a unified warm South-Asian voice profile + pitch/rate across en-IN, hi-IN, and ur-PK
 * so switching between English, Hindi, and Urdu preserves the same natural voice identity.
 */
class VoiceManager(context: Context) {
    private val appContext = context.applicationContext
    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    private var lockedEnVoice: Voice? = null
    private var lockedHiVoice: Voice? = null
    private var lockedUrVoice: Voice? = null
    private var activeVoiceName: String = "Default Warm"

    private var preferredPitch: Float = 1.07f
    private var preferredRate: Float = 0.95f
    private var preferredLanguageMode: String = "auto" // auto | en | hi | ur

    private val _inputState = MutableStateFlow<VoiceInputState>(VoiceInputState.Idle)
    val inputState: StateFlow<VoiceInputState> = _inputState.asStateFlow()

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _rmsLevel = MutableStateFlow(0f)
    val rmsLevel: StateFlow<Float> = _rmsLevel.asStateFlow()

    private val _voiceProfileLabel = MutableStateFlow("Warm Multilingual")
    val voiceProfileLabel: StateFlow<String> = _voiceProfileLabel.asStateFlow()

    private val mainHandler = Handler(Looper.getMainLooper())
    private var onFinalTranscript: ((String) -> Unit)? = null
    private var busyRetryUsed = false

    val isRecognitionAvailable: Boolean
        get() = SpeechRecognizer.isRecognitionAvailable(appContext)

    init {
        try {
            tts = TextToSpeech(appContext) { status ->
                ttsReady = status == TextToSpeech.SUCCESS
                if (ttsReady) {
                    resolveConsistentVoices()
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            _isSpeaking.value = true
                        }

                        override fun onDone(utteranceId: String?) {
                            _isSpeaking.value = false
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            _isSpeaking.value = false
                        }
                    })
                }
            }
        } catch (_: Exception) {
            ttsReady = false
        }
    }

    fun updateVoiceSettings(languageMode: String, pitch: Float, rate: Float) {
        preferredLanguageMode = languageMode
        preferredPitch = pitch.coerceIn(0.8f, 1.3f)
        preferredRate = rate.coerceIn(0.75f, 1.25f)
        tts?.setPitch(preferredPitch)
        tts?.setSpeechRate(preferredRate)
    }

    /**
     * Picks the highest-quality matching warm/female voice family across en-IN, hi-IN, and ur-PK
     * so the assistant keeps an accurate, consistent vocal character when switching languages.
     */
    private fun resolveConsistentVoices() {
        val engine = tts ?: return
        val allVoices = runCatching { engine.voices?.toList().orEmpty() }.getOrDefault(emptyList())

        fun scoreVoice(v: Voice, targetLang: String, targetCountry: String): Int {
            val l = v.locale ?: return -1
            if (!l.language.equals(targetLang, true)) return -1
            var score = 0
            if (l.country.equals(targetCountry, true)) score += 30
            if (v.quality >= Voice.QUALITY_HIGH) score += 25
            else if (v.quality >= Voice.QUALITY_NORMAL) score += 10
            if (!v.isNetworkConnectionRequired) score += 6 // Prefer reliable local voices if available
            val lower = v.name.lowercase()
            // Favor consistent warm/melodious female neural voice identifiers across Google TTS packs
            if (listOf("female", "sfg", "ena", "ene", "hia", "hid", "ura", "wavenet-a", "wavenet-d", "neural").any { it in lower }) {
                score += 20
            }
            if ("-in" in lower || "india" in lower) score += 8
            return score
        }

        lockedEnVoice = allVoices
            .filter { scoreVoice(it, "en", "IN") >= 0 }
            .maxByOrNull { scoreVoice(it, "en", "IN") }
            ?: allVoices
                .filter { it.locale?.language.equals("en", true) }
                .maxByOrNull { it.quality }

        lockedHiVoice = allVoices
            .filter { scoreVoice(it, "hi", "IN") >= 0 }
            .maxByOrNull { scoreVoice(it, "hi", "IN") }

        // If device lacks a dedicated Urdu pack, reuse lockedHiVoice so Hindustani/Urdu keeps the exact same voice timbre!
        lockedUrVoice = allVoices
            .filter { scoreVoice(it, "ur", "PK") >= 0 }
            .maxByOrNull { scoreVoice(it, "ur", "PK") }
            ?: lockedHiVoice

        engine.setPitch(preferredPitch)
        engine.setSpeechRate(preferredRate)

        val chosen = lockedEnVoice ?: lockedHiVoice
        if (chosen != null) {
            engine.voice = chosen
            activeVoiceName = when {
                lockedEnVoice != null && lockedHiVoice != null -> "Roohu Neural (EN/HI/UR Locked)"
                lockedEnVoice != null -> "Roohu Warm (${chosen.locale.displayLanguage})"
                else -> "Warm Multilingual"
            }
            _voiceProfileLabel.value = activeVoiceName
        }
    }

    private fun detectLanguageForText(text: String): String {
        if (preferredLanguageMode != "auto") return preferredLanguageMode
        val hasDevanagari = text.any { it in '\u0900'..'\u097F' }
        val hasUrduArabic = text.any { it in '\u0600'..'\u06FF' || it in '\uFB50'..'\uFDFF' }
        if (hasUrduArabic) return "ur"
        if (hasDevanagari) return "hi"

        val lower = text.lowercase()
        val hindustaniHints = listOf(
            "aap", "tum", "main", "mein", "kya", "kaise", "kaisi", "hai", "hain", "nahi", "karo",
            "khol", "dhund", "shukriya", "meharbani", "theek", "acha", "accha", "yaar", "ji ",
            "ji.", "bilkul", "abhi", "chalo", "sunao", "batao", "mera", "meri", "jaan"
        )
        val hits = hindustaniHints.count { it in lower }
        return if (hits >= 2) "hi" else "en"
    }

    private fun recognitionLocaleTag(): String = when (preferredLanguageMode) {
        "hi" -> "hi-IN"
        "ur" -> "ur-PK"
        "en" -> "en-IN"
        else -> "en-IN" // en-IN recognizer handles English + Hinglish + common Hindi/Urdu words smoothly!
    }

    fun playWakeChime() {
        runCatching {
            val tone = ToneGenerator(AudioManager.STREAM_MUSIC, 45)
            tone.startTone(ToneGenerator.TONE_PROP_ACK, 120)
        }
    }

    fun startListening(onResult: (String) -> Unit) {
        busyRetryUsed = false
        startListeningInternal(onResult)
    }

    private fun startListeningInternal(onResult: (String) -> Unit) {
        if (!isRecognitionAvailable) {
            _inputState.value = VoiceInputState.Error(
                "Speech recognition service is unavailable on this device. Text chat still works."
            )
            return
        }
        stopSpeaking()
        onFinalTranscript = onResult

        // Always free the background wake service's SpeechRecognizer first to prevent ERROR_RECOGNIZER_BUSY (8)
        val pausedWake = RoohuWakeService.pauseForForeground()
        mainHandler.removeCallbacksAndMessages(null)
        _inputState.value = VoiceInputState.Listening

        val startBlock = {
            try {
                runCatching { speechRecognizer?.cancel() }
                runCatching { speechRecognizer?.destroy() }
                speechRecognizer = SpeechRecognizer.createSpeechRecognizer(appContext).apply {
                    setRecognitionListener(object : RecognitionListener {
                        override fun onReadyForSpeech(params: Bundle?) {
                            _inputState.value = VoiceInputState.Listening
                        }

                        override fun onBeginningOfSpeech() {}

                        override fun onRmsChanged(rmsdB: Float) {
                            // Normalize typical -2..10 dB range into 0f..1f for fluid Canvas waveforms
                            val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                            _rmsLevel.value = normalized
                        }

                        override fun onBufferReceived(buffer: ByteArray?) {}
                        override fun onEndOfSpeech() {
                            _rmsLevel.value = 0f
                        }

                        override fun onError(error: Int) {
                            _rmsLevel.value = 0f
                            // Auto-retry once if Android was still tearing down the wake service recognizer
                            if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY && !busyRetryUsed) {
                                busyRetryUsed = true
                                RoohuWakeService.pauseForForeground()
                                mainHandler.postDelayed({
                                    val cb = onFinalTranscript ?: return@postDelayed
                                    startListeningInternal(cb)
                                }, 450L)
                                return
                            }
                            val msg = when (error) {
                                SpeechRecognizer.ERROR_AUDIO -> "Audio recording error — check mic access."
                                SpeechRecognizer.ERROR_CLIENT -> "Voice session interrupted. Tap mic to try again."
                                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                                    "Microphone permission required for voice input."
                                SpeechRecognizer.ERROR_NO_MATCH ->
                                    "Didn't catch that — tap mic and try again!"
                                SpeechRecognizer.ERROR_NETWORK,
                                SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                                    "Speech recognition network unavailable."
                                SpeechRecognizer.ERROR_RECOGNIZER_BUSY ->
                                    "Microphone is busy right now — wait a moment and tap mic."
                                SpeechRecognizer.ERROR_SERVER ->
                                    "Speech service had a hiccup. Tap mic to retry."
                                SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                                    "Listening paused. Tap mic whenever you're ready."
                                else -> "Voice paused — tap mic to talk again."
                            }
                            _inputState.value = VoiceInputState.Error(msg)
                        }

                        override fun onResults(results: Bundle?) {
                            _rmsLevel.value = 0f
                            busyRetryUsed = false
                            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            val text = matches?.firstOrNull()?.trim().orEmpty()
                            _inputState.value = VoiceInputState.Idle
                            if (text.isNotEmpty()) {
                                onFinalTranscript?.invoke(text)
                            }
                        }

                        override fun onPartialResults(partialResults: Bundle?) {
                            val partial = partialResults
                                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                                ?.firstOrNull()
                                ?.trim()
                                .orEmpty()
                            if (partial.isNotEmpty()) {
                                _inputState.value = VoiceInputState.Partial(partial)
                            }
                        }

                        override fun onEvent(eventType: Int, params: Bundle?) {}
                    })
                }

                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(
                        RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                        RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                    )
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, recognitionLocaleTag())
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, recognitionLocaleTag())
                }
                speechRecognizer?.startListening(intent)
            } catch (e: Exception) {
                _rmsLevel.value = 0f
                _inputState.value = VoiceInputState.Error(
                    e.localizedMessage ?: "Unable to start microphone input."
                )
            }
        }

        if (pausedWake) {
            mainHandler.postDelayed({ startBlock() }, 280L)
        } else {
            startBlock()
        }
    }

    fun stopListening() {
        _rmsLevel.value = 0f
        mainHandler.removeCallbacksAndMessages(null)
        try {
            speechRecognizer?.stopListening()
        } catch (_: Exception) {
        }
        _inputState.value = VoiceInputState.Idle
    }

    fun cancelListening() {
        _rmsLevel.value = 0f
        mainHandler.removeCallbacksAndMessages(null)
        onFinalTranscript = null
        try {
            speechRecognizer?.cancel()
        } catch (_: Exception) {
        }
        _inputState.value = VoiceInputState.Idle
    }

    fun clearError() {
        if (_inputState.value is VoiceInputState.Error) {
            _inputState.value = VoiceInputState.Idle
        }
    }

    fun speak(text: String, forceLangCode: String? = null) {
        val engine = tts ?: return
        if (!ttsReady || text.isBlank()) return

        val lang = forceLangCode ?: detectLanguageForText(text)
        val targetVoice = when (lang) {
            "ur" -> lockedUrVoice ?: lockedHiVoice ?: lockedEnVoice
            "hi" -> lockedHiVoice ?: lockedEnVoice
            else -> lockedEnVoice ?: lockedHiVoice
        }

        if (targetVoice != null) {
            engine.voice = targetVoice
        } else {
            val locale = when (lang) {
                "ur" -> Locale("ur", "PK")
                "hi" -> Locale("hi", "IN")
                else -> Locale("en", "IN")
            }
            engine.language = locale
        }

        // Keep identical pitch & cadence across EN/HI/UR so Roohu sounds like ONE consistent persona
        engine.setPitch(preferredPitch)
        engine.setSpeechRate(preferredRate)

        val clean = text
            .replace(Regex("[*_`#~>]"), "")
            .replace(Regex("https?://\\S+"), "link")
            .take(2500)
            .trim()
        if (clean.isNotEmpty()) {
            engine.speak(clean, TextToSpeech.QUEUE_FLUSH, null, UUID.randomUUID().toString())
        }
    }

    fun stopSpeaking() {
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
        _isSpeaking.value = false
    }

    fun release() {
        cancelListening()
        speechRecognizer?.destroy()
        speechRecognizer = null
        stopSpeaking()
        tts?.shutdown()
        tts = null
    }
}
