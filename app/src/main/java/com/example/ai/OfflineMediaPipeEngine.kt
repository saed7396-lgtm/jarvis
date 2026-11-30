package com.example.ai

import android.content.Context
import com.example.core.diagnostics.DiagnosticCategory
import com.example.core.diagnostics.DiagnosticsTracker
import com.example.data.local.ChatMessageEntity
import com.example.data.local.JarvisSettings
import com.example.data.local.SettingsRepository
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.io.File

class OfflineMediaPipeEngine(
    private val context: Context,
    private val settingsProvider: () -> JarvisSettings,
    private val settingsRepository: SettingsRepository,
    private val diagnostics: DiagnosticsTracker? = null
) : RoutableAiEngine {

    override val engineLabel: String
        get() = "Offline (${settingsProvider().offlineLlmModelName ?: "Not Installed"})"

    private var cachedPath: String? = null
    private var llmInference: LlmInference? = null

    override fun isAvailableNow(): Boolean = isModelPresentAndVerified()

    fun isModelPresentAndVerified(): Boolean {
        val s = settingsProvider()
        val path = s.offlineLlmModelPath ?: return false
        return s.offlineLlmVerified && File(path).let { it.exists() && it.isFile && it.length() > 1024L }
    }

    suspend fun verifyInstalledModel(): Result<String> = withContext(Dispatchers.IO) {
        val s = settingsProvider()
        val path = s.offlineLlmModelPath
            ?: return@withContext Result.failure(IllegalStateException("No offline model installed."))
        val file = File(path)
        if (!file.exists() || !file.isFile || file.length() < 1024L) {
            settingsRepository.setOfflineLlmModel(null, null, verified = false)
            return@withContext Result.failure(IllegalStateException("Offline model file is missing or corrupted."))
        }
        val name = s.offlineLlmModelName ?: file.name
        if (!name.endsWith(".task", ignoreCase = true) && !name.endsWith(".bin", ignoreCase = true)) {
            settingsRepository.setOfflineLlmModel(path, name, verified = false)
            return@withContext Result.failure(IllegalStateException("Unsupported format ($name). MediaPipe requires .task or .bin."))
        }

        return@withContext try {
            val instance = getOrCreateInference(path)
            val testOutput = instance.generateResponse("Reply with OK.")
            if (testOutput.isBlank()) {
                settingsRepository.setOfflineLlmModel(path, name, verified = false)
                val msg = "Offline model initialized but produced an empty test response."
                diagnostics?.recordError(DiagnosticCategory.OFFLINE_MODEL, "Offline Model Empty Response", msg)
                Result.failure(IllegalStateException(msg))
            } else {
                settingsRepository.setOfflineLlmModel(path, name, verified = true)
                Result.success("Offline model verified: $name")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: OutOfMemoryError) {
            close()
            settingsRepository.setOfflineLlmModel(path, name, verified = false)
            val msg = "Insufficient memory (RAM) to load $name on this device."
            diagnostics?.recordError(DiagnosticCategory.OFFLINE_MODEL, "Offline Model OutOfMemory", msg, e)
            Result.failure(IllegalStateException(msg, e))
        } catch (e: Throwable) {
            close()
            settingsRepository.setOfflineLlmModel(path, name, verified = false)
            val msg = "Model verification failed: ${e.localizedMessage ?: e::class.java.simpleName}"
            diagnostics?.recordError(DiagnosticCategory.OFFLINE_MODEL, "Offline Model Verification Failed", msg, e)
            Result.failure(IllegalStateException(msg, e))
        }
    }

    @Synchronized
    private fun getOrCreateInference(path: String): LlmInference {
        if (llmInference != null && cachedPath == path) {
            return llmInference!!
        }
        llmInference?.close()
        val options = LlmInference.LlmInferenceOptions.builder()
            .setModelPath(path)
            .setMaxTokens(512)
            .build()
        return LlmInference.createFromOptions(context, options).also {
            llmInference = it
            cachedPath = path
        }
    }

    override fun streamResponse(
        prompt: String,
        history: List<ChatMessageEntity>,
        systemPrompt: String
    ): Flow<String> = flow {
        val settings = settingsProvider()
        val path = settings.offlineLlmModelPath
        if (path.isNullOrBlank() || !File(path).exists()) {
            throw IllegalStateException("Offline AI is unavailable: no local model is installed.")
        }
        if (!settings.offlineLlmVerified) {
            throw IllegalStateException("Offline model is installed but not yet verified. Open Settings > Offline AI Model Management and tap Verify Model.")
        }

        val combinedPrompt = buildString {
            append(systemPrompt)
            append("\n\n")
            history.takeLast(6).forEach { msg ->
                append(if (msg.role == "user") "User: " else "JARVIS: ")
                append(msg.content)
                append('\n')
            }
            append("User: ").append(prompt).append("\nJARVIS:")
        }

        try {
            val instance = getOrCreateInference(path)
            val result = instance.generateResponse(combinedPrompt)
            if (result.isBlank()) {
                throw IllegalStateException("Offline model returned an empty response.")
            }
            emit(result.trim())
        } catch (e: CancellationException) {
            throw e
        } catch (e: OutOfMemoryError) {
            close()
            val msg = "Insufficient device RAM during offline inference."
            diagnostics?.recordError(DiagnosticCategory.OFFLINE_MODEL, "Offline Inference OOM", msg, e)
            throw IllegalStateException(msg, e)
        } catch (e: Throwable) {
            val msg = "Offline AI error: ${e.localizedMessage ?: e::class.java.simpleName}"
            diagnostics?.recordError(DiagnosticCategory.OFFLINE_MODEL, "Offline Inference Error", msg, e)
            throw IllegalStateException(msg, e)
        }
    }.flowOn(Dispatchers.IO)

    @Synchronized
    fun close() {
        runCatching { llmInference?.close() }
        llmInference = null
        cachedPath = null
    }
}
