package com.example.reminders

import com.example.controls.PhoneControlManager
import com.example.data.local.JarvisSettings
import com.example.data.local.RoutineActionType
import com.example.data.local.RoutineStep
import com.example.voice.SpeechOutputController

data class RoutineExecutionReport(
    val allSucceeded: Boolean,
    val summary: String
)

class RoutineExecutor(
    private val phoneControlManager: PhoneControlManager,
    private val speechOutput: SpeechOutputController,
    private val settingsProvider: () -> JarvisSettings
) {
    fun executeSteps(
        steps: List<RoutineStep>,
        speakHandler: (text: String, speechRate: Float, languageTag: String, preferredVoiceName: String?) -> Unit = speechOutput::speak
    ): RoutineExecutionReport {
        if (steps.isEmpty()) {
            return RoutineExecutionReport(false, "Routine has no steps configured.")
        }

        val logs = mutableListOf<String>()
        var allOk = true

        steps.forEachIndexed { index, step ->
            val stepNum = index + 1
            when (step.actionType) {
                RoutineActionType.READ_BATTERY -> {
                    val b = phoneControlManager.getBatteryTelemetry()
                    val msg = "Battery is ${b.levelPercent}% (${b.statusLabel})."
                    val s = settingsProvider()
                    if (s.ttsEnabled) {
                        speakHandler(msg, s.ttsSpeechRate, s.language.tag, s.ttsVoiceName)
                    }
                    logs.add("$stepNum. $msg")
                }

                RoutineActionType.SPEAK_TEXT -> {
                    val text = step.parameter.ifBlank { "JARVIS routine active." }
                    val s = settingsProvider()
                    speakHandler(text, s.ttsSpeechRate, s.language.tag, s.ttsVoiceName)
                    logs.add("$stepNum. Spoke: \"$text\"")
                }

                RoutineActionType.OPEN_APP -> {
                    val res = phoneControlManager.launchApp(step.parameter)
                    if (!res.success) allOk = false
                    logs.add("$stepNum. ${res.message}")
                }

                RoutineActionType.OPEN_SETTINGS -> {
                    val res = when (step.parameter.lowercase()) {
                        "wifi", "wi-fi" -> phoneControlManager.openWifiSettings()
                        "bluetooth" -> phoneControlManager.openBluetoothSettings()
                        "display", "brightness" -> phoneControlManager.openDisplaySettings()
                        else -> phoneControlManager.openSystemSettings()
                    }
                    if (!res.success) allOk = false
                    logs.add("$stepNum. ${res.message}")
                }

                RoutineActionType.SET_MEDIA_VOLUME -> {
                    val pct = step.parameter.toIntOrNull() ?: 50
                    val res = phoneControlManager.setMediaVolumePercent(pct)
                    if (!res.success) allOk = false
                    logs.add("$stepNum. ${res.message}")
                }
            }
        }

        return RoutineExecutionReport(
            allSucceeded = allOk,
            summary = logs.joinToString("\n")
        )
    }
}
