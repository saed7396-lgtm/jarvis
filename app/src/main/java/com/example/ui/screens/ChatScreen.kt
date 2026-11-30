package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.ai.AiRouterStatus
import com.example.ai.OnlineHealthState
import com.example.core.design.HudAmberWarn
import com.example.core.design.HudCrimsonError
import com.example.core.design.HudEmeraldOk
import com.example.core.design.HudObsidian
import com.example.core.design.HudPanelElevated
import com.example.core.design.HudPanelSurface
import com.example.data.local.ChatMessageEntity
import com.example.ui.ChatStreamingState
import com.example.voice.AudioSessionState
import com.example.voice.SpeechInputState
import com.example.voice.TtsState

@Composable
fun ChatScreen(
    messages: List<ChatMessageEntity>,
    streamingState: ChatStreamingState,
    routerStatus: AiRouterStatus,
    speechInputState: SpeechInputState,
    ttsState: TtsState,
    audioSessionState: AudioSessionState,
    isVoskInstalled: Boolean,
    autoStartVoice: Boolean,
    onAutoStartVoiceConsumed: () -> Unit,
    onSendMessage: (String) -> Unit,
    onRetryLastMessage: () -> Unit,
    onStopGeneration: () -> Unit,
    onClearHistory: () -> Unit,
    onStartVoiceInput: (useOfflineVosk: Boolean) -> Unit,
    onStopVoiceInput: () -> Unit,
    onCancelVoiceInput: () -> Unit,
    onSpeakText: (String) -> Unit,
    onStopSpeaking: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var draftText by rememberSaveable { mutableStateOf("") }
    var useOfflineVoskVoice by rememberSaveable { mutableStateOf(false) }
    val listState = rememberLazyListState()

    val effectiveUseVosk = useOfflineVoskVoice && isVoskInstalled

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        onStartVoiceInput(effectiveUseVosk)
    }

    val triggerMic = {
        if (speechInputState is SpeechInputState.Listening) {
            onStopVoiceInput()
        } else {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (granted) onStartVoiceInput(effectiveUseVosk)
            else micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    LaunchedEffect(autoStartVoice) {
        if (autoStartVoice) {
            onAutoStartVoiceConsumed()
            triggerMic()
        }
    }

    val isBusy = streamingState.isBusy

    LaunchedEffect(messages.size, streamingState) {
        val total = messages.size + if (isBusy || streamingState is ChatStreamingState.Error) 1 else 0
        if (total > 0) {
            listState.animateScrollToItem(total - 1)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(androidx.compose.ui.graphics.Color.Transparent)
            .imePadding()
    ) {
        // Top status bar
        Surface(
            color = HudPanelSurface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "JARVIS COMMS",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = routerStatus.statusDetail,
                        style = MaterialTheme.typography.labelSmall,
                        color = when {
                            routerStatus.onlineHealthState == OnlineHealthState.READY || routerStatus.isOfflineReady -> HudEmeraldOk
                            routerStatus.onlineHealthState == OnlineHealthState.CONFIGURED_UNTESTED -> MaterialTheme.colorScheme.primary
                            else -> HudAmberWarn
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (audioSessionState != AudioSessionState.DISABLED) {
                        Text(
                            text = "Audio: ${audioSessionState.label}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (ttsState.isSpeaking) {
                    IconButton(
                        onClick = onStopSpeaking,
                        modifier = Modifier.testTag("stop_tts_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.VolumeOff,
                            contentDescription = stringResource(R.string.cd_stop_speech_button),
                            tint = HudAmberWarn
                        )
                    }
                }

                IconButton(
                    onClick = onClearHistory,
                    enabled = messages.isNotEmpty() || isBusy,
                    modifier = Modifier.testTag("clear_chat_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.DeleteSweep,
                        contentDescription = "Clear conversation history"
                    )
                }
            }
        }

        // Voice status banner when listening / processing / errored
        when (speechInputState) {
            is SpeechInputState.Listening -> {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (speechInputState.isOfflineVosk) "Listening (Offline Vosk)..." else "Listening...",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = speechInputState.partialText.ifBlank { "Speak your command or message now." },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        TextButton(onClick = onCancelVoiceInput) {
                            Text("Cancel")
                        }
                    }
                }
            }

            is SpeechInputState.Processing -> {
                Surface(
                    color = HudPanelElevated,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = if (speechInputState.partialText.isNotBlank()) {
                                "Processing: \"${speechInputState.partialText}\""
                            } else {
                                "Processing speech..."
                            },
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }

            is SpeechInputState.Error -> {
                Surface(
                    color = HudCrimsonError.copy(alpha = 0.16f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = speechInputState.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = HudCrimsonError,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onCancelVoiceInput) { Text("Dismiss") }
                    }
                }
            }

            else -> Unit
        }

        // Message list
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (messages.isEmpty() && !isBusy) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = "JARVIS Ready",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Type a message, tap the microphone, or try a local device command below.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(messages, key = { it.id }) { msg ->
                        ChatBubble(
                            message = msg,
                            onSpeak = { onSpeakText(msg.content) }
                        )
                    }
                    when (streamingState) {
                        is ChatStreamingState.Sending -> item(key = "streaming_sending") {
                            ChatBubble(
                                message = ChatMessageEntity(
                                    id = -1L,
                                    role = "assistant",
                                    content = "Sending message...",
                                    engineLabel = streamingState.engineLabel
                                ),
                                isStreaming = true,
                                onSpeak = {}
                            )
                        }
                        is ChatStreamingState.Connecting -> item(key = "streaming_connecting") {
                            ChatBubble(
                                message = ChatMessageEntity(
                                    id = -1L,
                                    role = "assistant",
                                    content = "Connecting to ${streamingState.engineLabel}...",
                                    engineLabel = streamingState.engineLabel
                                ),
                                isStreaming = true,
                                onSpeak = {}
                            )
                        }
                        is ChatStreamingState.Generating -> item(key = "streaming_generating") {
                            ChatBubble(
                                message = ChatMessageEntity(
                                    id = -1L,
                                    role = "assistant",
                                    content = "Generating response...",
                                    engineLabel = streamingState.engineLabel
                                ),
                                isStreaming = true,
                                onSpeak = {}
                            )
                        }
                        is ChatStreamingState.Streaming -> item(key = "streaming_active") {
                            ChatBubble(
                                message = ChatMessageEntity(
                                    id = -1L,
                                    role = "assistant",
                                    content = streamingState.partialText.ifBlank { "Generating response..." },
                                    engineLabel = streamingState.engineLabel
                                ),
                                isStreaming = true,
                                onSpeak = {}
                            )
                        }
                        is ChatStreamingState.Error -> if (streamingState.lastPrompt != null) {
                            item(key = "streaming_retry") {
                                OutlinedButton(
                                    onClick = onRetryLastMessage,
                                    modifier = Modifier.testTag("chat_retry_button")
                                ) {
                                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Retry Last Request")
                                }
                            }
                        }
                        is ChatStreamingState.Idle -> Unit
                    }
                }
            }
        }

        // Quick suggested commands & optional offline voice mode
        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (isVoskInstalled) {
                item {
                    AssistChip(
                        onClick = { useOfflineVoskVoice = !useOfflineVoskVoice },
                        label = {
                            Text(
                                text = if (effectiveUseVosk) "Voice: Offline Vosk" else "Voice: Android Speech",
                                style = MaterialTheme.typography.labelSmall
                            )
                        },
                        colors = AssistChipDefaults.assistChipColors(
                            containerColor = if (effectiveUseVosk) {
                                HudEmeraldOk.copy(alpha = 0.2f)
                            } else {
                                HudPanelSurface
                            }
                        ),
                        modifier = Modifier.testTag("chip_voice_mode_toggle")
                    )
                }
            }
            val suggestions = listOf(
                "Check battery status",
                "Check storage status",
                "What time is it",
                "Open Wi-Fi settings",
                "Summarize my day"
            )
            items(suggestions) { chipText ->
                AssistChip(
                    onClick = {
                        if (!isBusy) onSendMessage(chipText)
                    },
                    label = { Text(chipText, style = MaterialTheme.typography.labelSmall) }
                )
            }
        }

        // Input bar
        Surface(
            color = HudPanelSurface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledIconButton(
                    onClick = triggerMic,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = if (speechInputState is SpeechInputState.Listening) {
                            HudCrimsonError
                        } else {
                            MaterialTheme.colorScheme.primaryContainer
                        }
                    ),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("chat_mic_button")
                ) {
                    Icon(
                        imageVector = if (speechInputState is SpeechInputState.Listening) {
                            Icons.Filled.MicOff
                        } else {
                            Icons.Filled.Mic
                        },
                        contentDescription = stringResource(R.string.cd_mic_button)
                    )
                }

                OutlinedTextField(
                    value = draftText,
                    onValueChange = { draftText = it },
                    placeholder = { Text("Message JARVIS...") },
                    singleLine = false,
                    maxLines = 4,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(
                        onSend = {
                            if (!isBusy && draftText.isNotBlank()) {
                                val toSend = draftText
                                draftText = ""
                                onSendMessage(toSend)
                            }
                        }
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("chat_input_field")
                )

                if (isBusy) {
                    FilledIconButton(
                        onClick = onStopGeneration,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = HudCrimsonError
                        ),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("chat_stop_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Stop,
                            contentDescription = stringResource(R.string.cd_stop_button)
                        )
                    }
                } else {
                    FilledIconButton(
                        onClick = {
                            if (draftText.isNotBlank()) {
                                val toSend = draftText
                                draftText = ""
                                onSendMessage(toSend)
                            }
                        },
                        enabled = draftText.isNotBlank(),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("chat_send_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = stringResource(R.string.cd_send_button)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatBubble(
    message: ChatMessageEntity,
    isStreaming: Boolean = false,
    onSpeak: () -> Unit
) {
    val isUser = message.role == "user"
    val alignment = if (isUser) Alignment.End else Alignment.Start
    val containerColor = when {
        message.isError -> HudCrimsonError.copy(alpha = 0.16f)
        isUser -> MaterialTheme.colorScheme.primaryContainer
        else -> HudPanelSurface
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = alignment
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = containerColor),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.widthIn(max = 520.dp)
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (isUser) "YOU" else "JARVIS • ${message.engineLabel.ifBlank { "Assistant" }}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (message.isError) HudCrimsonError else MaterialTheme.colorScheme.primary
                    )
                    if (!isUser && !isStreaming && message.content.isNotBlank()) {
                        IconButton(
                            onClick = onSpeak,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                                contentDescription = stringResource(R.string.cd_speak_button),
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.secondary
                            )
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = message.content,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}
