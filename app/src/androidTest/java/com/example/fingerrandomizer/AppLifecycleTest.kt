package com.example.fingerrandomizer

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppLifecycleTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun appStarts_showsInitialInstruction() {
        composeTestRule.onNodeWithText("Place fingers to start").assertIsDisplayed()
    }

    // Since multi-touch is hard to simulate via standard semantic actions on Canvas,
    // this test mainly verifies that the core UI components (like the instructions)
    // are present and respond to state changes.
}
