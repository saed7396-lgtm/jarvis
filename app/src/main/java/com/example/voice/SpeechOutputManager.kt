package com.example.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.example.core.diagnostics.DiagnosticCategory
import com.example.core.diagnostics.DiagnosticsTracker
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

data class TtsVoiceOption(
    val name: String,
    val localeTag: String,
    val isNetworkRequired: Boolean
)

data class TtsState(
    val isInitialized: Boolean = false,
    val isInitializing: Boolean = true,
    val isSpeaking: Boolean = false,
    val availableVoices: List<TtsVoiceOption> = emptyList(),
    val warningMessage: String? = null,
    val errorMessage: String? = null
)

interface SpeechOutputController {
    val state: StateFlow<TtsState>
    val speechFinishedEvents: SharedFlow<Unit>
    fun speak(text: String, speechRate: Float, languageTag: String, preferredVoiceName: String?)
    fun stop()
    fun shutdown()
}

class SpeechOutputManager(
    context: Context,
    private val diagnostics: DiagnosticsTracker? = null
) : SpeechOutputController {

    private val _state = MutableStateFlow(TtsState())
    override val state: StateFlow<TtsState> = _state.asStateFlow()

    private val _speechFinishedEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 8)
    override val speechFinishedEvents: SharedFlow<Unit> = _speechFinishedEvents.asSharedFlow()

    private var tts: TextToSpeech? = null
    private var pendingSpeakRequest: PendingUtterance? = null
    @Volatile
    private var isShutDown = false

    private data class PendingUtterance(
        val text: String,
        val speechRate: Float,
        val languageTag: String,
        val preferredVoiceName: String?
    )

    init {
        try {
            tts = TextToSpeech(context.applicationContext) { status ->
                if (isShutDown) return@TextToSpeech
                if (status == TextToSpeech.SUCCESS) {
                    val engine = tts
                    engine?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            _state.value = _state.value.copy(isSpeaking = true, errorMessage = null)
                        }

                        override fun onDone(utteranceId: String?) {
                            _state.value = _state.value.copy(isSpeaking = false)
                            _speechFinishedEvents.tryEmit(Unit)
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            _state.value = _state.value.copy(
                                isSpeaking = false,
                                errorMessage = "Text-to-Speech playback error."
                            )
                            diagnostics?.recordError(DiagnosticCategory.TTS, "TTS Playback Error", "Legacy TTS utterance error.")
                            _speechFinishedEvents.tryEmit(Unit)
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            val msg = "Text-to-Speech playback error (code $errorCode)."
                            _state.value = _state.value.copy(
                                isSpeaking = false,
                                errorMessage = msg
                            )
                            diagnostics?.recordError(DiagnosticCategory.TTS, "TTS Playback Error", msg)
                            _speechFinishedEvents.tryEmit(Unit)
                        }

                        override fun onStop(utteranceId: String?, interrupted: Boolean) {
                            _state.value = _state.value.copy(isSpeaking = false)
                            _speechFinishedEvents.tryEmit(Unit)
                        }
                    })

                    val voices = runCatching {
                        engine?.voices
                            ?.filter { it.locale != null }
                            ?.sortedBy { it.name }
                            ?.take(50)
                            ?.map {
                                TtsVoiceOption(
                                    name = it.name,
                                    localeTag = it.locale.toLanguageTag(),
                                    isNetworkRequired = it.isNetworkConnectionRequired
                                )
                            }
                            .orEmpty()
                    }.getOrDefault(emptyList())

                    _state.value = TtsState(
                        isInitialized = true,
                        isInitializing = false,
                        isSpeaking = false,
                        availableVoices = voices,
                        errorMessage = null
                    )

                    pendingSpeakRequest?.let { pending ->
                        pendingSpeakRequest = null
                        speak(pending.text, pending.speechRate, pending.languageTag, pending.preferredVoiceName)
                    }
                } else {
                    val msg = "Text-to-Speech engine unavailable (init status $status)."
                    diagnostics?.recordError(DiagnosticCategory.TTS, "TTS Init Failed", msg)
                    _state.value = TtsState(
                        isInitialized = false,
                        isInitializing = false,
                        errorMessage = msg
                    )
                    val hadPending = pendingSpeakRequest != null
                    pendingSpeakRequest = null
                    if (hadPending) {
                        _speechFinishedEvents.tryEmit(Unit)
                    }
                }
            }
        } catch (e: Exception) {
            val msg = e.localizedMessage ?: "Failed to initialize Text-to-Speech."
            diagnostics?.recordError(DiagnosticCategory.TTS, "TTS Init Exception", msg, e)
            _state.value = TtsState(
                isInitialized = false,
                isInitializing = false,
                errorMessage = msg
            )
        }
    }

    override fun speak(
        text: String,
        speechRate: Float,
        languageTag: String,
        preferredVoiceName: String?
    ) {
        val cleanText = text.trim()
        if (cleanText.isEmpty() || isShutDown) return

        val engine = tts
        if (_state.value.isInitializing) {
            // Queue latest request until TextToSpeech init callback fires
            pendingSpeakRequest = PendingUtterance(cleanText, speechRate, languageTag, preferredVoiceName)
            return
        }
        if (engine == null || !_state.value.isInitialized) {
            _state.value = _state.value.copy(errorMessage = "Text-to-Speech is not initialized.")
            _speechFinishedEvents.tryEmit(Unit)
            return
        }

        try {
            // Stop any active utterance first to prevent overlapping responses.
            engine.stop()

            val locale = Locale.forLanguageTag(languageTag)
            val langResult = engine.isLanguageAvailable(locale)
            var warning: String? = null
            if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                warning = "TTS language $languageTag is not installed on this device; using system fallback."
            } else {
                engine.language = locale
            }

            val safeRate = if (speechRate.isNaN() || speechRate.isInfinite()) 1.0f else speechRate.coerceIn(0.5f, 2.0f)
            engine.setSpeechRate(safeRate)

            if (!preferredVoiceName.isNullOrBlank()) {
                val match = engine.voices?.firstOrNull { it.name == preferredVoiceName }
                if (match != null) {
                    engine.voice = match
                } else {
                    warning = "Selected TTS voice \"$preferredVoiceName\" is unavailable; using default voice."
                }
            }

            _state.value = _state.value.copy(warningMessage = warning, errorMessage = null)

            val utteranceId = UUID.randomUUID().toString()
            val result = engine.speak(cleanText, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
            if (result == TextToSpeech.ERROR) {
                val msg = "Text-to-Speech failed to queue utterance."
                diagnostics?.recordError(DiagnosticCategory.TTS, "TTS Speak Error", msg)
                _state.value = _state.value.copy(isSpeaking = false, errorMessage = msg)
                _speechFinishedEvents.tryEmit(Unit)
            }
        } catch (e: Exception) {
            val msg = e.localizedMessage ?: "TTS failed."
            diagnostics?.recordError(DiagnosticCategory.TTS, "TTS Exception", msg, e)
            _state.value = _state.value.copy(isSpeaking = false, errorMessage = msg)
            _speechFinishedEvents.tryEmit(Unit)
        }
    }

    override fun stop() {
        pendingSpeakRequest = null
        val wasSpeaking = _state.value.isSpeaking
        runCatching { tts?.stop() }
        _state.value = _state.value.copy(isSpeaking = false)
        if (wasSpeaking) {
            _speechFinishedEvents.tryEmit(Unit)
        }
    }

    override fun shutdown() {
        isShutDown = true
        pendingSpeakRequest = null
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        tts = null
        _state.value = _state.value.copy(isInitialized = false, isInitializing = false, isSpeaking = false)
    }
}
