package com.zum.jarvis

import android.Manifest
import android.content.Intent
import android.graphics.Bitmap
import android.provider.MediaStore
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
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.*
import android.text.InputType
import com.google.ai.edge.litertlm.Backend
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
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
        private const val REQUEST_VISION_CAMERA = 702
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
    private lateinit var emptyState: TextView
    private lateinit var drawerPanel: LinearLayout
    private lateinit var drawerScrim: View
    private var engine: Engine? = null
    private var conversation: Conversation? = null
    private var asrRecognizer: OfflineRecognizer? = null
    private var tts: TextToSpeech? = null
    private var localTtsReady = false
    private var speechPulse: android.animation.ValueAnimator? = null
    private val visionRecognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    private val imageLabeler by lazy { ImageLabeling.getClient(ImageLabelerOptions.DEFAULT_OPTIONS) }
    @Volatile private var recording = false
    private var audioRecord: AudioRecord? = null
    private var recordingThread: Thread? = null
    private val modelName = "Qwen3-0.6B.litertlm"
    private val modelUrl = "https://huggingface.co/litert-community/Qwen3-0.6B/resolve/main/Qwen3-0.6B.litertlm"
    private val expectedSha256 = "c5f39b4191926786c3e6668b62af4d6eb15248dfc7a5348252a9b406f33f2108"
    private val modelFile by lazy { File(filesDir, modelName) }
    private val prefs by lazy { getSharedPreferences("jarvis_chat", MODE_PRIVATE) }
    private var activeConversationId: String = ""
    private var pendingWakeRecording = false
    private lateinit var recentChatsBox: LinearLayout

    private fun selectedLanguage(): String = prefs.getString("reply_language", "Auto") ?: "Auto"

    private fun systemInstruction() = Contents.of(
        "You are JARVIS, a capable, concise Android phone assistant. Speak naturally, ask useful follow-up questions, and remember the conversation. Never claim you performed a phone action unless the app actually confirms it. You run locally on the user's phone. " +
        when (selectedLanguage()) {
            "English" -> "Reply in English."
            "Persian" -> "Reply in Persian (Farsi), using natural conversational Persian."
            "Hindi" -> "Reply in Hindi."
            "Arabic" -> "Reply in Arabic."
            else -> "Reply in the same language the user uses. If the user switches languages, follow them."
        } + JarvisMemory.contextForAI(this)
    )

    private fun showLanguageDialog() {
        val options = arrayOf("Auto", "English", "Persian", "Hindi", "Arabic")
        val checked = options.indexOf(selectedLanguage()).coerceAtLeast(0)
        android.app.AlertDialog.Builder(this)
            .setTitle("JARVIS language")
            .setSingleChoiceItems(options, checked) { dialog, which ->
                val choice = options[which]
                prefs.edit().putString("reply_language", choice).apply()
                val locale = when (choice) {
                    "Persian" -> Locale("fa")
                    "Hindi" -> Locale("hi")
                    "Arabic" -> Locale("ar")
                    else -> Locale.getDefault()
                }
                val result = tts?.setLanguage(locale) ?: TextToSpeech.LANG_NOT_SUPPORTED
                localTtsReady = result != TextToSpeech.LANG_MISSING_DATA && result != TextToSpeech.LANG_NOT_SUPPORTED
                addBubble("JARVIS", "Language saved. Start a new chat for the AI to apply it from its first reply. Spoken output requires a matching voice installed on Android. Voice recognition currently supports English only.", false)
                dialog.dismiss()
            }
            .setNegativeButton("CANCEL", null)
            .show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(8, 9, 13)
        window.navigationBarColor = Color.rgb(8, 9, 13)
        initializeConversationStore()
        pendingWakeRecording = intent.getBooleanExtra("start_recording", false)
        buildUi()
        restoreMessages()
        refreshRecentChats()
        prompt.setText(intent.getStringExtra("initial_prompt") ?: "")
        tts = TextToSpeech(this, this)
        initializeOfflineSpeechRecognition()
        if (modelFile.exists()) {
            downloadButton.isEnabled = false
            status.text = "● VERIFYING OFFLINE MODEL…"
            worker.execute {
                val valid = verifyModel(modelFile)
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    if (valid) {
                        loadModel()
                    } else {
                        downloadButton.isEnabled = true
                        showModelRequired()
                    }
                }
            }
        } else {
            showModelRequired()
        }
    }

    override fun onInit(result: Int) {
        if (result != TextToSpeech.SUCCESS) {
            localTtsReady = false
            runOnUiThread { status.text = "● LOCAL SPEECH OUTPUT UNAVAILABLE" }
            return
        }
        tts?.setOnUtteranceProgressListener(object : android.speech.tts.UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) { runOnUiThread { stopSpeechPulse() } }
            override fun onError(utteranceId: String?) { runOnUiThread { stopSpeechPulse() } }
        })
        val language = selectedLanguage()
        val locale = when (language) {
            "Persian" -> Locale("fa")
            "Hindi" -> Locale("hi")
            "Arabic" -> Locale("ar")
            else -> Locale.ENGLISH
        }
        val languageResult = tts?.setLanguage(locale) ?: TextToSpeech.LANG_NOT_SUPPORTED
        val voice = tts?.voices?.filter { !it.isNetworkConnectionRequired && it.locale.language == locale.language }?.sortedBy { it.name }?.firstOrNull()
        if (voice != null) tts?.voice = voice
        localTtsReady = languageResult != TextToSpeech.LANG_MISSING_DATA && languageResult != TextToSpeech.LANG_NOT_SUPPORTED
        runOnUiThread {
            status.text = if (localTtsReady) "● LOCAL VOICE READY" else "● TEXT CHAT READY"
            if (!localTtsReady) addBubble("JARVIS", "No offline " + language.lowercase() + " voice is installed. Install it in Android Text-to-speech settings. Voice recognition currently supports English only.", false)
        }
    }

    private fun buildUi() {
        val root = FrameLayout(this).apply { setBackgroundColor(Color.rgb(7, 16, 31)) }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(7, 16, 31))
        }
        root.addView(content, FrameLayout.LayoutParams(-1, -1))

        val toolbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(4), dp(12), dp(4))
        }
        val menu = TextView(this).apply {
            text = "☰"
            textSize = 25f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(235, 235, 235))
            background = roundedBackground(Color.rgb(13, 35, 59), 14)
            setOnClickListener { toggleDrawer() }
        }
        toolbar.addView(menu, LinearLayout.LayoutParams(dp(44), dp(44)))
        val titleColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), 0, 0, 0)
        }
        val title = TextView(this).apply {
            text = "JARVIS"
            textSize = 18f
            setTextColor(Color.rgb(245, 245, 245))
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
        }
        val subtitle = TextView(this).apply {
            text = "PERSONAL AI ASSISTANT"
            textSize = 9f
            letterSpacing = 0.12f
            setTextColor(Color.rgb(150, 170, 166))
        }
        titleColumn.addView(title)
        titleColumn.addView(subtitle)
        toolbar.addView(titleColumn, LinearLayout.LayoutParams(0, -2, 1f))
        val mascot = MiniHeroMascot(this)
        toolbar.addView(mascot, LinearLayout.LayoutParams(dp(42), dp(52)).apply {
            setMargins(0, 0, dp(8), 0)
        })
        val newChat = TextView(this).apply {
            text = "+"
            textSize = 29f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(230, 230, 230))
            background = roundedBackground(Color.rgb(13, 35, 59), 14)
            contentDescription = "New chat"
            setOnClickListener { startNewChat() }
        }
        toolbar.addView(newChat, LinearLayout.LayoutParams(dp(44), dp(44)))
        content.addView(toolbar, LinearLayout.LayoutParams(-1, dp(58)))

        status = TextView(this).apply {
            text = "● INITIALIZING ON THIS PHONE"
            textSize = 10f
            letterSpacing = 0.06f
            setTextColor(Color.rgb(74, 190, 255))
            setPadding(dp(18), 0, dp(18), dp(7))
        }
        content.addView(status, LinearLayout.LayoutParams(-1, dp(24)))

        scroll = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        messagesBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(18), dp(16), dp(18))
        }
        emptyState = TextView(this).apply {
            text = "What can I help with?\n\nAsk anything, or use the microphone to talk to JARVIS."
            textSize = 19f
            gravity = Gravity.CENTER
            setLineSpacing(dp(5).toFloat(), 1f)
            setTextColor(Color.rgb(190, 194, 194))
            setPadding(dp(24), dp(40), dp(24), dp(40))
        }
        messagesBox.addView(emptyState, LinearLayout.LayoutParams(-1, dp(280)))
        scroll.addView(messagesBox)
        content.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        downloadButton = Button(this).apply {
            text = "Download offline AI  ·  about 614 MB"
            isAllCaps = false
            textSize = 13f
            setTextColor(Color.WHITE)
            background = roundedBackground(Color.rgb(0, 145, 255), 18)
            setOnClickListener { downloadModel() }
        }
        val downloadParams = LinearLayout.LayoutParams(-1, dp(48)).apply {
            setMargins(dp(14), dp(4), dp(14), dp(8))
        }
        content.addView(downloadButton, downloadParams)

        val composer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(5), dp(7), dp(5))
            background = roundedBackground(Color.rgb(13, 35, 59), 24)
        }
        prompt = EditText(this).apply {
            hint = "Message JARVIS"
            setTextColor(Color.rgb(240, 240, 240))
            setHintTextColor(Color.rgb(157, 157, 157))
            textSize = 16f
            minLines = 1
            maxLines = 5
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            imeOptions = EditorInfo.IME_ACTION_SEND
            setPadding(dp(12), dp(8), dp(8), dp(8))
            background = null
            setOnEditorActionListener { _, action, _ ->
                if (action == EditorInfo.IME_ACTION_SEND) { sendMessage(); true } else false
            }
        }
        composer.addView(prompt, LinearLayout.LayoutParams(0, -2, 1f))
        micButton = Button(this).apply {
            text = "🎙"
            textSize = 17f
            isAllCaps = false
            setPadding(0, 0, 0, 0)
            background = roundedBackground(Color.rgb(18, 55, 86), 22)
            contentDescription = "Talk to JARVIS"
            setOnClickListener {
                if (tts?.isSpeaking == true) {
                    tts?.stop()
                    stopSpeechPulse()
                    status.text = "● SPEECH INTERRUPTED"
                }
                toggleRecording()
            }
        }
        composer.addView(micButton, LinearLayout.LayoutParams(dp(44), dp(44)).apply {
            setMargins(dp(4), 0, dp(4), 0)
        })
        sendButton = Button(this).apply {
            text = "↑"
            textSize = 23f
            isAllCaps = false
            setPadding(0, 0, 0, dp(3))
            setTextColor(Color.WHITE)
            background = roundedBackground(Color.rgb(0, 145, 255), 22)
            contentDescription = "Send message"
            setOnClickListener { sendMessage() }
        }
        composer.addView(sendButton, LinearLayout.LayoutParams(dp(44), dp(44)))
        val composerParams = LinearLayout.LayoutParams(-1, -2).apply {
            setMargins(dp(12), dp(6), dp(12), dp(4))
        }
        content.addView(composer, composerParams)

        val footer = TextView(this).apply {
            text = "JARVIS runs on your phone  ·  Offline after model download"
            textSize = 10f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(135, 135, 135))
            setPadding(0, dp(2), 0, dp(7))
        }
        content.addView(footer, LinearLayout.LayoutParams(-1, dp(22)))

        drawerScrim = View(this).apply {
            setBackgroundColor(0x99000000.toInt())
            visibility = View.GONE
            setOnClickListener { closeDrawer() }
        }
        root.addView(drawerScrim, FrameLayout.LayoutParams(-1, -1))
        drawerPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(22), dp(18), dp(18))
            setBackgroundColor(Color.rgb(23, 23, 23))
            elevation = dp(16).toFloat()
            visibility = View.GONE
        }
        val drawerBrand = TextView(this).apply {
            text = "JARVIS"
            textSize = 23f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.rgb(240, 240, 240))
        }
        drawerPanel.addView(drawerBrand)
        val drawerTag = TextView(this).apply {
            text = "YOUR PRIVATE, ON-DEVICE ASSISTANT"
            textSize = 9f
            letterSpacing = 0.1f
            setTextColor(Color.rgb(74, 190, 255))
            setPadding(0, dp(3), 0, dp(24))
        }
        drawerPanel.addView(drawerTag)
        drawerPanel.addView(drawerAction("＋   New chat") { startNewChat() })
        val recentLabel = TextView(this).apply {
            text = "RECENT"
            textSize = 10f
            letterSpacing = 0.12f
            setTextColor(Color.rgb(145, 145, 145))
            setPadding(dp(8), dp(24), 0, dp(8))
        }
        drawerPanel.addView(recentLabel)
        recentChatsBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val recentScroll = ScrollView(this).apply {
            isFillViewport = false
            addView(recentChatsBox)
        }
        drawerPanel.addView(recentScroll, LinearLayout.LayoutParams(-1, 0, 1f))
        drawerPanel.addView(drawerAction("＋   New chat") { startNewChat() })
        drawerPanel.addView(drawerAction("Camera vision  ·  read text") { closeDrawer(); openVisionCamera() })
        drawerPanel.addView(drawerAction("Language & voice  ·  " + selectedLanguage()) { showLanguageDialog() })
        drawerPanel.addView(drawerAction("Clear current chat") { clearCurrentChat() })
        drawerPanel.addView(drawerAction("About JARVIS") {
            closeDrawer()
            android.app.AlertDialog.Builder(this)
                .setTitle("JARVIS · On-device AI")
                .setMessage("The AI model and speech features are designed to run locally on this phone. Internet is only needed to download the model and updates.")
                .setPositiveButton("OK", null)
                .show()
        })
        val localNote = TextView(this).apply {
            text = "LOCAL CHAT  ·  NO API KEY"
            textSize = 9f
            setTextColor(Color.rgb(74, 190, 255))
            setPadding(dp(8), dp(14), 0, dp(8))
        }
        drawerPanel.addView(localNote)
        root.addView(drawerPanel, FrameLayout.LayoutParams(dp(292), -1, Gravity.START))
        setContentView(root)
    }

    private fun drawerAction(label: String, action: () -> Unit): TextView =
        TextView(this).apply {
            text = label
            textSize = 15f
            setTextColor(Color.rgb(225, 225, 225))
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), 0, dp(12), 0)
            background = roundedBackground(Color.rgb(38, 38, 38), 12)
            setOnClickListener { action() }
            layoutParams = LinearLayout.LayoutParams(-1, dp(48)).apply {
                setMargins(0, dp(4), 0, dp(4))
            }
        }

    private fun roundedBackground(color: Int, radiusDp: Int): android.graphics.drawable.GradientDrawable =
        android.graphics.drawable.GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radiusDp).toFloat()
        }

    private fun toggleDrawer() {
        val open = drawerPanel.visibility != View.VISIBLE
        drawerPanel.visibility = if (open) View.VISIBLE else View.GONE
        drawerScrim.visibility = if (open) View.VISIBLE else View.GONE
    }

    private fun closeDrawer() {
        drawerPanel.visibility = View.GONE
        drawerScrim.visibility = View.GONE
    }

    private fun allConversations(): JSONArray =
        try { JSONArray(prefs.getString("conversations", "[]")) } catch (_: Exception) { JSONArray() }

    private fun findConversation(id: String, all: JSONArray = allConversations()): JSONObject? {
        for (i in 0 until all.length()) {
            val item = all.optJSONObject(i) ?: continue
            if (item.optString("id") == id) return item
        }
        return null
    }

    private fun currentMessages(): JSONArray =
        findConversation(activeConversationId)?.optJSONArray("messages") ?: JSONArray()

    private fun saveConversationStore(all: JSONArray) {
        val active = findConversation(activeConversationId, all)?.optJSONArray("messages") ?: JSONArray()
        prefs.edit()
            .putString("conversations", all.toString())
            .putString("active_conversation_id", activeConversationId)
            .putString("messages", active.toString())
            .apply()
    }

    private fun initializeConversationStore() {
        val all = allConversations()
        val storedId = prefs.getString("active_conversation_id", "") ?: ""
        if (all.length() == 0) {
            val legacy = try { JSONArray(prefs.getString("messages", "[]")) } catch (_: Exception) { JSONArray() }
            activeConversationId = java.util.UUID.randomUUID().toString()
            all.put(JSONObject()
                .put("id", activeConversationId)
                .put("title", conversationTitle(legacy))
                .put("updated", System.currentTimeMillis())
                .put("messages", legacy))
            saveConversationStore(all)
        } else {
            activeConversationId = if (findConversation(storedId, all) != null) storedId
                else all.optJSONObject(all.length() - 1)?.optString("id").orEmpty()
            if (activeConversationId.isEmpty()) {
                activeConversationId = java.util.UUID.randomUUID().toString()
                all.put(JSONObject().put("id", activeConversationId).put("title", "New chat")
                    .put("updated", System.currentTimeMillis()).put("messages", JSONArray()))
            }
            saveConversationStore(all)
        }
    }

    private fun conversationTitle(messages: JSONArray): String {
        for (i in 0 until messages.length()) {
            val item = messages.optJSONObject(i) ?: continue
            if (item.optString("role") == "user") {
                val title = item.optString("text").replace(Regex("\\\\s+"), " ").trim()
                if (title.isNotEmpty()) return if (title.length >  thirtyTwo()) title.take(thirtyTwo() - 1) + "…" else title
            }
        }
        return "New chat"
    }

    private fun thirtyTwo() = 32

    private fun refreshRecentChats() {
        if (!::recentChatsBox.isInitialized) return
        recentChatsBox.removeAllViews()
        val all = allConversations()
        val entries = (0 until all.length()).mapNotNull { all.optJSONObject(it) }
            .sortedByDescending { it.optLong("updated", 0L) }
            .take(12)
        for (item in entries) {
            val id = item.optString("id")
            val title = item.optString("title", "New chat").ifBlank { "New chat" }
            val row = drawerAction(if (id == activeConversationId) "●  $title" else title) {
                selectConversation(id)
            }
            if (id == activeConversationId) row.setTextColor(Color.rgb(137, 210, 190))
            recentChatsBox.addView(row)
        }
        if (entries.isEmpty()) recentChatsBox.addView(drawerAction("No saved chats yet") { closeDrawer() })
    }

    private fun createEmptyConversation(): String {
        val all = allConversations()
        val id = java.util.UUID.randomUUID().toString()
        all.put(JSONObject().put("id", id).put("title", "New chat")
            .put("updated", System.currentTimeMillis()).put("messages", JSONArray()))
        while (all.length() > 12) all.remove(0)
        activeConversationId = id
        saveConversationStore(all)
        refreshRecentChats()
        return id
    }

    private fun resetMessageView() {
        messagesBox.removeAllViews()
        messagesBox.addView(emptyState, LinearLayout.LayoutParams(-1, dp(280)))
    }

    private fun messagesToModel(messages: JSONArray): List<Message> {
        val result = ArrayList<Message>()
        for (i in 0 until messages.length()) {
            val item = messages.optJSONObject(i) ?: continue
            val body = item.optString("text")
            if (body.isBlank()) continue
            result.add(if (item.optString("role") == "user") Message.user(body) else Message.model(body))
        }
        return if (result.isEmpty()) listOf(Message.user("Start a new conversation."), Message.model("JARVIS is ready.")) else result
    }

    private fun startNewChat() {
        closeDrawer()
        createEmptyConversation()
        resetMessageView()
        val activeEngine = engine
        if (activeEngine == null) {
            try { conversation?.close() } catch (_: Exception) {}
            conversation = null
            status.text = "● DOWNLOAD OR LOAD THE OFFLINE MODEL"
            return
        }
        sendButton.isEnabled = false
        status.text = "● STARTING NEW CONVERSATION"
        worker.execute {
            try {
                val next = activeEngine.createConversation(
                    ConversationConfig(systemInstruction = systemInstruction(),
                        initialMessages = listOf(Message.user("Start a new conversation."), Message.model("JARVIS is ready.")))
                )
                val previous = conversation
                conversation = next
                try { previous?.close() } catch (_: Exception) {}
                runOnUiThread {
                    status.text = "● OFFLINE AI READY  /  ON THIS PHONE"
                    sendButton.isEnabled = true
                }
            } catch (e: Exception) {
                runOnUiThread {
                    status.text = "● COULD NOT START NEW CHAT"
                    sendButton.isEnabled = true
                }
            }
        }
    }

    private fun clearCurrentChat() {
        val item = findConversation(activeConversationId) ?: return
        item.put("messages", JSONArray())
        item.put("title", "New chat")
        item.put("updated", System.currentTimeMillis())
        val all = allConversations()
        saveConversationStore(all)
        refreshRecentChats()
        resetMessageView()
        val activeEngine = engine ?: run {
            try { conversation?.close() } catch (_: Exception) {}
            conversation = null
            return
        }
        sendButton.isEnabled = false
        worker.execute {
            try {
                val next = activeEngine.createConversation(ConversationConfig(
                    systemInstruction = systemInstruction(),
                    initialMessages = listOf(Message.user("Start a new conversation."), Message.model("JARVIS is ready."))
                ))
                val previous = conversation
                conversation = next
                try { previous?.close() } catch (_: Exception) {}
                runOnUiThread { sendButton.isEnabled = true; status.text = "● OFFLINE AI READY" }
            } catch (_: Exception) {
                runOnUiThread { sendButton.isEnabled = true; status.text = "● COULD NOT CLEAR CHAT" }
            }
        }
    }

    private fun selectConversation(id: String) {
        if (id == activeConversationId) { closeDrawer(); return }
        val all = allConversations()
        val selected = findConversation(id, all) ?: return
        activeConversationId = id
        saveConversationStore(all)
        closeDrawer()
        resetMessageView()
        val messages = selected.optJSONArray("messages") ?: JSONArray()
        for (i in 0 until messages.length()) {
            val item = messages.optJSONObject(i) ?: continue
            val role = item.optString("role")
            addBubble(if (role == "user") "YOU" else "JARVIS", item.optString("text"), role == "user")
        }
        refreshRecentChats()
        val activeEngine = engine ?: run {
            status.text = "● DOWNLOAD OR LOAD THE OFFLINE MODEL"
            return
        }
        sendButton.isEnabled = false
        status.text = "● RESTORING CONVERSATION"
        worker.execute {
            try {
                val next = activeEngine.createConversation(ConversationConfig(
                    systemInstruction = systemInstruction(),
                    initialMessages = messagesToModel(messages)
                ))
                val previous = conversation
                conversation = next
                try { previous?.close() } catch (_: Exception) {}
                runOnUiThread { sendButton.isEnabled = true; status.text = "● OFFLINE AI READY" }
            } catch (e: Exception) {
                runOnUiThread { sendButton.isEnabled = true; status.text = "● COULD NOT RESTORE CHAT" }
            }
        }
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
                runOnUiThread {
                    status.text = "● OFFLINE SPEECH RECOGNITION READY"
                    if (pendingWakeRecording) {
                        pendingWakeRecording = false
                        toggleRecording()
                    }
                }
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
                        if (count < 0) {
                            if (recording) error("Microphone read failed ($count)") else break
                        }
                        if (count > 0) {
                            for (i in 0 until count) collected.add(buffer[i] / 32768.0f)
                        }
                        if (collected.size >= SAMPLE_RATE * 45) {
                            recording = false
                            break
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
                    runCatching { recorder.stop() }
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

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra("start_recording", false)) {
            pendingWakeRecording = true
            if (asrRecognizer != null) {
                pendingWakeRecording = false
                toggleRecording()
            }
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

    private fun openVisionCamera() {
        try {
            val capture = Intent(MediaStore.ACTION_IMAGE_CAPTURE)
            if (capture.resolveActivity(packageManager) == null) {
                addBubble("JARVIS", "No camera app is available on this phone.", false)
                return
            }
            startActivityForResult(capture, REQUEST_VISION_CAMERA)
        } catch (e: Exception) {
            addBubble("JARVIS", "I couldn't open the camera: ${e.message ?: "camera unavailable"}", false)
        }
    }

    @Deprecated("Camera capture result")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_VISION_CAMERA) return
        if (resultCode != Activity.RESULT_OK) { addBubble("JARVIS", "Camera capture cancelled.", false); return }
        val bitmap = data?.extras?.get("data") as? Bitmap
        if (bitmap == null) { addBubble("JARVIS", "The camera returned no image. Try again.", false); return }
        status.text = "● ANALYZING IMAGE ON DEVICE…"
        val image = InputImage.fromBitmap(bitmap, 0)
        imageLabeler.process(image).addOnSuccessListener { labels ->
            val descriptions = labels.filter { it.confidence >= 0.45f }.sortedByDescending { it.confidence }.take(6).joinToString(", ") { it.text + " (" + (it.confidence * 100).toInt() + "%)" }
            visionRecognizer.process(image).addOnSuccessListener { result ->
                val recognized = result.text.trim()
                val summary = buildString {
                    if (descriptions.isNotBlank()) append("Detected objects/scenes: ").append(descriptions)
                    if (recognized.isNotBlank()) { if (isNotEmpty()) append("\n"); append("Text found: ").append(recognized) }
                }
                if (summary.isBlank()) { addBubble("JARVIS", "I analyzed the image but found no clear objects or readable text. Try a brighter, closer photo.", false); status.text = "● OFFLINE AI READY" }
                else { addBubble("JARVIS VISION", summary, false); prompt.setText("Analyze this camera image using these on-device results. Describe the likely scene and explain any text.\n" + summary); prompt.setSelection(prompt.text.length); status.text = "● IMAGE ANALYZED LOCALLY — READY TO ASK" }
                bitmap.recycle()
            }.addOnFailureListener { error ->
                addBubble("JARVIS", "Text recognition failed: " + (error.message ?: "unknown error") + ". Object labels: " + descriptions.ifBlank { "none" }, false)
                status.text = "● OFFLINE AI READY"; bitmap.recycle()
            }
        }.addOnFailureListener { error ->
            visionRecognizer.process(image).addOnSuccessListener { result ->
                addBubble("JARVIS VISION", "Object labeling unavailable: " + (error.message ?: "unknown error") + "\nText found: " + result.text.trim().ifBlank { "none" }, false)
                status.text = "● IMAGE ANALYZED LOCALLY"; bitmap.recycle()
            }.addOnFailureListener { addBubble("JARVIS", "On-device image analysis failed.", false); status.text = "● OFFLINE AI READY"; bitmap.recycle() }
        }
    }

    private fun startSpeechPulse() {
        speechPulse?.cancel()
        speechPulse = android.animation.ValueAnimator.ofFloat(0.48f, 1f).apply {
            duration = 620L
            repeatMode = android.animation.ValueAnimator.REVERSE
            repeatCount = android.animation.ValueAnimator.INFINITE
            addUpdateListener { micButton.alpha = it.animatedValue as Float }
            start()
        }
    }

    private fun stopSpeechPulse() {
        speechPulse?.cancel()
        speechPulse = null
        if (::micButton.isInitialized) micButton.alpha = 1f
    }

    private fun speak(text: String) {
        if (localTtsReady) {
            startSpeechPulse()
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jarvis-${System.currentTimeMillis()}")
        }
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
                    systemInstruction = systemInstruction(),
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

    private fun routePhoneCommand(text: String): Boolean {
        val value = text.trim().lowercase(Locale.ROOT)
        // Reuse the dashboard's tested phrase normalizer so natural-language
        // device questions work from chat as well as from the command screen.
        val normalized = JarvisBrain.normalize(text).trim().lowercase(Locale.ROOT)
        val directCommands = setOf(
            "battery", "cpu", "memory", "network", "home", "back", "recent",
            "notifications", "quick settings", "lock screen", "flashlight on",
            "flashlight off", "volume up", "volume down", "mute", "brightness up",
            "brightness down", "time", "date"
        )
        val actions = listOf("open ", "launch ", "start ", "go home", "go back", "take me home",
            "lock my phone", "lock screen", "show notifications", "open notifications",
            "open quick settings", "show quick settings", "turn on ", "turn off ", "switch on ",
            "switch off ", "increase volume", "decrease volume", "turn volume ", "make it louder",
            "make it quieter", "increase brightness", "lower brightness", "dim the screen",
            "make screen brighter", "read screen", "take screenshot", "screenshot", "tap ",
            "swipe ", "click ", "type ", "call ", "text ", "sms ", "set alarm", "set timer",
            "start timer", "search ", "open settings", "settings", "do not disturb",
            "battery ", "battery?", "cpu ", "ram ", "memory ", "network ", "internet ",
            "wifi ", "wi-fi ", "bluetooth ", "airplane ", "flashlight ", "torch ",
            "volume up", "volume down", "mute ", "brightness ", "what time", "tell me the time",
            "what's the time", "what is the time", "what day is it", "what's today's date",
            "what is today's date", "tell me the date")
        val automation = value.startsWith("remind me to ") || value.startsWith("every day at ") ||
            value == "list reminders" || value == "show reminders" || value == "my reminders" ||
            value == "cancel reminders" || value == "cancel all reminders"
        if (!automation && normalized !in directCommands && actions.none { value.startsWith(it) }) return false
        startActivity(android.content.Intent(this, MainActivity::class.java)
            .putExtra("jarvis_command", text))
        return true
    }

    private fun sendMessage() {
        val text = prompt.text.toString().trim()
        if (text.isEmpty()) return
        prompt.setText("")
        addBubble("YOU", text, true)
        saveMessage("user", text)
        val lower = text.lowercase(Locale.ROOT)
        if (lower.startsWith("remember that ") || lower.startsWith("remember ")) {
            val note = text.substring(if (lower.startsWith("remember that ")) 14 else 9).trim()
            val count = JarvisMemory.add(this, note)
            val reply = if (note.isEmpty()) "Tell me what you want me to remember." else "Saved. I now have $count memories. I'll use them in new chats."
            addBubble("JARVIS", reply, false); saveMessage("assistant", reply); speak(reply); return
        }
        if (lower == "what do you remember" || lower == "memory") {
            val notes = JarvisMemory.get(this)
            val reply = if (notes.isEmpty()) "I don't have saved memories yet. Say: remember that followed by a note."
                else "I remember " + notes.size + " note(s): " + notes.joinToString("; ")
            addBubble("JARVIS", reply, false); saveMessage("assistant", reply); speak(reply); return
        }
        if (lower == "forget memory" || lower == "clear memory" || lower == "forget everything") {
            JarvisMemory.clear(this); val reply = "All saved memories cleared."
            addBubble("JARVIS", reply, false); saveMessage("assistant", reply); speak(reply); return
        }
        if (routePhoneCommand(text)) {
            val reply = "Sending that request to Android phone controls. Some actions require Accessibility or Android permissions."
            addBubble("JARVIS", reply, false); saveMessage("assistant", reply); speak(reply); return
        }
        val active = conversation
        if (active == null) {
            addBubble("JARVIS", "Install the offline AI model first using the download button above.", false)
            return
        }
        sendButton.isEnabled = false
        status.text = "● THINKING ON DEVICE…"
        worker.execute {
            try {
                val memoryContext = JarvisMemory.contextForAI(this)
                val answer = active.sendMessage(if (memoryContext.isEmpty()) text else memoryContext + "\n\nCurrent user message: " + text).toString().trim()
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
        if (emptyState.parent === messagesBox) messagesBox.removeView(emptyState)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = if (fromUser) Gravity.END else Gravity.START
            setPadding(0, dp(7), 0, dp(7))
        }
        if (fromUser) {
            val bubble = TextView(this).apply {
                text = body
                textSize = 16f
                setTextColor(Color.rgb(240, 240, 240))
                setPadding(dp(15), dp(11), dp(15), dp(11))
                background = roundedBackground(Color.rgb(13, 35, 59), 20)
                maxWidth = (resources.displayMetrics.widthPixels * 0.78f).toInt()
                setTextIsSelectable(true)
            }
            row.addView(bubble, LinearLayout.LayoutParams(-2, -2))
        } else {
            val avatar = TextView(this).apply {
                text = "J"
                textSize = 16f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setTextColor(Color.rgb(235, 250, 247))
                background = roundedBackground(Color.rgb(0, 93, 155), 18)
            }
            row.addView(avatar, LinearLayout.LayoutParams(dp(34), dp(34)).apply {
                setMargins(0, dp(1), dp(11), 0)
            })
            val answerColumn = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            val name = TextView(this).apply {
                text = "JARVIS"
                textSize = 11f
                letterSpacing = 0.08f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.rgb(74, 190, 255))
                setPadding(0, 0, 0, dp(5))
            }
            val answer = TextView(this).apply {
                text = body
                textSize = 16f
                setTextColor(Color.rgb(236, 236, 236))
                setLineSpacing(dp(3).toFloat(), 1f)
                setTextIsSelectable(true)
            }
            answerColumn.addView(name)
            answerColumn.addView(answer)
            row.addView(answerColumn, LinearLayout.LayoutParams(0, -2, 1f))
        }
        messagesBox.addView(row, LinearLayout.LayoutParams(-1, -2))
        scroll.post { scroll.fullScroll(ScrollView.FOCUS_DOWN) }
    }

    private fun saveMessage(role: String, text: String) {
        val all = allConversations()
        val item = findConversation(activeConversationId, all) ?: JSONObject().apply {
            put("id", activeConversationId)
            put("title", "New chat")
            put("updated", System.currentTimeMillis())
            put("messages", JSONArray())
            all.put(this)
        }
        val array = item.optJSONArray("messages") ?: JSONArray()
        array.put(JSONObject().put("role", role).put("text", text))
        while (array.length() > 40) array.remove(0)
        item.put("messages", array)
        item.put("updated", System.currentTimeMillis())
        if (role == "user" && item.optString("title") == "New chat") item.put("title", conversationTitle(array))
        saveConversationStore(all)
        refreshRecentChats()
    }

    private fun restoreMessages() {
        val array = currentMessages()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val role = item.optString("role")
            addBubble(if (role == "user") "YOU" else "JARVIS", item.optString("text"), role == "user")
        }
    }

    private fun readHistoryForContext(): List<Message> {
        val array = currentMessages()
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
        stopSpeechPulse()
        runCatching { visionRecognizer.close() }
        runCatching { imageLabeler.close() }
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
