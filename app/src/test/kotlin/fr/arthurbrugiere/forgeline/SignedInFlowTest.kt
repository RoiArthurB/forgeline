package fr.arthurbrugiere.forgeline

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import fr.arthurbrugiere.forgeline.core.data.account.AccountRepository
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.ForgeUser
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import javax.inject.Inject

@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE, application = HiltTestApplication::class)
class SignedInFlowTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Before
    fun leaveWelcome() = composeRule.leaveWelcome()

    @Inject lateinit var accounts: AccountRepository

    @After
    fun signOut() = runBlocking { accounts.accounts.first().forEach { accounts.signOut(it.id) } }

    private fun waitFor(text: String) =
        composeRule.waitUntil(FLOW_WAIT_MILLIS) { composeRule.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }

    private fun openIssuesSignedIn() {
        hiltRule.inject()
        runBlocking { accounts.signIn(ForgeInstance.GitHub, ForgeUser("octocat", "The Octocat", null), "tok") }
        composeRule.onNode(hasContentDescription("Trending") and isSelectable()).performClick()
        waitFor("paperclip")
        composeRule.onNodeWithText("paperclip").performClick()
        waitFor("Issues")
        composeRule.onNodeWithText("Issues").performClick()
        waitFor("New issue")
        waitFor("Heartbeat recovery escalates too early")
    }

    private fun reach(matcher: SemanticsMatcher) {
        composeRule.onNode(hasScrollAction() and !SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText)).performScrollToNode(matcher)
    }

    @Test
    fun one_s_own_work_is_a_filter_of_the_inbox_and_leads_to_its_conversations() {
        hiltRule.inject()
        composeRule.waitUntil(FLOW_WAIT_MILLIS) { composeRule.onAllNodes(hasContentDescription("Trending") and isSelected()).fetchSemanticsNodes().isNotEmpty() }
        runBlocking { accounts.signIn(ForgeInstance.GitHub, ForgeUser("octocat", "The Octocat", null), "tok") }
        composeRule.onNode(hasContentDescription("Inbox") and isSelectable()).performClick()
        waitFor("Yours")

        composeRule.onNodeWithText("Yours").performClick()

        waitFor("Waiting for your review")
        composeRule.onNodeWithText("Retry uploads on slow links").assertIsDisplayed()
        composeRule.onNodeWithText("Assigned to you").assertIsDisplayed()
        composeRule.onNodeWithText("Your open pull requests").assertDoesNotExist()
        composeRule.onNodeWithText("Heartbeat recovery escalates too early").performClick()
        waitFor("Body of #14127")
        composeRule.onNode(hasContentDescription("Navigate up")).performClick()
        waitFor("Waiting for your review")
    }

    @Test
    fun choosing_the_other_account_on_a_forge_says_again_what_it_may_do_to_a_conversation() {
        openIssuesSignedIn()
        val work = runBlocking { accounts.signIn(ForgeInstance.GitHub, ForgeUser("work", null, null), "tok-work") }
        runBlocking { accounts.actAs(accounts.accounts.first().first { it.user.login == "octocat" }.id) }
        composeRule.onNodeWithText("Heartbeat recovery escalates too early").performClick()
        waitFor("Mine happens after an update.")
        fun ownOffered(): Boolean {
            composeRule.onAllNodes(hasContentDescription("Comment options"))[2].performClick()
            composeRule.waitForIdle()
            val offered = composeRule.onAllNodes(hasText("Edit")).fetchSemanticsNodes().isNotEmpty()
            composeRule.onNodeWithText("Quote reply").performClick()
            return offered
        }
        assertThat(ownOffered()).isTrue()

        runBlocking { accounts.actAs(work.id) }
        composeRule.waitForIdle()

        assertThat(ownOffered()).isFalse()
    }

    @Test
    fun a_comment_written_under_a_conversation_joins_it_and_empties_the_box() {
        openIssuesSignedIn()
        composeRule.onNodeWithText("Heartbeat recovery escalates too early").performClick()
        waitFor("I can reproduce this on every restart.")

        reach(hasSetTextAction())
        composeRule.onNode(hasSetTextAction()).performTextInput("Fixed in 2026.10, thanks.")
        reach(hasContentDescription("Comment"))
        composeRule.onNodeWithContentDescription("Comment").performClick()

        composeRule.waitUntil(FLOW_WAIT_MILLIS) { composeRule.onAllNodes(hasText("Add a comment")).fetchSemanticsNodes().isNotEmpty() }
        waitFor("Fixed in 2026.10, thanks.")
        composeRule.onNodeWithText("I can reproduce this on every restart.", substring = true).assertExists()
        composeRule.onNodeWithContentDescription("Comment").assertIsNotEnabled()
    }

    @Test
    fun an_issue_closes_and_reopens_from_its_conversation() {
        openIssuesSignedIn()
        composeRule.onNodeWithText("Heartbeat recovery escalates too early").performClick()
        waitFor("I can reproduce this on every restart.")
        composeRule.onNodeWithText("Open").assertIsDisplayed()

        composeRule.waitUntil(FLOW_WAIT_MILLIS) { composeRule.onAllNodes(hasText("Close issue")).fetchSemanticsNodes().isNotEmpty() }
        reach(hasText("Close issue"))
        composeRule.onNodeWithText("Close issue").performClick()

        composeRule.waitUntil(FLOW_WAIT_MILLIS) { composeRule.onAllNodes(hasText("Reopen issue")).fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNode(hasScrollAction() and !SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText)).performScrollToNode(hasText("Closed"))
        composeRule.onNodeWithText("Closed").assertIsDisplayed()

        reach(hasText("Reopen issue"))
        composeRule.onNodeWithText("Reopen issue").performClick()

        composeRule.waitUntil(FLOW_WAIT_MILLIS) { composeRule.onAllNodes(hasText("Close issue")).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun openManage() {
        composeRule.onNodeWithText("Heartbeat recovery escalates too early").performClick()
        waitFor("I can reproduce this on every restart.")
        composeRule.onNodeWithText("Manage").performClick()
        waitFor("Delete issue")
    }

    @Test
    fun labels_chosen_in_the_manage_sheet_show_on_the_conversation() {
        openIssuesSignedIn()
        openManage()

        composeRule.onNodeWithText("Labels").performClick()
        waitFor("enhancement")
        composeRule.onNodeWithText("enhancement").performClick()
        composeRule.onNodeWithText("Save").performClick()

        composeRule.waitUntil(FLOW_WAIT_MILLIS) { composeRule.onAllNodes(hasText("Save")).fetchSemanticsNodes().isEmpty() }
        composeRule.onNodeWithText("Delete issue").assertExists()
        composeRule.waitUntil(FLOW_WAIT_MILLIS) { composeRule.onAllNodes(hasText("enhancement", substring = true)).fetchSemanticsNodes().size >= 2 }
    }

    @Test
    fun a_transferred_issue_opens_where_it_went_and_back_returns_to_the_repository() {
        openIssuesSignedIn()
        openManage()

        composeRule.onNodeWithText("Transfer issue").performClick()
        composeRule.onNode(hasSetTextAction() and hasContentDescription("Repository name")).performTextInput("docs")
        composeRule.onNodeWithText("Transfer").performClick()

        waitFor("paperclipai/docs")
        waitFor("Heartbeat recovery escalates too early - #14127")
        composeRule.onNode(hasContentDescription("Navigate up")).performClick()
        composeRule.onNodeWithText("New issue").assertIsDisplayed()
    }

    @Test
    fun a_deleted_issue_leaves_its_conversation_for_the_repository() {
        openIssuesSignedIn()
        openManage()

        composeRule.onNodeWithText("Delete issue").performClick()
        composeRule.onNodeWithText("Delete for good").performClick()

        composeRule.waitUntil(FLOW_WAIT_MILLIS) { composeRule.onAllNodes(hasText("New issue")).fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithText("I can reproduce this on every restart.", substring = true).assertDoesNotExist()
    }

    @Test
    fun duplicating_an_issue_opens_the_form_already_written() {
        openIssuesSignedIn()
        openManage()

        composeRule.onNodeWithText("Duplicate issue").performClick()

        waitFor("Open issue")
        composeRule.onNodeWithText("Heartbeat recovery escalates too early").assertIsDisplayed()
        composeRule.onNodeWithText("Body of #14127").assertIsDisplayed()
    }

    @Test
    fun time_added_in_the_tracker_counts_the_next_time_it_opens() {
        openIssuesSignedIn()
        openManage()

        composeRule.onNodeWithText("Time tracker").performClick()
        waitFor("No time recorded yet.")
        composeRule.onNode(hasSetTextAction() and hasContentDescription("Hours")).performTextInput("1")
        composeRule.onNode(hasSetTextAction() and hasContentDescription("Minutes")).performTextInput("30")
        composeRule.onNodeWithText("Add time").performClick()
        composeRule.waitUntil(FLOW_WAIT_MILLIS) { composeRule.onAllNodes(hasText("Add time")).fetchSemanticsNodes().isEmpty() }

        composeRule.onNodeWithText("Manage").performClick()
        waitFor("Time tracker")
        composeRule.onNodeWithText("Time tracker").performClick()

        waitFor("Time spent so far: 1 h 30 min")
    }

    @Test
    fun a_dependency_added_by_its_number_is_listed_the_next_time() {
        openIssuesSignedIn()
        openManage()

        composeRule.onNodeWithText("Dependencies").performClick()
        waitFor("This doesn't depend on anything yet.")
        composeRule.onNode(hasSetTextAction() and hasContentDescription("Issue number")).performTextInput("#13990")
        composeRule.onNodeWithText("Add dependency").performClick()
        composeRule.waitUntil(FLOW_WAIT_MILLIS) { composeRule.onAllNodes(hasText("Add dependency")).fetchSemanticsNodes().isEmpty() }

        composeRule.onNodeWithText("Manage").performClick()
        waitFor("Dependencies")
        composeRule.onNodeWithText("Dependencies").performClick()

        waitFor("#13990 · open")
    }

    @Test
    fun an_issue_written_in_the_form_opens_as_a_conversation_and_back_returns_to_the_repository() {
        openIssuesSignedIn()

        composeRule.onNodeWithText("New issue").performClick()
        composeRule.onAllNodes(hasSetTextAction())[0].performTextInput("Crash when the list is empty")
        composeRule.onAllNodes(hasSetTextAction())[1].performTextInput("It happens on every start.")
        composeRule.onNodeWithText("Open issue").performClick()

        waitFor("Crash when the list is empty - #100")
        waitFor("It happens on every start.")
        composeRule.onNodeWithText("Open issue").assertDoesNotExist()

        composeRule.onNode(hasContentDescription("Navigate up")).performClick()
        composeRule.onNodeWithText("New issue").assertIsDisplayed()
        composeRule.onNodeWithText("Search issues").assertIsDisplayed()
        composeRule.onNodeWithText("Open issue").assertDoesNotExist()
    }

    @Test
    fun an_unread_thread_opens_at_what_is_new_and_either_end_is_one_tap_away() {
        hiltRule.inject()
        runBlocking { accounts.signIn(ForgeInstance.GitHub, ForgeUser("octocat", "The Octocat", null), "tok") }
        composeRule.onNode(hasContentDescription("Inbox") and isSelectable()).performClick()
        waitFor("Keep install flags on retry")

        composeRule.onNodeWithText("Keep install flags on retry").performClick()

        waitFor("Remark 31 on the retry.")
        composeRule.onNodeWithText("Remark 31 on the retry.").assertIsDisplayed()
        composeRule.onNodeWithText("Remark 30 on the retry.").assertIsNotDisplayed()

        composeRule.onNodeWithContentDescription("Go to the top").performClick()
        composeRule.onNodeWithText("Keep install flags on retry - #14129").assertIsDisplayed()

        composeRule.onNodeWithContentDescription("Go to the latest").performClick()
        composeRule.waitUntil(FLOW_WAIT_MILLIS) { composeRule.onAllNodes(hasText("Add a comment")).fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithText("Remark 40 on the retry.").assertIsDisplayed()
    }

    @Test
    fun a_repository_swiped_away_in_the_inbox_takes_its_threads_and_undo_brings_them_back() {
        hiltRule.inject()
        runBlocking { accounts.signIn(ForgeInstance.GitHub, ForgeUser("octocat", "The Octocat", null), "tok") }
        composeRule.onNode(hasContentDescription("Inbox") and isSelectable()).performClick()
        waitFor("Flaky upload on slow links")
        composeRule.onNode(hasScrollAction() and !SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText)).performScrollToNode(hasText("Bump the SDK"))

        composeRule.onNodeWithText("octo/\u2060tools").performTouchInput { swipeLeft() }

        composeRule.waitUntil(FLOW_WAIT_MILLIS) { composeRule.onAllNodes(hasText("Flaky upload on slow links")).fetchSemanticsNodes().isEmpty() }
        composeRule.onNodeWithText("Bump the SDK").assertDoesNotExist()
        composeRule.onNodeWithText("Marked 2 as done").assertIsDisplayed()
        composeRule.onNode(hasScrollAction() and !SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText)).performScrollToNode(hasText("Keep install flags on retry"))

        composeRule.onNodeWithText("Undo").performClick()

        waitFor("Flaky upload on slow links")
        waitFor("Bump the SDK")
    }

    private fun openRepoSignedIn() {
        hiltRule.inject()
        runBlocking { accounts.signIn(ForgeInstance.GitHub, ForgeUser("octocat", "The Octocat", null), "tok") }
        composeRule.onNode(hasContentDescription("Trending") and isSelectable()).performClick()
        waitFor("paperclip")
        composeRule.onNodeWithText("paperclip").performClick()
        waitFor("Fork")
    }

    @Test
    fun a_repository_is_watched_from_its_page() {
        openRepoSignedIn()
        waitFor("Watch")

        composeRule.onNodeWithText("Watch").performClick()

        waitFor("Watching")
    }

    @Test
    fun a_fork_is_made_once_agreed_to_and_is_where_the_screen_goes() {
        openRepoSignedIn()

        composeRule.onNodeWithText("Fork").performClick()
        waitFor("Fork paperclip?")
        composeRule.onAllNodes(hasText("Fork"))[1].performClick()

        waitFor("A fork to try things in")
        composeRule.onNode(hasContentDescription("Navigate up")).performClick()
        waitFor("About paperclipai/paperclip")
    }

    @Test
    fun a_discussion_opens_from_its_repository_s_tab_and_back_returns_there() {
        openRepoSignedIn()

        composeRule.onNodeWithText("Discussions").performClick()
        waitFor("How do I page through runs?")
        composeRule.onNodeWithText("How do I page through runs?").performClick()

        waitFor("How do I page through runs? - #412")
        waitFor("The list stops at 30 runs.")
        waitFor("Use the cursor the list gives back.")
        composeRule.onNode(hasContentDescription("Navigate up")).performClick()
        waitFor("Q&A · Answered")
    }

    @Test
    fun one_s_own_comment_is_rewritten_where_it_stands_and_the_reader_s_turn_comes_back() {
        openIssuesSignedIn()
        composeRule.onNodeWithText("Heartbeat recovery escalates too early").performClick()
        waitFor("Mine happens after an update.")

        composeRule.onAllNodes(hasContentDescription("Comment options"))[2].performClick()
        composeRule.onNodeWithText("Edit").performClick()
        waitFor("Rewriting your comment")
        composeRule.onNode(hasSetTextAction()).assert(hasText("Mine happens after an update."))
        composeRule.onNodeWithContentDescription("Comment").assertDoesNotExist()

        composeRule.onNodeWithText("Cancel").performClick()

        composeRule.waitUntil(FLOW_WAIT_MILLIS) { composeRule.onAllNodes(hasText("Rewriting your comment")).fetchSemanticsNodes().isEmpty() }
        waitFor("Mine happens after an update.")
        reach(hasContentDescription("Comment"))
        composeRule.onNodeWithContentDescription("Comment").assertIsDisplayed()
    }

    @Test
    fun a_conversation_named_by_its_number_in_a_comment_opens_when_tapped() {
        openIssuesSignedIn()
        composeRule.onNodeWithText("Heartbeat recovery escalates too early").performClick()
        waitFor("Mine happens after an update.")
        reach(hasText("#14129"))

        composeRule.onNodeWithText("#14129").performClick()

        waitFor("Keep install flags on retry - #14129")
    }

    @Test
    fun a_conversation_is_found_by_its_title_while_a_comment_is_written() {
        openIssuesSignedIn()
        composeRule.onNodeWithText("Heartbeat recovery escalates too early").performClick()
        waitFor("Mine happens after an update.")
        reach(hasSetTextAction())

        composeRule.onNode(hasSetTextAction()).performTextInput("Fixed by #")
        composeRule.waitUntil(FLOW_WAIT_MILLIS) { composeRule.onAllNodes(hasContentDescription("Pull request #14129, Keep install flags on retry")).fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNode(hasContentDescription("Pull request #14129, Keep install flags on retry")).performClick()

        composeRule.onNode(hasSetTextAction()).assert(hasText("Fixed by #14129 "))
    }
}
