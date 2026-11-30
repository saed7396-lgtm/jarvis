package com.example

import android.app.Application
import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.ai.AiEngineRouter
import com.example.ai.OfflineMediaPipeEngine
import com.example.ai.OfflineModelManager
import com.example.ai.OnlineGeminiEngine
import com.example.ai.OnlineHealthState
import com.example.ai.RoutableAiEngine
import com.example.controls.ControlActionResult
import com.example.controls.PhoneControlManager
import com.example.core.diagnostics.DiagnosticCategory
import com.example.core.diagnostics.DiagnosticsTracker
import com.example.data.local.AiEngineMode
import com.example.data.local.ChatMessageEntity
import com.example.data.local.JarvisDatabase
import com.example.data.local.JarvisRepository
import com.example.data.local.JarvisSettings
import com.example.data.local.SettingsRepository
import com.example.reminders.ReminderScheduler
import com.example.reminders.RoutineExecutor
import com.example.ui.ChatStreamingState
import com.example.ui.JarvisViewModel
import com.example.voice.AudioOwner
import com.example.voice.AudioSessionCoordinator
import com.example.voice.AudioSessionState
import com.example.voice.SpeechInputController
import com.example.voice.SpeechInputState
import com.example.voice.SpeechOutputController
import com.example.voice.TtsState
import com.example.voice.WakeWordEventBus
import com.example.voice.WakeWordManager
import com.example.voice.WakeWordStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.atomic.AtomicReference

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AudioSessionAndDiagnosticsTest {

    private class FakeSpeechInput : SpeechInputController {
        private val _state = MutableStateFlow<SpeechInputState>(SpeechInputState.Idle)
        override val state: StateFlow<SpeechInputState> = _state.asStateFlow()
        var startCount = 0
        var lastUseOfflineVosk: Boolean? = null
        var audioWasActiveAtStart = false

        override fun isRecognitionAvailable(): Boolean = true
        override fun hasRecordAudioPermission(): Boolean = true
        override fun startListening(languageTag: String, useOfflineVosk: Boolean, voskModelPath: String?) {
            startCount++
            lastUseOfflineVosk = useOfflineVosk
            audioWasActiveAtStart = WakeWordEventBus.isAudioActive()
            _state.value = SpeechInputState.Listening(isOfflineVosk = useOfflineVosk)
        }
        override fun stopListening() { _state.value = SpeechInputState.Processing() }
        override fun cancel() { _state.value = SpeechInputState.Idle }
        override fun resetToIdle() { _state.value = SpeechInputState.Idle }
        override fun destroy() { _state.value = SpeechInputState.Idle }
    }

    private class FakeSpeechOutput : SpeechOutputController {
        private val _state = MutableStateFlow(TtsState(isInitialized = true, isInitializing = false))
        override val state: StateFlow<TtsState> = _state.asStateFlow()
        private val _finished = MutableSharedFlow<Unit>(extraBufferCapacity = 8)
        override val speechFinishedEvents: SharedFlow<Unit> = _finished.asSharedFlow()
        var speakCount = 0
        var audioWasActiveWhenSpeakStarted = false

        override fun speak(text: String, speechRate: Float, languageTag: String, preferredVoiceName: String?) {
            speakCount++
            audioWasActiveWhenSpeakStarted = WakeWordEventBus.isAudioActive()
            _state.value = _state.value.copy(isSpeaking = true)
        }
        override fun stop() {
            val was = _state.value.isSpeaking
            _state.value = _state.value.copy(isSpeaking = false)
            if (was) _finished.tryEmit(Unit)
        }
        fun finishSpeaking() {
            _state.value = _state.value.copy(isSpeaking = false)
            _finished.tryEmit(Unit)
        }
        override fun shutdown() { _state.value = TtsState(isInitialized = false, isInitializing = false) }
    }

    private class FakeRoutableEngine(
        override val engineLabel: String,
        private val available: Boolean = true,
        private val replyChunks: List<String> = listOf("Online response."),
        private val delayPerChunkMs: Long = 0L
    ) : RoutableAiEngine {
        override fun isAvailableNow(): Boolean = available
        override fun streamResponse(
            prompt: String,
            history: List<ChatMessageEntity>,
            systemPrompt: String
        ): Flow<String> = flow {
            val sb = StringBuilder()
            for (c in replyChunks) {
                if (delayPerChunkMs > 0) delay(delayPerChunkMs)
                sb.append(c)
                emit(sb.toString())
            }
        }
    }

    private fun createValidTempVoskDir(): File {
        val dir = File(ApplicationProvider.getApplicationContext<Context>().filesDir, "test_vosk_model_${System.nanoTime()}")
        File(dir, "am").mkdirs()
        File(dir, "conf").mkdirs()
        File(dir, "am/final.mdl").writeText("stub")
        File(dir, "conf/model.conf").writeText("stub")
        dir.deleteOnExit()
        return dir
    }

    private fun TestScope.awaitChatCondition(timeoutMs: Long = 4000L, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!condition() && System.currentTimeMillis() < deadline) {
            runCurrent()
            if (!condition()) {
                Thread.sleep(15)
            }
        }
        runCurrent()
    }

    @Before
    fun resetBusBefore() {
        WakeWordEventBus.resetForTest()
    }

    @After
    fun resetBusAfter() {
        WakeWordEventBus.resetForTest()
    }

    @Test
    fun `full wake word to command to TTS to wake word restart sequence maintains single audio owner`() = runTest {
        val app = ApplicationProvider.getApplicationContext<Application>()
        Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.RECORD_AUDIO)
        val voskDir = createValidTempVoskDir()
        val scope = TestScope(UnconfinedTestDispatcher(testScheduler))
        val settingsRepo = SettingsRepository(
            PreferenceDataStoreFactory.create(scope = scope) {
                File.createTempFile("handoff_prefs", ".preferences_pb").apply { deleteOnExit() }
            }
        )
        val modelMgr = OfflineModelManager(app, settingsRepo)
        val wakeWordManager = WakeWordManager(app, modelMgr)
        val fakeInput = FakeSpeechInput()
        val fakeOutput = FakeSpeechOutput()
        val diagnostics = DiagnosticsTracker(app)

        var currentSettings = JarvisSettings(wakeWordEnabled = true, wakeWordModelPath = voskDir.absolutePath)
        val coordinator = AudioSessionCoordinator(
            scope = scope,
            wakeWordManager = wakeWordManager,
            speechInput = fakeInput,
            speechOutput = fakeOutput,
            settingsProvider = { currentSettings },
            onWakeWordPersistenceSync = { enabled -> currentSettings = currentSettings.copy(wakeWordEnabled = enabled) },
            diagnostics = diagnostics
        )

        // 1. Wake-word active
        WakeWordEventBus.markAudioAcquired()
        WakeWordEventBus.updateStatus(WakeWordStatus.Listening)
        scope.runCurrent()
        assertEquals(AudioSessionState.WAKE_WORD_LISTENING, coordinator.sessionState.value)
        assertEquals(AudioOwner.WAKE_WORD_AUDIO_RECORD, coordinator.getCurrentAudioOwner())

        // 2. Wake-word fires & duplicate detection while gate held is rejected
        assertTrue(WakeWordEventBus.emitDetection("hey jarvis"))
        assertFalse(WakeWordEventBus.emitDetection("hey jarvis"))
        scope.runCurrent()

        // SpeechRecognizer MUST NOT start until AudioRecord releases
        assertEquals(0, fakeInput.startCount)
        assertEquals(AudioSessionState.WAKE_WORD_STOPPING, coordinator.sessionState.value)

        // 3. Release wake-word audio -> SpeechRecognizer starts exclusively
        WakeWordEventBus.markAudioReleased()
        scope.runCurrent()
        assertEquals(1, fakeInput.startCount)
        assertFalse(fakeInput.audioWasActiveAtStart)
        assertEquals(AudioSessionState.COMMAND_LISTENING, coordinator.sessionState.value)
        assertEquals(AudioOwner.SPEECH_RECOGNIZER, coordinator.getCurrentAudioOwner())

        // 4. Command processing -> TTS response
        fakeInput.cancel()
        coordinator.speakResponse("System online.", 1.0f, "en-US", null)
        scope.runCurrent()
        assertEquals(AudioSessionState.TTS_SPEAKING, coordinator.sessionState.value)
        assertEquals(AudioOwner.TTS_SPEAKER, coordinator.getCurrentAudioOwner())
        assertEquals(1, fakeOutput.speakCount)
        assertFalse(fakeOutput.audioWasActiveWhenSpeakStarted)

        // Wake-word cannot be listening while TTS is speaking
        assertFalse(WakeWordEventBus.isAudioActive())

        // 5. TTS finishes -> wake-word restarts when still enabled and in foreground
        fakeOutput.finishSpeaking()
        scope.runCurrent()
        assertTrue(
            coordinator.sessionState.value == AudioSessionState.WAKE_WORD_STARTING ||
                coordinator.sessionState.value == AudioSessionState.WAKE_WORD_RESTARTING
        )
        assertTrue(currentSettings.wakeWordEnabled)
    }

    @Test
    fun `TTS waits until active wake word audio is fully released before speaking`() = runTest {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val scope = TestScope(UnconfinedTestDispatcher(testScheduler))
        val settingsRepo = SettingsRepository(
            PreferenceDataStoreFactory.create(scope = scope) {
                File.createTempFile("tts_wait_prefs", ".preferences_pb").apply { deleteOnExit() }
            }
        )
        val wakeWordManager = WakeWordManager(app, OfflineModelManager(app, settingsRepo))
        val fakeInput = FakeSpeechInput()
        val fakeOutput = FakeSpeechOutput()

        val coordinator = AudioSessionCoordinator(
            scope = scope,
            wakeWordManager = wakeWordManager,
            speechInput = fakeInput,
            speechOutput = fakeOutput,
            settingsProvider = { JarvisSettings(wakeWordEnabled = false) },
            onWakeWordPersistenceSync = {}
        )

        WakeWordEventBus.markAudioAcquired()
        WakeWordEventBus.updateStatus(WakeWordStatus.Listening)
        scope.runCurrent()

        coordinator.speakResponse("Good morning.", 1.0f, "en-US", null)
        scope.runCurrent()

        // Must NOT start TTS while wake-word AudioRecord is active
        assertEquals(0, fakeOutput.speakCount)
        assertEquals(AudioSessionState.WAKE_WORD_STOPPING, coordinator.sessionState.value)

        // Release AudioRecord -> TTS begins cleanly
        WakeWordEventBus.markAudioReleased()
        scope.runCurrent()
        assertEquals(1, fakeOutput.speakCount)
        assertFalse(fakeOutput.audioWasActiveWhenSpeakStarted)
        assertEquals(AudioSessionState.TTS_SPEAKING, coordinator.sessionState.value)

        fakeOutput.finishSpeaking()
        scope.runCurrent()
        assertEquals(AudioSessionState.DISABLED, coordinator.sessionState.value)
        assertEquals(AudioOwner.NONE, coordinator.getCurrentAudioOwner())
    }

    @Test
    fun `chat send recovers cleanly without freezing if Room database fails`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val app = ApplicationProvider.getApplicationContext<Application>()
        val settingsRepo = SettingsRepository(
            PreferenceDataStoreFactory.create(scope = this) {
                File.createTempFile("dbfail_prefs", ".preferences_pb").apply { deleteOnExit() }
            }
        )
        val db = Room.inMemoryDatabaseBuilder(app, JarvisDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val diagnostics = DiagnosticsTracker(app)
            diagnostics.clearDiagnostics()
            val settingsRef = AtomicReference(JarvisSettings(aiEngineMode = AiEngineMode.ONLINE, ttsEnabled = false))
            val repo = JarvisRepository(db)
            val modelMgr = OfflineModelManager(app, settingsRepo, diagnostics)
            val onlineEngine = OnlineGeminiEngine(app, diagnostics) { settingsRef.get().onlineModelId }
            val offlineEngine = OfflineMediaPipeEngine(app, { settingsRef.get() }, settingsRepo, diagnostics)
            val router = AiEngineRouter(
                onlineEngine = FakeRoutableEngine("Online (gemini-3.8-flash)", available = true, replyChunks = listOf("Answer even without DB.")),
                offlineEngine = offlineEngine,
                settingsProvider = { settingsRef.get() }
            )
            val controls = PhoneControlManager(app)
            val vm = JarvisViewModel(
                settingsRepository = settingsRepo,
                latestSettingsRef = settingsRef,
                repository = repo,
                aiEngineRouter = router,
                onlineGeminiEngine = onlineEngine,
                offlineModelManager = modelMgr,
                offlineEngine = offlineEngine,
                phoneControlManager = controls,
                reminderScheduler = ReminderScheduler(app),
                routineExecutor = RoutineExecutor(controls, FakeSpeechOutput()) { settingsRef.get() },
                speechInput = FakeSpeechInput(),
                speechOutput = FakeSpeechOutput(),
                wakeWordManager = WakeWordManager(app, modelMgr),
                diagnostics = diagnostics
            )

            // Force Room to fail on writes
            db.close()

            vm.sendMessage("What is the status?")
            awaitChatCondition {
                !vm.streamingState.value.isBusy &&
                    vm.chatMessages.value.any { it.role == "assistant" }
            }

            assertFalse("Streaming state must never remain stuck busy", vm.streamingState.value.isBusy)
            assertEquals(ChatStreamingState.Idle, vm.streamingState.value)
            assertTrue(vm.chatMessages.value.any { it.role == "user" && it.content == "What is the status?" })
            assertTrue(vm.chatMessages.value.any { it.role == "assistant" && it.content.contains("Answer even without DB.") })
            assertEquals(DiagnosticCategory.CRASH, vm.lastDiagnosticError.value?.category)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `local command exception is logged and chat continues to AI cleanly`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val app = ApplicationProvider.getApplicationContext<Application>()
        val settingsRepo = SettingsRepository(
            PreferenceDataStoreFactory.create(scope = this) {
                File.createTempFile("cmdfail_prefs", ".preferences_pb").apply { deleteOnExit() }
            }
        )
        val db = Room.inMemoryDatabaseBuilder(app, JarvisDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val diagnostics = DiagnosticsTracker(app)
            diagnostics.clearDiagnostics()
            val settingsRef = AtomicReference(JarvisSettings(aiEngineMode = AiEngineMode.ONLINE, ttsEnabled = false))
            val repo = JarvisRepository(db)
            val modelMgr = OfflineModelManager(app, settingsRepo, diagnostics)
            val onlineEngine = OnlineGeminiEngine(app, diagnostics) { settingsRef.get().onlineModelId }
            val offlineEngine = OfflineMediaPipeEngine(app, { settingsRef.get() }, settingsRepo, diagnostics)
            val router = AiEngineRouter(
                onlineEngine = FakeRoutableEngine("Online (gemini-3.8-flash)", available = true, replyChunks = listOf("Recovered AI reply.")),
                offlineEngine = offlineEngine,
                settingsProvider = { settingsRef.get() }
            )
            val throwingControls = object : PhoneControlManager(app) {
                override fun tryExecuteLocalCommand(rawText: String): ControlActionResult? {
                    throw RuntimeException("Simulated local command boom")
                }
            }
            val vm = JarvisViewModel(
                settingsRepository = settingsRepo,
                latestSettingsRef = settingsRef,
                repository = repo,
                aiEngineRouter = router,
                onlineGeminiEngine = onlineEngine,
                offlineModelManager = modelMgr,
                offlineEngine = offlineEngine,
                phoneControlManager = throwingControls,
                reminderScheduler = ReminderScheduler(app),
                routineExecutor = RoutineExecutor(throwingControls, FakeSpeechOutput()) { settingsRef.get() },
                speechInput = FakeSpeechInput(),
                speechOutput = FakeSpeechOutput(),
                wakeWordManager = WakeWordManager(app, modelMgr),
                diagnostics = diagnostics
            )

            vm.sendMessage("Check battery")
            awaitChatCondition {
                !vm.streamingState.value.isBusy &&
                    vm.chatMessages.value.any { it.role == "assistant" }
            }

            assertEquals(ChatStreamingState.Idle, vm.streamingState.value)
            assertEquals("Local Command Error", vm.lastDiagnosticError.value?.title)
            assertTrue(vm.chatMessages.value.any { it.role == "assistant" && it.content.contains("Recovered AI reply.") })
        } finally {
            db.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `chat cancellation and clearHistory reset state cleanly`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val app = ApplicationProvider.getApplicationContext<Application>()
        val settingsRepo = SettingsRepository(
            PreferenceDataStoreFactory.create(scope = this) {
                File.createTempFile("cancel_prefs", ".preferences_pb").apply { deleteOnExit() }
            }
        )
        val db = Room.inMemoryDatabaseBuilder(app, JarvisDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val diagnostics = DiagnosticsTracker(app)
            val settingsRef = AtomicReference(JarvisSettings(aiEngineMode = AiEngineMode.ONLINE, ttsEnabled = false))
            val repo = JarvisRepository(db)
            val modelMgr = OfflineModelManager(app, settingsRepo, diagnostics)
            val onlineEngine = OnlineGeminiEngine(app, diagnostics) { settingsRef.get().onlineModelId }
            val offlineEngine = OfflineMediaPipeEngine(app, { settingsRef.get() }, settingsRepo, diagnostics)
            val router = AiEngineRouter(
                onlineEngine = FakeRoutableEngine("Online (gemini-3.8-flash)", available = true, replyChunks = listOf("Part 1 ", "Part 2"), delayPerChunkMs = 5_000L),
                offlineEngine = offlineEngine,
                settingsProvider = { settingsRef.get() }
            )
            val controls = PhoneControlManager(app)
            val vm = JarvisViewModel(
                settingsRepository = settingsRepo,
                latestSettingsRef = settingsRef,
                repository = repo,
                aiEngineRouter = router,
                onlineGeminiEngine = onlineEngine,
                offlineModelManager = modelMgr,
                offlineEngine = offlineEngine,
                phoneControlManager = controls,
                reminderScheduler = ReminderScheduler(app),
                routineExecutor = RoutineExecutor(controls, FakeSpeechOutput()) { settingsRef.get() },
                speechInput = FakeSpeechInput(),
                speechOutput = FakeSpeechOutput(),
                wakeWordManager = WakeWordManager(app, modelMgr),
                diagnostics = diagnostics
            )

            vm.sendMessage("Long streaming request")
            runCurrent()
            assertTrue(vm.streamingState.value.isBusy)

            vm.stopGeneration()
            assertEquals(ChatStreamingState.Idle, vm.streamingState.value)

            vm.clearChatHistory()
            advanceUntilIdle()
            assertEquals(ChatStreamingState.Idle, vm.streamingState.value)
        } finally {
            db.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `OnlineGeminiEngine classifyException maps failure modes accurately`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val engine = OnlineGeminiEngine(app, DiagnosticsTracker(app)) { "gemini-3.8-flash" }

        assertEquals(OnlineHealthState.NO_INTERNET, engine.classifyException(UnknownHostException("dns"), "gemini-3.8-flash").first)
        assertEquals(OnlineHealthState.TIMEOUT, engine.classifyException(SocketTimeoutException("timeout"), "gemini-3.8-flash").first)
        assertEquals(OnlineHealthState.APP_CHECK_FAILED, engine.classifyException(RuntimeException("HTTP 403 App Check token invalid"), "gemini-3.8-flash").first)
        assertEquals(OnlineHealthState.MODEL_UNAVAILABLE, engine.classifyException(RuntimeException("404 model not found"), "gemini-3.8-flash").first)
        assertEquals(OnlineHealthState.AUTH_CONFIG_FAILED, engine.classifyException(RuntimeException("401 UNAUTHENTICATED"), "gemini-3.8-flash").first)
        assertEquals(OnlineHealthState.REQUEST_FAILED, engine.classifyException(RuntimeException("429 quota exceeded"), "gemini-3.8-flash").first)
    }

    @Test
    fun `viewmodel rejects past reminders and builds diagnostics report without private chat text`() = runTest {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val scope = TestScope(UnconfinedTestDispatcher(testScheduler))
        val settingsRepo = SettingsRepository(
            PreferenceDataStoreFactory.create(scope = scope) {
                File.createTempFile("vm_prefs", ".preferences_pb").apply { deleteOnExit() }
            }
        )
        val db = Room.inMemoryDatabaseBuilder(app, JarvisDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val diagnostics = DiagnosticsTracker(app)
            diagnostics.clearDiagnostics()
            val settingsRef = AtomicReference(JarvisSettings())
            val repo = JarvisRepository(db)
            repo.saveChatMessage("user", "SECRET_PRIVATE_MESSAGE_DO_NOT_EXPORT")

            val modelMgr = OfflineModelManager(app, settingsRepo, diagnostics)
            val onlineEngine = OnlineGeminiEngine(app, diagnostics) { settingsRef.get().onlineModelId }
            val offlineEngine = OfflineMediaPipeEngine(app, { settingsRef.get() }, settingsRepo, diagnostics)
            val router = AiEngineRouter(onlineEngine, offlineEngine) { settingsRef.get() }
            val controls = PhoneControlManager(app)
            val scheduler = ReminderScheduler(app)
            val fakeOutput = FakeSpeechOutput()
            val routineExec = RoutineExecutor(controls, fakeOutput) { settingsRef.get() }
            val fakeInput = FakeSpeechInput()
            val wakeMgr = WakeWordManager(app, modelMgr)

            val vm = JarvisViewModel(
                settingsRepository = settingsRepo,
                latestSettingsRef = settingsRef,
                repository = repo,
                aiEngineRouter = router,
                onlineGeminiEngine = onlineEngine,
                offlineModelManager = modelMgr,
                offlineEngine = offlineEngine,
                phoneControlManager = controls,
                reminderScheduler = scheduler,
                routineExecutor = routineExec,
                speechInput = fakeInput,
                speechOutput = fakeOutput,
                wakeWordManager = wakeMgr,
                diagnostics = diagnostics
            )

            // Past reminder should be rejected cleanly and logged in DiagnosticsTracker
            val accepted = vm.createOrUpdateReminder(
                title = "Past Task",
                notes = "",
                triggerAtMillis = System.currentTimeMillis() - 60_000L
            )
            assertFalse(accepted)
            assertNotNull(vm.lastDiagnosticError.value)
            assertEquals(DiagnosticCategory.REMINDER, vm.lastDiagnosticError.value?.category)

            // Offline health / router check must NOT fabricate Ready when untested or no net
            assertTrue(
                vm.routerStatus.value.onlineHealthState == OnlineHealthState.CONFIGURED_UNTESTED ||
                    vm.routerStatus.value.onlineHealthState == OnlineHealthState.NO_INTERNET ||
                    vm.routerStatus.value.onlineHealthState == OnlineHealthState.FIREBASE_NOT_CONFIGURED
            )

            val report = vm.buildDiagnosticsReport()
            assertTrue(report.contains("JARVIS System Diagnostics Report"))
            assertTrue(report.contains("Active Audio Owner:"))
            assertTrue(report.contains("AudioRecord State:"))
            assertTrue(report.contains("SpeechRecognizer State:"))
            assertTrue(report.contains("Background Service:"))
            assertTrue(report.contains("Invalid Reminder Time"))
            assertFalse("Diagnostics report must never include private chat text", report.contains("SECRET_PRIVATE_MESSAGE_DO_NOT_EXPORT"))
        } finally {
            db.close()
        }
    }

    @Test
    fun `brightness command reports missing permission cleanly without faking success`() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val controls = PhoneControlManager(app) { false }
        val result = controls.tryExecuteLocalCommand("set brightness to 70")
        assertNotNull(result)
        assertFalse(result!!.success)
        assertTrue(result.requiresPermissionAction)
    }
}
