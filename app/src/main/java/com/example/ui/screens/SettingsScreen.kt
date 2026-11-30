package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.BuildConfig
import com.example.ai.AiRouterStatus
import com.example.ai.ConnectionTestResult
import com.example.ai.ModelDownloadState
import com.example.ai.OfflineModelManager
import com.example.ai.OnlineHealthState
import com.example.core.design.HudAmberWarn
import com.example.core.design.HudCrimsonError
import com.example.core.design.HudEmeraldOk
import com.example.core.design.HudObsidian
import com.example.core.design.HudPanelSurface
import com.example.core.design.HudThemeMode
import com.example.core.diagnostics.DiagnosticEvent
import com.example.data.local.AiEngineMode
import com.example.data.local.AssistantLanguage
import com.example.data.local.JarvisSettings
import com.example.voice.AudioSessionState
import com.example.voice.TtsState
import com.example.voice.WakeWordStatus
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: JarvisSettings,
    routerStatus: AiRouterStatus,
    lastConnectionTest: ConnectionTestResult?,
    connectionTestInProgress: Boolean,
    ttsState: TtsState,
    audioSessionState: AudioSessionState,
    wakeWordStatus: WakeWordStatus,
    llmDownloadState: ModelDownloadState,
    wakeWordDownloadState: ModelDownloadState,
    isVoskInstalled: Boolean,
    offlineModelSize: String,
    wakeWordModelSize: String,
    isIgnoringBatteryOptimizations: Boolean,
    hasNotificationPermission: Boolean,
    canScheduleExactAlarms: Boolean,
    lastDiagnosticError: DiagnosticEvent?,
    onSelectAiMode: (AiEngineMode) -> Unit,
    onUpdateOnlineModelId: (String) -> Unit,
    onTestAiConnection: () -> Unit,
    onImportLocalLlm: (Uri) -> Unit,
    onDownloadLlmFromUrl: (String) -> Unit,
    onCancelLlmDownload: () -> Unit,
    onVerifyOfflineLlm: () -> Unit,
    onDeleteOfflineLlm: () -> Unit,
    onToggleTts: (Boolean) -> Unit,
    onSpeechRateChange: (Float) -> Unit,
    onSelectTtsVoice: (String?) -> Unit,
    onToggleWakeWord: (Boolean) -> Unit,
    onDownloadWakeWordModel: () -> Unit,
    onCancelWakeWordDownload: () -> Unit,
    onDeleteWakeWordModel: () -> Unit,
    onOpenBatteryOptimizationSettings: () -> Unit,
    onToggleMemory: (Boolean) -> Unit,
    onOpenExactAlarmSettings: () -> Unit,
    onSelectTheme: (HudThemeMode) -> Unit,
    onToggleStartupAnimation: (Boolean) -> Unit,
    onSelectLanguage: (AssistantLanguage) -> Unit,
    onTestSpeech: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showModelUrlDialog by remember { mutableStateOf(false) }
    var showWakeWordConsentDialog by remember { mutableStateOf(false) }
    var onlineModelDraft by remember(settings.onlineModelId) { mutableStateOf(settings.onlineModelId) }

    val hasMicPermission = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.RECORD_AUDIO
    ) == PackageManager.PERMISSION_GRANTED

    val micLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) onToggleWakeWord(true)
    }

    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { }

    val llmPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onImportLocalLlm(uri)
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(androidx.compose.ui.graphics.Color.Transparent)
            .testTag("settings_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = "JARVIS SETTINGS",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.primary
            )
        }

        // 1. AI Engine Selection
        item {
            SectionCard("AI Engine Selection") {
                AiEngineMode.entries.forEach { mode ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = settings.aiEngineMode == mode,
                            onClick = { onSelectAiMode(mode) },
                            modifier = Modifier.testTag("radio_ai_${mode.name.lowercase()}")
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(mode.label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
                Text(
                    text = "Active status: ${routerStatus.statusDetail}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        // 2. Online API Configuration
        item {
            SectionCard("Online AI Configuration (Firebase AI Logic)") {
                Text(
                    text = "Online Gemini calls authenticate through Firebase App Check — no hardcoded or user-exposed API keys required.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = onlineModelDraft,
                    onValueChange = { onlineModelDraft = it },
                    label = { Text("Gemini Model ID") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { onlineModelDraft = "gemini-3.8-flash"; onUpdateOnlineModelId("gemini-3.8-flash") }) {
                        Text("3.8 Flash")
                    }
                    OutlinedButton(onClick = { onlineModelDraft = "gemini-3.5-flash-lite"; onUpdateOnlineModelId("gemini-3.5-flash-lite") }) {
                        Text("3.5 Lite")
                    }
                    Button(
                        onClick = { onUpdateOnlineModelId(onlineModelDraft) },
                        enabled = onlineModelDraft.isNotBlank()
                    ) {
                        Text("Apply")
                    }
                }

                Text(
                    text = "Online Health: ${routerStatus.onlineHealthState.label}",
                    style = MaterialTheme.typography.labelLarge,
                    color = when (routerStatus.onlineHealthState) {
                        OnlineHealthState.READY -> HudEmeraldOk
                        OnlineHealthState.CONFIGURED_UNTESTED,
                        OnlineHealthState.REQUEST_IN_PROGRESS -> MaterialTheme.colorScheme.primary
                        OnlineHealthState.NO_INTERNET -> HudAmberWarn
                        else -> HudCrimsonError
                    }
                )

                if (lastConnectionTest != null) {
                    Text(
                        text = "${lastConnectionTest.message} (${lastConnectionTest.latencyMs} ms)",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (lastConnectionTest.success) HudEmeraldOk else HudCrimsonError
                    )
                }

                FilledTonalButton(
                    onClick = onTestAiConnection,
                    enabled = !connectionTestInProgress,
                    modifier = Modifier.fillMaxWidth().testTag("btn_test_ai_connection")
                ) {
                    if (connectionTestInProgress) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("Testing Gemini Connection...")
                    } else {
                        Icon(Icons.Filled.NetworkCheck, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Test AI Connection")
                    }
                }
            }
        }

        // 3. Offline LLM Model Management
        item {
            SectionCard("Offline AI Model Management") {
                Text(
                    text = when {
                        settings.offlineLlmVerified -> "Verified local model: ${settings.offlineLlmModelName} ($offlineModelSize)"
                        settings.offlineLlmModelPath != null -> "Installed (unverified): ${settings.offlineLlmModelName} ($offlineModelSize)"
                        else -> "Offline AI is unavailable — no local MediaPipe (.task / .bin) LLM model is installed."
                    },
                    color = if (settings.offlineLlmVerified) HudEmeraldOk else HudAmberWarn,
                    style = MaterialTheme.typography.bodyMedium
                )

                ModelProgressBlock(llmDownloadState, onCancel = onCancelLlmDownload)

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { llmPickerLauncher.launch(arrayOf("*/*")) },
                        modifier = Modifier.weight(1f)
                    ) { Text("Import .task/.bin") }
                    OutlinedButton(
                        onClick = { showModelUrlDialog = true },
                        modifier = Modifier.weight(1f)
                    ) { Text("Download URL") }
                }

                if (settings.offlineLlmModelPath != null) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onVerifyOfflineLlm,
                            modifier = Modifier.weight(1f)
                        ) { Text("Verify Model") }
                        OutlinedButton(
                            onClick = onDeleteOfflineLlm,
                            modifier = Modifier.weight(1f)
                        ) { Text("Remove") }
                    }
                }
            }
        }

        // 4. Voice & Text-to-Speech
        item {
            var voiceExpanded by remember { mutableStateOf(false) }
            SectionCard("Voice Output (Text-to-Speech)") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Speak assistant responses", style = MaterialTheme.typography.bodyLarge)
                    Switch(
                        checked = settings.ttsEnabled,
                        onCheckedChange = onToggleTts,
                        modifier = Modifier.testTag("switch_tts_enabled")
                    )
                }

                Text("Speech Speed: ${(settings.ttsSpeechRate * 100).roundToInt()}%")
                Slider(
                    value = settings.ttsSpeechRate,
                    onValueChange = onSpeechRateChange,
                    valueRange = 0.5f..2.0f,
                    modifier = Modifier.testTag("slider_tts_speed")
                )

                if (ttsState.availableVoices.isNotEmpty()) {
                    ExposedDropdownMenuBox(
                        expanded = voiceExpanded,
                        onExpandedChange = { voiceExpanded = it }
                    ) {
                        OutlinedTextField(
                            value = settings.ttsVoiceName ?: "System Default Voice",
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("TTS Voice") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = voiceExpanded) },
                            modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth()
                        )
                        ExposedDropdownMenu(expanded = voiceExpanded, onDismissRequest = { voiceExpanded = false }) {
                            DropdownMenuItem(
                                text = { Text("System Default Voice") },
                                onClick = { onSelectTtsVoice(null); voiceExpanded = false }
                            )
                            ttsState.availableVoices.forEach { v ->
                                DropdownMenuItem(
                                    text = { Text("${v.name} (${v.localeTag})") },
                                    onClick = { onSelectTtsVoice(v.name); voiceExpanded = false }
                                )
                            }
                        }
                    }
                }

                FilledTonalButton(onClick = onTestSpeech, modifier = Modifier.testTag("btn_test_tts")) {
                    Text("Test Voice Output")
                }
            }
        }

        // 5. Wake-Word Engine ("Hey JARVIS")
        item {
            SectionCard("Wake-Word Service (\"Hey JARVIS\")") {
                val serviceLabel = when (wakeWordStatus) {
                    is WakeWordStatus.Listening -> "Running — Listening in Foreground Service"
                    is WakeWordStatus.LoadingModel -> "Loading Vosk Acoustic Model..."
                    is WakeWordStatus.Starting -> "Starting Foreground Service..."
                    is WakeWordStatus.Stopping -> "Stopping / Releasing Microphone..."
                    is WakeWordStatus.PausedForCommand -> "Paused for Voice Command / TTS (${audioSessionState.label})"
                    is WakeWordStatus.PermissionMissing -> "Permission Missing: ${wakeWordStatus.reason}"
                    is WakeWordStatus.ModelMissing -> "Model Missing: ${wakeWordStatus.reason}"
                    is WakeWordStatus.MicrophoneUnavailable -> "Microphone Unavailable: ${wakeWordStatus.reason}"
                    is WakeWordStatus.ServiceFailed -> "Service Failed: ${wakeWordStatus.message}"
                    is WakeWordStatus.Disabled -> "Disabled"
                }
                Text(
                    text = "Service status: $serviceLabel",
                    color = when (wakeWordStatus) {
                        is WakeWordStatus.Listening -> HudEmeraldOk
                        is WakeWordStatus.Starting,
                        is WakeWordStatus.LoadingModel,
                        is WakeWordStatus.PausedForCommand -> MaterialTheme.colorScheme.primary
                        is WakeWordStatus.Stopping,
                        is WakeWordStatus.PermissionMissing,
                        is WakeWordStatus.ModelMissing -> HudAmberWarn
                        is WakeWordStatus.MicrophoneUnavailable,
                        is WakeWordStatus.ServiceFailed -> HudCrimsonError
                        is WakeWordStatus.Disabled -> MaterialTheme.colorScheme.onSurface
                    },
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Audio session state: ${audioSessionState.label}",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = "Microphone permission: ${if (hasMicPermission) "Granted" else "Denied"}",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = "Battery optimization: ${if (isIgnoringBatteryOptimizations) "Unrestricted" else "Optimized (Android may suspend background wake-word)"}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (isIgnoringBatteryOptimizations) HudEmeraldOk else HudAmberWarn
                )
                Text(
                    text = if (isVoskInstalled) "Vosk Acoustic Model: Installed ($wakeWordModelSize)"
                    else "Vosk Acoustic Model: Not installed (${OfflineModelManager.VOSK_APPROX_SIZE_LABEL})",
                    style = MaterialTheme.typography.bodyMedium
                )

                ModelProgressBlock(wakeWordDownloadState, onCancel = onCancelWakeWordDownload)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Enable \"Hey JARVIS\" Wake-Word", style = MaterialTheme.typography.bodyLarge)
                    Switch(
                        checked = settings.wakeWordEnabled &&
                            (wakeWordStatus is WakeWordStatus.Listening ||
                                wakeWordStatus is WakeWordStatus.Starting ||
                                wakeWordStatus is WakeWordStatus.LoadingModel ||
                                wakeWordStatus is WakeWordStatus.Stopping ||
                                wakeWordStatus is WakeWordStatus.PausedForCommand),
                        enabled = isVoskInstalled,
                        onCheckedChange = { wantEnable ->
                            if (wantEnable && !hasMicPermission) {
                                micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            } else {
                                onToggleWakeWord(wantEnable)
                            }
                        },
                        modifier = Modifier.testTag("switch_wake_word")
                    )
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!isVoskInstalled) {
                        Button(
                            onClick = { showWakeWordConsentDialog = true },
                            modifier = Modifier.weight(1f)
                        ) { Text("Download Acoustic Model") }
                    } else {
                        OutlinedButton(
                            onClick = onDeleteWakeWordModel,
                            modifier = Modifier.weight(1f)
                        ) { Text("Delete Model") }
                    }
                    OutlinedButton(
                        onClick = onOpenBatteryOptimizationSettings,
                        modifier = Modifier.weight(1f)
                    ) { Text("Battery Settings") }
                }
            }
        }

        // 6. Memory & Notifications
        item {
            SectionCard("Memory & Notification Permissions") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Use approved local memory", style = MaterialTheme.typography.bodyLarge)
                    Switch(
                        checked = settings.memoryEnabled,
                        onCheckedChange = onToggleMemory,
                        modifier = Modifier.testTag("switch_settings_memory")
                    )
                }
                Text("Notifications: ${if (hasNotificationPermission) "Allowed" else "Denied"}")
                Text("Exact Alarms: ${if (canScheduleExactAlarms) "Allowed" else "Approximate only"}")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!hasNotificationPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        OutlinedButton(onClick = { notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }) {
                            Text("Grant Notifications")
                        }
                    }
                    if (!canScheduleExactAlarms && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        OutlinedButton(onClick = onOpenExactAlarmSettings) {
                            Text("Exact Alarms")
                        }
                    }
                }
            }
        }

        // 7. Interface, Language & Startup Animation
        item {
            var langExpanded by remember { mutableStateOf(false) }
            SectionCard("HUD Appearance, Animation & Language") {
                Text("HUD Theme Accent", style = MaterialTheme.typography.labelLarge)
                HudThemeMode.entries.forEach { mode ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(
                            selected = settings.hudThemeMode == mode,
                            onClick = { onSelectTheme(mode) },
                            modifier = Modifier.testTag("radio_theme_${mode.name.lowercase()}")
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(mode.displayName)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Energy Reactor Animation", style = MaterialTheme.typography.bodyLarge)
                    Switch(
                        checked = settings.startupAnimationEnabled,
                        onCheckedChange = onToggleStartupAnimation,
                        modifier = Modifier.testTag("switch_startup_animation")
                    )
                }

                ExposedDropdownMenuBox(
                    expanded = langExpanded,
                    onExpandedChange = { langExpanded = it }
                ) {
                    OutlinedTextField(
                        value = settings.language.displayName,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Assistant Language") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = langExpanded) },
                        modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth()
                    )
                    ExposedDropdownMenu(expanded = langExpanded, onDismissRequest = { langExpanded = false }) {
                        AssistantLanguage.entries.forEach { lang ->
                            DropdownMenuItem(
                                text = { Text(lang.displayName) },
                                onClick = { onSelectLanguage(lang); langExpanded = false }
                            )
                        }
                    }
                }
            }
        }

        // 8. About & Diagnostics
        item {
            SectionCard("About & Diagnostics") {
                Text("JARVIS v${BuildConfig.VERSION_NAME} (${BuildConfig.APPLICATION_ID})")
                Text("Android SDK ${Build.VERSION.SDK_INT} (Release ${Build.VERSION.RELEASE})")
                Text("TTS Ready: ${ttsState.isInitialized} • Network: ${routerStatus.isNetworkConnected}")
                ttsState.errorMessage?.let {
                    Text("TTS Error: $it", color = HudCrimsonError)
                }
                if (lastDiagnosticError != null) {
                    Text(
                        text = "Last Subsystem Event: [${lastDiagnosticError.category.name}] ${lastDiagnosticError.title}",
                        style = MaterialTheme.typography.bodySmall,
                        color = HudAmberWarn
                    )
                }
                Button(
                    onClick = onOpenDiagnostics,
                    modifier = Modifier.fillMaxWidth().testTag("btn_open_diagnostics")
                ) {
                    Icon(Icons.Filled.BugReport, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Open System Diagnostics")
                }
            }
        }
    }

    if (showModelUrlDialog) {
        var urlText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showModelUrlDialog = false },
            title = { Text("Download Compatible .task / .bin Model") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Enter a direct HTTPS URL to a MediaPipe-compatible Gemma .task or .bin model file.")
                    OutlinedTextField(
                        value = urlText,
                        onValueChange = { urlText = it },
                        label = { Text("HTTPS Model URL") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDownloadLlmFromUrl(urlText.trim())
                        showModelUrlDialog = false
                    },
                    enabled = urlText.startsWith("https://", ignoreCase = true)
                ) { Text("Download") }
            },
            dismissButton = { TextButton(onClick = { showModelUrlDialog = false }) { Text("Cancel") } }
        )
    }

    if (showWakeWordConsentDialog) {
        AlertDialog(
            onDismissRequest = { showWakeWordConsentDialog = false },
            title = { Text("Download Wake-Word Acoustic Model?") },
            text = {
                Text(
                    "JARVIS uses the open-source Vosk small English acoustic model (${OfflineModelManager.VOSK_APPROX_SIZE_LABEL}) for real on-device \"Hey JARVIS\" detection. No audio is uploaded. Download now?"
                )
            },
            confirmButton = {
                Button(onClick = {
                    showWakeWordConsentDialog = false
                    onDownloadWakeWordModel()
                }) { Text("Download") }
            },
            dismissButton = { TextButton(onClick = { showWakeWordConsentDialog = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun SectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Card(colors = CardDefaults.cardColors(containerColor = HudPanelSurface)) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            content()
        }
    }
}

@Composable
private fun ModelProgressBlock(
    state: ModelDownloadState,
    onCancel: () -> Unit
) {
    when (state) {
        is ModelDownloadState.Idle -> Unit
        is ModelDownloadState.Downloading -> {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (state.totalBytes > 0) {
                            "Downloading ${state.label}: ${(state.bytesDownloaded / (1024f * 1024f)).roundToInt()} / ${(state.totalBytes / (1024f * 1024f)).roundToInt()} MB"
                        } else {
                            "Copying ${state.label}: ${(state.bytesDownloaded / (1024f * 1024f)).roundToInt()} MB"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onCancel) {
                        Text("Cancel")
                    }
                }
                if (state.progress != null) {
                    LinearProgressIndicator(progress = { state.progress }, modifier = Modifier.fillMaxWidth())
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        }
        is ModelDownloadState.Extracting -> {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(state.label, style = MaterialTheme.typography.labelMedium)
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }
        is ModelDownloadState.Completed -> {
            Text(state.message, color = HudEmeraldOk, style = MaterialTheme.typography.bodyMedium)
        }
        is ModelDownloadState.Error -> {
            Text(state.message, color = HudCrimsonError, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
