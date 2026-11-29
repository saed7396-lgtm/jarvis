package com.zum.jarvis

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import android.util.Log
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.KeywordSpotter
import com.k2fsa.sherpa.onnx.KeywordSpotterConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig

/** Local "Hey JARVIS" detector. Audio is processed on-device by sherpa-onnx. */
class WakeWordService : Service() {
    companion object {
        private const val TAG = "JarvisWakeWord"
        private const val CHANNEL_ID = "jarvis_wake_word"
        private const val NOTIFICATION_ID = 4102
        private const val SAMPLE_RATE = 16000
        private const val MODEL_DIR = "sherpa-onnx-kws-zipformer-gigaspeech-3.3M-2024-01-01"
    }

    @Volatile private var running = false
    private var recorder: AudioRecord? = null
    private var spotter: KeywordSpotter? = null
    private var stream: com.k2fsa.sherpa.onnx.OnlineStream? = null
    private var worker: Thread? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!running) startDetector()
        return START_STICKY
    }

    private fun startDetector() {
        try {
            val model = OnlineModelConfig(
                transducer = OnlineTransducerModelConfig(
                    encoder = "$MODEL_DIR/encoder-epoch-12-avg-2-chunk-16-left-64.onnx",
                    decoder = "$MODEL_DIR/decoder-epoch-12-avg-2-chunk-16-left-64.onnx",
                    joiner = "$MODEL_DIR/joiner-epoch-12-avg-2-chunk-16-left-64.onnx"
                ),
                tokens = "$MODEL_DIR/tokens.txt",
                modelType = "zipformer2"
            )
            spotter = KeywordSpotter(
                assetManager = assets,
                config = KeywordSpotterConfig(
                    featConfig = FeatureConfig(sampleRate = SAMPLE_RATE, featureDim = 80),
                    modelConfig = model,
                    keywordsFile = "$MODEL_DIR/keywords.txt"
                )
            )
            stream = spotter!!.createStream("hey jarvis")

            val minBytes = AudioRecord.getMinBufferSize(
                SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBytes <= 0) error("Android could not initialize the microphone buffer")
            val mic = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBytes * 2, SAMPLE_RATE)
            )
            check(mic.state == AudioRecord.STATE_INITIALIZED) { "Microphone initialization failed" }
            recorder = mic
            mic.startRecording()
            running = true
            worker = Thread({ detectLoop(mic) }, "JarvisWakeWord").apply { start() }
        } catch (e: Exception) {
            Log.e(TAG, "Could not start wake-word engine", e)
            stopSelf()
        }
    }

    private fun detectLoop(mic: AudioRecord) {
        val buffer = ShortArray(1600) // 100 ms at 16 kHz
        try {
            while (running) {
                val count = mic.read(buffer, 0, buffer.size)
                if (count <= 0) continue
                val samples = FloatArray(count) { buffer[it] / 32768.0f }
                val currentStream = stream ?: break
                val currentSpotter = spotter ?: break
                currentStream.acceptWaveform(samples, SAMPLE_RATE)
                while (currentSpotter.isReady(currentStream)) {
                    currentSpotter.decode(currentStream)
                    val phrase = currentSpotter.getResult(currentStream).keyword
                    if (phrase.isNotBlank()) {
                        Log.i(TAG, "Wake word detected: $phrase")
                        currentSpotter.reset(currentStream)
                        running = false
                        runCatching { mic.stop() }
                        mic.release()
                        recorder = null
                        val openApp = Intent(this, MainActivity::class.java).apply {
                            action = "com.zum.jarvis.WAKE_WORD"
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        }
                        startActivity(openApp)
                        stopSelf()
                        return
                    }
                }
            }
        } catch (e: Exception) {
            if (running) Log.e(TAG, "Wake-word loop stopped unexpectedly", e)
        } finally {
            if (recorder === mic) {
                runCatching { mic.stop() }
                runCatching { mic.release() }
                recorder = null
            }
        }
    }

    private fun buildNotification(): Notification {
        val openApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0
        )
        return if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentTitle("JARVIS wake word active")
                .setContentText("Listening locally for “Hey JARVIS”. Tap to open.")
                .setContentIntent(openApp)
                .setOngoing(true)
                .build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentTitle("JARVIS wake word active")
                .setContentText("Listening locally for Hey JARVIS.")
                .setContentIntent(openApp)
                .setOngoing(true)
                .build()
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(CHANNEL_ID, "JARVIS wake word", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Keep the explicitly enabled foreground wake-word service running when the app task is swiped away.
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        running = false
        recorder?.let { runCatching { it.stop() }; runCatching { it.release() } }
        recorder = null
        stream?.let { runCatching { it.release() } }
        stream = null
        spotter?.let { runCatching { it.release() } }
        spotter = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
