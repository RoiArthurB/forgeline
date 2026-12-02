package fr.arthurbrugiere.forgeline

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.espresso.Espresso.pressBack
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class AppSmokeTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    private fun tab(label: String) = composeRule.onNode(hasContentDescription(label) and isSelectable())

    @Before
    fun appWindowHasFocus() {
        val deadline = System.currentTimeMillis() + 10_000
        var focused = false
        while (!focused && System.currentTimeMillis() < deadline) {
            composeRule.runOnUiThread { focused = composeRule.activity.hasWindowFocus() }
            if (!focused) Thread.sleep(100)
        }
        check(focused) { "Forgeline never got window focus: another window (system dialog, ANR) is in front." }
    }

    @Test
    fun gets_past_the_splash_screen() {
        awaitTabs()
    }

    private fun awaitTabs() {
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodes(hasText("See what’s rising")).fetchSemanticsNodes().isNotEmpty() ||
                composeRule.onAllNodes(hasContentDescription("Inbox") and isSelectable()).fetchSemanticsNodes().isNotEmpty()
        }
        if (composeRule.onAllNodes(hasText("See what’s rising")).fetchSemanticsNodes().isNotEmpty()) composeRule.onNodeWithText("Skip").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodes(hasContentDescription("Inbox") and isSelectable()).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun signed_out_it_opens_on_trending_and_back_returns_there() {
        awaitTabs()
        tab("Trending").assertIsSelected()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodes(hasText("paperclip", substring = true)).fetchSemanticsNodes().isNotEmpty()
        }
        tab("Inbox").performClick()
        composeRule.onNodeWithText("Your notifications, in one place").assertIsDisplayed()
        tab("Feed").performClick()
        composeRule.onNodeWithText("What the people you follow are making").assertIsDisplayed()

        pressBack()

        composeRule.waitUntil(5_000) {
            composeRule.onAllNodes(hasText("paperclip", substring = true)).fetchSemanticsNodes().isNotEmpty()
        }
        tab("Trending").assertIsSelected()
    }

    @Test
    fun reach_credits_through_settings_and_come_back() {
        awaitTabs()
        tab("You").performClick()
        composeRule.onNode(androidx.compose.ui.test.hasContentDescription("Settings")).performClick()
        composeRule.onNode(hasScrollAction() and !SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText)).performScrollToNode(hasText("About"))
        composeRule.onNodeWithText("About").performClick()
        composeRule.onNodeWithText("Credits and licenses").performClick()
        composeRule.onNodeWithText("Read the license").assertIsDisplayed()

        composeRule.onNode(hasContentDescription("Navigate up")).performClick()
        composeRule.onNodeWithText("Source code").assertIsDisplayed()
    }

    @Test
    fun sign_in_then_triage_the_inbox_and_read_the_feed() {
        awaitTabs()
        tab("Inbox").performClick()
        composeRule.onNodeWithText("Sign in").performClick()
        composeRule.onNodeWithText("github.com").performClick()
        val tokenField = composeRule.onNode(hasContentDescription("Personal access token") and hasSetTextAction())
        tokenField.performTextInput("ghp_emulator")
        tokenField.performImeAction()

        composeRule.waitUntil(10_000) {
            composeRule.onAllNodes(hasText("Heartbeat recovery escalates too early")).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Heartbeat recovery escalates too early").performClick()
        composeRule.waitUntil(10_000) {
            composeRule.onAllNodes(hasText("I can reproduce this on every restart.", substring = true)).fetchSemanticsNodes().isNotEmpty()
        }

        pressBack()
        tab("Feed").performClick()
        composeRule.waitUntil(10_000) {
            composeRule.onAllNodes(hasText("octocat opened an issue in paperclipai/\u2060paperclip", substring = true)).fetchSemanticsNodes().isNotEmpty()
        }

        tab("You").performClick()
        composeRule.onNode(androidx.compose.ui.test.hasContentDescription("Settings")).performClick()
        composeRule.onNodeWithText("Accounts").performClick()
        composeRule.onNodeWithText("Sign out").performClick()
        composeRule.onAllNodesWithText("Sign out")[1].performClick()
    }

    @Test
    fun theme_choice_survives_an_activity_recreation() {
        awaitTabs()
        tab("You").performClick()
        composeRule.onNode(androidx.compose.ui.test.hasContentDescription("Settings")).performClick()
        composeRule.onNodeWithText("Appearance").performClick()
        composeRule.onAllNodesWithText("Dark").onFirst().performClick()

        composeRule.activityRule.scenario.recreate()

        composeRule.onAllNodesWithText("Dark").onFirst().assertIsSelected()
        composeRule.onNodeWithText("System").performClick()
    }
}
