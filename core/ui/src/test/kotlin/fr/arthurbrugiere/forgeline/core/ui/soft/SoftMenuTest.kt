package fr.arthurbrugiere.forgeline.core.ui.soft

import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SoftMenuTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun a_choice_s_menu_marks_the_current_option_and_reports_the_one_picked() {
        val picked = mutableListOf<Int>()
        composeRule.setContent {
            SoftTheme(SoftLight) {
                SoftChoicePill(name = "Forge", options = listOf("GitHub", "Codeberg"), selected = 0, onSelect = { picked += it })
            }
        }

        composeRule.onNode(hasContentDescription("Forge")).performClick()
        composeRule.onNode(hasText("GitHub") and hasClickAction()).assertIsSelected()
        composeRule.onNode(hasText("Codeberg") and hasClickAction()).assertIsNotSelected().performClick()

        assertThat(picked).containsExactly(1)
    }

    @Test
    fun a_snackbar_s_action_can_be_pressed() {
        val state = SnackbarHostState()
        var result: SnackbarResult? = null
        composeRule.setContent {
            SoftTheme(SoftDark) {
                SoftSnackbarHost(state)
                LaunchedEffect(Unit) { result = state.showSnackbar("Marked as done", actionLabel = "Undo") }
            }
        }

        composeRule.onNode(hasText("Marked as done")).assertExists()
        composeRule.onNode(hasText("Undo") and hasClickAction()).performClick()
        composeRule.waitForIdle()

        assertThat(result).isEqualTo(SnackbarResult.ActionPerformed)
    }
}
