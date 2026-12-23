package com.varkula.app.ui

import androidx.compose.material.icons.filled.Share
import androidx.compose.ui.platform.LocalContext
import com.varkula.app.screen.ScreenShare
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.varkula.app.model.AnswerStatus
import com.varkula.app.model.AppState
import com.varkula.app.model.Chat
import com.varkula.app.model.Role
import com.varkula.app.voice.VoicePhase
import com.varkula.app.R
import androidx.annotation.StringRes
import androidx.compose.ui.res.stringResource

/**
 * Полноэкранный голосовой режим поверх текущего чата.
 * Работает с тем же чатом: распознанная речь уходит в него, ответ озвучивается выбранным движком.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceOverlay(vm: AppViewModel, state: AppState, chat: Chat?, onClose: () -> Unit) {
    val phase by vm.voicePhase.collectAsState()
    val heard by vm.voiceHeard.collectAsState()
    val lastReply = chat?.messages?.lastOrNull {
        it.role == Role.ASSISTANT && !it.isError && it.toolCalls.isEmpty() && it.status == AnswerStatus.COMPLETE
    }?.text.orEmpty()
    val shareOn by ScreenShare.active.collectAsState()
    val ctx = LocalContext.current

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = true),
    ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(
                Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onClose) { Icon(Icons.Default.Close, contentDescription = stringResource(R.string.close)) }
                    Spacer(Modifier.weight(1f))
                    Text(
                        chat?.title ?: stringResource(R.string.voice_mode_title_fallback),
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.weight(1f))
                    Spacer(Modifier.size(48.dp))
                }

                Spacer(Modifier.height(24.dp))

                Orb(phase)

                Spacer(Modifier.height(16.dp))
                Text(
                    stringResource(phaseTitleRes(phase)),
                    style = MaterialTheme.typography.headlineSmall,
                    textAlign = TextAlign.Center,
                )
                if (heard.isNotBlank()) {
                    Text(
                        "«$heard»",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }

                Spacer(Modifier.weight(1f))

                if (lastReply.isNotBlank()) {
                    Text(
                        lastReply,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 6,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(16.dp))
                }

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(
                        onClick = { vm.toggleMicPause() },
                        enabled = phase == VoicePhase.SPEAKING,
                    ) {
                        Icon(Icons.Default.Pause, contentDescription = null)
                        Text(stringResource(R.string.interrupt), Modifier.padding(start = 6.dp))
                    }
                    OutlinedButton(onClick = { if (shareOn) ScreenShare.stop(ctx) else ScreenShare.start(ctx) }) {
                        Icon(Icons.Default.Share, contentDescription = null)
                        Text(
                            if (shareOn) stringResource(R.string.stop_screen) else stringResource(R.string.screen),
                            Modifier.padding(start = 6.dp),
                        )
                    }
                    Button(onClick = onClose) {
                        Text(stringResource(R.string.end_voice_call))
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.tts_line, stringResource(state.settings.ttsEngine.labelRes)),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun Orb(phase: VoicePhase) {
    val transition = rememberInfiniteTransition(label = "orb")
    val pulse by transition.animateFloat(
        initialValue = 1f,
        targetValue = if (phase == VoicePhase.LISTENING || phase == VoicePhase.SPEAKING) 1.12f else 1.03f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "pulse",
    )
    val color = when (phase) {
        VoicePhase.LISTENING -> MaterialTheme.colorScheme.primary
        VoicePhase.THINKING -> MaterialTheme.colorScheme.tertiary
        VoicePhase.SPEAKING -> MaterialTheme.colorScheme.secondary
        VoicePhase.IDLE -> MaterialTheme.colorScheme.outline
    }
    Box(
        Modifier
            .size(180.dp)
            .scale(pulse)
            .clip(CircleShape)
            .background(color.copy(alpha = 0.25f)),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(120.dp)
                .clip(CircleShape)
                .background(color),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Default.Mic, contentDescription = null, tint = Color.White, modifier = Modifier.size(48.dp))
        }
    }
}

/** Подпись фазы голосового режима (ресурс). */
@StringRes
private fun phaseTitleRes(phase: VoicePhase): Int = when (phase) {
    VoicePhase.LISTENING -> R.string.voice_listening
    VoicePhase.THINKING -> R.string.voice_thinking
    VoicePhase.SPEAKING -> R.string.voice_speaking
    VoicePhase.IDLE -> R.string.voice_pause
}
