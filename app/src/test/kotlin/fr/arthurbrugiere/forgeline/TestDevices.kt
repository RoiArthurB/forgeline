package fr.arthurbrugiere.forgeline

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick

const val PHONE = "w411dp-h914dp-xxhdpi"

const val FLOW_WAIT_MILLIS = 15_000L

const val WRITE_LATENCY_MILLIS = 300L

fun ComposeTestRule.waitUntilAsked(asked: () -> Boolean) = waitUntil(FLOW_WAIT_MILLIS) {
    waitForIdle()
    asked()
}

const val WELCOME_LEAD = "See what’s rising"

fun ComposeTestRule.leaveWelcome() {
    waitUntil(FLOW_WAIT_MILLIS) {
        onAllNodes(hasText(WELCOME_LEAD)).fetchSemanticsNodes().isNotEmpty() ||
            onAllNodes(hasContentDescription("Trending") and isSelectable()).fetchSemanticsNodes().isNotEmpty()
    }
    if (onAllNodes(hasText(WELCOME_LEAD)).fetchSemanticsNodes().isNotEmpty()) onNodeWithText("Skip").performClick()
}
