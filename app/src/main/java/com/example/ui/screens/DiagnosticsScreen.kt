package com.example.ui.screens

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.ai.AiRouterStatus
import com.example.ai.ConnectionTestResult
import com.example.ai.OnlineHealthState
import com.example.core.design.HudAmberWarn
import com.example.core.design.HudCrimsonError
import com.example.core.design.HudEmeraldOk
import com.example.core.design.HudObsidian
import com.example.core.design.HudPanelSurface
import com.example.core.diagnostics.DiagnosticEvent
import com.example.data.local.JarvisSettings
import com.example.voice.AudioOwner
import com.example.voice.AudioRecordState
import com.example.voice.AudioSessionState
import com.example.voice.SpeechInputState
import com.example.voice.TtsState
import com.example.voice.WakeWordStatus
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DiagnosticsScreen(
    settings: JarvisSettings,
    routerStatus: AiRouterStatus,
    lastConnectionTest: ConnectionTestResult?,
    connectionTestInProgress: Boolean,
    firebaseConfigured: Boolean,
    hasMicPermission: Boolean,
    speechServiceAvailable: Boolean,
    speechInputState: SpeechInputState,
    audioSessionState: AudioSessionState,
    currentAudioOwner: AudioOwner,
    audioRecordState: AudioRecordState,
    wakeWordStatus: WakeWordStatus,
    isIgnoringBatteryOptimizations: Boolean,
    ttsState: TtsState,
    hasNotificationPermission: Boolean,
    canScheduleExactAlarms: Boolean,
    diagnosticEvents: List<DiagnosticEvent>,
    onTestAiConnection: () -> Unit,
    onBuildReportText: () -> String,
    onClearDiagnostics: () -> Unit,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current
    var copiedNotice by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(androidx.compose.ui.graphics.Color.Transparent)
    ) {
        Surface(
            color = HudPanelSurface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onNavigateBack,
                    modifier = Modifier.testTag("diagnostics_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back)
                    )
                }
                Spacer(Modifier.width(4.dp))
                Text(
                    text = "SYSTEM DIAGNOSTICS",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxSize()
                .testTag("diagnostics_list")
        ) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = HudPanelSurface)) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Subsystem Health Matrix",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        DiagRow(
                            label = "Build & Android",
                            value = "v${BuildConfig.VERSION_NAME} • Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        DiagRow(
                            label = "AI Engine (${settings.aiEngineMode.name}) • Model: ${settings.onlineModelId}",
                            value = routerStatus.statusDetail,
                            color = when (routerStatus.onlineHealthState) {
                                OnlineHealthState.READY -> HudEmeraldOk
                                OnlineHealthState.NO_INTERNET,
                                OnlineHealthState.CONFIGURED_UNTESTED,
                                OnlineHealthState.REQUEST_IN_PROGRESS -> HudAmberWarn
                                else -> HudCrimsonError
                            }
                        )
                        DiagRow(
                            label = "Firebase Provisioning",
                            value = if (firebaseConfigured) "Configured (${BuildConfig.APPLICATION_ID})" else "Not Configured",
                            color = if (firebaseConfigured) HudEmeraldOk else HudCrimsonError
                        )
                        DiagRow(
                            label = "Offline LLM Model",
                            value = when {
                                settings.offlineLlmVerified -> "Verified: ${settings.offlineLlmModelName}"
                                settings.offlineLlmModelPath != null -> "Unverified: ${settings.offlineLlmModelName}"
                                else -> "Not installed"
                            },
                            color = if (settings.offlineLlmVerified) HudEmeraldOk else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        DiagRow(
                            label = "Alerts & Exact Alarms",
                            value = "Notifications=${if (hasNotificationPermission) "Allowed" else "Denied"} | Exact=${if (canScheduleExactAlarms) "Yes" else "Approx"}",
                            color = if (hasNotificationPermission && canScheduleExactAlarms) HudEmeraldOk else HudAmberWarn
                        )
                    }
                }
            }

            item {
                Card(colors = CardDefaults.cardColors(containerColor = HudPanelSurface)) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Audio & Wake-Word Telemetry",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        DiagRow(
                            label = "Microphone Permission",
                            value = if (hasMicPermission) "Granted" else "Denied",
                            color = if (hasMicPermission) HudEmeraldOk else HudAmberWarn
                        )
                        DiagRow(
                            label = "SpeechRecognizer Service",
                            value = "${if (speechServiceAvailable) "Available" else "Unavailable"} • State: ${
                                when (speechInputState) {
                                    is SpeechInputState.Idle -> "Idle"
                                    is SpeechInputState.Listening -> if (speechInputState.isOfflineVosk) "Listening (Offline Vosk)" else "Listening"
                                    is SpeechInputState.Processing -> "Processing"
                                    is SpeechInputState.Success -> "Success"
                                    is SpeechInputState.Error -> "Error: ${speechInputState.message}"
                                }
                            }",
                            color = when {
                                speechInputState is SpeechInputState.Error -> HudCrimsonError
                                speechServiceAvailable -> HudEmeraldOk
                                else -> HudAmberWarn
                            }
                        )
                        DiagRow(
                            label = "Audio Session & Active Owner",
                            value = "${audioSessionState.label} • Owner: ${currentAudioOwner.label}",
                            color = when (wakeWordStatus) {
                                is WakeWordStatus.Listening -> HudEmeraldOk
                                is WakeWordStatus.MicrophoneUnavailable,
                                is WakeWordStatus.ServiceFailed -> HudCrimsonError
                                is WakeWordStatus.PermissionMissing,
                                is WakeWordStatus.ModelMissing,
                                is WakeWordStatus.Stopping -> HudAmberWarn
                                else -> MaterialTheme.colorScheme.onSurface
                            }
                        )
                        DiagRow(
                            label = "AudioRecord Hardware State",
                            value = audioRecordState.label,
                            color = when (audioRecordState) {
                                AudioRecordState.RECORDING -> HudEmeraldOk
                                AudioRecordState.INITIALIZING,
                                AudioRecordState.RELEASING -> HudAmberWarn
                                AudioRecordState.ERROR -> HudCrimsonError
                                AudioRecordState.INACTIVE -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                        DiagRow(
                            label = "Background Wake-Word Service",
                            value = "${wakeWordStatus.label} • Battery: ${if (isIgnoringBatteryOptimizations) "Unrestricted" else "Restricted"}",
                            color = when (wakeWordStatus) {
                                is WakeWordStatus.Listening -> if (isIgnoringBatteryOptimizations) HudEmeraldOk else HudAmberWarn
                                is WakeWordStatus.MicrophoneUnavailable,
                                is WakeWordStatus.ServiceFailed -> HudCrimsonError
                                is WakeWordStatus.PermissionMissing,
                                is WakeWordStatus.ModelMissing -> HudAmberWarn
                                else -> MaterialTheme.colorScheme.onSurface
                            }
                        )
                        DiagRow(
                            label = "Text-to-Speech",
                            value = when {
                                ttsState.errorMessage != null -> "Error: ${ttsState.errorMessage}"
                                ttsState.isInitialized -> "Ready (${ttsState.availableVoices.size} voices)"
                                ttsState.isInitializing -> "Initializing..."
                                else -> "Unavailable"
                            },
                            color = when {
                                ttsState.errorMessage != null -> HudCrimsonError
                                ttsState.isInitialized -> HudEmeraldOk
                                else -> HudAmberWarn
                            }
                        )
                    }
                }
            }

            item {
                Card(colors = CardDefaults.cardColors(containerColor = HudPanelSurface)) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Live AI Connectivity Verification",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (lastConnectionTest != null) {
                            Text(
                                text = "${lastConnectionTest.state.label} (${lastConnectionTest.latencyMs} ms): ${lastConnectionTest.message}",
                                color = if (lastConnectionTest.success) HudEmeraldOk else HudCrimsonError,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        } else {
                            Text(
                                text = "No live Gemini connection test run in this session yet.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = onTestAiConnection,
                                enabled = !connectionTestInProgress,
                                modifier = Modifier.weight(1f).testTag("diag_test_ai_button")
                            ) {
                                if (connectionTestInProgress) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Testing...")
                                } else {
                                    Icon(Icons.Filled.NetworkCheck, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Test AI Connection")
                                }
                            }
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            clipboard.setText(AnnotatedString(onBuildReportText()))
                            copiedNotice = true
                        },
                        modifier = Modifier.weight(1f).testTag("diag_copy_button")
                    ) {
                        Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (copiedNotice) "Copied Report" else "Copy Report")
                    }
                    OutlinedButton(
                        onClick = {
                            copiedNotice = false
                            onClearDiagnostics()
                        },
                        modifier = Modifier.weight(1f).testTag("diag_clear_button")
                    ) {
                        Icon(Icons.Filled.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Clear Logs")
                    }
                }
            }

            item {
                Text(
                    text = "RECENT SUBSYSTEM ERRORS & CRASH LOGS (${diagnosticEvents.size})",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            if (diagnosticEvents.isEmpty()) {
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = HudPanelSurface)) {
                        Text(
                            text = "No subsystem errors or crashes recorded.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = HudEmeraldOk,
                            modifier = Modifier.fillMaxWidth().padding(16.dp)
                        )
                    }
                }
            } else {
                items(diagnosticEvents) { ev ->
                    val timeLabel = remember(ev.timestampMillis) {
                        SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(ev.timestampMillis))
                    }
                    Card(colors = CardDefaults.cardColors(containerColor = HudPanelSurface)) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "[$timeLabel] [${ev.category.name}] ${ev.title}",
                                style = MaterialTheme.typography.labelLarge,
                                color = HudCrimsonError,
                                fontWeight = FontWeight.Bold
                            )
                            Text(ev.message, style = MaterialTheme.typography.bodyMedium)
                            if (!ev.stackTrace.isNullOrBlank()) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = ev.stackTrace.lineSequence().take(6).joinToString("\n"),
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DiagRow(label: String, value: String, color: Color) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = color,
            fontWeight = FontWeight.Medium
        )
    }
}
