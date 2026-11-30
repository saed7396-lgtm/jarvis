package com.example.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.local.JarvisDatabase
import com.example.data.local.JarvisRepository
import com.example.data.local.SettingsRepository
import com.example.data.local.jarvisSettingsDataStore
import com.example.voice.WakeWordEventBus
import com.example.voice.WakeWordStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return

        val pendingResult: PendingResult? = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                // 1. Reschedule all pending future reminders
                val repo = JarvisRepository(JarvisDatabase.getInstance(appContext))
                val scheduler = ReminderScheduler(appContext)
                val now = System.currentTimeMillis()
                repo.getPendingReminders()
                    .filter { it.triggerAtMillis > now }
                    .forEach { scheduler.scheduleReminder(it) }

                // 2. Android 14+ prohibits starting microphone foreground services directly from BOOT_COMPLETED.
                // Report honestly if wake-word was previously enabled so the user knows to reopen JARVIS.
                val settings = SettingsRepository(appContext.jarvisSettingsDataStore).settingsFlow.first()
                if (settings.wakeWordEnabled) {
                    WakeWordEventBus.updateStatus(
                        WakeWordStatus.ServiceFailed(
                            "Device rebooted — open JARVIS to resume Wake-Word listening (Android restricts background microphone start on boot)."
                        )
                    )
                }
            } finally {
                pendingResult?.finish()
            }
        }
    }
}
