package com.example.voice

import com.example.core.diagnostics.DiagnosticCategory
import com.example.core.diagnostics.DiagnosticsTracker
import com.example.data.local.JarvisSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class AudioSessionState(val label: String) {
    DISABLED("Disabled"),
    WAKE_WORD_STARTING("Starting Wake Word"),
    WAKE_WORD_LOADING_MODEL("Loading Wake-Word Model"),
    WAKE_WORD_LISTENING("Listening for \"Hey JARVIS\""),
    WAKE_WORD_STOPPING("Stopping Wake Word"),
    MICROPHONE_RELEASED("Microphone Released"),
    COMMAND_LISTENING("Listening for Command"),
    COMMAND_PROCESSING("Processing Command"),
    TTS_SPEAKING("Speaking Response"),
    TTS_FINISHED("Speech Finished"),
    WAKE_WORD_RESTARTING("Restarting Wake Word")
}

enum class AudioOwner(val label: String) {
    NONE("None (Idle)"),
    WAKE_WORD_AUDIO_RECORD("Wake-Word (AudioRecord)"),
    SPEECH_RECOGNIZER("Manual Voice (SpeechRecognizer)"),
    OFFLINE_VOSK_INPUT("Offline Voice (Vosk AudioRecord)"),
    TTS_SPEAKER("Text-to-Speech (Speaker)")
}

/**
 * Single coordinator enforcing exclusive microphone & speaker ownership across:
 * Wake-word AudioRecord <-> SpeechRecognizer / Offline Vosk <-> TextToSpeech.
 */
