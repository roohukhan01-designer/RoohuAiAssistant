package com.example.core

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.util.Log

private const val TAG = "DeviceActionController"

sealed interface DeviceActionCommand {
    data class OpenApp(val appName: String) : DeviceActionCommand
    data class WebSearch(val query: String) : DeviceActionCommand
    data class OpenUrl(val url: String) : DeviceActionCommand
    data class PlayYouTube(val query: String) : DeviceActionCommand
    data class SendMessage(val targetApp: String, val recipient: String, val body: String) : DeviceActionCommand
    data class DialCall(val target: String) : DeviceActionCommand
    data class SetAlarm(val hour: Int, val minute: Int, val label: String) : DeviceActionCommand
    data class SetTimer(val seconds: Int, val label: String) : DeviceActionCommand
    data class ToggleFlashlight(val turnOn: Boolean) : DeviceActionCommand
    data class OpenSettings(val section: String) : DeviceActionCommand
    data class OpenCamera(val video: Boolean = false) : DeviceActionCommand
    data class SwitchLanguage(val langCode: String) : DeviceActionCommand
    data class CreateTask(val title: String, val due: String = "") : DeviceActionCommand
    data class SaveMemory(val content: String, val category: String = "Note") : DeviceActionCommand
}

data class DeviceActionResult(
    val success: Boolean,
    val actionType: String,
    val summary: String,
    val detail: String = "",
    val launchIntent: Intent? = null,
)

/**
 * Safe, real Android device-control layer built strictly with standard OS Intents and APIs.
 * Every action is validated and auditable in Room app history.
 */
class DeviceActionController(private val context: Context) {

