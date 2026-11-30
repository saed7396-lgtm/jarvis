package com.example.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import com.example.core.diagnostics.DiagnosticCategory
import com.example.core.diagnostics.DiagnosticsTracker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File
import java.util.concurrent.atomic.AtomicLong

sealed interface SpeechInputState {
    data object Idle : SpeechInputState
    data class Listening(val partialText: String = "", val rmsDb: Float = 0f, val isOfflineVosk: Boolean = false) : SpeechInputState
    data class Processing(val partialText: String = "") : SpeechInputState
    data class Success(val text: String) : SpeechInputState
    data class Error(val message: String) : SpeechInputState
}

interface SpeechInputController {
    val state: StateFlow<SpeechInputState>
    fun isRecognitionAvailable(): Boolean
    fun hasRecordAudioPermission(): Boolean
    fun startListening(languageTag: String, useOfflineVosk: Boolean = false, voskModelPath: String? = null)
    fun stopListening()
    fun cancel()
    fun resetToIdle()
    fun destroy()
}

class SpeechInputManager(
    private val context: Context,
    private val diagnostics: DiagnosticsTracker? = null
) : SpeechInputController {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var recognizer: SpeechRecognizer? = null
    private var voskJob: Job? = null
    private val sessionCounter = AtomicLong(0L)

    private val _state = MutableStateFlow<SpeechInputState>(SpeechInputState.Idle)
    override val state: StateFlow<SpeechInputState> = _state.asStateFlow()

    override fun hasRecordAudioPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    override fun isRecognitionAvailable(): Boolean {
        return runCatching { SpeechRecognizer.isRecognitionAvailable(context) }.getOrDefault(false)
    }

    override fun startListening(
        languageTag: String,
        useOfflineVosk: Boolean,
        voskModelPath: String?
    ) {
        if (!hasRecordAudioPermission()) {
            val msg = "Microphone permission denied. Grant RECORD_AUDIO to use voice input."
            diagnostics?.recordError(DiagnosticCategory.PERMISSION, "Mic Permission Denied", msg)
            _state.value = SpeechInputState.Error(msg)
            return
        }

        val current = _state.value
        if (current is SpeechInputState.Listening || current is SpeechInputState.Processing) {
            return
        }

        if (useOfflineVosk) {
            startOfflineVoskListening(voskModelPath)
            return
        }

        if (!isRecognitionAvailable()) {
            val msg = "Android speech recognition service is unavailable on this device."
            diagnostics?.recordError(DiagnosticCategory.AUDIO_MIC, "Speech Service Unavailable", msg)
            _state.value = SpeechInputState.Error(msg)
            return
        }

        val sessionId = sessionCounter.incrementAndGet()
        mainHandler.post {
            if (sessionId != sessionCounter.get()) return@post
            try {
                recognizer?.destroy()
                val instance = SpeechRecognizer.createSpeechRecognizer(context)
                recognizer = instance
                instance.setRecognitionListener(createListener(sessionId))

                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                }

                _state.value = SpeechInputState.Listening(isOfflineVosk = false)
                instance.startListening(intent)
            } catch (e: SecurityException) {
                val msg = "Microphone access denied by system."
                diagnostics?.recordError(DiagnosticCategory.AUDIO_MIC, "SpeechRecognizer SecurityException", msg, e)
                _state.value = SpeechInputState.Error(msg)
            } catch (e: Exception) {
                val msg = e.localizedMessage ?: "Failed to start speech recognition."
                diagnostics?.recordError(DiagnosticCategory.AUDIO_MIC, "SpeechRecognizer Start Failed", msg, e)
                _state.value = SpeechInputState.Error(msg)
            }
        }
    }

    private fun startOfflineVoskListening(voskModelPath: String?) {
        if (voskModelPath.isNullOrBlank() || !File(voskModelPath).exists()) {
            _state.value = SpeechInputState.Error(
                "Offline Vosk voice recognition requires the Vosk acoustic model installed in Settings."
            )
            return
        }
        val sessionId = sessionCounter.incrementAndGet()
        voskJob?.cancel()
        _state.value = SpeechInputState.Listening(isOfflineVosk = true)

        voskJob = ioScope.launch {
            var model: Model? = null
            var voskRecognizer: Recognizer? = null
            var audioRecord: AudioRecord? = null
            var latestText = ""
            try {
                model = Model(voskModelPath)
                voskRecognizer = Recognizer(model, 16000f)
                val minBuf = AudioRecord.getMinBufferSize(
                    16000,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                )
                audioRecord = AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    16000,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    maxOf(minBuf * 2, 4096)
                )
                if (audioRecord.state != AudioRecord.STATE_INITIALIZED) {
                    throw IllegalStateException("AudioRecord failed to initialize for offline speech.")
                }
                audioRecord.startRecording()
                val buf = ShortArray(2048)
                var silentFrames = 0
                val startTime = System.currentTimeMillis()
                while (isActive && sessionId == sessionCounter.get()) {
                    val read = audioRecord.read(buf, 0, buf.size)
                    if (read > 0) {
                        val isFinal = voskRecognizer.acceptWaveForm(buf, read)
                        val json = if (isFinal) voskRecognizer.result else voskRecognizer.partialResult
                        val key = if (isFinal) "text" else "partial"
                        val text = runCatching { JSONObject(json).optString(key, "").trim() }.getOrDefault("")
                        if (text.isNotBlank()) {
                            latestText = text
                            silentFrames = 0
                            _state.value = SpeechInputState.Listening(partialText = text, isOfflineVosk = true)
                        } else {
                            silentFrames++
                        }
                        if (isFinal && text.isNotBlank()) break
                        if (silentFrames > 40 && latestText.isNotBlank()) break
                        if (System.currentTimeMillis() - startTime > 12_000L) break
                    } else if (read < 0) {
                        throw IllegalStateException("AudioRecord read error: $read")
                    }
                }
                if (sessionId == sessionCounter.get()) {
                    val finalText = runCatching {
                        JSONObject(voskRecognizer.finalResult).optString("text", "").trim()
                    }.getOrDefault("").ifBlank { latestText }
                    if (finalText.isNotBlank()) {
                        _state.value = SpeechInputState.Success(finalText)
                    } else {
                        _state.value = SpeechInputState.Error("No speech recognized (offline Vosk timeout).")
                    }
                }
            } catch (e: Exception) {
                if (sessionId == sessionCounter.get()) {
                    val msg = e.localizedMessage ?: "Offline voice recognition failed."
                    diagnostics?.recordError(DiagnosticCategory.AUDIO_MIC, "Offline Vosk Input Error", msg, e)
                    _state.value = SpeechInputState.Error(msg)
                }
            } finally {
                runCatching { audioRecord?.stop() }
                runCatching { audioRecord?.release() }
                runCatching { voskRecognizer?.close() }
                runCatching { model?.close() }
            }
        }
    }

    override fun stopListening() {
        val sessionId = sessionCounter.get()
        voskJob?.cancel()
        mainHandler.post {
            if (sessionId != sessionCounter.get()) return@post
            runCatching { recognizer?.stopListening() }
            val current = _state.value
            if (current is SpeechInputState.Listening) {
                _state.value = SpeechInputState.Processing(current.partialText)
            }
        }
    }

    override fun cancel() {
        sessionCounter.incrementAndGet()
        voskJob?.cancel()
        mainHandler.post {
            runCatching { recognizer?.cancel() }
            _state.value = SpeechInputState.Idle
        }
    }

    override fun resetToIdle() {
        _state.value = SpeechInputState.Idle
    }

    override fun destroy() {
        sessionCounter.incrementAndGet()
        voskJob?.cancel()
        ioScope.cancel()
        mainHandler.post {
            runCatching {
                recognizer?.cancel()
                recognizer?.destroy()
            }
            recognizer = null
            _state.value = SpeechInputState.Idle
        }
    }

    private fun createListener(sessionId: Long) = object : RecognitionListener {
        private fun isCurrentSession(): Boolean = sessionId == sessionCounter.get()

        override fun onReadyForSpeech(params: Bundle?) {
            if (!isCurrentSession()) return
            if (_state.value !is SpeechInputState.Listening) {
                _state.value = SpeechInputState.Listening()
            }
        }

        override fun onBeginningOfSpeech() = Unit

        override fun onRmsChanged(rmsdB: Float) {
            if (!isCurrentSession()) return
            val current = _state.value
            if (current is SpeechInputState.Listening) {
                _state.value = current.copy(rmsDb = rmsdB)
            }
        }

        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() {
            if (!isCurrentSession()) return
            val current = _state.value
            val partial = if (current is SpeechInputState.Listening) current.partialText else ""
            _state.value = SpeechInputState.Processing(partial)
        }

        override fun onError(error: Int) {
            if (!isCurrentSession()) return
            val message = when (error) {
                SpeechRecognizer.ERROR_AUDIO -> "Audio recording error."
                SpeechRecognizer.ERROR_CLIENT -> "Speech recognition client error."
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required."
                SpeechRecognizer.ERROR_NETWORK -> "Network error during speech recognition."
                SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Speech recognition network timeout."
                SpeechRecognizer.ERROR_NO_MATCH -> "No speech recognized. Please try again."
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech recognizer is busy. Wait a moment."
                SpeechRecognizer.ERROR_SERVER -> "Speech recognition server error."
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Silence timeout — no speech detected."
                else -> "Speech recognition error (code $error)."
            }
            diagnostics?.recordError(DiagnosticCategory.AUDIO_MIC, "SpeechRecognizer Error", message)
            _state.value = SpeechInputState.Error(message)
        }

        override fun onResults(results: Bundle?) {
            if (!isCurrentSession()) return
            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val text = matches?.firstOrNull()?.trim().orEmpty()
            if (text.isNotEmpty()) {
                _state.value = SpeechInputState.Success(text)
            } else {
                _state.value = SpeechInputState.Error("No speech recognized.")
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            if (!isCurrentSession()) return
            val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val partial = matches?.firstOrNull()?.trim().orEmpty()
            val current = _state.value
            if (current is SpeechInputState.Listening && partial.isNotEmpty()) {
                _state.value = current.copy(partialText = partial)
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }
}
