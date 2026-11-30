package com.example.core.diagnostics

import android.content.Context
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class DiagnosticCategory {
    CRASH,
    AI_ENGINE,
    FIREBASE,
    AUDIO_MIC,
    WAKE_WORD,
    TTS,
    OFFLINE_MODEL,
    PERMISSION,
    REMINDER,
    CAMERA
}

data class DiagnosticEvent(
    val timestampMillis: Long,
    val category: DiagnosticCategory,
    val title: String,
    val message: String,
    val stackTrace: String? = null
)

class DiagnosticsTracker(context: Context) {

    companion object {
        private const val TAG = "JarvisDiagnostics"
        private const val CRASH_FILE = "last_crash_report.txt"
        private const val MAX_EVENTS = 40
    }

    private val crashFile = File(context.applicationContext.filesDir, CRASH_FILE)
    private val _events = MutableStateFlow<List<DiagnosticEvent>>(emptyList())
    val events: StateFlow<List<DiagnosticEvent>> = _events.asStateFlow()

    private val _lastError = MutableStateFlow<DiagnosticEvent?>(null)
    val lastError: StateFlow<DiagnosticEvent?> = _lastError.asStateFlow()

    init {
        loadPreviousCrashIfAny()
    }

    fun installUncaughtExceptionHandler() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                val trace = Log.getStackTraceString(throwable)
                val content = buildString {
                    appendLine("Thread: ${thread.name}")
                    appendLine("Type: ${throwable::class.java.name}")
                    appendLine("Message: ${throwable.message ?: "No message"}")
                    appendLine("Time: ${formatTimestamp(System.currentTimeMillis())}")
                    appendLine(trace)
                }
                crashFile.writeText(content)
            } catch (_: Throwable) {
                // Never throw inside uncaught exception handler
            } finally {
                previous?.uncaughtException(thread, throwable)
            }
        }
    }

    private fun loadPreviousCrashIfAny() {
        runCatching {
            if (crashFile.exists()) {
                val text = crashFile.readText()
                if (text.isNotBlank()) {
                    val event = DiagnosticEvent(
                        timestampMillis = crashFile.lastModified(),
                        category = DiagnosticCategory.CRASH,
                        title = "Previous Uncaught Crash",
                        message = text.lineSequence().take(4).joinToString(" | "),
                        stackTrace = text
                    )
                    _events.value = listOf(event)
                    _lastError.value = event
                }
            }
        }
    }

    fun recordError(
        category: DiagnosticCategory,
        title: String,
        message: String,
        throwable: Throwable? = null
    ) {
        val trace = throwable?.let { Log.getStackTraceString(it) }
        val event = DiagnosticEvent(
            timestampMillis = System.currentTimeMillis(),
            category = category,
            title = title,
            message = message,
            stackTrace = trace
        )
        Log.e(TAG, "[$category] $title: $message", throwable)
        _lastError.value = event
        _events.value = (listOf(event) + _events.value).take(MAX_EVENTS)
    }

    fun clearDiagnostics() {
        runCatching { crashFile.delete() }
        _events.value = emptyList()
        _lastError.value = null
    }

    fun formatTimestamp(millis: Long): String {
        return SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(millis))
    }

    fun buildTextReport(
        appVersion: String,
        androidRelease: String,
        sdkInt: Int,
        aiHealth: String,
        onlineModelId: String = "gemini-3.8-flash",
        firebaseConfigured: Boolean,
        micPermission: Boolean,
        speechServiceAvailable: Boolean,
        audioSessionState: String,
        currentAudioOwner: String = "Unknown",
        audioRecordState: String = "Unknown",
        speechRecognizerState: String = "Idle",
        wakeWordStatus: String,
        backgroundServiceState: String = "Unknown",
        ttsStatus: String,
        offlineModelStatus: String,
        notificationPermission: Boolean,
        exactAlarmsAllowed: Boolean
    ): String = buildString {
        appendLine("JARVIS System Diagnostics Report")
        appendLine("Generated: ${formatTimestamp(System.currentTimeMillis())}")
        appendLine("App: $appVersion | Android $androidRelease (API $sdkInt)")
        appendLine("AI Engine: $aiHealth | Online Model: $onlineModelId | Firebase Configured: $firebaseConfigured")
        appendLine("Mic Permission: $micPermission | SpeechRecognizer Available: $speechServiceAvailable")
        appendLine("Audio Session: $audioSessionState | Active Audio Owner: $currentAudioOwner")
        appendLine("AudioRecord State: $audioRecordState | SpeechRecognizer State: $speechRecognizerState")
        appendLine("Wake-Word: $wakeWordStatus | Background Service: $backgroundServiceState")
        appendLine("TTS: $ttsStatus")
        appendLine("Offline Model: $offlineModelStatus")
        appendLine("Notifications: $notificationPermission | Exact Alarms: $exactAlarmsAllowed")
        appendLine()
        val recent = _events.value
        if (recent.isEmpty()) {
            appendLine("Recent Subsystem Errors: None recorded.")
        } else {
            appendLine("Recent Subsystem Events (${recent.size}):")
            recent.forEach { ev ->
                appendLine("- [${formatTimestamp(ev.timestampMillis)}] [${ev.category}] ${ev.title}: ${ev.message}")
            }
        }
    }
}