    fun execute(command: DeviceActionCommand): DeviceActionResult {
        return try {
            when (command) {
                is DeviceActionCommand.OpenApp -> launchInstalledApp(command.appName)
                is DeviceActionCommand.WebSearch -> openBrowserSearch(command.query)
                is DeviceActionCommand.OpenUrl -> openUrl(command.url)
                is DeviceActionCommand.PlayYouTube -> openYouTubeSearch(command.query)
                is DeviceActionCommand.SendMessage -> openMessageComposer(
                    command.targetApp,
                    command.recipient,
                    command.body
                )
                is DeviceActionCommand.DialCall -> openDialer(command.target)
                is DeviceActionCommand.SetAlarm -> setAlarm(command.hour, command.minute, command.label)
                is DeviceActionCommand.SetTimer -> setTimer(command.seconds, command.label)
                is DeviceActionCommand.ToggleFlashlight -> toggleFlashlight(command.turnOn)
                is DeviceActionCommand.OpenSettings -> openSettings(command.section)
                is DeviceActionCommand.OpenCamera -> openCamera(command.video)
                is DeviceActionCommand.SwitchLanguage -> {
                    val label = when (command.langCode) {
                        "hi" -> "Hindi"
                        "ur" -> "Urdu"
                        "en" -> "English"
                        else -> "Auto (EN/HI/UR)"
                    }
                    DeviceActionResult(
                        success = true,
                        actionType = "switch_language",
                        summary = "Voice language set to $label",
                        detail = "Same warm voice profile kept across English, Hindi & Urdu."
                    )
                }
                is DeviceActionCommand.CreateTask -> DeviceActionResult(
                    success = true,
                    actionType = "create_task",
                    summary = "Task saved: ${command.title}",
                    detail = command.due.ifBlank { "Saved to Daily workspace" }
                )
                is DeviceActionCommand.SaveMemory -> DeviceActionResult(
                    success = true,
                    actionType = "save_memory",
                    summary = "Saved to Memory",
                    detail = command.content.take(100)
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Device action failed: ${command.javaClass.simpleName}", e)
            DeviceActionResult(
                success = false,
                actionType = command.javaClass.simpleName.lowercase(),
                summary = "Couldn't complete action",
                detail = e.localizedMessage ?: "System rejected this request."
            )
        }
    }

    private fun launchInstalledApp(rawName: String): DeviceActionResult {
        val target = rawName.trim().lowercase()
        if (target.isEmpty()) {
            return DeviceActionResult(false, "open_app", "No app name specified.")
        }

        // Fast aliases for common system targets
        when (target) {
            "settings", "setting" -> return openSettings("main")
            "wifi", "wi-fi" -> return openSettings("wifi")
            "bluetooth" -> return openSettings("bluetooth")
            "camera" -> return openCamera(false)
        }

        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val candidates = pm.queryIntentActivities(mainIntent, PackageManager.MATCH_DEFAULT_ONLY)

        val exact = candidates.firstOrNull {
            it.loadLabel(pm).toString().trim().equals(target, ignoreCase = true)
        }
        val partial = exact ?: candidates.firstOrNull {
            val label = it.loadLabel(pm).toString().trim().lowercase()
            val pkg = it.activityInfo.packageName.lowercase()
            label.contains(target) || target.contains(label) || pkg.contains(target.replace(" ", ""))
        }

        // Common package fallbacks if launcher query misses a nickname
        val fallbackPkg = when {
            "youtube" in target -> "com.google.android.youtube"
            "whatsapp" in target -> "com.whatsapp"
            "chrome" in target || "browser" in target -> "com.android.chrome"
            "maps" in target || "map" in target -> "com.google.android.apps.maps"
            "gmail" in target || "mail" in target -> "com.google.android.gm"
            "instagram" in target || "insta" in target -> "com.instagram.android"
            "spotify" in target -> "com.spotify.music"
            "play store" in target || "playstore" in target -> "com.android.vending"
            "telegram" in target -> "org.telegram.messenger"
            "clock" in target || "alarm" in target -> "com.google.android.deskclock"
            else -> null
        }

        val launchIntent = if (partial != null) {
            pm.getLaunchIntentForPackage(partial.activityInfo.packageName)
        } else if (fallbackPkg != null) {
            pm.getLaunchIntentForPackage(fallbackPkg)
        } else null

        if (launchIntent == null) {
            return DeviceActionResult(
                success = false,
                actionType = "open_app",
                summary = "Couldn't find '$rawName'",
                detail = "Make sure the app is installed on this phone."
            )
        }

        val displayLabel = partial?.loadLabel(pm)?.toString() ?: rawName.replaceFirstChar { it.uppercase() }
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(launchIntent)
        return DeviceActionResult(
            success = true,
            actionType = "open_app",
            summary = "Opening $displayLabel",
            detail = "Launched via Android app intent",
            launchIntent = launchIntent
        )
    }

    private fun openBrowserSearch(query: String): DeviceActionResult {
        val clean = query.trim()
        if (clean.isEmpty()) return DeviceActionResult(false, "web_search", "Empty search query.")
        val url = "https://www.google.com/search?q=${Uri.encode(clean)}"
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return DeviceActionResult(
            success = true,
            actionType = "web_search",
            summary = "Searching browser for \"$clean\"",
            detail = "Opened in default web browser",
            launchIntent = intent
        )
    }

    private fun openUrl(rawUrl: String): DeviceActionResult {
        val trimmed = rawUrl.trim()
        val withScheme = if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            trimmed
        } else {
            "https://$trimmed"
        }
        val uri = Uri.parse(withScheme)
        val scheme = uri.scheme?.lowercase()
        if (scheme != "https" && scheme != "http") {
            return DeviceActionResult(false, "open_url", "Blocked unsupported URL scheme.")
        }
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return DeviceActionResult(
            success = true,
            actionType = "open_url",
            summary = "Opening ${uri.host ?: trimmed}",
            detail = withScheme,
            launchIntent = intent
        )
    }

    private fun openYouTubeSearch(query: String): DeviceActionResult {
        val clean = query.trim()
        val url = "https://www.youtube.com/results?search_query=${Uri.encode(clean)}"
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return DeviceActionResult(
            success = true,
            actionType = "play_youtube",
            summary = "Searching YouTube for \"$clean\"",
            detail = "Opened YouTube results",
            launchIntent = intent
        )
    }

    private fun openMessageComposer(targetApp: String, recipient: String, body: String): DeviceActionResult {
        val cleanRecipient = recipient.trim()
        val digitsOnly = cleanRecipient.filter { it.isDigit() || it == '+' }
        val useWhatsApp = targetApp.contains("whatsapp", ignoreCase = true)

        if (useWhatsApp) {
            val intent = if (digitsOnly.length >= 7) {
                Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("https://wa.me/${digitsOnly.removePrefix("+")}?text=${Uri.encode(body)}")
                )
            } else {
                Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    setPackage("com.whatsapp")
                    putExtra(Intent.EXTRA_TEXT, body)
                }
            }.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }

