package fr.arthurbrugiere.forgeline.pull

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.PHONE
import fr.arthurbrugiere.forgeline.core.model.DiffLine
import fr.arthurbrugiere.forgeline.core.model.DiffLineKind
import fr.arthurbrugiere.forgeline.core.ui.theme.ForgelineTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class LineRemarkSheetTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val added = mutableListOf<String>()

    private val starts = mutableListOf<DiffLine?>()

    private fun setContent(line: DiffLine?, above: List<DiffLine> = emptyList()) = composeRule.setContent {
        ForgelineTheme {
            LineRemarkSheet(
                LineTarget("src/Upload.kt", line, above),
                onAdd = { body, start ->
                    added += body
                    starts += start
                },
                onDismiss = {},
            )
        }
    }

    @Test
    @Config(qualifiers = "w360dp-h560dp-xhdpi", fontScale = 2.0f)
    fun at_large_text_a_remark_s_sheet_scrolls_to_its_button() {
        val line = DiffLine(DiffLineKind.ADDED, "    retry { send(file) }", oldNumber = null, newNumber = 3)
        setContent(line, above = listOf(DiffLine(DiffLineKind.CONTEXT, "fun upload() {", oldNumber = 1, newNumber = 1), DiffLine(DiffLineKind.CONTEXT, "    val tries = 3", oldNumber = 2, newNumber = 2)))

        composeRule.onNodeWithText("Add to the review").performScrollTo().assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w360dp-h560dp-xhdpi", fontScale = 2.0f)
    fun at_large_text_the_review_sheet_scrolls_to_its_button() {
        composeRule.setContent {
            ForgelineTheme {
                ReviewSheet(fr.arthurbrugiere.forgeline.core.model.ReviewVerdict.entries.toSet(), remarks = 2, isSending = false, error = null, onSubmit = { _, _ -> }, onDismiss = {})
            }
        }

        composeRule.onNodeWithText("Send review").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun a_suggested_change_starts_from_the_line_as_it_is() {
        setContent(DiffLine(DiffLineKind.ADDED, "    retry { send(file) }", oldNumber = null, newNumber = 3))

        composeRule.onNode(hasSetTextAction()).performTextInput("Three times:")
        composeRule.onNodeWithText("Suggest a change").performClick()
        composeRule.onNodeWithText("Add to the review").performClick()

        assertThat(added).containsExactly("Three times:\n```suggestion\n    retry { send(file) }\n```\n")
    }

    @Test
    fun a_line_the_change_takes_away_can_t_be_suggested_over() {
        setContent(DiffLine(DiffLineKind.REMOVED, "    send(file)", oldNumber = 2, newNumber = null))

        composeRule.onNodeWithText("Upload.kt, line 2").assertIsDisplayed()
        composeRule.onNodeWithText("Suggest a change").assertDoesNotExist()
    }

    private val first = DiffLine(DiffLineKind.CONTEXT, "fun upload() {", oldNumber = 1, newNumber = 1)
    private val second = DiffLine(DiffLineKind.ADDED, "    retry {", oldNumber = null, newNumber = 2)
    private val third = DiffLine(DiffLineKind.ADDED, "        send(file)", oldNumber = null, newNumber = 3)

    @Test
    fun a_remark_reaches_up_over_the_lines_above_and_its_suggestion_holds_them_all() {
        setContent(third, above = listOf(second, first))

        composeRule.onNodeWithText("One more line above").performClick()
        composeRule.onNodeWithText("One more line above").performClick()
        composeRule.onNodeWithText("Lines 1 to 3").assertIsDisplayed()
        composeRule.onNodeWithText("One line fewer").performClick()
        composeRule.onNodeWithText("Lines 2 to 3").assertIsDisplayed()
        composeRule.onNodeWithText("Suggest a change").performClick()
        composeRule.onNodeWithText("Add to the review").performClick()

        assertThat(added).containsExactly("```suggestion\n    retry {\n        send(file)\n```\n")
        assertThat(starts).containsExactly(second)
    }

    @Test
    fun a_remark_on_the_whole_file_says_so_and_suggests_nothing() {
        setContent(null)

        composeRule.onNodeWithText("Upload.kt, the whole file").assertIsDisplayed()
        composeRule.onNodeWithText("Suggest a change").assertDoesNotExist()
        composeRule.onNodeWithText("One more line above").assertDoesNotExist()
    }

    @Test
    fun a_review_names_people_from_the_repository_when_at_is_typed() {
        var asked = 0
        val source = fr.arthurbrugiere.forgeline.issue.MentionSource(listOf(fr.arthurbrugiere.forgeline.core.model.ForgeUser("ada", "Ada Lovelace", null))) { asked++ }
        val sent = mutableListOf<String>()
        composeRule.setContent {
            ForgelineTheme {
                androidx.compose.runtime.CompositionLocalProvider(fr.arthurbrugiere.forgeline.issue.LocalMentionSource provides source) {
                    ReviewSheet(setOf(fr.arthurbrugiere.forgeline.core.model.ReviewVerdict.COMMENT), remarks = 0, isSending = false, error = null, onSubmit = { _, body -> sent += body }, onDismiss = {})
                }
            }
        }

        composeRule.onNode(hasSetTextAction()).performTextInput("Thanks @ad")
        composeRule.onNodeWithContentDescription("@ada, Ada Lovelace").performClick()
        composeRule.onNodeWithText("Send review").performScrollTo().performClick()

        assertThat(asked).isEqualTo(1)
        assertThat(sent).containsExactly("Thanks @ada ")
    }

    @Test
    fun a_line_remark_names_people_too() {
        val source = fr.arthurbrugiere.forgeline.issue.MentionSource(listOf(fr.arthurbrugiere.forgeline.core.model.ForgeUser("bob", null, null))) {}
        composeRule.setContent {
            ForgelineTheme {
                androidx.compose.runtime.CompositionLocalProvider(fr.arthurbrugiere.forgeline.issue.LocalMentionSource provides source) {
                    LineRemarkSheet(LineTarget("src/Upload.kt", null, emptyList()), onAdd = { body, _ -> added += body }, onDismiss = {})
                }
            }
        }

        composeRule.onNode(hasSetTextAction()).performTextInput("@b")
        composeRule.onNodeWithContentDescription("@bob").performClick()
        composeRule.onNodeWithText("Add to the review").performScrollTo().performClick()

        assertThat(added).containsExactly("@bob ")
    }
}
