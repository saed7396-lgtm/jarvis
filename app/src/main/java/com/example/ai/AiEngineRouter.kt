package com.example.ai

import com.example.data.local.AiEngineMode
import com.example.data.local.ChatMessageEntity
import com.example.data.local.JarvisSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

class AiEngineRouter(
    val onlineEngine: RoutableAiEngine,
    val offlineEngine: RoutableAiEngine,
    private val settingsProvider: () -> JarvisSettings
) {
    fun getStatus(): AiRouterStatus {
        val settings = settingsProvider()
        val offlineReady = offlineEngine.isAvailableNow()

        val onlineHealth: OnlineHealthState
        val isNetwork: Boolean
        val lastTest: ConnectionTestResult?
        if (onlineEngine is OnlineGeminiEngine) {
            isNetwork = onlineEngine.isNetworkAvailable()
            onlineHealth = onlineEngine.evaluateBaselineHealth()
            lastTest = onlineEngine.lastTestResult.value
        } else {
            isNetwork = onlineEngine.isAvailableNow()
            onlineHealth = if (isNetwork) OnlineHealthState.READY else OnlineHealthState.NO_INTERNET
            lastTest = null
        }

        val onlineVerifiedReady = onlineHealth == OnlineHealthState.READY
        val onlineUsable = onlineHealth == OnlineHealthState.READY ||
            onlineHealth == OnlineHealthState.CONFIGURED_UNTESTED ||
            onlineHealth == OnlineHealthState.REQUEST_IN_PROGRESS

        return when (settings.aiEngineMode) {
            AiEngineMode.ONLINE -> AiRouterStatus(
                selectedMode = AiEngineMode.ONLINE,
                activeEngineLabel = if (onlineUsable) onlineEngine.engineLabel else "Online (${onlineHealth.label})",
                isNetworkConnected = isNetwork,
                onlineHealthState = onlineHealth,
                isOnlineReady = onlineVerifiedReady,
                isOfflineReady = offlineReady,
                statusDetail = when (onlineHealth) {
                    OnlineHealthState.READY -> "Online Gemini (${settings.onlineModelId}) verified"
                    OnlineHealthState.CONFIGURED_UNTESTED -> "Online (${settings.onlineModelId}) — run Test Connection in Settings"
                    OnlineHealthState.NO_INTERNET -> "No internet connection"
                    OnlineHealthState.FIREBASE_NOT_CONFIGURED -> "Firebase not configured"
                    OnlineHealthState.APP_CHECK_FAILED -> "App Check attestation failure"
                    OnlineHealthState.MODEL_UNAVAILABLE -> "Model ${settings.onlineModelId} unavailable"
                    OnlineHealthState.AUTH_CONFIG_FAILED -> "Firebase auth/configuration error"
                    OnlineHealthState.TIMEOUT -> "Last Gemini request timed out"
                    OnlineHealthState.REQUEST_IN_PROGRESS -> "Connecting to Gemini..."
                    OnlineHealthState.REQUEST_FAILED -> lastTest?.message ?: "Last Gemini request failed"
                },
                lastConnectionTest = lastTest
            )

            AiEngineMode.OFFLINE -> AiRouterStatus(
                selectedMode = AiEngineMode.OFFLINE,
                activeEngineLabel = if (offlineReady) offlineEngine.engineLabel else "Offline (Unavailable)",
                isNetworkConnected = isNetwork,
                onlineHealthState = onlineHealth,
                isOnlineReady = onlineVerifiedReady,
                isOfflineReady = offlineReady,
                statusDetail = if (offlineReady) {
                    "Verified local model ready"
                } else if (settings.offlineLlmModelPath != null) {
                    "Local model installed — tap Verify Model in Settings"
                } else {
                    "Offline AI unavailable — no local model installed"
                },
                lastConnectionTest = lastTest
            )

            AiEngineMode.AUTO -> when {
                onlineUsable -> AiRouterStatus(
                    selectedMode = AiEngineMode.AUTO,
                    activeEngineLabel = onlineEngine.engineLabel,
                    isNetworkConnected = isNetwork,
                    onlineHealthState = onlineHealth,
                    isOnlineReady = onlineVerifiedReady,
                    isOfflineReady = offlineReady,
                    statusDetail = if (onlineVerifiedReady) {
                        "Auto: Online Gemini verified"
                    } else {
                        "Auto: Online (${settings.onlineModelId}) configured"
                    },
                    lastConnectionTest = lastTest
                )
                offlineReady -> AiRouterStatus(
                    selectedMode = AiEngineMode.AUTO,
                    activeEngineLabel = offlineEngine.engineLabel,
                    isNetworkConnected = isNetwork,
                    onlineHealthState = onlineHealth,
                    isOnlineReady = false,
                    isOfflineReady = true,
                    statusDetail = "Auto: Using Offline model (${onlineHealth.label})",
                    lastConnectionTest = lastTest
                )
                else -> AiRouterStatus(
                    selectedMode = AiEngineMode.AUTO,
                    activeEngineLabel = "Unavailable",
                    isNetworkConnected = isNetwork,
                    onlineHealthState = onlineHealth,
                    isOnlineReady = false,
                    isOfflineReady = false,
                    statusDetail = "${onlineHealth.label} & no verified offline model",
                    lastConnectionTest = lastTest
                )
            }
        }
    }

    fun streamChat(
        prompt: String,
        history: List<ChatMessageEntity>,
        systemPrompt: String
    ): Flow<AiStreamEvent> = flow {
        val settings = settingsProvider()
        val status = getStatus()
        val onlineUsable = status.onlineHealthState != OnlineHealthState.NO_INTERNET &&
            status.onlineHealthState != OnlineHealthState.FIREBASE_NOT_CONFIGURED

        var switchNotice: String? = null
        val selectedEngine: AiTextEngine? = when (settings.aiEngineMode) {
            AiEngineMode.ONLINE -> onlineEngine
            AiEngineMode.OFFLINE -> offlineEngine
            AiEngineMode.AUTO -> when {
                onlineUsable && onlineEngine.isAvailableNow() -> onlineEngine
                offlineEngine.isAvailableNow() -> {
                    switchNotice = "Switched to Offline AI (${status.onlineHealthState.label})."
                    offlineEngine
                }
                else -> null
            }
        }

        if (selectedEngine == null) {
            emit(
                AiStreamEvent.Failed(
                    errorMessage = "Automatic mode cannot run AI: ${status.statusDetail}. Phone controls and local reminders still operate offline.",
                    engineLabel = "Unavailable"
                )
            )
            return@flow
        }

        val label = selectedEngine.engineLabel
        emit(AiStreamEvent.Connecting(label))
        var latestText = ""
        try {
            selectedEngine.streamResponse(prompt, history, systemPrompt).collect { accumulated ->
                latestText = accumulated
                emit(AiStreamEvent.Chunk(accumulated, label))
            }
            emit(
                AiStreamEvent.Completed(
                    finalText = latestText,
                    engineLabel = label,
                    switchNotice = switchNotice
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (settings.aiEngineMode == AiEngineMode.AUTO &&
                selectedEngine === onlineEngine &&
                offlineEngine.isAvailableNow()
            ) {
                val fallbackNotice = "Online AI failed (${e.localizedMessage ?: "error"}). Switched to Offline AI."
                emit(AiStreamEvent.Connecting(offlineEngine.engineLabel))
                try {
                    var fallbackText = ""
                    offlineEngine.streamResponse(prompt, history, systemPrompt).collect { acc ->
                        fallbackText = acc
                        emit(AiStreamEvent.Chunk(acc, offlineEngine.engineLabel))
                    }
                    emit(
                        AiStreamEvent.Completed(
                            finalText = fallbackText,
                            engineLabel = offlineEngine.engineLabel,
                            switchNotice = fallbackNotice
                        )
                    )
                    return@flow
                } catch (offlineErr: CancellationException) {
                    throw offlineErr
                } catch (offlineErr: Exception) {
                    emit(
                        AiStreamEvent.Failed(
                            errorMessage = "$fallbackNotice Offline fallback also failed: ${offlineErr.localizedMessage}",
                            engineLabel = offlineEngine.engineLabel
                        )
                    )
                    return@flow
                }
            }

            emit(
                AiStreamEvent.Failed(
                    errorMessage = e.localizedMessage ?: "AI request failed.",
                    engineLabel = label
                )
            )
        }
    }
}