            return try {
                context.startActivity(intent)
                DeviceActionResult(
                    success = true,
                    actionType = "send_message",
                    summary = "Opened WhatsApp message draft",
                    detail = if (cleanRecipient.isNotBlank()) "To: $cleanRecipient · \"$body\"" else body,
                    launchIntent = intent
                )
            } catch (_: Exception) {
                openSmsComposer(digitsOnly, cleanRecipient, body)
            }
        }

        return openSmsComposer(digitsOnly, cleanRecipient, body)
    }

    private fun openSmsComposer(digitsOnly: String, label: String, body: String): DeviceActionResult {
        val uri = if (digitsOnly.isNotEmpty()) Uri.parse("smsto:$digitsOnly") else Uri.parse("smsto:")
        val intent = Intent(Intent.ACTION_SENDTO, uri).apply {
            putExtra("sms_body", body)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return DeviceActionResult(
            success = true,
            actionType = "send_message",
            summary = "Ready to send SMS${if (label.isNotBlank()) " to $label" else ""}",
            detail = "Opened Messages app for your confirmation: \"$body\"",
            launchIntent = intent
        )
    }

    private fun openDialer(target: String): DeviceActionResult {
        val clean = target.trim()
        val dialTarget = clean.filter { it.isDigit() || it == '+' || it == '*' || it == '#' }
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$dialTarget")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return DeviceActionResult(
            success = true,
            actionType = "dial_call",
            summary = if (dialTarget.isNotEmpty()) "Opening dialer for $dialTarget" else "Opening phone dialer",
            detail = "Tap Call to connect ($clean).",
            launchIntent = intent
        )
    }

    private fun setAlarm(hour: Int, minute: Int, label: String): DeviceActionResult {
        val safeHour = hour.coerceIn(0, 23)
        val safeMin = minute.coerceIn(0, 59)
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, safeHour)
            putExtra(AlarmClock.EXTRA_MINUTES, safeMin)
            putExtra(AlarmClock.EXTRA_MESSAGE, label.ifBlank { "Roohu Alarm" })
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return DeviceActionResult(
            success = true,
            actionType = "set_alarm",
            summary = "Setting alarm for %02d:%02d".format(safeHour, safeMin),
            detail = label.ifBlank { "Roohu Alarm" },
            launchIntent = intent
        )
    }

    private fun setTimer(seconds: Int, label: String): DeviceActionResult {
        val safeSec = seconds.coerceIn(1, 86_400)
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, safeSec)
            putExtra(AlarmClock.EXTRA_MESSAGE, label.ifBlank { "Roohu Timer" })
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        val display = if (safeSec >= 60) "${safeSec / 60}m ${safeSec % 60}s" else "${safeSec}s"
        return DeviceActionResult(
            success = true,
            actionType = "set_timer",
            summary = "Starting $display timer",
            detail = label.ifBlank { "Roohu Timer" },
            launchIntent = intent
        )
    }

    private fun toggleFlashlight(turnOn: Boolean): DeviceActionResult {
        val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val cameraId = cameraManager.cameraIdList.firstOrNull { id ->
            cameraManager.getCameraCharacteristics(id)
                .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        } ?: return DeviceActionResult(false, "flashlight", "No flashlight available on this device.")

        cameraManager.setTorchMode(cameraId, turnOn)
        return DeviceActionResult(
            success = true,
            actionType = "flashlight",
            summary = if (turnOn) "Flashlight turned ON" else "Flashlight turned OFF",
            detail = "Direct hardware torch control"
        )
    }

    private fun openSettings(section: String): DeviceActionResult {
        val action = when (section.lowercase()) {
            "wifi", "wi-fi" -> Settings.ACTION_WIFI_SETTINGS
            "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
            "display", "brightness" -> Settings.ACTION_DISPLAY_SETTINGS
            "sound", "volume" -> Settings.ACTION_SOUND_SETTINGS
            "battery" -> Settings.ACTION_BATTERY_SAVER_SETTINGS
            "location" -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
            "apps" -> Settings.ACTION_APPLICATION_SETTINGS
            else -> Settings.ACTION_SETTINGS
        }
        val intent = Intent(action).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        context.startActivity(intent)
        return DeviceActionResult(
            success = true,
            actionType = "open_settings",
            summary = "Opened ${section.replaceFirstChar { it.uppercase() }} settings",
            detail = "Android system settings",
            launchIntent = intent
        )
    }

    private fun openCamera(video: Boolean): DeviceActionResult {
        val action = if (video) MediaStore.ACTION_VIDEO_CAPTURE else MediaStore.ACTION_IMAGE_CAPTURE
        val intent = Intent(action).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        context.startActivity(intent)
        return DeviceActionResult(
            success = true,
            actionType = "open_camera",
            summary = if (video) "Opening video camera" else "Opening camera",
            detail = "Launched system camera",
            launchIntent = intent
        )
    }
}

