package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.core.DeviceActionResult
import com.example.core.UserPreferences
import com.example.service.RoohuWakeService
import com.example.ui.components.StatusPill
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import com.example.voice.VoiceInputState
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val LIVE_COMMAND_CHIPS = listOf(
    "Open YouTube",
    "Search weather today",
    "Flashlight on",
    "Hindi mein bolo",
    "Urdu mein baat karo",
    "Set timer for 5 min"
)

@Composable
fun LiveVoiceScreen(
    preferences: UserPreferences,
    voiceInputState: VoiceInputState,
    rmsLevel: Float,
    isThinking: Boolean,
    isSpeaking: Boolean,
    isWakeServiceRunning: Boolean,
    voiceProfileLabel: String,
    lastUserTranscript: String,
    lastAssistantReply: String,
    aiError: String?,
    lastActionResult: DeviceActionResult?,
    onClose: () -> Unit,
    onOpenTextChat: () -> Unit,
    onStartListening: () -> Unit,
    onCancelListening: () -> Unit,
    onStopSpeaking: () -> Unit,
    onRunDirectCommand: (String) -> Unit,
    onSelectLanguage: (String) -> Unit,
    onToggleWakeService: (Boolean) -> Unit,
    onShowToast: (String) -> Unit,
) {
    BackHandler(onBack = onClose)
    val context = LocalContext.current

    val isListening = voiceInputState is VoiceInputState.Listening || voiceInputState is VoiceInputState.Partial
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val bg = MaterialTheme.colorScheme.background

    val micPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) onStartListening()
        else onShowToast("Microphone permission is needed to talk live with Roohu.")
    }

    val wakePermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val micOk = grants[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (micOk) onToggleWakeService(true)
        else onShowToast("Allow microphone access to enable hands-free 'Roohu' wake listening.")
    }

    fun requestMicTap() {
        val granted = ContextCompat.checkSelfPermission(
            context, Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            if (isListening) onCancelListening() else onStartListening()
        } else {
            micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    fun requestWakeToggle(enable: Boolean) {
        if (!enable) {
            onToggleWakeService(false)
            return
        }
        val perms = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        val allGranted = perms.all {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }
        if (allGranted) onToggleWakeService(true)
        else wakePermLauncher.launch(perms.toTypedArray())
    }

    // Pause background wake listener while Live Voice screen owns the microphone
    DisposableEffect(Unit) {
        RoohuWakeService.pauseForForeground()
        onDispose {
            RoohuWakeService.resumeAfterForeground()
        }
    }

    // Gentle auto-start prompt when opened fresh (not already speaking/thinking)
    LaunchedEffect(Unit) {
        val hasMic = ContextCompat.checkSelfPermission(
            context, Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (hasMic && !isListening && !isSpeaking && !isThinking && lastUserTranscript.isBlank()) {
            kotlinx.coroutines.delay(250L)
            onStartListening()
        }
    }

    val statusText = when {
        isSpeaking -> "Speaking to you…"
        isThinking -> "Thinking…"
        voiceInputState is VoiceInputState.Partial -> "Hearing you…"
        isListening -> "I'm listening, say anything…"
        voiceInputState is VoiceInputState.Error -> voiceInputState.message
        else -> "Tap mic or say \"Roohu\""
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        primary.copy(alpha = if (isListening || isSpeaking) 0.22f else 0.12f),
                        bg
                    ),
                    radius = 950f
                )
            ),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Roohu Live",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        StatusPill(
                            text = if (isWakeServiceRunning) "WAKE ON" else "LIVE VOICE",
                            color = if (isWakeServiceRunning) StatusSuccess else primary
                        )
                    }
                    Text(
                        text = voiceProfileLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.testTag("live_voice_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.cd_close),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Instant Language Switcher (same locked warm voice timbre across EN / HI / UR!)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
            ) {
                listOf(
                    "auto" to "Auto EN/HI/UR",
                    "en" to "English",
                    "hi" to "हिन्दी / Hinglish",
                    "ur" to "اردو / Urdu"
                ).forEach { (code, label) ->
                    FilterChip(
                        selected = preferences.voiceLanguage == code,
                        onClick = { onSelectLanguage(code) },
                        label = { Text(label) },
                        modifier = Modifier.testTag("live_lang_$code")
                    )
                }
            }

            Spacer(modifier = Modifier.weight(0.6f))

            // Centerpiece Reactive Aurora Orb
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(260.dp)
            ) {
                ReactiveRoohuOrb(
                    rmsLevel = rmsLevel,
                    isListening = isListening,
                    isThinking = isThinking,
                    isSpeaking = isSpeaking,
                    reducedMotion = preferences.reducedMotion,
                    primary = primary,
                    secondary = secondary,
                    modifier = Modifier.fillMaxSize()
                )
                Icon(
                    imageVector = when {
                        isSpeaking -> Icons.Rounded.GraphicEq
                        isThinking -> Icons.Rounded.AutoAwesome
                        isListening -> Icons.Rounded.Mic
                        else -> Icons.Rounded.RecordVoiceOver
                    },
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(40.dp)
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Animated Waveform Bars
            LiveWaveformBars(
                rmsLevel = rmsLevel,
                isListening = isListening,
                isSpeaking = isSpeaking,
                isThinking = isThinking,
                primary = primary,
                secondary = secondary
            )

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = statusText,
                style = MaterialTheme.typography.titleMedium,
                color = if (voiceInputState is VoiceInputState.Error) StatusError else MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(10.dp))

            // Live Action Result Pill Card
            AnimatedVisibility(
                visible = lastActionResult != null,
                enter = fadeIn() + slideInVertically { it / 2 },
                exit = fadeOut()
            ) {
                lastActionResult?.let { res ->
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = if (res.success) {
                            StatusSuccess.copy(alpha = 0.14f)
                        } else {
                            MaterialTheme.colorScheme.errorContainer
                        },
                        border = BorderStroke(
                            1.dp,
                            if (res.success) StatusSuccess.copy(alpha = 0.45f) else StatusError.copy(alpha = 0.5f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Bolt,
                                contentDescription = null,
                                tint = if (res.success) StatusSuccess else StatusError,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = res.summary,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                if (res.detail.isNotBlank()) {
                                    Text(
                                        text = res.detail,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Live Transcript + Roohu Reply / AI Error
            val livePartial = (voiceInputState as? VoiceInputState.Partial)?.text
            val displayedUser = livePartial?.takeIf { it.isNotBlank() } ?: lastUserTranscript
            if (displayedUser.isNotBlank() || lastAssistantReply.isNotBlank() || !aiError.isNullOrBlank()) {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                    border = BorderStroke(
                        1.dp,
                        if (!aiError.isNullOrBlank() && lastAssistantReply.isBlank()) StatusError.copy(alpha = 0.55f)
                        else MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (displayedUser.isNotBlank()) {
                            Text(
                                text = "You: $displayedUser",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.secondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (lastAssistantReply.isNotBlank()) {
                            Text(
                                text = lastAssistantReply,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis
                            )
                        } else if (!aiError.isNullOrBlank()) {
                            Text(
                                text = aiError,
                                style = MaterialTheme.typography.bodySmall,
                                color = StatusError,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.weight(0.5f))

            // Quick voice command chips (tap to test immediately without speaking too!)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LIVE_COMMAND_CHIPS.forEach { cmd ->
                    Surface(
                        onClick = { onRunDirectCommand(cmd) },
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.8f))
                    ) {
                        Text(
                            text = cmd,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Hands-free "Roohu" background wake toggle
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            text = "Always-on \"Roohu\" wake",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Shows mic notification · works outside the app",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = isWakeServiceRunning,
                        onCheckedChange = { requestWakeToggle(it) },
                        modifier = Modifier.testTag("live_wake_switch")
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Bottom tactile voice dock
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                Surface(
                    onClick = onStopSpeaking,
                    shape = CircleShape,
                    color = if (isSpeaking) StatusError.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Box(modifier = Modifier.size(52.dp), contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Stop,
                            contentDescription = "Stop speaking",
                            tint = if (isSpeaking) StatusError else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Surface(
                    onClick = { requestMicTap() },
                    shape = CircleShape,
                    color = if (isListening) StatusError else primary,
                    shadowElevation = 10.dp,
                    modifier = Modifier.testTag("live_mic_button")
                ) {
                    Box(modifier = Modifier.size(72.dp), contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isListening) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                            contentDescription = if (isListening) "Stop listening" else "Tap to talk",
                            tint = Color.White,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }

                Surface(
                    onClick = onOpenTextChat,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Box(modifier = Modifier.size(52.dp), contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Chat,
                            contentDescription = "Switch to text chat",
                            tint = MaterialTheme.colorScheme.secondary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReactiveRoohuOrb(
    rmsLevel: Float,
    isListening: Boolean,
    isThinking: Boolean,
    isSpeaking: Boolean,
    reducedMotion: Boolean,
    primary: Color,
    secondary: Color,
    modifier: Modifier = Modifier
) {
    val smoothRms by animateFloatAsState(
        targetValue = when {
            isListening -> rmsLevel.coerceIn(0.08f, 1f)
            isSpeaking -> 0.55f
            isThinking -> 0.35f
            else -> 0.1f
        },
        animationSpec = spring(stiffness = 220f, dampingRatio = 0.65f),
        label = "live_rms"
    )

    val transition = rememberInfiniteTransition(label = "live_orb_anim")
    val spin by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isThinking) 2600 else 8000, easing = LinearEasing)
        ),
        label = "orb_spin"
    )
    val breathe by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isSpeaking) 1100 else 2800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "orb_breathe"
    )

    Canvas(modifier = modifier) {
        val c = Offset(size.width / 2f, size.height / 2f)
        val maxR = size.minDimension / 2f
        val energy = if (reducedMotion) 0.15f else smoothRms
        val wavePhase = if (reducedMotion) 0f else breathe
        val rot = if (reducedMotion) 0f else spin

        // Ambient glow halo
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    primary.copy(alpha = 0.32f + energy * 0.25f),
                    secondary.copy(alpha = 0.14f),
                    Color.Transparent
                ),
                center = c,
                radius = maxR * (0.95f + energy * 0.18f)
            ),
            radius = maxR,
            center = c
        )

        // Fluid organic wave ring responding to real microphone RMS / speaking phase
        val path = Path()
        val steps = 72
        val baseRingR = maxR * (0.58f + energy * 0.14f)
        val amp = maxR * (0.025f + energy * 0.08f)
        for (i in 0..steps) {
            val angle = (i.toFloat() / steps) * 2f * PI.toFloat()
            val wobble = sin(angle * 4f + wavePhase) * amp + cos(angle * 3f - wavePhase * 1.4f) * (amp * 0.6f)
            val r = baseRingR + wobble
            val x = c.x + cos(angle) * r
            val y = c.y + sin(angle) * r
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        drawPath(
            path = path,
            color = secondary.copy(alpha = 0.55f),
            style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
        )

        // Counter-rotating aurora arcs
        rotate(degrees = rot, pivot = c) {
            drawArc(
                color = primary.copy(alpha = 0.85f),
                startAngle = 0f,
                sweepAngle = 110f,
                useCenter = false,
                style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round),
                topLeft = Offset(c.x - maxR * 0.78f, c.y - maxR * 0.78f),
                size = androidx.compose.ui.geometry.Size(maxR * 1.56f, maxR * 1.56f)
            )
            drawCircle(
                color = secondary,
                radius = 5.dp.toPx(),
                center = Offset(c.x + maxR * 0.78f, c.y)
            )
        }
        rotate(degrees = -rot * 1.25f, pivot = c) {
            drawArc(
                color = secondary.copy(alpha = 0.75f),
                startAngle = 180f,
                sweepAngle = 95f,
                useCenter = false,
                style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round),
                topLeft = Offset(c.x - maxR * 0.88f, c.y - maxR * 0.88f),
                size = androidx.compose.ui.geometry.Size(maxR * 1.76f, maxR * 1.76f)
            )
            drawCircle(
                color = primary,
                radius = 4.dp.toPx(),
                center = Offset(c.x - maxR * 0.88f, c.y)
            )
        }

        // Core radiant sphere
        val coreR = maxR * (0.37f + energy * 0.08f)
        drawCircle(
            brush = Brush.linearGradient(
                colors = listOf(primary, secondary),
                start = Offset(c.x - coreR, c.y - coreR),
                end = Offset(c.x + coreR, c.y + coreR)
            ),
            radius = coreR,
            center = c
        )
        // Glass specular highlight
        drawCircle(
            color = Color.White.copy(alpha = 0.35f),
            radius = coreR * 0.25f,
            center = Offset(c.x - coreR * 0.28f, c.y - coreR * 0.28f)
        )
    }
}

@Composable
private fun LiveWaveformBars(
    rmsLevel: Float,
    isListening: Boolean,
    isSpeaking: Boolean,
    isThinking: Boolean,
    primary: Color,
    secondary: Color
) {
    val transition = rememberInfiniteTransition(label = "bars")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing)),
        label = "bar_phase"
    )
    val barCount = 15
    Row(
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.height(34.dp)
    ) {
        for (i in 0 until barCount) {
            val centerBias = 1f - kotlin.math.abs(i - barCount / 2f) / (barCount / 2f)
            val dynamic = when {
                isListening -> (0.2f + rmsLevel * 0.8f) * (0.5f + 0.5f * kotlin.math.abs(sin(phase + i * 0.55f)))
                isSpeaking -> (0.35f + 0.6f * kotlin.math.abs(sin(phase * 1.4f + i * 0.7f)))
                isThinking -> (0.22f + 0.3f * kotlin.math.abs(sin(phase + i * 0.45f)))
                else -> 0.14f
            }
            val heightDp = (6 + (26 * dynamic * (0.45f + 0.55f * centerBias))).dp
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(heightDp)
                    .background(
                        color = if (i % 2 == 0) primary else secondary,
                        shape = RoundedCornerShape(99.dp)
                    )
            )
        }
    }
}
