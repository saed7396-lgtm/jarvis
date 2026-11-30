package com.example

import android.content.Context
import com.example.ai.AiEngineRouter
import com.example.ai.OfflineMediaPipeEngine
import com.example.ai.OfflineModelManager
import com.example.ai.OnlineGeminiEngine
import com.example.camera.CameraIntelligenceEngine
import com.example.controls.PhoneControlManager
import com.example.core.diagnostics.DiagnosticsTracker
import com.example.data.local.JarvisDatabase
import com.example.data.local.JarvisRepository
import com.example.data.local.JarvisSettings
import com.example.data.local.SettingsRepository
import com.example.data.local.jarvisSettingsDataStore
import com.example.reminders.ReminderScheduler
import com.example.reminders.RoutineExecutor
import com.example.voice.SpeechInputController
import com.example.voice.SpeechInputManager
import com.example.voice.SpeechOutputController
import com.example.voice.SpeechOutputManager
import com.example.voice.WakeWordManager
import java.util.concurrent.atomic.AtomicReference

class JarvisContainer(context: Context) {
    private val appContext = context.applicationContext

    val diagnostics: DiagnosticsTracker by lazy {
        DiagnosticsTracker(appContext).apply {
            installUncaughtExceptionHandler()
        }
    }

    val settingsRepository = SettingsRepository(appContext.jarvisSettingsDataStore)
    val latestSettings = AtomicReference(JarvisSettings())

    val database: JarvisDatabase by lazy { JarvisDatabase.getInstance(appContext) }
    val repository: JarvisRepository by lazy { JarvisRepository(database) }

    val offlineModelManager: OfflineModelManager by lazy {
        OfflineModelManager(appContext, settingsRepository, diagnostics)
    }

    val onlineGeminiEngine: OnlineGeminiEngine by lazy {
        OnlineGeminiEngine(appContext, diagnostics) { latestSettings.get().onlineModelId }
    }

    val offlineMediaPipeEngine: OfflineMediaPipeEngine by lazy {
        OfflineMediaPipeEngine(appContext, { latestSettings.get() }, settingsRepository, diagnostics)
    }

    val aiEngineRouter: AiEngineRouter by lazy {
        AiEngineRouter(onlineGeminiEngine, offlineMediaPipeEngine) { latestSettings.get() }
    }

    val phoneControlManager: PhoneControlManager by lazy { PhoneControlManager(appContext) }
    val reminderScheduler: ReminderScheduler by lazy { ReminderScheduler(appContext) }

    val speechInputController: SpeechInputController by lazy { SpeechInputManager(appContext, diagnostics) }
    val speechOutputController: SpeechOutputController by lazy { SpeechOutputManager(appContext, diagnostics) }
    val wakeWordManager: WakeWordManager by lazy { WakeWordManager(appContext, offlineModelManager) }

    val routineExecutor: RoutineExecutor by lazy {
        RoutineExecutor(phoneControlManager, speechOutputController) { latestSettings.get() }
    }

    val cameraIntelligenceEngine: CameraIntelligenceEngine by lazy {
        CameraIntelligenceEngine(onlineGeminiEngine, diagnostics)
    }

    fun release() {
        speechInputController.destroy()
        speechOutputController.shutdown()
        offlineMediaPipeEngine.close()
    }
}
