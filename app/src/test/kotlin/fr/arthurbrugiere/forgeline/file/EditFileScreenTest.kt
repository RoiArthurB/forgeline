package fr.arthurbrugiere.forgeline.file

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.PHONE
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.repo.Loadable
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class EditFileScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val events = mutableListOf<String>()

    private val loaded = EditFileUiState(FileTarget(RepoId("octo", "repo"), "README.md", "main"), original = Loadable.Loaded("hello"), text = "hello")

    private fun setContent(initial: EditFileUiState) {
        composeRule.setContent {
            var state by remember { mutableStateOf(initial) }
            EditFileScreen(
                state = state,
                onBack = { events += "back" },
                onRetry = { events += "retry" },
                onTextChange = { state = state.copy(text = it) },
                onMessageChange = { state = state.copy(message = it) },
                onNewBranchChosen = {
                    events += "new-branch:$it"
                    state = state.copy(toNewBranch = it)
                },
                onNewBranchChange = { state = state.copy(newBranch = it) },
                onSend = { events += "send" },
            )
        }
    }

    @Test
    fun nothing_is_committed_until_the_file_changes() {
        setContent(loaded)

        composeRule.onNodeWithText("Commit").assertIsNotEnabled()
        composeRule.onNodeWithTag(FILE_EDITOR_TAG).performTextInput("!")
        composeRule.onNodeWithText("Commit").assertIsEnabled()
    }

    @Test
    fun a_commit_asks_for_a_message_and_where_it_goes() {
        setContent(loaded.copy(text = "hello!"))

        composeRule.onNodeWithText("Commit").performClick()
        composeRule.onNodeWithText("Commit to main").assertExists()
        composeRule.onNodeWithText("Start a new branch").performClick()
        composeRule.onNodeWithText("Then open a pull request into main").assertExists()
        composeRule.onNodeWithText("edit-readme").assertExists()
        composeRule.onAllNodesWithText("Commit changes").onLast().performClick()

        assertThat(events).containsExactly("new-branch:true", "send").inOrder()
    }

    @Test
    fun a_branch_name_git_refuses_is_flagged() {
        setContent(loaded.copy(text = "hello!", toNewBranch = true, newBranch = "a..b"))

        composeRule.onNodeWithText("Commit").performClick()

        composeRule.onNodeWithText("Pick another name: Git won't take this one.").assertExists()
        composeRule.onAllNodesWithText("Commit changes").onLast().assertIsNotEnabled()
    }

    @Test
    fun a_refused_commit_says_why() {
        setContent(loaded.copy(text = "hello!", error = ForgeError.Http(409, "Conflict")))

        composeRule.onNodeWithText("Commit").performClick()

        composeRule.onNodeWithText("GitHub refused the commit. Someone may have changed the file meanwhile, or the branch is protected.").assertExists()
    }

    @Test
    fun leaving_with_an_edit_asks_first() {
        setContent(loaded.copy(text = "hello!"))

        composeRule.onNode(hasContentDescription("Navigate up")).performClick()
        assertThat(events).isEmpty()
        composeRule.onNodeWithText("Discard your changes?").assertExists()
        composeRule.onNodeWithText("Discard").performClick()

        assertThat(events).containsExactly("back")
    }

    @Test
    fun leaving_without_an_edit_goes_straight_back() {
        setContent(loaded)

        composeRule.onNode(hasContentDescription("Navigate up")).performClick()

        assertThat(events).containsExactly("back")
    }

    @Test
    fun a_file_that_could_not_be_loaded_can_be_asked_again() {
        setContent(loaded.copy(original = Loadable.Failed(ForgeError.Network)))

        composeRule.onNodeWithText("Retry").performClick()

        assertThat(events).containsExactly("retry")
        composeRule.onNodeWithText("Commit").assertDoesNotExist()
    }
}