class AudioSessionCoordinator(
    private val scope: CoroutineScope,
    private val wakeWordManager: WakeWordManager,
    private val speechInput: SpeechInputController,
    private val speechOutput: SpeechOutputController,
    private val settingsProvider: () -> JarvisSettings,
    private val onWakeWordPersistenceSync: (Boolean) -> Unit,
    private val diagnostics: DiagnosticsTracker? = null
) {
    private val _sessionState = MutableStateFlow(AudioSessionState.DISABLED)
    val sessionState: StateFlow<AudioSessionState> = _sessionState.asStateFlow()

    private val _capturedCommands = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val capturedCommands: SharedFlow<String> = _capturedCommands.asSharedFlow()

    private val _statusMessages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val statusMessages: SharedFlow<String> = _statusMessages.asSharedFlow()

    @Volatile
    private var isAppInForeground: Boolean = true
    private var handoffJob: Job? = null
    private var consecutiveRestartFailures = 0

    init {
        scope.launch {
            WakeWordEventBus.status.collect { wwStatus ->
                when (wwStatus) {
                    is WakeWordStatus.Starting -> {
                        if (_sessionState.value == AudioSessionState.DISABLED ||
                            _sessionState.value == AudioSessionState.WAKE_WORD_RESTARTING
                        ) {
                            _sessionState.value = AudioSessionState.WAKE_WORD_STARTING
                        }
                    }
                    is WakeWordStatus.LoadingModel -> {
                        if (_sessionState.value == AudioSessionState.DISABLED ||
                            _sessionState.value == AudioSessionState.WAKE_WORD_STARTING ||
                            _sessionState.value == AudioSessionState.WAKE_WORD_RESTARTING
                        ) {
                            _sessionState.value = AudioSessionState.WAKE_WORD_LOADING_MODEL
                        }
                    }
                    is WakeWordStatus.Listening -> {
                        consecutiveRestartFailures = 0
                        _sessionState.value = AudioSessionState.WAKE_WORD_LISTENING
                    }
                    is WakeWordStatus.Stopping -> {
                        if (_sessionState.value == AudioSessionState.WAKE_WORD_LISTENING ||
                            _sessionState.value == AudioSessionState.WAKE_WORD_STARTING ||
                            _sessionState.value == AudioSessionState.WAKE_WORD_LOADING_MODEL
                        ) {
                            _sessionState.value = AudioSessionState.WAKE_WORD_STOPPING
                        }
                    }
                    is WakeWordStatus.ServiceFailed -> {
                        diagnostics?.recordError(DiagnosticCategory.WAKE_WORD, "Wake-Word Service Failed", wwStatus.message)
                        _statusMessages.tryEmit(wwStatus.message)
                        onWakeWordPersistenceSync(false)
                        if (_sessionState.value == AudioSessionState.WAKE_WORD_STARTING ||
                            _sessionState.value == AudioSessionState.WAKE_WORD_LOADING_MODEL ||
                            _sessionState.value == AudioSessionState.WAKE_WORD_LISTENING ||
                            _sessionState.value == AudioSessionState.WAKE_WORD_RESTARTING
                        ) {
                            _sessionState.value = AudioSessionState.DISABLED
                        }
                    }
                    is WakeWordStatus.MicrophoneUnavailable -> {
                        diagnostics?.recordError(DiagnosticCategory.AUDIO_MIC, "Wake-Word Mic Unavailable", wwStatus.reason)
                        _statusMessages.tryEmit(wwStatus.reason)
                        onWakeWordPersistenceSync(false)
                        if (_sessionState.value == AudioSessionState.WAKE_WORD_STARTING ||
                            _sessionState.value == AudioSessionState.WAKE_WORD_LOADING_MODEL ||
                            _sessionState.value == AudioSessionState.WAKE_WORD_LISTENING ||
                            _sessionState.value == AudioSessionState.WAKE_WORD_RESTARTING
                        ) {
                            _sessionState.value = AudioSessionState.DISABLED
                        }
                    }
                    is WakeWordStatus.PermissionMissing,
                    is WakeWordStatus.ModelMissing -> {
                        if (settingsProvider().wakeWordEnabled) {
                            onWakeWordPersistenceSync(false)
                        }
                        if (_sessionState.value == AudioSessionState.WAKE_WORD_STARTING ||
                            _sessionState.value == AudioSessionState.WAKE_WORD_LOADING_MODEL ||
                            _sessionState.value == AudioSessionState.WAKE_WORD_LISTENING ||
                            _sessionState.value == AudioSessionState.WAKE_WORD_RESTARTING
                        ) {
                            _sessionState.value = AudioSessionState.DISABLED
                        }
                    }
                    is WakeWordStatus.Disabled -> {
                        if (_sessionState.value == AudioSessionState.WAKE_WORD_STARTING ||
                            _sessionState.value == AudioSessionState.WAKE_WORD_LOADING_MODEL ||
                            _sessionState.value == AudioSessionState.WAKE_WORD_LISTENING ||
                            _sessionState.value == AudioSessionState.WAKE_WORD_STOPPING ||
                            _sessionState.value == AudioSessionState.WAKE_WORD_RESTARTING
                        ) {
                            _sessionState.value = AudioSessionState.DISABLED
                        }
                    }
                    is WakeWordStatus.PausedForCommand -> Unit
                }
            }
        }

        scope.launch {
            WakeWordEventBus.detections.collect {
                handleWakeWordDetected()
            }
        }

        scope.launch {
            speechInput.state.collect { inputState ->
                when (inputState) {
                    is SpeechInputState.Listening -> {
                        _sessionState.value = AudioSessionState.COMMAND_LISTENING
                    }
                    is SpeechInputState.Processing -> {
                        _sessionState.value = AudioSessionState.COMMAND_PROCESSING
                    }
                    is SpeechInputState.Success -> {
                        val text = inputState.text
                        speechInput.resetToIdle()
                        _sessionState.value = AudioSessionState.COMMAND_PROCESSING
                        _capturedCommands.tryEmit(text)
                    }
                    is SpeechInputState.Error -> {
                        diagnostics?.recordError(DiagnosticCategory.AUDIO_MIC, "Voice Input Error", inputState.message)
                        if (_sessionState.value == AudioSessionState.COMMAND_LISTENING ||
                            _sessionState.value == AudioSessionState.COMMAND_PROCESSING
                        ) {
                            maybeRestartWakeWordAfterTurn()
                        }
                    }
                    is SpeechInputState.Idle -> {
                        if (_sessionState.value == AudioSessionState.COMMAND_LISTENING) {
                            maybeRestartWakeWordAfterTurn()
                        }
                    }
                }
            }
        }

        scope.launch {
            speechOutput.speechFinishedEvents.collect {
                if (_sessionState.value == AudioSessionState.TTS_SPEAKING) {
                    _sessionState.value = AudioSessionState.TTS_FINISHED
                    maybeRestartWakeWordAfterTurn()
                }
            }
        }
    }

    fun getCurrentAudioOwner(): AudioOwner {
        val inputState = speechInput.state.value
        return when {
            WakeWordEventBus.isAudioActive() -> AudioOwner.WAKE_WORD_AUDIO_RECORD
            inputState is SpeechInputState.Listening -> {
                if (inputState.isOfflineVosk) AudioOwner.OFFLINE_VOSK_INPUT else AudioOwner.SPEECH_RECOGNIZER
            }
            speechOutput.state.value.isSpeaking || _sessionState.value == AudioSessionState.TTS_SPEAKING -> {
                AudioOwner.TTS_SPEAKER
            }
            else -> AudioOwner.NONE
        }
    }

    fun setAppForeground(inForeground: Boolean) {
        isAppInForeground = inForeground
    }

    fun setWakeWordEnabled(enabled: Boolean): Result<Unit> {
        return if (enabled) {
            consecutiveRestartFailures = 0
            _sessionState.value = AudioSessionState.WAKE_WORD_STARTING
            val res = wakeWordManager.startWakeWordService(settingsProvider().wakeWordModelPath)
            if (res.isFailure) {
                _sessionState.value = AudioSessionState.DISABLED
                onWakeWordPersistenceSync(false)
            }
            res
        } else {
            handoffJob?.cancel()
            wakeWordManager.stopWakeWordService()
            onWakeWordPersistenceSync(false)
            _sessionState.value = AudioSessionState.DISABLED
            Result.success(Unit)
        }
    }

    fun startManualVoiceCommand(useOfflineVosk: Boolean = false) {
        handoffJob?.cancel()
        handoffJob = scope.launch {
            // Stop any active TTS first so speaker audio does not feed back into microphone
            if (speechOutput.state.value.isSpeaking) {
                speechOutput.stop()
            }

            if (!ensureMicrophoneReleasedForExclusiveUse("Manual voice command")) {
                return@launch
            }

            _sessionState.value = AudioSessionState.COMMAND_LISTENING
            val s = settingsProvider()
            speechInput.startListening(
                languageTag = s.language.tag,
                useOfflineVosk = useOfflineVosk,
                voskModelPath = s.wakeWordModelPath
            )
        }
    }

    /**
     * Never starts TTS while any microphone capture session (wake-word AudioRecord or SpeechRecognizer)
     * is still active. Explicitly releases the mic first, then enters TTS_SPEAKING.
     */
    fun speakResponse(
        text: String,
        speechRate: Float,
        languageTag: String,
        preferredVoiceName: String?
    ) {
        if (text.isBlank()) {
            notifyCommandTurnCompletedWithoutTts()
            return
        }
        handoffJob?.cancel()
        handoffJob = scope.launch {
            val currentInput = speechInput.state.value
            if (currentInput is SpeechInputState.Listening || currentInput is SpeechInputState.Processing) {
                speechInput.cancel()
            }

            if (!ensureMicrophoneReleasedForExclusiveUse("Text-to-Speech output")) {
                return@launch
            }

            val tts = speechOutput.state.value
            if (!tts.isInitialized && !tts.isInitializing) {
                val msg = tts.errorMessage ?: "Text-to-Speech is unavailable."
                diagnostics?.recordError(DiagnosticCategory.TTS, "TTS Unavailable", msg)
                _sessionState.value = AudioSessionState.TTS_FINISHED
                maybeRestartWakeWordAfterTurn()
                return@launch
            }

            _sessionState.value = AudioSessionState.TTS_SPEAKING
            speechOutput.speak(text, speechRate, languageTag, preferredVoiceName)
        }
    }

    fun notifyCommandTurnCompletedWithoutTts() {
        if (_sessionState.value == AudioSessionState.COMMAND_PROCESSING ||
            _sessionState.value == AudioSessionState.MICROPHONE_RELEASED
        ) {
            maybeRestartWakeWordAfterTurn()
        }
    }

    fun stopAllAudioForShutdown() {
        handoffJob?.cancel()
        runCatching { speechInput.cancel() }
        runCatching { speechOutput.stop() }
        wakeWordManager.stopWakeWordService()
        _sessionState.value = AudioSessionState.DISABLED
    }

    private fun handleWakeWordDetected() {
        handoffJob?.cancel()
        handoffJob = scope.launch {
            _statusMessages.tryEmit("Wake phrase \"Hey JARVIS\" detected — releasing mic for command...")
            if (speechOutput.state.value.isSpeaking) {
                speechOutput.stop()
            }

            if (!ensureMicrophoneReleasedForExclusiveUse("Wake-word command handoff")) {
                return@launch
            }

            _sessionState.value = AudioSessionState.COMMAND_LISTENING
            val s = settingsProvider()
            speechInput.startListening(languageTag = s.language.tag)
        }
    }

    private suspend fun ensureMicrophoneReleasedForExclusiveUse(contextLabel: String): Boolean {
        val wwStatus = WakeWordEventBus.status.value
        val needsStop = WakeWordEventBus.isAudioActive() ||
            wwStatus is WakeWordStatus.Listening ||
            wwStatus is WakeWordStatus.Starting ||
            wwStatus is WakeWordStatus.LoadingModel ||
            wwStatus is WakeWordStatus.Stopping

        if (needsStop) {
            _sessionState.value = AudioSessionState.WAKE_WORD_STOPPING
            wakeWordManager.pauseWakeWordAudioForCommand()
            val released = WakeWordEventBus.awaitAudioReleased(2500L)
            if (!released || WakeWordEventBus.isAudioActive()) {
                val msg = "Timed out releasing wake-word microphone before $contextLabel."
                diagnostics?.recordError(DiagnosticCategory.AUDIO_MIC, "Audio Handoff Timeout", msg)
                _statusMessages.tryEmit(msg)
                WakeWordEventBus.releaseDetectionGate()
                _sessionState.value = AudioSessionState.DISABLED
                return false
            }
        }

        _sessionState.value = AudioSessionState.MICROPHONE_RELEASED
        return true
    }

    private fun maybeRestartWakeWordAfterTurn() {
        val s = settingsProvider()
        if (!s.wakeWordEnabled) {
            WakeWordEventBus.releaseDetectionGate()
            _sessionState.value = AudioSessionState.DISABLED
            return
        }
        // Strictly refuse restart while TTS is speaking, SpeechRecognizer is active, or AudioRecord is still active
        if (speechInput.state.value is SpeechInputState.Listening ||
            speechInput.state.value is SpeechInputState.Processing ||
            speechOutput.state.value.isSpeaking ||
            WakeWordEventBus.isAudioActive()
        ) {
            return
        }
        if (consecutiveRestartFailures >= 2) {
            _statusMessages.tryEmit("Wake-word auto-restart paused after repeated errors. Re-enable in Settings.")
            onWakeWordPersistenceSync(false)
            WakeWordEventBus.releaseDetectionGate()
            _sessionState.value = AudioSessionState.DISABLED
            return
        }
        if (!isAppInForeground) {
            // Android 14+/16 restricts starting foreground microphone services from background.
            _statusMessages.tryEmit("JARVIS is in background — return to app to resume Wake-Word listening.")
            WakeWordEventBus.releaseDetectionGate()
            _sessionState.value = AudioSessionState.DISABLED
            return
        }

        _sessionState.value = AudioSessionState.WAKE_WORD_RESTARTING
        WakeWordEventBus.releaseDetectionGate()
        val res = wakeWordManager.startWakeWordService(s.wakeWordModelPath)
        if (res.isFailure) {
            consecutiveRestartFailures++
            _sessionState.value = AudioSessionState.DISABLED
        }
    }
}
