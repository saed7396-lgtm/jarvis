package com.zum.jarvis

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Bundle
import android.graphics.Color
import android.graphics.Typeface
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import android.view.Gravity
import android.view.inputmethod.EditorInfo
import android.widget.*
import android.text.InputType
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Message
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineMoonshineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.Executors

class ChatActivity : Activity(), TextToSpeech.OnInitListener {
    companion object {
        private const val REQUEST_MIC = 701
        private const val SAMPLE_RATE = 16000
        private const val ASR_DIR = "sherpa-onnx-moonshine-tiny-en-quantized-2026-02-27"
    }

    private val worker = Executors.newSingleThreadExecutor()
    private lateinit var status: TextView
    private lateinit var messagesBox: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var prompt: EditText
    private lateinit var sendButton: Button
    private lateinit var downloadButton: Button
    private lateinit var micButton: Button
    private var engine: Engine? = null
    private var conversation: Conversation? = null
    private var asrRecognizer: OfflineRecognizer? = null
    private var tts: TextToSpeech? = null
    private var localTtsReady = false
    @Volatile private var recording = false
    private var audioRecord: AudioRecord? = null
    private var recordingThread: Thread? = null
    private val modelName = "Qwen3-0.6B.litertlm"
    private val modelUrl = "https://huggingface.co/litert-community/Qwen3-0.6B/resolve/main/Qwen3-0.6B.litertlm"
    private val expectedSha256 = "c5f39b4191926786c3e6668b62af4d6eb15248dfc7a5348252a9b406f33f2108"
    private val modelFile by lazy { File(filesDir, modelName) }
    private val prefs by lazy { getSharedPreferences("jarvis_chat", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(8, 9, 13)
        window.navigationBarColor = Color.rgb(8, 9, 13)
        buildUi()
        restoreMessages()
        prompt.setText(intent.getStringExtra("initial_prompt") ?: "")
        tts = TextToSpeech(this, this)
        initializeOfflineSpeechRecognition()
        if (modelFile.exists() && verifyModel(modelFile)) loadModel()
        else showModelRequired()
    }

    override fun onInit(result: Int) {
        if (result != TextToSpeech.SUCCESS) {
            localTtsReady = false
            runOnUiThread { status.text = "● LOCAL SPEECH OUTPUT UNAVAILABLE" }
            return
        }
        val voice = tts?.voices
            ?.filter { !it.isNetworkConnectionRequired && it.locale.language == "en" }
            ?.sortedBy { it.name }
            ?.firstOrNull()
        if (voice != null) {
            tts?.voice = voice
            localTtsReady = true
            runOnUiThread { status.text = "● LOCAL VOICE READY" }
        } else {
            localTtsReady = false
            runOnUiThread {
                addBubble("JARVIS", "No offline English voice is installed on Android yet. Install an offline voice in your phone's Text-to-speech settings to enable spoken replies.", false)
            }
        }
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(10))
            setBackgroundColor(Color.rgb(8, 9, 13))
        }
        val title = TextView(this).apply {
            text = "J.A.R.V.I.S  /  LIVE CHAT"
            textSize = 21f
            setTextColor(Color.rgb(255, 196, 90))
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(8))
        }
        root.addView(title, LinearLayout.LayoutParams(-1, dp(48)))
        status = TextView(this).apply {
            text = "● PHONE-BASED AI"
            textSize = 12f
            setTextColor(Color.rgb(202, 151, 94))
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(8))
        }
        root.addView(status, LinearLayout.LayoutParams(-1, dp(30)))
        scroll = ScrollView(this).apply { isFillViewport = true }
        messagesBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(2), dp(8), dp(2), dp(8))
        }
        scroll.addView(messagesBox)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        downloadButton = Button(this).apply {
            text = "DOWNLOAD OFFLINE AI  •  614 MB"
            isAllCaps = false
            setOnClickListener { downloadModel() }
        }
        root.addView(downloadButton, LinearLayout.LayoutParams(-1, dp(50)))

        val inputRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        prompt = EditText(this).apply {
            hint = "Message JARVIS…"
            setTextColor(Color.rgb(255, 235, 208))
            setHintTextColor(Color.rgb(157, 121, 88))
            textSize = 16f
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            imeOptions = EditorInfo.IME_ACTION_SEND
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setBackgroundColor(Color.rgb(30, 22, 20))
            setOnEditorActionListener { _, action, _ ->
                if (action == EditorInfo.IME_ACTION_SEND) { sendMessage(); true } else false
            }
        }
        inputRow.addView(prompt, LinearLayout.LayoutParams(0, dp(54), 1f))
        sendButton = Button(this).apply {
            text = "SEND"
            isAllCaps = false
            setOnClickListener { sendMessage() }
        }
        inputRow.addView(sendButton, LinearLayout.LayoutParams(dp(78), dp(54)))
        root.addView(inputRow, LinearLayout.LayoutParams(-1, dp(58)))

        micButton = Button(this).apply {
            text = "🎙  TALK TO JARVIS"
            isAllCaps = false
            setOnClickListener { toggleRecording() }
        }
        root.addView(micButton, LinearLayout.LayoutParams(-1, dp(50)))
        setContentView(root)
    }

    private fun initializeOfflineSpeechRecognition() {
        worker.execute {
            try {
                val model = OfflineModelConfig(
                    moonshine = OfflineMoonshineModelConfig(
                        encoder = "$ASR_DIR/encoder_model.ort",
                        mergedDecoder = "$ASR_DIR/decoder_model_merged.ort"
                    ),
                    tokens = "$ASR_DIR/tokens.txt",
                    numThreads = 2
                )
                val config = OfflineRecognizerConfig(
                    featConfig = FeatureConfig(sampleRate = SAMPLE_RATE, featureDim = 80),
                    modelConfig = model
                )
                val created = OfflineRecognizer(assetManager = assets, config = config)
                asrRecognizer = created
                runOnUiThread { status.text = "● OFFLINE SPEECH RECOGNITION READY" }
            } catch (e: Exception) {
                runOnUiThread {
                    micButton.isEnabled = false
                    addBubble("JARVIS", "Offline speech recognition could not start: ${e.message ?: "model unavailable"}. Text chat is still available.", false)
                }
            }
        }
    }

    private fun toggleRecording() {
        if (recording) {
            recording = false
            runCatching { audioRecord?.stop() }
            micButton.isEnabled = false
            micButton.text = "PROCESSING SPEECH…"
            return
        }
        if (asrRecognizer == null) {
            addBubble("JARVIS", "The offline speech model is still loading. Try again in a moment.", false)
            return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_MIC)
            return
        }
        startRecording()
    }

    private fun startRecording() {
        try {
            val minBytes = AudioRecord.getMinBufferSize(
                SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBytes <= 0) error("Microphone buffer initialization failed")
            val recorder = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBytes * 2, SAMPLE_RATE * 2)
            )
            if (recorder.state != AudioRecord.STATE_INITIALIZED) error("Microphone unavailable")
            audioRecord = recorder
            recorder.startRecording()
            recording = true
            micButton.text = "■  STOP AND TRANSCRIBE"
            status.text = "● LISTENING LOCALLY — NO CLOUD"
            recordingThread = Thread({
                val collected = ArrayList<Float>(SAMPLE_RATE * 12)
                val buffer = ShortArray(1600)
                try {
                    while (recording) {
                        val count = recorder.read(buffer, 0, buffer.size)
                        if (count > 0) {
                            for (i in 0 until count) collected.add(buffer[i] / 32768.0f)
                        }
                    }
                    val samples = FloatArray(collected.size) { collected[it] }
                    if (samples.isNotEmpty()) {
                        val recognizer = asrRecognizer ?: error("Offline recognizer is not ready")
                        val stream = recognizer.createStream()
                        try {
                            stream.acceptWaveform(samples, SAMPLE_RATE)
                            recognizer.decode(stream)
                            val recognized = recognizer.getResult(stream).text.trim()
                            runOnUiThread {
                                if (recognized.isNotBlank()) {
                                    prompt.setText(recognized)
                                    prompt.setSelection(prompt.text.length)
                                    status.text = "● SPEECH TRANSCRIBED OFFLINE"
                                    sendMessage()
                                } else {
                                    status.text = "● NO SPEECH DETECTED"
                                    addBubble("JARVIS", "I couldn't make out the speech. Try again.", false)
                                }
                            }
                        } finally {
                            stream.release()
                        }
                    }
                } catch (e: Exception) {
                    runOnUiThread {
                        status.text = "● SPEECH RECOGNITION ERROR"
                        addBubble("JARVIS", "I couldn't transcribe that recording: ${e.message ?: "unknown error"}", false)
                    }
                } finally {
                    runCatching { recorder.release() }
                    if (audioRecord === recorder) audioRecord = null
                    runOnUiThread {
                        micButton.isEnabled = true
                        micButton.text = "🎙  TALK TO JARVIS"
                    }
                }
            }, "JarvisOfflineASR").apply { start() }
        } catch (e: Exception) {
            recording = false
            micButton.text = "🎙  TALK TO JARVIS"
            addBubble("JARVIS", "Microphone error: ${e.message ?: "unknown error"}", false)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_MIC && grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            startRecording()
        } else if (requestCode == REQUEST_MIC) {
            addBubble("JARVIS", "Microphone permission is needed for voice input.", false)
        }
    }

    private fun speak(text: String) {
        if (localTtsReady) tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jarvis-${System.currentTimeMillis()}")
    }

    private fun showModelRequired() {
        status.text = "● MODEL NOT INSTALLED  /  DOWNLOAD ONCE"
        downloadButton.isEnabled = true
        addBubble("JARVIS", "My offline AI model is not installed yet. Download it once (about 614 MB). After that, text and voice chat can run without internet.", false)
    }

    private fun downloadModel() {
        downloadButton.isEnabled = false
        status.text = "● DOWNLOADING MODEL…"
        worker.execute {
            var connection: HttpURLConnection? = null
            val temp = File(filesDir, "$modelName.part")
            try {
                connection = (URL(modelUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 20000
                    readTimeout = 60000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "JARVIS-Android/1.0")
                }
                connection.connect()
                if (connection.responseCode !in 200..299) error("Download server returned HTTP ${connection.responseCode}")
                val total = connection.contentLengthLong
                connection.inputStream.use { input ->
                    FileOutputStream(temp).use { output ->
                        val buffer = ByteArray(1024 * 1024)
                        var count: Int
                        var received = 0L
                        while (input.read(buffer).also { count = it } != -1) {
                            output.write(buffer, 0, count)
                            received += count
                            val percent = if (total > 0) (received * 100 / total).toInt() else -1
                            runOnUiThread {
                                status.text = if (percent >= 0) "● DOWNLOADING MODEL  /  $percent%" else "● DOWNLOADING  /  ${received / (1024 * 1024)} MB"
                            }
                        }
                        output.fd.sync()
                    }
                }
                val digest = sha256(temp)
                if (!digest.equals(expectedSha256, true)) error("Model verification failed. Please retry the download.")
                if (modelFile.exists()) modelFile.delete()
                if (!temp.renameTo(modelFile)) error("Could not save the downloaded model.")
                runOnUiThread {
                    status.text = "● DOWNLOAD VERIFIED  /  LOADING AI"
                    addBubble("JARVIS", "Model downloaded and verified. Initializing the on-device AI…", false)
                }
                initializeModel()
            } catch (e: Exception) {
                temp.delete()
                runOnUiThread {
                    status.text = "● DOWNLOAD FAILED"
                    downloadButton.isEnabled = true
                    addBubble("JARVIS", "I couldn't download the model: ${e.message ?: "unknown error"}. Check your connection and try again.", false)
                }
            } finally {
                connection?.disconnect()
            }
        }
    }

    private fun verifyModel(file: File): Boolean =
        try { sha256(file).equals(expectedSha256, true) } catch (_: Exception) { false }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(1024 * 1024)
            var count: Int
            while (input.read(buffer).also { count = it } != -1) digest.update(buffer, 0, count)
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun loadModel() {
        downloadButton.isEnabled = false
        status.text = "● LOADING ON-DEVICE AI…"
        worker.execute { initializeModel() }
    }

    private fun initializeModel() {
        try {
            val config = EngineConfig(modelPath = modelFile.absolutePath, backend = Backend.CPU(), cacheDir = cacheDir.absolutePath)
            val created = Engine(config)
            created.initialize()
            val history = readHistoryForContext()
            val initial = if (history.isEmpty()) {
                listOf(Message.user("Start a new conversation."), Message.model("JARVIS is ready."))
            } else history
            val chat = created.createConversation(
                ConversationConfig(
                    systemInstruction = Contents.of("You are JARVIS, a capable, concise Android phone assistant. Speak naturally, ask useful follow-up questions, and remember the conversation. Never claim you performed a phone action unless the app actually confirms it. You run locally on the user's phone."),
                    initialMessages = initial
                )
            )
            engine = created
            conversation = chat
            runOnUiThread {
                status.text = "● OFFLINE AI READY  /  ON THIS PHONE"
                downloadButton.visibility = android.view.View.GONE
                addBubble("JARVIS", "I'm online. This conversation is now running on your phone.", false)
            }
        } catch (e: Exception) {
            runOnUiThread {
                status.text = "● AI INITIALIZATION FAILED"
                downloadButton.visibility = android.view.View.VISIBLE
                downloadButton.isEnabled = true
                addBubble("JARVIS", "The model is downloaded, but the AI engine could not start: ${e.message ?: "unknown error"}", false)
            }
        }
    }

    private fun sendMessage() {
        val text = prompt.text.toString().trim()
        if (text.isEmpty()) return
        val active = conversation
        if (active == null) {
            addBubble("JARVIS", "Install the offline AI model first using the download button above.", false)
            return
        }
        prompt.setText("")
        addBubble("YOU", text, true)
        saveMessage("user", text)
        sendButton.isEnabled = false
        status.text = "● THINKING ON DEVICE…"
        worker.execute {
            try {
                val answer = active.sendMessage(text).toString().trim()
                runOnUiThread {
                    val reply = answer.ifEmpty { "I couldn't generate a response. Try again." }
                    addBubble("JARVIS", reply, false)
                    saveMessage("assistant", reply)
                    speak(reply)
                    status.text = "● OFFLINE AI READY"
                    sendButton.isEnabled = true
                }
            } catch (e: Exception) {
                runOnUiThread {
                    addBubble("JARVIS", "Generation failed: ${e.message ?: "unknown error"}", false)
                    status.text = "● AI ERROR"
                    sendButton.isEnabled = true
                }
            }
        }
    }

    private fun addBubble(who: String, body: String, fromUser: Boolean) {
        val bubble = TextView(this).apply {
            text = "$who\n$body"
            textSize = 15f
            setTextColor(if (fromUser) Color.rgb(255, 231, 194) else Color.rgb(226, 240, 244))
            setPadding(dp(14), dp(10), dp(14), dp(10))
            setBackgroundColor(if (fromUser) Color.rgb(73, 42, 25) else Color.rgb(18, 42, 51))
        }
        val params = LinearLayout.LayoutParams(-1, -2).apply {
            setMargins(dp(if (fromUser) 42 else 0), dp(5), dp(if (fromUser) 0 else 42), dp(5))
        }
        messagesBox.addView(bubble, params)
        scroll.post { scroll.fullScroll(ScrollView.FOCUS_DOWN) }
    }

    private fun saveMessage(role: String, text: String) {
        val array = try { JSONArray(prefs.getString("messages", "[]")) } catch (_: Exception) { JSONArray() }
        array.put(JSONObject().put("role", role).put("text", text))
        while (array.length() > 20) array.remove(0)
        prefs.edit().putString("messages", array.toString()).apply()
    }

    private fun restoreMessages() {
        val array = try { JSONArray(prefs.getString("messages", "[]")) } catch (_: Exception) { JSONArray() }
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val role = item.optString("role")
            addBubble(if (role == "user") "YOU" else "JARVIS", item.optString("text"), role == "user")
        }
    }

    private fun readHistoryForContext(): List<Message> {
        val array = try { JSONArray(prefs.getString("messages", "[]")) } catch (_: Exception) { JSONArray() }
        val result = ArrayList<Message>()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val role = item.optString("role")
            val text = item.optString("text")
            if (text.isNotBlank()) result.add(if (role == "user") Message.user(text) else Message.model(text))
        }
        return if (result.isEmpty()) emptyList() else result
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density + 0.5f).toInt()

    override fun onDestroy() {
        recording = false
        runCatching { audioRecord?.stop() }
        runCatching { audioRecord?.release() }
        audioRecord = null
        tts?.stop()
        tts?.shutdown()
        worker.execute {
            try { asrRecognizer?.release() } catch (_: Exception) {}
            try { conversation?.close() } catch (_: Exception) {}
            try { engine?.close() } catch (_: Exception) {}
            asrRecognizer = null
            conversation = null
            engine = null
        }
        worker.shutdown()
        super.onDestroy()
    }
}
