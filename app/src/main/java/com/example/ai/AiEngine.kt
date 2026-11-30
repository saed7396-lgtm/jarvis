package com.example.ai

import android.graphics.Bitmap
import com.example.data.local.AiEngineMode
import com.example.data.local.ChatMessageEntity
import kotlinx.coroutines.flow.Flow

enum class OnlineHealthState(val label: String) {
    NO_INTERNET("No Internet"),
    FIREBASE_NOT_CONFIGURED("Firebase Not Configured"),
    APP_CHECK_FAILED("App Check Failure"),
    MODEL_UNAVAILABLE("Model Unavailable"),
    AUTH_CONFIG_FAILED("Auth / Configuration Failure"),
    TIMEOUT("Request Timed Out"),
    REQUEST_IN_PROGRESS("Request In Progress"),
    CONFIGURED_UNTESTED("Configured (Untested)"),
    READY("Ready (Verified)"),
    REQUEST_FAILED("Request Failed")
}

data class ConnectionTestResult(
    val success: Boolean,
    val modelId: String,
    val latencyMs: Long,
    val state: OnlineHealthState,
    val message: String,
    val testedAtMillis: Long = System.currentTimeMillis()
)

sealed interface AiStreamEvent {
    data class Connecting(val engineLabel: String) : AiStreamEvent
    data class Chunk(val accumulatedText: String, val engineLabel: String) : AiStreamEvent
    data class Completed(
        val finalText: String,
        val engineLabel: String,
        val switchNotice: String? = null
    ) : AiStreamEvent
    data class Failed(val errorMessage: String, val engineLabel: String) : AiStreamEvent
}

data class AiRouterStatus(
    val selectedMode: AiEngineMode = AiEngineMode.AUTO,
    val activeEngineLabel: String = "Checking...",
    val isNetworkConnected: Boolean = false,
    val onlineHealthState: OnlineHealthState = OnlineHealthState.CONFIGURED_UNTESTED,
    val isOnlineReady: Boolean = false,
    val isOfflineReady: Boolean = false,
    val statusDetail: String = "Initializing AI router",
    val lastConnectionTest: ConnectionTestResult? = null
)

interface AiTextEngine {
    val engineLabel: String
    fun streamResponse(
        prompt: String,
        history: List<ChatMessageEntity>,
        systemPrompt: String
    ): Flow<String>
}

interface RoutableAiEngine : AiTextEngine {
    fun isAvailableNow(): Boolean
}

interface AiVisionEngine {
    suspend fun analyzeImage(bitmap: Bitmap, prompt: String): String
}
