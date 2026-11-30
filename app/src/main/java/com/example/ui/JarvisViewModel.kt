package com.example.ui

import android.net.Uri
import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.JarvisContainer
import com.example.ai.AiEngineRouter
import com.example.ai.AiRouterStatus
import com.example.ai.AiStreamEvent
import com.example.ai.ConnectionTestResult
import com.example.ai.ModelDownloadState
import com.example.ai.OfflineMediaPipeEngine
import com.example.ai.OfflineModelManager
import com.example.ai.OnlineGeminiEngine
import com.example.ai.OnlineHealthState
import com.example.controls.BatteryTelemetry
import com.example.controls.ControlActionResult
import com.example.controls.DeviceTelemetry
import com.example.controls.InstalledAppInfo
import com.example.controls.PhoneControlManager
import com.example.core.design.HudThemeMode
import com.example.core.diagnostics.DiagnosticCategory
import com.example.core.diagnostics.DiagnosticEvent
import com.example.core.diagnostics.DiagnosticsTracker
import com.example.data.local.AiEngineMode
import com.example.data.local.AssistantLanguage
import com.example.data.local.ChatMessageEntity
import com.example.data.local.JarvisRepository
import com.example.data.local.JarvisSettings
import com.example.data.local.MemoryItemEntity
import com.example.data.local.ReminderEntity
import com.example.data.local.RoutineEntity
import com.example.data.local.RoutineStep
import com.example.data.local.SettingsRepository
import com.example.reminders.ReminderScheduler
import com.example.reminders.RoutineExecutor
import com.example.voice.AudioOwner
import com.example.voice.AudioRecordState
import com.example.voice.AudioSessionCoordinator
import com.example.voice.AudioSessionState
import com.example.voice.SpeechInputController
import com.example.voice.SpeechInputState
import com.example.voice.SpeechOutputController
import com.example.voice.TtsState
import com.example.voice.WakeWordEventBus
import com.example.voice.WakeWordManager
import com.example.voice.WakeWordStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

sealed interface ChatStreamingState {
    data object Idle : ChatStreamingState
    data class Sending(val engineLabel: String) : ChatStreamingState
    data class Connecting(val engineLabel: String) : ChatStreamingState
    data class Generating(val engineLabel: String) : ChatStreamingState
    data class Streaming(val partialText: String, val engineLabel: String) : ChatStreamingState
    data class Error(val message: String, val lastPrompt: String? = null) : ChatStreamingState

    val isBusy: Boolean
        get() = this is Sending || this is Connecting || this is Generating || this is Streaming
}

