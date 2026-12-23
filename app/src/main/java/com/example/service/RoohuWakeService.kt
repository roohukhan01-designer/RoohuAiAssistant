package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.core.FastCommandParser
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

private const val TAG = "RoohuWakeService"
private const val CHANNEL_ID = "roohu_wake_channel"
private const val NOTIFICATION_ID = 7001

const val EXTRA_OPEN_LIVE_VOICE = "com.example.EXTRA_OPEN_LIVE_VOICE"
const val EXTRA_INITIAL_COMMAND = "com.example.EXTRA_INITIAL_COMMAND"
const val ACTION_STOP_WAKE = "com.example.ACTION_STOP_WAKE"

/**
 * User-controlled foreground microphone service for hands-free "Roohu" wake word detection.
 * Shows an always-visible Android notification with Talk Now and Stop controls.
 */
class RoohuWakeService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var isActive = false
    private var isPaused = false
    private var restartDelayMs = 600L

    private val restartRunnable = Runnable {
        if (isActive && !isPaused) startListeningCycle()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        activeInstance = this
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_WAKE) {
            stopWakeService()
            return START_NOT_STICKY
        }

        val notification = buildNotification("Listening for \"Roohu\"…")
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start foreground mic service", e)
            stopSelf()
            return START_NOT_STICKY
        }

        if (!isActive) {
            isActive = true
            isPaused = false
            activeInstance = this
            _isRunning.value = true
            handler.post { if (!isPaused) startListeningCycle() }
        }
        return START_STICKY
    }

    private fun pauseRecognizerInternal() {
        isPaused = true
        handler.removeCallbacks(restartRunnable)
        handler.post {
            runCatching { recognizer?.cancel() }
            runCatching { recognizer?.destroy() }
            recognizer = null
            updateNotification("Paused while Roohu Live is using the mic")
        }
    }

    private fun resumeRecognizerInternal() {
        if (!isActive || !isPaused) return
        isPaused = false
        updateNotification("Listening for \"Roohu\"…")
        scheduleRestart(650L)
    }

    private fun updateNotification(statusText: String) {
        if (!isActive) return
        runCatching {
            val mgr = getSystemService(NotificationManager::class.java)
            mgr.notify(NOTIFICATION_ID, buildNotification(statusText))
        }
    }

    private fun startListeningCycle() {
        if (!isActive || isPaused) return
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            Log.w(TAG, "SpeechRecognizer unavailable on this device")
            stopWakeService()
            return
        }

        try {
            recognizer?.destroy()
            recognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        restartDelayMs = 600L
                    }

                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {}

                    override fun onError(error: Int) {
                        if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                            stopWakeService()
                            return
                        }
                        val nextDelay = when (error) {
                            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> 1800L
                            SpeechRecognizer.ERROR_NO_MATCH,
                            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> 500L
                            else -> (restartDelayMs * 1.5).toLong().coerceAtMost(4000L)
                        }
                        restartDelayMs = nextDelay
                        scheduleRestart(nextDelay)
                    }

                    override fun onResults(results: Bundle?) {
                        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                        handleHeardPhrases(matches)
                        scheduleRestart(900L)
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                        val hit = matches.firstOrNull { FastCommandParser.containsWakeWord(it) }
                        if (hit != null && FastCommandParser.stripWakeWord(hit).length >= 5) {
                            // Keep waiting briefly for final phrase so trailing command is complete
                        }
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })
            }

            val recIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            }
            recognizer?.startListening(recIntent)
        } catch (e: Exception) {
            Log.e(TAG, "Wake cycle start failed", e)
            scheduleRestart(2000L)
        }
    }

    private fun handleHeardPhrases(phrases: List<String>) {
        val hit = phrases.firstOrNull { FastCommandParser.containsWakeWord(it) } ?: return
        val trailingCommand = FastCommandParser.stripWakeWord(hit)
        Log.d(TAG, "Wake word detected! command='$trailingCommand'")

        // Release mic immediately so LiveVoiceScreen never hits ERROR_RECOGNIZER_BUSY (8)
        pauseRecognizerInternal()

        val launch = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(EXTRA_OPEN_LIVE_VOICE, true)
            if (trailingCommand.isNotBlank()) {
                putExtra(EXTRA_INITIAL_COMMAND, trailingCommand)
            }
        }
        try {
            startActivity(launch)
        } catch (e: Exception) {
            Log.e(TAG, "Could not launch MainActivity from wake word", e)
            resumeRecognizerInternal()
        }
    }

    private fun scheduleRestart(delayMs: Long) {
        handler.removeCallbacks(restartRunnable)
        if (isActive && !isPaused) {
            handler.postDelayed(restartRunnable, delayMs)
        }
    }

    private fun stopWakeService() {
        isActive = false
        isPaused = false
        if (activeInstance === this) activeInstance = null
        _isRunning.value = false
        handler.removeCallbacksAndMessages(null)
        runCatching { recognizer?.cancel() }
        runCatching { recognizer?.destroy() }
        recognizer = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        isActive = false
        isPaused = false
        if (activeInstance === this) activeInstance = null
        _isRunning.value = false
        handler.removeCallbacksAndMessages(null)
        runCatching { recognizer?.destroy() }
        recognizer = null
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Roohu Wake Word Listener",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Active only when you enable hands-free \"Roohu\" wake listening."
                setShowBadge(false)
            }
            mgr.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(statusText: String): Notification {
        val openLiveIntent = PendingIntent.getActivity(
            this,
            101,
            Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                putExtra(EXTRA_OPEN_LIVE_VOICE, true)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = PendingIntent.getService(
            this,
            102,
            Intent(this, RoohuWakeService::class.java).apply { action = ACTION_STOP_WAKE },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_tile_roohu)
            .setContentTitle("Roohu AI OS is listening")
            .setContentText(statusText)
            .setOngoing(true)
            .setContentIntent(openLiveIntent)
            .addAction(R.drawable.ic_tile_roohu, "Talk Now", openLiveIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stopIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    companion object {
        @Volatile
        private var activeInstance: RoohuWakeService? = null

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        fun pauseForForeground(): Boolean {
            val svc = activeInstance ?: return false
            val wasListening = svc.isActive && !svc.isPaused
            svc.pauseRecognizerInternal()
            return wasListening
        }

        fun resumeAfterForeground() {
            activeInstance?.resumeRecognizerInternal()
        }

        fun start(context: Context) {
            val intent = Intent(context, RoohuWakeService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, RoohuWakeService::class.java).apply {
                action = ACTION_STOP_WAKE
            }
            runCatching { context.startService(intent) }
        }
    }
}
