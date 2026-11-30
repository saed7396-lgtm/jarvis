package com.example.data.local

import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class JarvisRepository(
    private val database: JarvisDatabase
) {
    private val json = Json { ignoreUnknownKeys = true }

    val chatMessages: Flow<List<ChatMessageEntity>> = database.chatMessageDao().observeMessages()
    val memories: Flow<List<MemoryItemEntity>> = database.memoryDao().observeAll()
    val reminders: Flow<List<ReminderEntity>> = database.reminderDao().observeAll()
    val routines: Flow<List<RoutineEntity>> = database.routineDao().observeAll()

    suspend fun saveChatMessage(
        role: String,
        content: String,
        engineLabel: String = "",
        isError: Boolean = false
    ): Long {
        return database.chatMessageDao().insertMessage(
            ChatMessageEntity(
                role = role,
                content = content,
                engineLabel = engineLabel,
                isError = isError
            )
        )
    }

    suspend fun clearChatHistory() {
        database.chatMessageDao().clearAll()
    }

    suspend fun getMemorySnapshot(): List<MemoryItemEntity> = database.memoryDao().getAllSnapshot()

    suspend fun saveMemory(item: MemoryItemEntity): Long =
        database.memoryDao().upsert(item.copy(updatedAt = System.currentTimeMillis()))

    suspend fun deleteMemory(id: Long) = database.memoryDao().deleteById(id)

    suspend fun clearAllMemories() = database.memoryDao().clearAll()

    suspend fun saveReminder(reminder: ReminderEntity): Long = database.reminderDao().insert(reminder)

    suspend fun updateReminder(reminder: ReminderEntity) = database.reminderDao().update(reminder)

    suspend fun getReminderById(id: Long): ReminderEntity? = database.reminderDao().getById(id)

    suspend fun getPendingReminders(): List<ReminderEntity> = database.reminderDao().getPendingSnapshot()

    suspend fun deleteReminder(id: Long) = database.reminderDao().deleteById(id)

    suspend fun saveRoutine(
        id: Long = 0,
        name: String,
        description: String,
        steps: List<RoutineStep>,
        lastRunSummary: String? = null,
        lastRunAt: Long? = null
    ): Long {
        return database.routineDao().upsert(
            RoutineEntity(
                id = id,
                name = name,
                description = description,
                stepsJson = json.encodeToString(steps),
                lastRunSummary = lastRunSummary,
                lastRunAt = lastRunAt
            )
        )
    }

    fun decodeRoutineSteps(stepsJson: String): List<RoutineStep> {
        return runCatching { json.decodeFromString<List<RoutineStep>>(stepsJson) }
            .getOrDefault(emptyList())
    }

    suspend fun deleteRoutine(id: Long) = database.routineDao().deleteById(id)
}