class JarvisViewModel(
    private val settingsRepository: SettingsRepository,
    private val latestSettingsRef: AtomicReference<JarvisSettings>,
    private val repository: JarvisRepository,
    private val aiEngineRouter: AiEngineRouter,
    private val onlineGeminiEngine: OnlineGeminiEngine,
    private val offlineModelManager: OfflineModelManager,
    private val offlineEngine: OfflineMediaPipeEngine,
    private val phoneControlManager: PhoneControlManager,
    private val reminderScheduler: ReminderScheduler,
    private val routineExecutor: RoutineExecutor,
    private val speechInput: SpeechInputController,
    private val speechOutput: SpeechOutputController,
    private val wakeWordManager: WakeWordManager,
    private val diagnostics: DiagnosticsTracker
) : ViewModel() {

    private data class TransientChatEntry(
        val entity: ChatMessageEntity,
        val persistedId: Long? = null
    )

    private val nextTransientId = AtomicLong(1L)
    private val _transientMessages = MutableStateFlow<List<TransientChatEntry>>(emptyList())

    val settings: StateFlow<JarvisSettings> = settingsRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, JarvisSettings())

    val chatMessages: StateFlow<List<ChatMessageEntity>> = combine(
        repository.chatMessages
            .catch { err ->
                diagnostics.recordError(
                    DiagnosticCategory.CRASH,
                    "Chat Database Read Failed",
                    err.localizedMessage ?: "Failed to read stored chat history.",
                    err
                )
                emit(emptyList())
            }
            .onStart { emit(emptyList()) },
        _transientMessages
    ) { persisted, transients ->
        val persistedIds = persisted.mapTo(HashSet()) { it.id }
        val pendingTransients = transients
            .filter { entry -> entry.persistedId == null || entry.persistedId !in persistedIds }
            .map { it.entity }
        persisted + pendingTransients
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val memories: StateFlow<List<MemoryItemEntity>> = repository.memories
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val reminders: StateFlow<List<ReminderEntity>> = repository.reminders
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val routines: StateFlow<List<RoutineEntity>> = repository.routines
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val speechInputState: StateFlow<SpeechInputState> = speechInput.state
    val ttsState: StateFlow<TtsState> = speechOutput.state
    val wakeWordStatus: StateFlow<WakeWordStatus> = WakeWordEventBus.status
    val audioRecordState: StateFlow<AudioRecordState> = WakeWordEventBus.audioRecordState
    val llmDownloadState: StateFlow<ModelDownloadState> = offlineModelManager.llmDownloadState
    val wakeWordDownloadState: StateFlow<ModelDownloadState> = offlineModelManager.wakeWordDownloadState
    val onlineHealthState: StateFlow<OnlineHealthState> = onlineGeminiEngine.healthState
    val lastConnectionTest: StateFlow<ConnectionTestResult?> = onlineGeminiEngine.lastTestResult
    val diagnosticEvents: StateFlow<List<DiagnosticEvent>> = diagnostics.events
    val lastDiagnosticError: StateFlow<DiagnosticEvent?> = diagnostics.lastError

    private val audioSessionCoordinator = AudioSessionCoordinator(
        scope = viewModelScope,
        wakeWordManager = wakeWordManager,
        speechInput = speechInput,
        speechOutput = speechOutput,
        settingsProvider = { settings.value },
        onWakeWordPersistenceSync = { enabled ->
            viewModelScope.launch { settingsRepository.setWakeWordEnabled(enabled) }
        },
        diagnostics = diagnostics
    )
    val audioSessionState: StateFlow<AudioSessionState> = audioSessionCoordinator.sessionState

    private val _routerStatus = MutableStateFlow(aiEngineRouter.getStatus())
    val routerStatus: StateFlow<AiRouterStatus> = _routerStatus.asStateFlow()

    private val _streamingState = MutableStateFlow<ChatStreamingState>(ChatStreamingState.Idle)
    val streamingState: StateFlow<ChatStreamingState> = _streamingState.asStateFlow()

    private val _connectionTestInProgress = MutableStateFlow(false)
    val connectionTestInProgress: StateFlow<Boolean> = _connectionTestInProgress.asStateFlow()

    private val _battery = MutableStateFlow(phoneControlManager.getBatteryTelemetry())
    val battery: StateFlow<BatteryTelemetry> = _battery.asStateFlow()

    private val _device = MutableStateFlow(phoneControlManager.getDeviceTelemetry())
    val device: StateFlow<DeviceTelemetry> = _device.asStateFlow()

    private val _mediaVolume = MutableStateFlow(phoneControlManager.getMediaVolumePercent())
    val mediaVolume: StateFlow<Int> = _mediaVolume.asStateFlow()

    private val _brightnessPercent = MutableStateFlow(phoneControlManager.getScreenBrightnessPercent())
    val brightnessPercent: StateFlow<Int> = _brightnessPercent.asStateFlow()

    private val _installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppInfo>> = _installedApps.asStateFlow()

    private val _actionBanner = MutableStateFlow<String?>(null)
    val actionBanner: StateFlow<String?> = _actionBanner.asStateFlow()

    private var activeChatJob: Job? = null
    private val conversationEpoch = AtomicLong(0L)

    init {
        viewModelScope.launch {
            settings.collect { updated ->
                latestSettingsRef.set(updated)
                _routerStatus.value = aiEngineRouter.getStatus()
                wakeWordManager.refreshStaticAvailability(updated.wakeWordEnabled, updated.wakeWordModelPath)
            }
        }
        viewModelScope.launch {
            onlineGeminiEngine.healthState.collect {
                _routerStatus.value = aiEngineRouter.getStatus()
            }
        }
        viewModelScope.launch {
            audioSessionCoordinator.capturedCommands.collect { spoken ->
                sendMessage(spoken, spokenOrigin = true)
            }
        }
        viewModelScope.launch {
            audioSessionCoordinator.statusMessages.collect { msg ->
                _actionBanner.value = msg
            }
        }
        refreshTelemetry()
        loadInstalledApps()
    }

    fun setAppForeground(inForeground: Boolean) {
        audioSessionCoordinator.setAppForeground(inForeground)
    }

    fun refreshTelemetry() {
        _battery.value = phoneControlManager.getBatteryTelemetry()
        _device.value = phoneControlManager.getDeviceTelemetry()
        _mediaVolume.value = phoneControlManager.getMediaVolumePercent()
        _brightnessPercent.value = phoneControlManager.getScreenBrightnessPercent()
        _routerStatus.value = aiEngineRouter.getStatus()
    }

    fun loadInstalledApps() {
        viewModelScope.launch(Dispatchers.IO) {
            _installedApps.value = phoneControlManager.getInstalledLaunchableApps()
        }
    }

    fun clearActionBanner() {
        _actionBanner.value = null
    }

    fun retryLastMessage() {
        val lastPrompt = (_streamingState.value as? ChatStreamingState.Error)?.lastPrompt ?: return
        _streamingState.value = ChatStreamingState.Idle
        sendMessage(lastPrompt)
    }

    fun sendMessage(rawText: String, spokenOrigin: Boolean = false) {
        val text = rawText.trim()
        if (text.isEmpty() || _streamingState.value.isBusy) return

        val requestEpoch = conversationEpoch.get()
        val initialEngine = _routerStatus.value.activeEngineLabel
        val historySnapshot = chatMessages.value

        // Show user message immediately in UI and keep a fallback copy if local DB insert fails
        val userTransientId = -nextTransientId.getAndIncrement()
        val userTransientEntity = ChatMessageEntity(
            id = userTransientId,
            role = "user",
            content = text,
            timestamp = System.currentTimeMillis()
        )
        _transientMessages.update { it + TransientChatEntry(userTransientEntity) }
        _streamingState.value = ChatStreamingState.Sending(initialEngine)

        activeChatJob = viewModelScope.launch {
            try {
                val currentSettings = settings.value

                // Persist user message without ever letting Room failure crash or freeze chat
                val userPersistResult = withContext(Dispatchers.IO) {
                    runCatching {
                        if (requestEpoch == conversationEpoch.get()) {
                            repository.saveChatMessage(role = "user", content = text)
                        } else {
                            null
                        }
                    }
                }
                userPersistResult.onSuccess { savedId ->
                    if (savedId != null) {
                        _transientMessages.update { list ->
                            list.map {
                                if (it.entity.id == userTransientId) it.copy(persistedId = savedId) else it
                            }
                        }
                    }
                }.onFailure { err ->
                    diagnostics.recordError(
                        DiagnosticCategory.CRASH,
                        "Chat Database Write Failed",
                        "Could not persist user message locally; keeping in active session.",
                        err
                    )
                    _actionBanner.value = "Local storage error: message shown in session only."
                }
                if (requestEpoch != conversationEpoch.get()) return@launch

                // Attempt local phone action safely; if it throws, log and continue to AI generation
                val localAction = withContext(Dispatchers.IO) {
                    runCatching { phoneControlManager.tryExecuteLocalCommand(text) }
                        .getOrElse { err ->
                            diagnostics.recordError(
                                DiagnosticCategory.AI_ENGINE,
                                "Local Command Error",
                                err.localizedMessage ?: "Failed executing local command.",
                                err
                            )
                            null
                        }
                }
                if (localAction != null) {
                    if (requestEpoch != conversationEpoch.get()) return@launch
                    refreshTelemetry()
                    persistAssistantMessageSafely(
                        requestEpoch = requestEpoch,
                        content = localAction.message,
                        engineLabel = "Phone Control (Local)",
                        isError = !localAction.success
                    )
                    _streamingState.value = ChatStreamingState.Idle
                    speakOrReleaseAudioTurn(localAction.message, currentSettings, spokenOrigin)
                    return@launch
                }

                val approvedMemories = withContext(Dispatchers.IO) {
                    runCatching {
                        if (currentSettings.memoryEnabled) repository.getMemorySnapshot() else emptyList()
                    }.getOrElse { err ->
                        diagnostics.recordError(
                            DiagnosticCategory.CRASH,
                            "Memory Read Failed",
                            "Continuing without stored memories due to database error.",
                            err
                        )
                        emptyList()
                    }
                }
                if (requestEpoch != conversationEpoch.get()) return@launch

                val systemPrompt = buildSystemPrompt(currentSettings, approvedMemories)
                _streamingState.value = ChatStreamingState.Connecting(initialEngine)

                aiEngineRouter.streamChat(text, historySnapshot, systemPrompt).collect { event ->
                    if (requestEpoch != conversationEpoch.get()) return@collect
                    when (event) {
                        is AiStreamEvent.Connecting -> {
                            _streamingState.value = ChatStreamingState.Generating(event.engineLabel)
                        }
                        is AiStreamEvent.Chunk -> {
                            _streamingState.value = ChatStreamingState.Streaming(
                                partialText = event.accumulatedText,
                                engineLabel = event.engineLabel
                            )
                        }
                        is AiStreamEvent.Completed -> {
                            _streamingState.value = ChatStreamingState.Idle
                            val fullText = if (event.switchNotice != null) {
                                "[${event.switchNotice}]\n\n${event.finalText}"
                            } else {
                                event.finalText
                            }
                            persistAssistantMessageSafely(
                                requestEpoch = requestEpoch,
                                content = fullText,
                                engineLabel = event.engineLabel,
                                isError = false
                            )
                            speakOrReleaseAudioTurn(event.finalText, currentSettings, spokenOrigin)
                            refreshTelemetry()
                        }
                        is AiStreamEvent.Failed -> {
                            _streamingState.value = ChatStreamingState.Error(event.errorMessage, lastPrompt = text)
                            persistAssistantMessageSafely(
                                requestEpoch = requestEpoch,
                                content = event.errorMessage,
                                engineLabel = event.engineLabel,
                                isError = true
                            )
                            audioSessionCoordinator.notifyCommandTurnCompletedWithoutTts()
                            refreshTelemetry()
                        }
                    }
                }
            } catch (e: CancellationException) {
                val partial = (_streamingState.value as? ChatStreamingState.Streaming)?.partialText.orEmpty()
                if (requestEpoch == conversationEpoch.get()) {
                    _streamingState.value = ChatStreamingState.Idle
                    if (partial.isNotBlank()) {
                        persistAssistantMessageSafely(
                            requestEpoch = requestEpoch,
                            content = "$partial\n\n[Generation stopped by user]",
                            engineLabel = _routerStatus.value.activeEngineLabel,
                            isError = false
                        )
                    }
                }
                audioSessionCoordinator.notifyCommandTurnCompletedWithoutTts()
                throw e
            } catch (t: Throwable) {
                val errMsg = t.localizedMessage ?: "Unexpected chat error."
                diagnostics.recordError(DiagnosticCategory.AI_ENGINE, "Chat Send Failed", errMsg, t)
                if (requestEpoch == conversationEpoch.get()) {
                    _streamingState.value = ChatStreamingState.Error(errMsg, lastPrompt = text)
                    persistAssistantMessageSafely(
                        requestEpoch = requestEpoch,
                        content = errMsg,
                        engineLabel = _routerStatus.value.activeEngineLabel,
                        isError = true
                    )
                }
                audioSessionCoordinator.notifyCommandTurnCompletedWithoutTts()
                refreshTelemetry()
            } finally {
                if (requestEpoch == conversationEpoch.get() && _streamingState.value.isBusy) {
                    _streamingState.value = ChatStreamingState.Idle
                }
            }
        }
    }

    private suspend fun persistAssistantMessageSafely(
        requestEpoch: Long,
        content: String,
        engineLabel: String,
        isError: Boolean
    ) {
        if (requestEpoch != conversationEpoch.get()) return
        val transientId = -nextTransientId.getAndIncrement()
        val transientEntity = ChatMessageEntity(
            id = transientId,
            role = "assistant",
            content = content,
            engineLabel = engineLabel,
            isError = isError,
            timestamp = System.currentTimeMillis()
        )
        val persistResult = withContext(Dispatchers.IO) {
            runCatching {
                if (requestEpoch == conversationEpoch.get()) {
                    repository.saveChatMessage(
                        role = "assistant",
                        content = content,
                        engineLabel = engineLabel,
                        isError = isError
                    )
                } else {
                    null
                }
            }
        }
        persistResult.onFailure { err ->
            diagnostics.recordError(
                DiagnosticCategory.CRASH,
                "Chat Database Write Failed",
                "Could not persist assistant response locally; displaying in active session.",
                err
            )
            if (requestEpoch == conversationEpoch.get()) {
                _transientMessages.update { it + TransientChatEntry(transientEntity) }
            }
        }
    }

    private fun speakOrReleaseAudioTurn(text: String, s: JarvisSettings, spokenOrigin: Boolean) {
        val shouldSpeak = s.ttsEnabled || spokenOrigin
        val ttsCanSpeak = ttsState.value.isInitialized || ttsState.value.isInitializing
        if (shouldSpeak && ttsCanSpeak) {
            audioSessionCoordinator.speakResponse(text, s.ttsSpeechRate, s.language.tag, s.ttsVoiceName)
        } else {
            audioSessionCoordinator.notifyCommandTurnCompletedWithoutTts()
        }
    }

    fun stopGeneration() {
        activeChatJob?.cancel()
        activeChatJob = null
        _streamingState.value = ChatStreamingState.Idle
    }

    fun clearChatHistory() {
        conversationEpoch.incrementAndGet()
        stopGeneration()
        _transientMessages.value = emptyList()
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { repository.clearChatHistory() }
                .onFailure { err ->
                    diagnostics.recordError(
                        DiagnosticCategory.CRASH,
                        "Clear Chat Failed",
                        err.localizedMessage ?: "Failed to clear chat history.",
                        err
                    )
                }
        }
    }

    fun startVoiceInput(useOfflineVosk: Boolean = false) {
        audioSessionCoordinator.startManualVoiceCommand(useOfflineVosk)
    }

    fun stopVoiceInput() = speechInput.stopListening()
    fun cancelVoiceInput() = speechInput.cancel()

    fun speakText(text: String) {
        val s = settings.value
        audioSessionCoordinator.speakResponse(text, s.ttsSpeechRate, s.language.tag, s.ttsVoiceName)
    }

    fun stopSpeaking() = speechOutput.stop()

    fun testAiConnection() {
        if (_connectionTestInProgress.value) return
        viewModelScope.launch {
            _connectionTestInProgress.value = true
            try {
                val res = onlineGeminiEngine.testConnection()
                _routerStatus.value = aiEngineRouter.getStatus()
                _actionBanner.value = res.message
            } finally {
                _connectionTestInProgress.value = false
            }
        }
    }

    // Phone Controls
    fun updateMediaVolume(percent: Int) {
        val res = phoneControlManager.setMediaVolumePercent(percent)
        _mediaVolume.value = phoneControlManager.getMediaVolumePercent()
        _actionBanner.value = res.message
    }

    fun updateBrightness(percent: Int): ControlActionResult {
        val res = phoneControlManager.setScreenBrightnessPercent(percent)
        _brightnessPercent.value = phoneControlManager.getScreenBrightnessPercent()
        _actionBanner.value = res.message
        return res
    }

    fun openWriteSettingsPermission() { _actionBanner.value = phoneControlManager.openWriteSettingsPermissionScreen().message }
    fun openWifiSettings() { _actionBanner.value = phoneControlManager.openWifiSettings().message }
    fun openBluetoothSettings() { _actionBanner.value = phoneControlManager.openBluetoothSettings().message }
    fun openDisplaySettings() { _actionBanner.value = phoneControlManager.openDisplaySettings().message }
    fun openSystemCamera() { _actionBanner.value = phoneControlManager.openSystemCamera().message }
    fun launchInstalledApp(packageOrName: String) { _actionBanner.value = phoneControlManager.launchApp(packageOrName).message }

    // Memory CRUD
    fun saveMemory(id: Long = 0, label: String, value: String, category: String) {
        if (label.isBlank() || value.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            repository.saveMemory(
                MemoryItemEntity(
                    id = id,
                    label = label.trim(),
                    value = value.trim(),
                    category = category.trim().ifBlank { "Personal" }
                )
            )
            _actionBanner.value = "Saved memory item \"${label.trim()}\"."
        }
    }

    fun deleteMemory(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteMemory(id)
            _actionBanner.value = "Deleted memory item."
        }
    }

    fun clearAllMemories() {
        viewModelScope.launch(Dispatchers.IO) {
            repository.clearAllMemories()
            _actionBanner.value = "Cleared all stored memories."
        }
    }

    // Reminders CRUD + Scheduling
    fun createOrUpdateReminder(id: Long = 0, title: String, notes: String, triggerAtMillis: Long): Boolean {
        if (title.isBlank()) return false
        if (triggerAtMillis <= System.currentTimeMillis()) {
            val msg = "Reminder time must be in the future."
            diagnostics.recordError(DiagnosticCategory.REMINDER, "Invalid Reminder Time", msg)
            _actionBanner.value = msg
            return false
        }
        viewModelScope.launch {
            val savedId = withContext(Dispatchers.IO) {
                repository.saveReminder(
                    ReminderEntity(
                        id = id,
                        title = title.trim(),
                        notes = notes.trim(),
                        triggerAtMillis = triggerAtMillis,
                        exactScheduled = reminderScheduler.canScheduleExactAlarms(),
                        isCompleted = false
                    )
                )
            }
            val entity = withContext(Dispatchers.IO) { repository.getReminderById(savedId) }
            if (entity != null) {
                val res = reminderScheduler.scheduleReminder(entity)
                withContext(Dispatchers.IO) {
                    repository.updateReminder(entity.copy(exactScheduled = res.exactAlarmUsed))
                }
                _actionBanner.value = res.statusMessage
            }
        }
        return true
    }

    fun deleteReminder(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            reminderScheduler.cancelReminder(id)
            repository.deleteReminder(id)
            _actionBanner.value = "Reminder deleted."
        }
    }

    fun testReminderNotification() {
        val posted = reminderScheduler.postReminderNotification(
            9999L,
            "JARVIS Diagnostic Test",
            "Reminder notifications are operational."
        )
        _actionBanner.value = if (posted) {
            "Test reminder notification sent."
        } else {
            "Notification blocked — grant POST_NOTIFICATIONS permission in Settings."
        }
    }

    fun openExactAlarmSettings() = reminderScheduler.openExactAlarmSettings()
    fun canScheduleExactAlarms(): Boolean = reminderScheduler.canScheduleExactAlarms()
    fun hasNotificationPermission(): Boolean = reminderScheduler.hasNotificationPermission()

    // Routines CRUD + Execution
    fun saveRoutine(id: Long = 0, name: String, description: String, steps: List<RoutineStep>) {
        if (name.isBlank() || steps.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            repository.saveRoutine(id = id, name = name.trim(), description = description.trim(), steps = steps)
            _actionBanner.value = "Saved routine \"${name.trim()}\"."
        }
    }

    fun runRoutine(routine: RoutineEntity) {
        viewModelScope.launch {
            val steps = repository.decodeRoutineSteps(routine.stepsJson)
            val report = withContext(Dispatchers.Main) {
                routineExecutor.executeSteps(steps) { msg, rate, lang, voice ->
                    audioSessionCoordinator.speakResponse(msg, rate, lang, voice)
                }
            }
            withContext(Dispatchers.IO) {
                repository.saveRoutine(
                    id = routine.id,
                    name = routine.name,
                    description = routine.description,
                    steps = steps,
                    lastRunSummary = report.summary,
                    lastRunAt = System.currentTimeMillis()
                )
            }
            _actionBanner.value = if (report.allSucceeded) {
                "Routine \"${routine.name}\" completed."
            } else {
                "Routine \"${routine.name}\" finished with warnings."
            }
        }
    }

    fun deleteRoutine(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteRoutine(id)
            _actionBanner.value = "Routine deleted."
        }
    }

    fun decodeSteps(stepsJson: String): List<RoutineStep> = repository.decodeRoutineSteps(stepsJson)

    // Settings
    fun setAiEngineMode(mode: AiEngineMode) { viewModelScope.launch { settingsRepository.setAiEngineMode(mode) } }
    fun setOnlineModelId(id: String) { viewModelScope.launch { settingsRepository.setOnlineModelId(id.trim()) } }
    fun setTtsEnabled(enabled: Boolean) { viewModelScope.launch { settingsRepository.setTtsEnabled(enabled) } }
    fun setTtsSpeechRate(rate: Float) { viewModelScope.launch { settingsRepository.setTtsSpeechRate(rate) } }
    fun setTtsVoice(name: String?) { viewModelScope.launch { settingsRepository.setTtsVoiceName(name) } }
    fun setMemoryEnabled(enabled: Boolean) { viewModelScope.launch { settingsRepository.setMemoryEnabled(enabled) } }
    fun setStartupAnimationEnabled(enabled: Boolean) { viewModelScope.launch { settingsRepository.setStartupAnimationEnabled(enabled) } }
    fun setHudThemeMode(mode: HudThemeMode) { viewModelScope.launch { settingsRepository.setHudThemeMode(mode) } }
    fun setLanguage(lang: AssistantLanguage) { viewModelScope.launch { settingsRepository.setLanguage(lang) } }

    // Offline LLM + Wake Word model management
    fun importLocalLlmModel(uri: Uri) {
        viewModelScope.launch {
            val res = offlineModelManager.importLocalLlmModel(uri)
            _actionBanner.value = res.fold(
                onSuccess = { "Local model imported. Tap Verify Model to test it." },
                onFailure = { it.localizedMessage ?: "Model import failed." }
            )
        }
    }

    fun downloadLlmModelFromUrl(url: String) {
        viewModelScope.launch {
            val res = offlineModelManager.downloadLlmModelFromUrl(url)
            _actionBanner.value = res.fold(
                onSuccess = { "Model downloaded. Tap Verify Model to test it." },
                onFailure = { it.localizedMessage ?: "Model download failed." }
            )
        }
    }

    fun cancelLlmDownload() = offlineModelManager.cancelLlmDownload()
    fun cancelWakeWordDownload() = offlineModelManager.cancelWakeWordDownload()

    fun verifyOfflineLlmModel() {
        viewModelScope.launch {
            val res = offlineEngine.verifyInstalledModel()
            _actionBanner.value = res.fold(
                onSuccess = { it },
                onFailure = { it.localizedMessage ?: "Verification failed." }
            )
            _routerStatus.value = aiEngineRouter.getStatus()
        }
    }

    fun deleteOfflineLlmModel() {
        viewModelScope.launch {
            offlineEngine.close()
            offlineModelManager.deleteOfflineLlmModel(settings.value.offlineLlmModelPath)
            _routerStatus.value = aiEngineRouter.getStatus()
            _actionBanner.value = "Offline LLM model removed."
        }
    }

    fun downloadWakeWordModel() {
        viewModelScope.launch {
            val res = offlineModelManager.downloadAndInstallVoskWakeWordModel()
            res.onSuccess { path ->
                wakeWordManager.refreshStaticAvailability(settings.value.wakeWordEnabled, path)
                _actionBanner.value = "Wake-word acoustic model installed."
            }.onFailure { err ->
                _actionBanner.value = err.localizedMessage ?: "Wake-word download failed."
            }
        }
    }

    fun deleteWakeWordModel() {
        viewModelScope.launch {
            audioSessionCoordinator.setWakeWordEnabled(false)
            offlineModelManager.deleteVoskModel(settings.value.wakeWordModelPath)
            _actionBanner.value = "Wake-word model deleted."
        }
    }

    fun setWakeWordEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setWakeWordEnabled(enabled)
            val res = audioSessionCoordinator.setWakeWordEnabled(enabled)
            if (res.isFailure) {
                _actionBanner.value = res.exceptionOrNull()?.localizedMessage ?: "Cannot start wake-word service."
            }
        }
    }

    fun currentAudioOwner(): AudioOwner = audioSessionCoordinator.getCurrentAudioOwner()
    fun isFirebaseConfigured(): Boolean = onlineGeminiEngine.isFirebaseConfigured()
    fun hasRecordAudioPermission(): Boolean = speechInput.hasRecordAudioPermission()
    fun isSpeechRecognitionAvailable(): Boolean = speechInput.isRecognitionAvailable()
    fun isIgnoringBatteryOptimizations(): Boolean = wakeWordManager.isIgnoringBatteryOptimizations()
    fun openBatteryOptimizationSettings() = wakeWordManager.openBatteryOptimizationSettings()
    fun isVoskModelInstalled(): Boolean = offlineModelManager.isValidVoskModelDir(settings.value.wakeWordModelPath)
    fun getModelSizeLabel(path: String?): String = offlineModelManager.getFileSizeFormatted(path)
    fun clearDiagnostics() = diagnostics.clearDiagnostics()

    fun buildDiagnosticsReport(): String = diagnostics.buildTextReport(
        appVersion = "${BuildConfig.VERSION_NAME} (${BuildConfig.APPLICATION_ID})",
        androidRelease = Build.VERSION.RELEASE ?: "Unknown",
        sdkInt = Build.VERSION.SDK_INT,
        aiHealth = _routerStatus.value.statusDetail,
        onlineModelId = settings.value.onlineModelId,
        firebaseConfigured = onlineGeminiEngine.isFirebaseConfigured(),
        micPermission = speechInput.hasRecordAudioPermission(),
        speechServiceAvailable = speechInput.isRecognitionAvailable(),
        audioSessionState = audioSessionState.value.label,
        currentAudioOwner = currentAudioOwner().label,
        audioRecordState = audioRecordState.value.label,
        speechRecognizerState = when (val st = speechInputState.value) {
            is SpeechInputState.Idle -> "Idle"
            is SpeechInputState.Listening -> if (st.isOfflineVosk) "Listening (Offline Vosk)" else "Listening"
            is SpeechInputState.Processing -> "Processing"
            is SpeechInputState.Success -> "Success"
            is SpeechInputState.Error -> "Error: ${st.message}"
        },
        wakeWordStatus = wakeWordStatus.value.label,
        backgroundServiceState = "${wakeWordStatus.value.label} (Battery=${if (isIgnoringBatteryOptimizations()) "Unrestricted" else "Restricted"})",
        ttsStatus = when {
            ttsState.value.errorMessage != null -> "Error: ${ttsState.value.errorMessage}"
            ttsState.value.isInitialized -> "Ready (${ttsState.value.availableVoices.size} voices)"
            ttsState.value.isInitializing -> "Initializing"
            else -> "Not initialized"
        },
        offlineModelStatus = when {
            settings.value.offlineLlmVerified -> "Verified: ${settings.value.offlineLlmModelName}"
            settings.value.offlineLlmModelPath != null -> "Unverified: ${settings.value.offlineLlmModelName}"
            else -> "None installed"
        },
        notificationPermission = hasNotificationPermission(),
        exactAlarmsAllowed = canScheduleExactAlarms()
    )

    private fun buildSystemPrompt(s: JarvisSettings, memories: List<MemoryItemEntity>): String = buildString {
        append("You are JARVIS, a concise, accurate, helpful personal Android AI assistant. ")
        append("Respond in language tag ${s.language.tag}. ")
        append("Never fabricate device actions, system states, or unseen facts. ")
        append("Current date/time: ${phoneControlManager.getCurrentDateTimeText()}. ")
        if (memories.isNotEmpty()) {
            append("\nUser-approved local memory facts:\n")
            memories.forEach { m -> append("- [${m.category}] ${m.label}: ${m.value}\n") }
        }
    }

    class Factory(private val container: JarvisContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return JarvisViewModel(
                settingsRepository = container.settingsRepository,
                latestSettingsRef = container.latestSettings,
                repository = container.repository,
                aiEngineRouter = container.aiEngineRouter,
                onlineGeminiEngine = container.onlineGeminiEngine,
                offlineModelManager = container.offlineModelManager,
                offlineEngine = container.offlineMediaPipeEngine,
                phoneControlManager = container.phoneControlManager,
                reminderScheduler = container.reminderScheduler,
                routineExecutor = container.routineExecutor,
                speechInput = container.speechInputController,
                speechOutput = container.speechOutputController,
                wakeWordManager = container.wakeWordManager,
                diagnostics = container.diagnostics
            ) as T
        }
    }

    override fun onCleared() {
        runCatching { speechInput.cancel() }
        runCatching { speechOutput.stop() }
        super.onCleared()
    }
}
