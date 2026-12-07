package fr.arthurbrugiere.forgeline.pull

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.isNotSelected
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.PHONE
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.model.IssueTemplate
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.testing.commit
import fr.arthurbrugiere.forgeline.core.ui.theme.ForgelineTheme
import fr.arthurbrugiere.forgeline.file.FileTarget
import fr.arthurbrugiere.forgeline.repo.Loadable
import fr.arthurbrugiere.forgeline.ui.assertEveryTargetIsAtLeast48dp
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class BlameAndNewPullRequestScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val events = mutableListOf<String>()
    private val tools = RepoId("octo", "tools")
    private val file = FileTarget(tools, "src/Main.kt", "main")

    private fun blame(blocks: Loadable<List<BlameBlock>>, onOpenRepo: (() -> Unit)? = null) = composeRule.setContent {
        ForgelineTheme {
            BlameScreen(
                BlameUiState(file, blocks),
                onBack = { events += "back" }, onRetry = { events += "retry" }, onOpenCommit = { events += "commit:$it" }, onSignIn = { events += "sign-in" },
                onOpenRepo = onOpenRepo,
                nowMillis = Instant.parse("2026-09-26T10:00:00Z").toEpochMilli(),
            )
        }
    }

    @Test
    fun blame_leads_on_to_its_repository() {
        blame(Loadable.Loaded(emptyList()), onOpenRepo = { events += "repo" })

        composeRule.onNodeWithText("octo/tools").performClick()

        assertThat(events).containsExactly("repo")
    }

    @Test
    fun each_run_of_lines_reads_under_the_commit_that_left_it() {
        blame(
            Loadable.Loaded(
                listOf(
                    BlameBlock(commit("1a2b3c4d5e", "Start the project"), 1, listOf("package x", "")),
                    BlameBlock(commit("9f8e7d6c5b", "Add main", author = "hubot"), 3, listOf("fun main() {}")),
                ),
            ),
        )

        composeRule.onNode(hasText("Blame") and isHeading()).assertIsDisplayed()
        composeRule.onNodeWithText("src/Main.kt · main").assertIsDisplayed()
        composeRule.onNodeWithText("Start the project").assertIsDisplayed()
        composeRule.onNodeWithText("hubot · 2 hours ago · 9f8e7d6").assertIsDisplayed()
        composeRule.onNodeWithText("fun main() {}").assertIsDisplayed()
        composeRule.onNodeWithText("3").assertIsDisplayed()
        composeRule.onNodeWithText("Add main").performClick()

        assertThat(events).containsExactly("commit:9f8e7d6c5b")
    }

    @Test
    fun signed_out_on_github_blame_asks_to_sign_in() {
        blame(Loadable.Failed(ForgeError.Unauthorized))

        composeRule.onNodeWithText("Sign in to see who changed what").assertIsDisplayed()
        composeRule.onNodeWithText("Sign in").performClick()

        assertThat(events).containsExactly("sign-in")
    }

    @Test
    fun a_blame_that_could_not_be_read_offers_to_try_again() {
        blame(Loadable.Failed(ForgeError.Network))

        composeRule.onNodeWithText("Couldn't load the blame").assertIsDisplayed()
        composeRule.onNodeWithText("Retry").performClick()

        assertThat(events).containsExactly("retry")
    }

    private fun form(state: NewPullRequestUiState) = composeRule.setContent {
        ForgelineTheme {
            NewPullRequestScreen(
                state,
                onBack = { events += "back" }, onRetry = { events += "retry" },
                onBaseChange = { events += "base:$it" }, onHeadChange = { events += "head:$it" },
                onTitleChange = { events += "title:$it" }, onBodyChange = { events += "body:$it" },
                onDraftChange = { events += "draft:$it" }, onSend = { events += "send" },
                onUseTemplate = { events += "template:${it.key}" },
                onPickPicture = { events += "pick" },
            )
        }
    }

    @Test
    fun a_new_pull_request_names_the_repository_s_people_when_at_is_typed() {
        var asked = 0
        val source = fr.arthurbrugiere.forgeline.issue.MentionSource(listOf(fr.arthurbrugiere.forgeline.core.model.ForgeUser("maintainer", "Mae Tainer", null))) { asked++ }
        composeRule.setContent {
            ForgelineTheme {
                androidx.compose.runtime.CompositionLocalProvider(fr.arthurbrugiere.forgeline.issue.LocalMentionSource provides source) {
                    NewPullRequestScreen(
                        NewPullRequestUiState(tools, branches, base = "main", head = "fix/slow-uploads", title = "Faster uploads", body = "Fixes it, cc @mai"),
                        onBack = {}, onRetry = {}, onBaseChange = {}, onHeadChange = {}, onTitleChange = {},
                        onBodyChange = { events += "body:$it" }, onDraftChange = {}, onSend = {}, onUseTemplate = {}, onPickPicture = {},
                    )
                }
            }
        }

        composeRule.onNodeWithContentDescription("@maintainer, Mae Tainer").performScrollTo().performClick()

        assertThat(asked).isEqualTo(1)
        assertThat(events).contains("body:Fixes it, cc @maintainer ")
    }

    private val branches = Loadable.Loaded(listOf("main", "fix/slow-uploads", "release"))

    @Test
    fun the_form_says_where_the_change_goes_and_asks_where_it_comes_from() {
        form(NewPullRequestUiState(tools, branches, base = "main"))

        composeRule.onNode(hasText("New pull request") and isHeading()).assertIsDisplayed()
        composeRule.onNodeWithText("Open pull request").performScrollTo().assertIsNotEnabled()
        composeRule.onNode(androidx.compose.ui.test.hasContentDescription("Branch that holds the change")).performScrollTo().performClick()
        composeRule.onNodeWithText("fix/slow-uploads").performClick()
        composeRule.onNodeWithText("Open as a draft").performScrollTo().performClick()
        composeRule.onNode(hasContentDescription("Title") and hasSetTextAction()).performScrollTo().performTextInput("R")

        assertThat(events).containsExactly("head:fix/slow-uploads", "draft:true", "title:R").inOrder()
    }

    private val templates = listOf(IssueTemplate("Default", "Default", body = "## What"), IssueTemplate("Documentation", "Documentation"))

    @Test
    fun several_templates_are_offered_over_the_description_the_one_used_ticked() {
        form(NewPullRequestUiState(tools, branches, base = "main", body = "## What", templates = templates, template = "Default", templateSource = "## What", templateText = "## What"))

        composeRule.onNodeWithText("Start from a template").performScrollTo().assertIsDisplayed()
        composeRule.onNode(hasText("Default") and isSelected()).assertExists()
        composeRule.onNode(hasText("Documentation") and isNotSelected()).assertExists()
        composeRule.onNodeWithText("Documentation").performScrollTo().performClick()

        assertThat(events).containsExactly("template:Documentation")
    }

    @Test
    fun once_the_description_is_written_on_templates_step_aside() {
        form(NewPullRequestUiState(tools, branches, base = "main", body = "## What\nRetries", templates = templates, template = "Default", templateSource = "## What", templateText = "## What"))

        composeRule.onNodeWithText("Start from a template").assertDoesNotExist()
    }

    @Test
    fun a_form_filled_in_is_sent() {
        form(NewPullRequestUiState(tools, branches, base = "main", head = "release", title = "Release 2"))

        composeRule.onNodeWithText("Open pull request").performScrollTo().assertIsEnabled().performClick()

        assertThat(events).containsExactly("send")
    }

    @Test
    fun the_same_branch_twice_and_a_refusal_are_said() {
        form(NewPullRequestUiState(tools, branches, base = "main", head = "main", title = "T", error = ForgeError.Http(422, "No commits between main and main")))

        composeRule.onNodeWithText("A pull request goes from one branch into another.").assertIsDisplayed()
        composeRule.onNodeWithText("The forge refused the pull request: No commits between main and main").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Open pull request").performScrollTo().assertIsNotEnabled()
    }

    @Test
    fun a_repository_with_one_branch_says_there_is_nothing_to_open_one_from() {
        form(NewPullRequestUiState(tools, Loadable.Loaded(listOf("main")), base = "main"))

        composeRule.onNodeWithText("Nothing to open a pull request from").assertIsDisplayed()
        composeRule.onNodeWithText("Open pull request").assertDoesNotExist()
    }

    @Test
    fun branches_that_could_not_be_listed_offer_to_try_again() {
        form(NewPullRequestUiState(tools, Loadable.Failed(ForgeError.Network)))

        composeRule.onNodeWithText("Couldn't load the branches").assertIsDisplayed()
        composeRule.onNodeWithText("Retry").performClick()

        assertThat(events).containsExactly("retry")
    }

    @Test
    @Config(qualifiers = "w411dp-h2400dp-xhdpi")
    fun every_target_of_a_blame_is_48dp_at_least() {
        blame(
            Loadable.Loaded(
                listOf(
                    BlameBlock(commit("1a2b3c4d5e", "Start the project"), 1, listOf("package x", "")),
                    BlameBlock(commit("9f8e7d6c5b", "Add main", author = "hubot"), 3, listOf("fun main() {}")),
                ),
            ),
        )
        composeRule.assertEveryTargetIsAtLeast48dp()
    }

    @Test
    @Config(qualifiers = "w411dp-h2400dp-xhdpi")
    fun every_target_of_a_new_pull_request_is_48dp_at_least() {
        form(NewPullRequestUiState(tools, branches, base = "main", head = "release", title = "Release 2"))
        composeRule.assertEveryTargetIsAtLeast48dp()
    }

    @Test
    fun a_picture_is_asked_for_under_the_description_where_the_forge_can_keep_it() {
        form(NewPullRequestUiState(tools, branches, base = "main", attachesPictures = true, attachError = ForgeError.Network))

        composeRule.onNode(hasContentDescription("Attach a picture")).performScrollTo().performClick()
        composeRule.onNodeWithText("The picture wasn't attached. Try again.").performScrollTo().assertIsDisplayed()

        assertThat(events).containsExactly("pick")
    }

    @Test
    fun no_picture_is_offered_for_a_new_pull_request_where_the_forge_can_t_keep_one() {
        form(NewPullRequestUiState(tools, branches, base = "main"))

        assertThat(composeRule.onAllNodes(hasContentDescription("Attach a picture")).fetchSemanticsNodes()).isEmpty()
    }
}
