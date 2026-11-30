package com.example

import com.example.ai.AiEngineRouter
import com.example.ai.AiStreamEvent
import com.example.ai.RoutableAiEngine
import com.example.data.local.AiEngineMode
import com.example.data.local.ChatMessageEntity
import com.example.data.local.JarvisSettings
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AiRouterAndControlsUnitTest {

    private class FakeEngine(
        override val engineLabel: String,
        private val available: Boolean,
        private val chunks: List<String> = emptyList(),
        private val errorToThrow: Throwable? = null
    ) : RoutableAiEngine {
        override fun isAvailableNow(): Boolean = available

        override fun streamResponse(
            prompt: String,
            history: List<ChatMessageEntity>,
            systemPrompt: String
        ): Flow<String> = flow {
            errorToThrow?.let { throw it }
            val sb = StringBuilder()
            for (c in chunks) {
                sb.append(c)
                emit(sb.toString())
            }
        }
    }

    @Test
    fun `streaming response emits connecting then incremental chunks and completes`() = runTest {
        val online = FakeEngine("Online (gemini-3.8-flash)", available = true, chunks = listOf("Hello ", "Commander."))
        val offline = FakeEngine("Offline", available = false)
        val router = AiEngineRouter(online, offline) { JarvisSettings(aiEngineMode = AiEngineMode.ONLINE) }

        val events = router.streamChat("Hi", emptyList(), "System").toList()

        assertEquals(4, events.size)
        assertTrue(events[0] is AiStreamEvent.Connecting)
        assertTrue(events[1] is AiStreamEvent.Chunk)
        assertEquals("Hello ", (events[1] as AiStreamEvent.Chunk).accumulatedText)
        assertEquals("Hello Commander.", (events[2] as AiStreamEvent.Chunk).accumulatedText)
        assertTrue(events[3] is AiStreamEvent.Completed)
        assertEquals("Hello Commander.", (events[3] as AiStreamEvent.Completed).finalText)
    }

    @Test
    fun `auto mode switches to offline when online unavailable and offline verified`() = runTest {
        val online = FakeEngine("Online", available = false)
        val offline = FakeEngine("Offline (Gemma)", available = true, chunks = listOf("Local reply"))
        val router = AiEngineRouter(online, offline) { JarvisSettings(aiEngineMode = AiEngineMode.AUTO) }

        val events = router.streamChat("Ping", emptyList(), "System").toList()
        val completed = events.last() as AiStreamEvent.Completed
        assertEquals("Local reply", completed.finalText)
        assertTrue(completed.switchNotice?.contains("Offline AI") == true)
    }

    @Test
    fun `timeout error surfaces clearly via AiStreamEvent Failed`() = runTest {
        val timeoutOnline = object : RoutableAiEngine {
            override val engineLabel = "Online (gemini-3.8-flash)"
            override fun isAvailableNow() = true
            override fun streamResponse(
                prompt: String,
                history: List<ChatMessageEntity>,
                systemPrompt: String
            ): Flow<String> = flow {
                try {
                    withTimeout(1) {
                        kotlinx.coroutines.delay(100)
                    }
                } catch (e: TimeoutCancellationException) {
                    throw IllegalStateException("Online AI request timed out after 60 seconds.")
                }
            }
        }
        val offline = FakeEngine("Offline", available = false)
        val router = AiEngineRouter(timeoutOnline, offline) { JarvisSettings(aiEngineMode = AiEngineMode.ONLINE) }

        val events = router.streamChat("Test timeout", emptyList(), "System").toList()
        val failed = events.last() as AiStreamEvent.Failed
        assertTrue(failed.errorMessage.contains("timed out"))
    }

    @Test
    fun `auto mode reports unavailable cleanly when neither online nor offline model exists`() = runTest {
        val online = FakeEngine("Online", available = false)
        val offline = FakeEngine("Offline", available = false)
        val router = AiEngineRouter(online, offline) { JarvisSettings(aiEngineMode = AiEngineMode.AUTO) }

        val events = router.streamChat("Hello", emptyList(), "System").toList()
        val failed = events.single() as AiStreamEvent.Failed
        assertTrue(failed.errorMessage.contains("Automatic mode cannot run AI"))
    }
}
