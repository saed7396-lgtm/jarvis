package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.core.design.HudThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

enum class AiEngineMode(val label: String) {
    ONLINE("Online AI (Gemini)"),
    OFFLINE("Offline AI (Local Model)"),
    AUTO("Automatic")
}

enum class AssistantLanguage(val tag: String, val displayName: String) {
    ENGLISH_US("en-US", "English (US)"),
    ENGLISH_UK("en-GB", "English (UK)"),
    SPANISH("es-ES", "Español"),
    FRENCH("fr-FR", "Français"),
    GERMAN("de-DE", "Deutsch")
}

data class JarvisSettings(
    val aiEngineMode: AiEngineMode = AiEngineMode.AUTO,
    val onlineModelId: String = "gemini-3.8-flash",
    val offlineLlmModelPath: String? = null,
    val offlineLlmModelName: String? = null,
    val offlineLlmVerified: Boolean = false,
    val wakeWordModelPath: String? = null,
    val wakeWordEnabled: Boolean = false,
    val ttsEnabled: Boolean = true,
    val ttsSpeechRate: Float = 1.0f,
    val ttsVoiceName: String? = null,
    val memoryEnabled: Boolean = true,
    val startupAnimationEnabled: Boolean = true,
    val hudThemeMode: HudThemeMode = HudThemeMode.ARC_CYAN,
    val language: AssistantLanguage = AssistantLanguage.ENGLISH_US
)

val Context.jarvisSettingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "jarvis_settings")

class SettingsRepository(private val dataStore: DataStore<Preferences>) {

    private object Keys {
        val AI_ENGINE_MODE = stringPreferencesKey("ai_engine_mode")
        val ONLINE_MODEL_ID = stringPreferencesKey("online_model_id")
        val OFFLINE_LLM_MODEL_PATH = stringPreferencesKey("offline_llm_model_path")
        val OFFLINE_LLM_MODEL_NAME = stringPreferencesKey("offline_llm_model_name")
        val OFFLINE_LLM_VERIFIED = booleanPreferencesKey("offline_llm_verified")
        val WAKE_WORD_MODEL_PATH = stringPreferencesKey("wake_word_model_path")
        val WAKE_WORD_ENABLED = booleanPreferencesKey("wake_word_enabled")
        val TTS_ENABLED = booleanPreferencesKey("tts_enabled")
        val TTS_SPEECH_RATE = floatPreferencesKey("tts_speech_rate")
        val TTS_VOICE_NAME = stringPreferencesKey("tts_voice_name")
        val MEMORY_ENABLED = booleanPreferencesKey("memory_enabled")
        val STARTUP_ANIMATION_ENABLED = booleanPreferencesKey("startup_animation_enabled")
        val HUD_THEME_MODE = stringPreferencesKey("hud_theme_mode")
        val LANGUAGE_TAG = stringPreferencesKey("language_tag")
    }

    val settingsFlow: Flow<JarvisSettings> = dataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { prefs ->
            JarvisSettings(
                aiEngineMode = prefs[Keys.AI_ENGINE_MODE]?.let { runCatching { AiEngineMode.valueOf(it) }.getOrNull() }
                    ?: AiEngineMode.AUTO,
                onlineModelId = prefs[Keys.ONLINE_MODEL_ID] ?: "gemini-3.8-flash",
                offlineLlmModelPath = prefs[Keys.OFFLINE_LLM_MODEL_PATH],
                offlineLlmModelName = prefs[Keys.OFFLINE_LLM_MODEL_NAME],
                offlineLlmVerified = prefs[Keys.OFFLINE_LLM_VERIFIED] ?: false,
                wakeWordModelPath = prefs[Keys.WAKE_WORD_MODEL_PATH],
                wakeWordEnabled = prefs[Keys.WAKE_WORD_ENABLED] ?: false,
                ttsEnabled = prefs[Keys.TTS_ENABLED] ?: true,
                ttsSpeechRate = (prefs[Keys.TTS_SPEECH_RATE] ?: 1.0f).coerceIn(0.5f, 2.0f),
                ttsVoiceName = prefs[Keys.TTS_VOICE_NAME],
                memoryEnabled = prefs[Keys.MEMORY_ENABLED] ?: true,
                startupAnimationEnabled = prefs[Keys.STARTUP_ANIMATION_ENABLED] ?: true,
                hudThemeMode = prefs[Keys.HUD_THEME_MODE]?.let { runCatching { HudThemeMode.valueOf(it) }.getOrNull() }
                    ?: HudThemeMode.ARC_CYAN,
                language = prefs[Keys.LANGUAGE_TAG]?.let { tag ->
                    AssistantLanguage.entries.firstOrNull { it.tag == tag }
                } ?: AssistantLanguage.ENGLISH_US
            )
        }

    suspend fun setAiEngineMode(mode: AiEngineMode) {
        dataStore.edit { it[Keys.AI_ENGINE_MODE] = mode.name }
    }

    suspend fun setOnlineModelId(modelId: String) {
        dataStore.edit { it[Keys.ONLINE_MODEL_ID] = modelId }
    }

    suspend fun setOfflineLlmModel(path: String?, name: String?, verified: Boolean) {
        dataStore.edit { prefs ->
            if (path == null) prefs.remove(Keys.OFFLINE_LLM_MODEL_PATH) else prefs[Keys.OFFLINE_LLM_MODEL_PATH] = path
            if (name == null) prefs.remove(Keys.OFFLINE_LLM_MODEL_NAME) else prefs[Keys.OFFLINE_LLM_MODEL_NAME] = name
            prefs[Keys.OFFLINE_LLM_VERIFIED] = verified
        }
    }

    suspend fun setWakeWordModelPath(path: String?) {
        dataStore.edit { prefs ->
            if (path == null) prefs.remove(Keys.WAKE_WORD_MODEL_PATH) else prefs[Keys.WAKE_WORD_MODEL_PATH] = path
        }
    }

    suspend fun setWakeWordEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.WAKE_WORD_ENABLED] = enabled }
    }

    suspend fun setTtsEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.TTS_ENABLED] = enabled }
    }

    suspend fun setTtsSpeechRate(rate: Float) {
        dataStore.edit { it[Keys.TTS_SPEECH_RATE] = rate.coerceIn(0.5f, 2.0f) }
    }

    suspend fun setTtsVoiceName(name: String?) {
        dataStore.edit { prefs ->
            if (name == null) prefs.remove(Keys.TTS_VOICE_NAME) else prefs[Keys.TTS_VOICE_NAME] = name
        }
    }

    suspend fun setMemoryEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.MEMORY_ENABLED] = enabled }
    }

    suspend fun setStartupAnimationEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.STARTUP_ANIMATION_ENABLED] = enabled }
    }

    suspend fun setHudThemeMode(mode: HudThemeMode) {
        dataStore.edit { it[Keys.HUD_THEME_MODE] = mode.name }
    }

    suspend fun setLanguage(language: AssistantLanguage) {
        dataStore.edit { it[Keys.LANGUAGE_TAG] = language.tag }
    }
}
