package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DiagnosticsUiRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `settings navigates to diagnostics screen and displays copyable system report`() {
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_settings").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("settings_list").performScrollToNode(hasTestTag("btn_open_diagnostics"))
        composeRule.onNodeWithTag("btn_open_diagnostics").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("diagnostics_list").performScrollToNode(hasText("Audio Session & Active Owner"))
        composeRule.onNodeWithText("Audio Session & Active Owner").assertIsDisplayed()
        composeRule.onNodeWithTag("diagnostics_list").performScrollToNode(hasText("AudioRecord Hardware State"))
        composeRule.onNodeWithText("AudioRecord Hardware State").assertIsDisplayed()

        composeRule.onNodeWithTag("diagnostics_list").performScrollToNode(hasTestTag("diag_test_ai_button"))
        composeRule.onNodeWithTag("diag_test_ai_button").assertIsDisplayed()

        composeRule.onNodeWithTag("diagnostics_list").performScrollToNode(hasTestTag("diag_copy_button"))
        composeRule.onNodeWithTag("diag_copy_button").assertIsDisplayed()

        composeRule.onNodeWithTag("diagnostics_back_button").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("settings_list").performScrollToNode(hasTestTag("radio_ai_online"))
        composeRule.onNodeWithTag("radio_ai_online").assertIsDisplayed()
    }
}
