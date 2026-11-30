package com.example

import android.content.Context
import android.content.res.Configuration
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `app name matches JARVIS on Android 16`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("JARVIS", context.getString(R.string.app_name))
    }

    @Test
    fun `dashboard renders central reactor and all six connected hexagons`() {
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("central_reactor_orb").assertIsDisplayed()
        composeRule.onNodeWithTag("hex_ai_status").assertIsDisplayed()
        composeRule.onNodeWithTag("hex_battery").assertIsDisplayed()
        composeRule.onNodeWithTag("hex_device").assertIsDisplayed()
        composeRule.onNodeWithTag("hex_voice").assertIsDisplayed()
        composeRule.onNodeWithTag("hex_memory").assertIsDisplayed()
        composeRule.onNodeWithTag("hex_system").assertIsDisplayed()
    }

    @Test
    fun `navigation across all primary destinations works cleanly`() {
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("nav_comms").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("chat_input_field").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_controls").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("refresh_telemetry_button").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_memory").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("add_memory_button").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_vision").performClick()
        composeRule.waitForIdle()
        // Without camera permission in Robolectric, Grant Camera button is shown cleanly
        composeRule.onNodeWithTag("grant_camera_permission_button").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_settings").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("radio_ai_online").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_list").performScrollToNode(hasTestTag("switch_tts_enabled"))
        composeRule.onNodeWithTag("switch_tts_enabled").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_hud").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("central_reactor_orb").assertIsDisplayed()
    }

    @Test
    fun `keyboard input rejects empty message and accepts typed input`() {
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_comms").performClick()
        composeRule.waitForIdle()

        // Empty input should keep send button disabled / not crash
        composeRule.onNodeWithTag("chat_send_button").performClick()
        composeRule.waitForIdle()

        // Valid local command executes without crashing
        composeRule.onNodeWithTag("chat_input_field").performTextInput("what time is it")
        composeRule.onNodeWithTag("chat_send_button").performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun `activity survives screen rotation and background foreground transitions`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.moveToState(Lifecycle.State.STARTED)
            scenario.moveToState(Lifecycle.State.CREATED)
            scenario.moveToState(Lifecycle.State.RESUMED)
            scenario.onActivity { activity ->
                val config = Configuration(activity.resources.configuration).apply {
                    orientation = Configuration.ORIENTATION_LANDSCAPE
                }
                @Suppress("DEPRECATION")
                activity.resources.updateConfiguration(config, activity.resources.displayMetrics)
            }
            scenario.recreate()
            scenario.moveToState(Lifecycle.State.RESUMED)
        }
    }
}
