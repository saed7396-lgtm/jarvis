package com.example.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.example.ai.OfflineModelManager
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean

enum class AudioRecordState(val label: String) {
    INACTIVE("Inactive"),
    INITIALIZING("Initializing"),
    RECORDING("Recording"),
    RELEASING("Releasing"),
    ERROR("Error")
}

sealed interface WakeWordStatus {
    val label: String

    data object Disabled : WakeWordStatus {
        override val label: String = "Disabled"
    }
    data class PermissionMissing(val reason: String) : WakeWordStatus {
        override val label: String = "Permission Missing"
    }
    data class ModelMissing(val reason: String) : WakeWordStatus {
        override val label: String = "Acoustic Model Missing"
    }
    data object Starting : WakeWordStatus {
        override val label: String = "Starting"
    }
    data object LoadingModel : WakeWordStatus {
        override val label: String = "Loading Model"
    }
    data object Listening : WakeWordStatus {
        override val label: String = "Listening"
    }
    data object Stopping : WakeWordStatus {
        override val label: String = "Stopping"
    }
    data object PausedForCommand : WakeWordStatus {
        override val label: String = "Paused for Command"
    }
    data class MicrophoneUnavailable(val reason: String) : WakeWordStatus {
        override val label: String = "Microphone Unavailable"
    }
    data class ServiceFailed(val message: String) : WakeWordStatus {
        override val label: String = "Service Failed"
    }
}

object WakeWordEventBus {
    private val audioLock = Any()
    private val detectionGate = AtomicBoolean(false)

    private val _status = MutableStateFlow<WakeWordStatus>(WakeWordStatus.Disabled)
    val status: StateFlow<WakeWordStatus> = _status.asStateFlow()

    private val _audioRecordState = MutableStateFlow(AudioRecordState.INACTIVE)
    val audioRecordState: StateFlow<AudioRecordState> = _audioRecordState.asStateFlow()

    private val _detections = MutableSharedFlow<Long>(extraBufferCapacity = 8)
    val detections: SharedFlow<Long> = _detections.asSharedFlow()

    private val _lastHeardPhrase = MutableStateFlow<String?>(null)
    val lastHeardPhrase: StateFlow<String?> = _lastHeardPhrase.asStateFlow()

    @Volatile
    private var audioActive: Boolean = false

    @Volatile
    private var audioReleasedSignal: CompletableDeferred<Unit> = CompletableDeferred<Unit>().apply {
        complete(Unit)
    }

    fun isAudioActive(): Boolean = audioActive

    fun markAudioAcquired() {
        synchronized(audioLock) {
            audioActive = true
            audioReleasedSignal = CompletableDeferred()
        }
    }

    fun markAudioReleased() {
        synchronized(audioLock) {
            audioActive = false
            audioReleasedSignal.complete(Unit)
        }
    }

    suspend fun awaitAudioReleased(timeoutMs: Long = 2500L): Boolean {
        val signal = synchronized(audioLock) {
            if (!audioActive) return true
            audioReleasedSignal
        }
        return withTimeoutOrNull(timeoutMs) {
            signal.await()
            true
        } ?: !audioActive
    }

    fun updateStatus(newStatus: WakeWordStatus) {
        _status.value = newStatus
    }

    fun updateAudioRecordState(state: AudioRecordState) {
        _audioRecordState.value = state
    }

    fun tryAcquireDetection(): Boolean = detectionGate.compareAndSet(false, true)

    fun releaseDetectionGate() {
        detectionGate.set(false)
    }

    fun emitDetection(phrase: String): Boolean {
        if (!tryAcquireDetection()) {
            return false
        }
        _lastHeardPhrase.value = phrase
        _detections.tryEmit(System.currentTimeMillis())
        return true
    }

    fun resetForTest() {
        markAudioReleased()
        releaseDetectionGate()
        _audioRecordState.value = AudioRecordState.INACTIVE
        _status.value = WakeWordStatus.Disabled
        _lastHeardPhrase.value = null
    }
}

