package com.example.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.local.JarvisDatabase
import com.example.data.local.JarvisRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(ReminderScheduler.EXTRA_REMINDER_ID, -1L)
        val title = intent.getStringExtra(ReminderScheduler.EXTRA_REMINDER_TITLE) ?: "Reminder"
        val notes = intent.getStringExtra(ReminderScheduler.EXTRA_REMINDER_NOTES) ?: ""

        val scheduler = ReminderScheduler(context.applicationContext)
        scheduler.postReminderNotification(if (id > 0) id else System.currentTimeMillis(), title, notes)

        if (id > 0) {
            val pendingResult: PendingResult? = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val repo = JarvisRepository(JarvisDatabase.getInstance(context.applicationContext))
                    val existing = repo.getReminderById(id)
                    if (existing != null && !existing.isCompleted) {
                        repo.updateReminder(existing.copy(isCompleted = true))
                    }
                } finally {
                    pendingResult?.finish()
                }
            }
        }
    }
}
