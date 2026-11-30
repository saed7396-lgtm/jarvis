package com.example.voice

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

class WakeWordForegroundService : Service() {

    companion object {
        private const val TAG = "WakeWordFGS"
        const val ACTION_START = "com.example.voice.ACTION_START_WAKE_WORD"
        const val ACTION_PAUSE_AUDIO = "com.example.voice.ACTION_PAUSE_WAKE_WORD_AUDIO"
        const val ACTION_STOP = "com.example.voice.ACTION_STOP_WAKE_WORD"
        const val EXTRA_MODEL_PATH = "extra_model_path"
        private const val CHANNEL_ID = "jarvis_wake_word_channel"
        private const val NOTIFICATION_ID = 4001
        private const val SAMPLE_RATE = 16000
        private val WAKE_PHRASE_REGEX = Regex("\\bhey\\s+jarvis\\b")
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var listenJob: Job? = null
    private var activeModelPath: String? = null
    private val isForegroundStarted = AtomicBoolean(false)

    @Volatile
    private var activeAudioRecord: AudioRecord? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopGracefully()
                return START_NOT_STICKY
            }
            ACTION_PAUSE_AUDIO -> {
                pauseAudioOnly()
                return START_NOT_STICKY
            }
        }

        val hasMic = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasMic) {
            WakeWordEventBus.markAudioReleased()
            WakeWordEventBus.updateAudioRecordState(AudioRecordState.INACTIVE)
            WakeWordEventBus.updateStatus(WakeWordStatus.PermissionMissing("Microphone permission missing"))
            stopSelf()
            return START_NOT_STICKY
        }

        if (!ensureForeground("Initializing \"Hey JARVIS\"...")) {
            return START_NOT_STICKY
        }

        val modelPath = intent?.getStringExtra(EXTRA_MODEL_PATH)
        if (modelPath.isNullOrBlank() || !File(modelPath).exists()) {
            WakeWordEventBus.markAudioReleased()
            WakeWordEventBus.updateAudioRecordState(AudioRecordState.INACTIVE)
            WakeWordEventBus.updateStatus(
                WakeWordStatus.ModelMissing("Wake-word acoustic model is not installed.")
            )
            stopGracefully()
            return START_NOT_STICKY
        }

        // Idempotent guard: do not restart if already actively listening with the same model
        if (listenJob?.isActive == true && activeModelPath == modelPath) {
            return START_STICKY
        }

        activeModelPath = modelPath
        startVoskLoop(modelPath)
        return START_STICKY
    }

    private fun ensureForeground(statusText: String): Boolean {
        val notification = buildNotification(statusText)
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            isForegroundStarted.set(true)
            true
        } catch (e: SecurityException) {
            Log.e(TAG, "Foreground microphone service start blocked", e)
            WakeWordEventBus.markAudioReleased()
            WakeWordEventBus.updateAudioRecordState(AudioRecordState.ERROR)
            WakeWordEventBus.updateStatus(
                WakeWordStatus.ServiceFailed("Android blocked background microphone service. Open JARVIS to start wake-word listening.")
            )
            stopSelf()
            false
        } catch (e: Exception) {
            Log.e(TAG, "Foreground service start failed", e)
            WakeWordEventBus.markAudioReleased()
            WakeWordEventBus.updateAudioRecordState(AudioRecordState.ERROR)
            WakeWordEventBus.updateStatus(
                WakeWordStatus.ServiceFailed(e.localizedMessage ?: "Wake-word service failed to start.")
            )
            stopSelf()
            false
        }
    }

    private fun startVoskLoop(modelPath: String) {
        listenJob?.cancel()
        listenJob = serviceScope.launch {
            var model: Model? = null
            var recognizer: Recognizer? = null
            var audioRecord: AudioRecord? = null
            var detectedAndHandingOff = false
            var failed = false

            try {
                WakeWordEventBus.releaseDetectionGate()
                WakeWordEventBus.markAudioAcquired()
                WakeWordEventBus.updateAudioRecordState(AudioRecordState.INITIALIZING)
                WakeWordEventBus.updateStatus(WakeWordStatus.LoadingModel)

                model = Model(modelPath)
                // Restricted-grammar keyword spotting (Vosk interim solution; not a low-power DSP detector)
                val grammar = "[\"hey jarvis\", \"jarvis\", \"[unk]\"]"
                recognizer = Recognizer(model, SAMPLE_RATE.toFloat(), grammar)

                val minBuf = AudioRecord.getMinBufferSize(
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                )
                if (minBuf == AudioRecord.ERROR || minBuf == AudioRecord.ERROR_BAD_VALUE) {
                    throw IllegalStateException("Device rejected 16 kHz mono PCM AudioRecord configuration.")
                }
                val bufferSize = maxOf(minBuf * 2, 4096)

                audioRecord = createInitializedAudioRecord(bufferSize)
                    ?: throw MicrophoneUnavailableException("AudioRecord failed to initialize (microphone busy or unavailable).")

                activeAudioRecord = audioRecord
                audioRecord.startRecording()
                if (audioRecord.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                    throw MicrophoneUnavailableException("AudioRecord did not enter RECORDING state.")
                }

                // Report LISTENING only after AudioRecord is verified recording
                WakeWordEventBus.updateAudioRecordState(AudioRecordState.RECORDING)
                WakeWordEventBus.updateStatus(WakeWordStatus.Listening)
                updateNotification("Listening for \"Hey JARVIS\"...")

                val buffer = ShortArray(2048)

                while (isActive) {
                    val read = audioRecord.read(buffer, 0, buffer.size)
                    if (read > 0) {
                        val isFinal = recognizer.acceptWaveForm(buffer, read)
                        val jsonStr = if (isFinal) recognizer.result else recognizer.partialResult
                        val key = if (isFinal) "text" else "partial"
                        val normalized = runCatching { JSONObject(jsonStr).optString(key, "") }
                            .getOrDefault("")
                            .lowercase()
                            .replace(Regex("[^a-z\\s]"), " ")
                            .replace(Regex("\\s+"), " ")
                            .trim()

                        if (WAKE_PHRASE_REGEX.containsMatchIn(normalized)) {
                            detectedAndHandingOff = true
                            // Stop capturing immediately so AudioRecord releases before SpeechRecognizer starts
                            break
                        } else if (isFinal) {
                            runCatching { recognizer.reset() }
                        }
                    } else if (read < 0) {
                        if (!isActive) break
                        throw MicrophoneUnavailableException("AudioRecord read error ($read).")
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: SecurityException) {
                failed = true
                Log.e(TAG, "AudioRecord permission revoked", e)
                WakeWordEventBus.updateAudioRecordState(AudioRecordState.ERROR)
                WakeWordEventBus.updateStatus(WakeWordStatus.PermissionMissing("Microphone permission revoked."))
                stopSelf()
            } catch (e: MicrophoneUnavailableException) {
                failed = true
                Log.e(TAG, "Microphone unavailable", e)
                WakeWordEventBus.updateAudioRecordState(AudioRecordState.ERROR)
                WakeWordEventBus.updateStatus(WakeWordStatus.MicrophoneUnavailable(e.message ?: "Microphone unavailable."))
                stopSelf()
            } catch (e: Throwable) {
                failed = true
                Log.e(TAG, "Wake-word engine error", e)
                WakeWordEventBus.updateAudioRecordState(AudioRecordState.ERROR)
                WakeWordEventBus.updateStatus(
                    WakeWordStatus.ServiceFailed("Wake-word engine stopped: ${e.localizedMessage ?: "Audio/Model error"}")
                )
                stopSelf()
            } finally {
                if (!failed) {
                    val current = WakeWordEventBus.status.value
                    if (current !is WakeWordStatus.Disabled &&
                        current !is WakeWordStatus.PermissionMissing &&
                        current !is WakeWordStatus.ServiceFailed &&
                        current !is WakeWordStatus.MicrophoneUnavailable
                    ) {
                        WakeWordEventBus.updateStatus(WakeWordStatus.Stopping)
                    }
                    WakeWordEventBus.updateAudioRecordState(AudioRecordState.RELEASING)
                }

                // Guarantee AudioRecord and Vosk resources are fully released BEFORE signaling handoff
                activeAudioRecord = null
                runCatching {
                    if (audioRecord?.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                        audioRecord.stop()
                    }
                }
                runCatching { audioRecord?.release() }
                runCatching { recognizer?.close() }
                runCatching { model?.close() }
                if (!failed) {
                    WakeWordEventBus.updateAudioRecordState(AudioRecordState.INACTIVE)
                }
                WakeWordEventBus.markAudioReleased()

                if (detectedAndHandingOff) {
                    WakeWordEventBus.updateStatus(WakeWordStatus.PausedForCommand)
                    WakeWordEventBus.emitDetection("Hey JARVIS")
                } else if (!failed && WakeWordEventBus.status.value is WakeWordStatus.Stopping) {
                    WakeWordEventBus.updateStatus(WakeWordStatus.PausedForCommand)
                }
            }
        }
    }

    private fun createInitializedAudioRecord(bufferSize: Int): AudioRecord? {
        val sources = listOf(MediaRecorder.AudioSource.VOICE_RECOGNITION, MediaRecorder.AudioSource.MIC)
        for (source in sources) {
            val candidate = runCatching {
                AudioRecord(
                    source,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferSize
                )
            }.getOrNull()
            if (candidate != null) {
                if (candidate.state == AudioRecord.STATE_INITIALIZED) {
                    return candidate
                }
                runCatching { candidate.release() }
            }
        }
        return null
    }

    private fun pauseAudioOnly() {
        WakeWordEventBus.updateStatus(WakeWordStatus.Stopping)
        // Stop active AudioRecord immediately to unblock read() without arbitrary delays
        runCatching { activeAudioRecord?.stop() }
        serviceScope.launch {
            listenJob?.cancel()
            listenJob?.join()
            val cur = WakeWordEventBus.status.value
            if (cur !is WakeWordStatus.ServiceFailed &&
                cur !is WakeWordStatus.MicrophoneUnavailable &&
                cur !is WakeWordStatus.PermissionMissing &&
                cur !is WakeWordStatus.Disabled
            ) {
                WakeWordEventBus.updateStatus(WakeWordStatus.PausedForCommand)
            }
        }
    }

    private fun stopGracefully() {
        WakeWordEventBus.updateStatus(WakeWordStatus.Stopping)
        runCatching { activeAudioRecord?.stop() }
        listenJob?.cancel()
        WakeWordEventBus.markAudioReleased()
        WakeWordEventBus.updateAudioRecordState(AudioRecordState.INACTIVE)
        WakeWordEventBus.releaseDetectionGate()
        WakeWordEventBus.updateStatus(WakeWordStatus.Disabled)
        if (isForegroundStarted.getAndSet(false)) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        }
        stopSelf()
    }

    override fun onDestroy() {
        runCatching { activeAudioRecord?.stop() }
        listenJob?.cancel()
        WakeWordEventBus.markAudioReleased()
        WakeWordEventBus.updateAudioRecordState(AudioRecordState.INACTIVE)
        WakeWordEventBus.releaseDetectionGate()
        serviceScope.cancel()
        val cur = WakeWordEventBus.status.value
        if (cur is WakeWordStatus.Listening ||
            cur is WakeWordStatus.Starting ||
            cur is WakeWordStatus.LoadingModel ||
            cur is WakeWordStatus.Stopping ||
            cur is WakeWordStatus.PausedForCommand
        ) {
            WakeWordEventBus.updateStatus(WakeWordStatus.Disabled)
        }
        super.onDestroy()
    }

    private fun ensureChannel() {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.wake_word_notification_channel),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Displays when JARVIS microphone wake-word monitoring is active."
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun updateNotification(statusText: String) {
        if (!isForegroundStarted.get()) return
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        runCatching { nm.notify(NOTIFICATION_ID, buildNotification(statusText)) }
    }

    private fun buildNotification(statusText: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = Intent(this, WakeWordForegroundService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("JARVIS Wake-Word Active")
            .setContentText(statusText)
            .setOngoing(true)
            .setContentIntent(openPending)
            .addAction(0, "Stop", stopPending)
            .build()
    }

    private class MicrophoneUnavailableException(message: String) : IllegalStateException(message)
}