class WakeWordManager(
    private val context: Context,
    private val offlineModelManager: OfflineModelManager
) {
    fun hasRecordAudioPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    fun isIgnoringBatteryOptimizations(): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun openBatteryOptimizationSettings() {
        val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    fun startWakeWordService(modelPath: String?): Result<Unit> {
        if (!hasRecordAudioPermission()) {
            val msg = "Microphone permission required for wake-word detection."
            WakeWordEventBus.updateStatus(WakeWordStatus.PermissionMissing(msg))
            return Result.failure(IllegalStateException(msg))
        }
        if (!offlineModelManager.isValidVoskModelDir(modelPath)) {
            val msg = "Wake-word acoustic model is not installed. Download it in Settings first."
            WakeWordEventBus.updateStatus(WakeWordStatus.ModelMissing(msg))
            return Result.failure(IllegalStateException(msg))
        }

        val current = WakeWordEventBus.status.value
        if (current is WakeWordStatus.Listening ||
            current is WakeWordStatus.Starting ||
            current is WakeWordStatus.LoadingModel
        ) {
            return Result.success(Unit)
        }

        return try {
            WakeWordEventBus.releaseDetectionGate()
            WakeWordEventBus.updateStatus(WakeWordStatus.Starting)
            val intent = Intent(context, WakeWordForegroundService::class.java).apply {
                action = WakeWordForegroundService.ACTION_START
                putExtra(WakeWordForegroundService.EXTRA_MODEL_PATH, modelPath)
            }
            ContextCompat.startForegroundService(context, intent)
            Result.success(Unit)
        } catch (e: Exception) {
            val msg = "Cannot start wake-word foreground service: ${e.localizedMessage ?: "Android restriction"}"
            WakeWordEventBus.markAudioReleased()
            WakeWordEventBus.updateAudioRecordState(AudioRecordState.ERROR)
            WakeWordEventBus.updateStatus(WakeWordStatus.ServiceFailed(msg))
            Result.failure(e)
        }
    }

    fun pauseWakeWordAudioForCommand() {
        val currentStatus = WakeWordEventBus.status.value
        if (!WakeWordEventBus.isAudioActive() &&
            currentStatus !is WakeWordStatus.Listening &&
            currentStatus !is WakeWordStatus.Starting &&
            currentStatus !is WakeWordStatus.LoadingModel
        ) {
            return
        }
        WakeWordEventBus.updateStatus(WakeWordStatus.Stopping)
        val intent = Intent(context, WakeWordForegroundService::class.java).apply {
            action = WakeWordForegroundService.ACTION_PAUSE_AUDIO
        }
        val dispatched = runCatching { context.startService(intent) }.isSuccess
        if (!dispatched && !WakeWordEventBus.isAudioActive()) {
            WakeWordEventBus.markAudioReleased()
            WakeWordEventBus.updateAudioRecordState(AudioRecordState.INACTIVE)
            WakeWordEventBus.updateStatus(WakeWordStatus.PausedForCommand)
        }
    }

    fun stopWakeWordService() {
        WakeWordEventBus.updateStatus(WakeWordStatus.Stopping)
        WakeWordEventBus.releaseDetectionGate()
        val intent = Intent(context, WakeWordForegroundService::class.java).apply {
            action = WakeWordForegroundService.ACTION_STOP
        }
        runCatching { context.stopService(intent) }
        WakeWordEventBus.markAudioReleased()
        WakeWordEventBus.updateAudioRecordState(AudioRecordState.INACTIVE)
        WakeWordEventBus.updateStatus(WakeWordStatus.Disabled)
    }

    fun refreshStaticAvailability(enabled: Boolean, modelPath: String?) {
        val current = WakeWordEventBus.status.value
        if (current is WakeWordStatus.Listening ||
            current is WakeWordStatus.Starting ||
            current is WakeWordStatus.LoadingModel ||
            current is WakeWordStatus.Stopping ||
            current is WakeWordStatus.PausedForCommand
        ) return
        if (!hasRecordAudioPermission()) {
            WakeWordEventBus.updateStatus(
                WakeWordStatus.PermissionMissing("Microphone permission not granted")
            )
            return
        }
        if (!offlineModelManager.isValidVoskModelDir(modelPath)) {
            WakeWordEventBus.updateStatus(
                WakeWordStatus.ModelMissing("Acoustic model not installed")
            )
            return
        }
        if (!enabled &&
            current !is WakeWordStatus.ServiceFailed &&
            current !is WakeWordStatus.MicrophoneUnavailable
        ) {
            WakeWordEventBus.updateStatus(WakeWordStatus.Disabled)
        }
    }
}