/**
 * Fast, deterministic local parser for instant voice commands in English, Hindi & Urdu
 * so Roohu responds and launches actions with near-zero latency.
 */
object FastCommandParser {
    private val WAKE_PREFIX = Regex(
        "^(?:hey|ok|okay|hi|hello|suno|sun|oye)?\\s*(?:roohu|ruhu|ruhi|rooho|ruhoo|roh[uo]|rooh)\\b[\\s,!.:-]*",
        RegexOption.IGNORE_CASE
    )

    fun containsWakeWord(text: String): Boolean {
        val lower = text.lowercase()
        return listOf("roohu", "ruhu", "ruhi", "rooho", "ruhoo", "rooh ", "hey roohu", "ok roohu", "suno roohu")
            .any { it in lower } || lower.trim() == "rooh"
    }

    fun stripWakeWord(text: String): String =
        text.trim().replaceFirst(WAKE_PREFIX, "").trim()

    fun parse(rawInput: String): DeviceActionCommand? {
        val cleaned = stripWakeWord(rawInput).trim().trimEnd('.', '!', '?')
        val lower = cleaned.lowercase()
        if (lower.isEmpty()) return null

        // Language switching (EN / HI / UR)
        when {
            listOf("switch to hindi", "speak in hindi", "speak hindi", "hindi mein", "hindi me", "हिंदी में")
                .any { it in lower } -> return DeviceActionCommand.SwitchLanguage("hi")
            listOf("switch to urdu", "speak in urdu", "speak urdu", "urdu mein", "urdu me", "اردو میں")
                .any { it in lower } -> return DeviceActionCommand.SwitchLanguage("ur")
            listOf("switch to english", "speak in english", "speak english", "english mein", "english me")
                .any { it in lower } -> return DeviceActionCommand.SwitchLanguage("en")
            listOf("auto language", "automatic language", "mix language")
                .any { it in lower } -> return DeviceActionCommand.SwitchLanguage("auto")
        }

        // Flashlight ON/OFF (EN / HI / UR)
        if (listOf("flashlight on", "torch on", "turn on flashlight", "turn on torch", "light on", "torch jalao", "flashlight jalao")
                .any { it in lower }
        ) {
            return DeviceActionCommand.ToggleFlashlight(true)
        }
        if (listOf("flashlight off", "torch off", "turn off flashlight", "turn off torch", "light off", "torch band", "flashlight band")
                .any { it in lower }
        ) {
            return DeviceActionCommand.ToggleFlashlight(false)
        }

        // Camera
        if (lower in setOf("open camera", "camera", "camera kholo", "take a photo", "take photo", "click photo")) {
            return DeviceActionCommand.OpenCamera(false)
        }

        // YouTube search / play
        Regex("(?:play|search youtube for|youtube search|on youtube)\\s+(.+)", RegexOption.IGNORE_CASE)
            .find(cleaned)?.let { match ->
                val q = match.groupValues[1].replace(Regex("\\bon youtube$", RegexOption.IGNORE_CASE), "").trim()
                if (q.isNotBlank()) return DeviceActionCommand.PlayYouTube(q)
            }

        // Browser / Google search (EN / HI / UR)
        listOf(
            Regex("(?:search|google|look up|find)\\s+(?:on browser|on google|the web|for)?\\s*(.+)", RegexOption.IGNORE_CASE),
            Regex("browser\\s+mein\\s+(.+?)\\s+(?:search|dhundo|dhoondo)", RegexOption.IGNORE_CASE),
            Regex("google\\s+pe\\s+(.+?)\\s+(?:search|dhundo)", RegexOption.IGNORE_CASE),
        ).forEach { rx ->
            rx.find(cleaned)?.let { m ->
                val q = m.groupValues[1]
                    .replace(Regex("^(?:for|about|on google|on browser)\\s+", RegexOption.IGNORE_CASE), "")
                    .trim()
                if (q.isNotBlank()) return DeviceActionCommand.WebSearch(q)
            }
        }

        // Send message (WhatsApp / SMS)
        Regex("(?:send|write|compose)\\s+(?:a\\s+)?(?:(whatsapp)\\s+)?(?:message|msg|sms|text)\\s+(?:to\\s+([^:]+?))?\\s*(?:saying|that|:|ki|ke)\\s*(.+)", RegexOption.IGNORE_CASE)
            .find(cleaned)?.let { m ->
                val app = if (m.groupValues[1].isNotBlank() || "whatsapp" in lower) "whatsapp" else "sms"
                val recipient = m.groupValues[2].trim()
                val body = m.groupValues[3].trim()
                if (body.isNotBlank()) return DeviceActionCommand.SendMessage(app, recipient, body)
            }
        Regex("message\\s+([^:]+?)\\s+(?:on whatsapp|via whatsapp)\\s+(.+)", RegexOption.IGNORE_CASE)
            .find(cleaned)?.let { m ->
                return DeviceActionCommand.SendMessage("whatsapp", m.groupValues[1].trim(), m.groupValues[2].trim())
            }

        // Dial / Call
        Regex("^(?:call|dial|phone)\\s+([+\\d\\s()-]{3,}|[a-zA-Z ]{2,25})$", RegexOption.IGNORE_CASE)
            .find(cleaned)?.let { m ->
                val t = m.groupValues[1].trim()
                if (t.isNotBlank() && t.lowercase() !in setOf("me", "back", "roohu")) {
                    return DeviceActionCommand.DialCall(t)
                }
            }

        // Settings shortcuts
        listOf("wifi", "wi-fi", "bluetooth", "display", "sound", "battery", "location").forEach { sec ->
            if (("open $sec" in lower || "$sec settings" in lower || "$sec kholo" in lower)) {
                return DeviceActionCommand.OpenSettings(sec)
            }
        }

        // Timer
        Regex("(?:set\\s+)?timer\\s+(?:for\\s+)?(\\d+)\\s*(second|sec|seconds|minute|min|minutes|hour|hr|hours)", RegexOption.IGNORE_CASE)
            .find(cleaned)?.let { m ->
                val num = m.groupValues[1].toIntOrNull() ?: 60
                val unit = m.groupValues[2].lowercase()
                val secs = when {
                    unit.startsWith("h") -> num * 3600
                    unit.startsWith("m") -> num * 60
                    else -> num
                }
                return DeviceActionCommand.SetTimer(secs, "Roohu Timer")
            }

        // Alarm
        Regex("alarm\\s+(?:for|at)?\\s*(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?", RegexOption.IGNORE_CASE)
            .find(cleaned)?.let { m ->
                var hr = m.groupValues[1].toIntOrNull() ?: return@let
                val min = m.groupValues[2].toIntOrNull() ?: 0
                val ampm = m.groupValues[3].lowercase()
                if (ampm == "pm" && hr < 12) hr += 12
                if (ampm == "am" && hr == 12) hr = 0
                return DeviceActionCommand.SetAlarm(hr, min, "Roohu Alarm")
            }

        // Open App (EN / HI / UR)
        listOf(
            Regex("^(?:open|launch|start)\\s+(.+)$", RegexOption.IGNORE_CASE),
            Regex("^(.+?)\\s+(?:kholo|khol do|open karo|chalao)$", RegexOption.IGNORE_CASE)
        ).forEach { rx ->
            rx.find(cleaned)?.let { m ->
                val app = m.groupValues[1].trim()
                if (app.length in 2..32 && !app.startsWith("http")) {
                    return DeviceActionCommand.OpenApp(app)
                }
            }
        }

        return null
    }
}
