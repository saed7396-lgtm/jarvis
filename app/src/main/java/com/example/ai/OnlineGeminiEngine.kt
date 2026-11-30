package com.example.ai

import android.content.Context
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.example.core.diagnostics.DiagnosticCategory
import com.example.core.diagnostics.DiagnosticsTracker
import com.example.data.local.ChatMessageEntity
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.content
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class OnlineGeminiEngine(
    private val context: Context,
    private val diagnostics: DiagnosticsTracker,
    private val modelIdProvider: () -> String
) : RoutableAiEngine, AiVisionEngine {

    companion object {
        private const val TIMEOUT_MS = 60_000L
        private const val TEST_TIMEOUT_MS = 25_000L
    }

    private val _healthState = MutableStateFlow(evaluateBaselineHealth())
    val healthState: StateFlow<OnlineHealthState> = _healthState.asStateFlow()

    private val _lastTestResult = MutableStateFlow<ConnectionTestResult?>(null)
    val lastTestResult: StateFlow<ConnectionTestResult?> = _lastTestResult.asStateFlow()

    override val engineLabel: String
        get() = "Online (${modelIdProvider()})"

    fun isNetworkAvailable(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    fun isFirebaseConfigured(): Boolean {
        return runCatching {
            FirebaseApp.getApps(context).isNotEmpty() || FirebaseOptions.fromResource(context) != null
        }.getOrDefault(false)
    }

    fun evaluateBaselineHealth(): OnlineHealthState {
        if (!isFirebaseConfigured()) return OnlineHealthState.FIREBASE_NOT_CONFIGURED
        if (!isNetworkAvailable()) return OnlineHealthState.NO_INTERNET
        val current = runCatching { _healthState.value }.getOrNull()
        return when (current) {
            OnlineHealthState.READY,
            OnlineHealthState.APP_CHECK_FAILED,
            OnlineHealthState.MODEL_UNAVAILABLE,
            OnlineHealthState.AUTH_CONFIG_FAILED,
            OnlineHealthState.TIMEOUT,
            OnlineHealthState.REQUEST_FAILED,
            OnlineHealthState.REQUEST_IN_PROGRESS -> current
            else -> OnlineHealthState.CONFIGURED_UNTESTED
        }
    }

    override fun isAvailableNow(): Boolean {
        val state = evaluateBaselineHealth()
        _healthState.value = state
        return state != OnlineHealthState.NO_INTERNET &&
            state != OnlineHealthState.FIREBASE_NOT_CONFIGURED
    }

    suspend fun testConnection(): ConnectionTestResult = withContext(Dispatchers.IO) {
        val modelId = modelIdProvider().ifBlank { "gemini-3.8-flash" }

        if (!isFirebaseConfigured()) {
            val res = ConnectionTestResult(
                success = false,
                modelId = modelId,
                latencyMs = 0L,
                state = OnlineHealthState.FIREBASE_NOT_CONFIGURED,
                message = "Firebase is not configured. Ensure google-services.json and Firebase AI Logic provisioning are present."
            )
            _healthState.value = res.state
            _lastTestResult.value = res
            diagnostics.recordError(DiagnosticCategory.FIREBASE, "Firebase Not Configured", res.message)
            return@withContext res
        }

        if (!isNetworkAvailable()) {
            val res = ConnectionTestResult(
                success = false,
                modelId = modelId,
                latencyMs = 0L,
                state = OnlineHealthState.NO_INTERNET,
                message = "No internet connection available."
            )
            _healthState.value = res.state
            _lastTestResult.value = res
            return@withContext res
        }

        _healthState.value = OnlineHealthState.REQUEST_IN_PROGRESS
        val startNs = System.nanoTime()

        return@withContext try {
            val model = Firebase.ai.generativeModel(modelName = modelId)
            val response = withTimeout(TEST_TIMEOUT_MS) {
                model.generateContent("Respond with OK.")
            }
            val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
            val text = response.text?.trim().orEmpty()
            if (text.isBlank()) {
                val res = ConnectionTestResult(
                    success = false,
                    modelId = modelId,
                    latencyMs = elapsedMs,
                    state = OnlineHealthState.REQUEST_FAILED,
                    message = "Gemini returned an empty response."
                )
                _healthState.value = res.state
                _lastTestResult.value = res
                res
            } else {
                val res = ConnectionTestResult(
                    success = true,
                    modelId = modelId,
                    latencyMs = elapsedMs,
                    state = OnlineHealthState.READY,
                    message = "Connected to $modelId in ${elapsedMs} ms (response: \"${text.take(40)}\")."
                )
                _healthState.value = OnlineHealthState.READY
                _lastTestResult.value = res
                res
            }
        } catch (e: CancellationException) {
            _healthState.value = evaluateBaselineHealth()
            throw e
        } catch (e: Throwable) {
            val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
            val (classifiedState, userMsg) = classifyException(e, modelId)
            diagnostics.recordError(DiagnosticCategory.AI_ENGINE, "Gemini Connection Test Failed", userMsg, e)
            val res = ConnectionTestResult(
                success = false,
                modelId = modelId,
                latencyMs = elapsedMs,
                state = classifiedState,
                message = userMsg
            )
            _healthState.value = classifiedState
            _lastTestResult.value = res
            res
        }
    }

    private fun buildModel(modelId: String, systemPrompt: String?) =
        Firebase.ai.generativeModel(
            modelName = modelId,
            systemInstruction = systemPrompt?.takeIf { it.isNotBlank() }?.let {
                content { text(it) }
            }
        )

    override fun streamResponse(
        prompt: String,
        history: List<ChatMessageEntity>,
        systemPrompt: String
    ): Flow<String> = flow {
        val modelId = modelIdProvider().ifBlank { "gemini-3.8-flash" }
        if (!isFirebaseConfigured()) {
            _healthState.value = OnlineHealthState.FIREBASE_NOT_CONFIGURED
            throw IllegalStateException("Firebase is not configured. Cannot reach Gemini.")
        }
        if (!isNetworkAvailable()) {
            _healthState.value = OnlineHealthState.NO_INTERNET
            throw IllegalStateException("No internet connection. Online Gemini AI is unavailable.")
        }

        _healthState.value = OnlineHealthState.REQUEST_IN_PROGRESS
        val model = buildModel(modelId, systemPrompt)

        val chatHistory = buildList<Content> {
            history.takeLast(12).forEach { msg ->
                when (msg.role) {
                    "user" -> add(content("user") { text(msg.content) })
                    "assistant" -> if (!msg.isError && msg.content.isNotBlank()) {
                        add(content("model") { text(msg.content) })
                    }
                }
            }
        }

        val accumulated = StringBuilder()
        try {
            withTimeout(TIMEOUT_MS) {
                val chat = model.startChat(history = chatHistory)
                chat.sendMessageStream(prompt).collect { chunk ->
                    val piece = chunk.text.orEmpty()
                    if (piece.isNotEmpty()) {
                        accumulated.append(piece)
                        emit(accumulated.toString())
                    }
                }
            }
            if (accumulated.isBlank()) {
                _healthState.value = OnlineHealthState.REQUEST_FAILED
                throw IllegalStateException("Gemini returned an empty response.")
            }
            _healthState.value = OnlineHealthState.READY
        } catch (e: CancellationException) {
            _healthState.value = evaluateBaselineHealth()
            throw e
        } catch (e: Throwable) {
            val (classifiedState, userMsg) = classifyException(e, modelId)
            _healthState.value = classifiedState
            diagnostics.recordError(DiagnosticCategory.AI_ENGINE, "Gemini Stream Failed", userMsg, e)
            throw IllegalStateException(userMsg, e)
        }
    }.flowOn(Dispatchers.IO)

    override suspend fun analyzeImage(bitmap: Bitmap, prompt: String): String = withContext(Dispatchers.IO) {
        val modelId = modelIdProvider().ifBlank { "gemini-3.8-flash" }
        if (!isFirebaseConfigured()) {
            _healthState.value = OnlineHealthState.FIREBASE_NOT_CONFIGURED
            throw IllegalStateException("Firebase is not configured for Online AI vision.")
        }
        if (!isNetworkAvailable()) {
            _healthState.value = OnlineHealthState.NO_INTERNET
            throw IllegalStateException("No internet connection for Online AI image analysis.")
        }

        _healthState.value = OnlineHealthState.REQUEST_IN_PROGRESS
        val scaledBitmap = scaleDownIfNeeded(bitmap, maxDim = 1600)
        val model = buildModel(
            modelId,
            "You are JARVIS, an accurate visual assistant. Describe only what is clearly visible in the image."
        )

        try {
            val text = withTimeout(TIMEOUT_MS) {
                val response = model.generateContent(
                    content {
                        image(scaledBitmap)
                        text(prompt)
                    }
                )
                response.text?.takeIf { it.isNotBlank() }
                    ?: throw IllegalStateException("Online vision model returned an empty description.")
            }
            _healthState.value = OnlineHealthState.READY
            text
        } catch (e: CancellationException) {
            _healthState.value = evaluateBaselineHealth()
            throw e
        } catch (e: Throwable) {
            val (classifiedState, userMsg) = classifyException(e, modelId)
            _healthState.value = classifiedState
            diagnostics.recordError(DiagnosticCategory.CAMERA, "Online Vision Failed", userMsg, e)
            throw IllegalStateException(userMsg, e)
        } finally {
            if (scaledBitmap !== bitmap && !scaledBitmap.isRecycled) {
                scaledBitmap.recycle()
            }
        }
    }

    internal fun classifyException(e: Throwable, modelId: String): Pair<OnlineHealthState, String> {
        if (e is TimeoutCancellationException || e is SocketTimeoutException) {
            return OnlineHealthState.TIMEOUT to
                "Online AI request timed out while waiting for $modelId. Check your network and retry."
        }
        if (e is UnknownHostException || e is ConnectException) {
            return OnlineHealthState.NO_INTERNET to "Network unreachable while contacting Gemini."
        }
        val raw = (e.localizedMessage ?: e.message ?: e::class.java.simpleName)
        val lower = raw.lowercase()
        return when {
            lower.contains("timeout") || lower.contains("timed out") -> {
                OnlineHealthState.TIMEOUT to
                    "Online AI request timed out while waiting for $modelId. Check your network and retry."
            }
            lower.contains("app check") || lower.contains("appcheck") || lower.contains("403") || lower.contains("attestation") -> {
                OnlineHealthState.APP_CHECK_FAILED to
                    "Firebase App Check verification failed (HTTP 403). Ensure debug token / reCAPTCHA is valid for this build. ($raw)"
            }
            lower.contains("not found") || lower.contains("404") || lower.contains("unsupported") || (lower.contains("model") && lower.contains("invalid")) -> {
                OnlineHealthState.MODEL_UNAVAILABLE to
                    "Model \"$modelId\" is unavailable or unsupported ($raw). Try switching to gemini-3.8-flash in Settings."
            }
            lower.contains("401") || lower.contains("unauthenticated") || lower.contains("api key") || lower.contains("unauthorized") || lower.contains("permission_denied") -> {
                OnlineHealthState.AUTH_CONFIG_FAILED to
                    "Firebase AI Logic authentication/configuration error ($raw)."
            }
            lower.contains("429") || lower.contains("quota") || lower.contains("rate") -> {
                OnlineHealthState.REQUEST_FAILED to
                    "Gemini API rate limit or quota exceeded ($raw)."
            }
            else -> {
                OnlineHealthState.REQUEST_FAILED to "Online AI error ($modelId): $raw"
            }
        }
    }

    private fun scaleDownIfNeeded(bitmap: Bitmap, maxDim: Int): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= maxDim && h <= maxDim) return bitmap
        val ratio = minOf(maxDim.toFloat() / w, maxDim.toFloat() / h)
        val targetW = (w * ratio).toInt().coerceAtLeast(1)
        val targetH = (h * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
    }
}
