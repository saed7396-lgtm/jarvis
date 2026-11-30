package com.example

import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.ai.OfflineModelManager
import com.example.controls.PhoneControlManager
import com.example.core.design.HudThemeMode
import com.example.data.local.AiEngineMode
import com.example.data.local.AssistantLanguage
import com.example.data.local.JarvisDatabase
import com.example.data.local.JarvisRepository
import com.example.data.local.MemoryItemEntity
import com.example.data.local.ReminderEntity
import com.example.data.local.SettingsRepository
import com.example.reminders.ReminderReceiver
import com.example.reminders.ReminderScheduler
import com.example.voice.SpeechInputManager
import com.example.voice.SpeechInputState
import com.example.voice.WakeWordEventBus
import com.example.voice.WakeWordManager
import com.example.voice.WakeWordStatus
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PersistenceVoiceAndRemindersRobolectricTest {

    @Test
    fun `settings persistence survives repository recreation`() = runTest {
        val tempFile = File.createTempFile("jarvis_test_prefs", ".preferences_pb").apply { deleteOnExit() }
        val scope = TestScope(UnconfinedTestDispatcher(testScheduler))
        val dataStore = PreferenceDataStoreFactory.create(scope = scope) { tempFile }

        val repo1 = SettingsRepository(dataStore)
        repo1.setAiEngineMode(AiEngineMode.OFFLINE)
        repo1.setTtsSpeechRate(1.5f)
        repo1.setStartupAnimationEnabled(false)
        repo1.setHudThemeMode(HudThemeMode.STARK_GOLD)
        repo1.setLanguage(AssistantLanguage.SPANISH)

        val repo2 = SettingsRepository(dataStore)
        val loaded = repo2.settingsFlow.first()
        assertEquals(AiEngineMode.OFFLINE, loaded.aiEngineMode)
        assertEquals(1.5f, loaded.ttsSpeechRate)
        assertFalse(loaded.startupAnimationEnabled)
        assertEquals(HudThemeMode.STARK_GOLD, loaded.hudThemeMode)
        assertEquals(AssistantLanguage.SPANISH, loaded.language)
    }

    @Test
    fun `room persistence saves chat memory and reminders across repository instances`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, JarvisDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        try {
            val repo1 = JarvisRepository(db)
            repo1.saveChatMessage("user", "Hello JARVIS")
            repo1.saveMemory(MemoryItemEntity(label = "City", value = "San Jose", category = "Personal"))
            val reminderId = repo1.saveReminder(
                ReminderEntity(
                    title = "Standup Meeting",
                    notes = "Daily sync",
                    triggerAtMillis = System.currentTimeMillis() + 120_000L
                )
            )

            val repo2 = JarvisRepository(db)
            assertEquals(1, repo2.chatMessages.first().size)
            assertEquals("City", repo2.memories.first().first().label)
            assertEquals("Standup Meeting", repo2.getReminderById(reminderId)?.title)
        } finally {
            db.close()
        }
    }

    @Test
    fun `reminder scheduler and receiver post notification when permitted`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)

        val scheduler = ReminderScheduler(app)
        val reminder = ReminderEntity(
            id = 42L,
            title = "Check Reactor",
            notes = "Telemetry verification",
            triggerAtMillis = System.currentTimeMillis() + 60_000L
        )
        val result = scheduler.scheduleReminder(reminder)
        assertTrue(result.notificationsPermitted)

        val receiver = ReminderReceiver()
        val intent = Intent(app, ReminderReceiver::class.java).apply {
            putExtra(ReminderScheduler.EXTRA_REMINDER_ID, 42L)
            putExtra(ReminderScheduler.EXTRA_REMINDER_TITLE, "Check Reactor")
            putExtra(ReminderScheduler.EXTRA_REMINDER_NOTES, "Telemetry verification")
        }
        receiver.onReceive(app, intent)

        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val shadowNm = Shadows.shadowOf(nm)
        assertTrue(shadowNm.allNotifications.isNotEmpty())
    }

    @Test
    fun `speech input handles permission denial cleanly without crashing`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        Shadows.shadowOf(app).denyPermissions(android.Manifest.permission.RECORD_AUDIO)

        val speechManager = SpeechInputManager(app)
        speechManager.startListening("en-US")

        val state = speechManager.state.value
        assertTrue(state is SpeechInputState.Error)
        assertTrue((state as SpeechInputState.Error).message.contains("permission", ignoreCase = true))
        speechManager.destroy()
    }

    @Test
    fun `wake word manager refuses start without permission or acoustic model`() {
        WakeWordEventBus.resetForTest()
        val app = ApplicationProvider.getApplicationContext<Application>()
        Shadows.shadowOf(app).denyPermissions(android.Manifest.permission.RECORD_AUDIO)

        val settingsRepo = SettingsRepository(
            PreferenceDataStoreFactory.create { File.createTempFile("ww_prefs", ".preferences_pb").apply { deleteOnExit() } }
        )
        val modelManager = OfflineModelManager(app, settingsRepo)
        val wakeWordManager = WakeWordManager(app, modelManager)

        val res = wakeWordManager.startWakeWordService(null)
        assertTrue(res.isFailure)
        assertTrue(WakeWordEventBus.status.value is WakeWordStatus.PermissionMissing)
        WakeWordEventBus.resetForTest()
    }

    @Test
    fun `phone control local commands read date time and battery safely`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val controls = PhoneControlManager(app)

        val timeRes = controls.tryExecuteLocalCommand("what time is it")
        assertTrue(timeRes != null && timeRes.success)

        val batteryRes = controls.tryExecuteLocalCommand("check battery status")
        assertTrue(batteryRes != null && batteryRes.success)
    }
}
