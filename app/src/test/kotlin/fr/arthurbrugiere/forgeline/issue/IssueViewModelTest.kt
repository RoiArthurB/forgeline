package fr.arthurbrugiere.forgeline.issue

import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.core.data.issue.DefaultIssueRepository
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.model.CloseReason
import fr.arthurbrugiere.forgeline.core.model.ConversationAction
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.ForgeUser
import fr.arthurbrugiere.forgeline.core.model.IssueRef
import fr.arthurbrugiere.forgeline.core.model.IssueState
import fr.arthurbrugiere.forgeline.core.model.LinkedIssue
import fr.arthurbrugiere.forgeline.core.model.Milestone
import fr.arthurbrugiere.forgeline.core.model.PullRequestInfo
import fr.arthurbrugiere.forgeline.core.model.RepoAccess
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.TimeTracking
import fr.arthurbrugiere.forgeline.core.model.TimelineItem
import fr.arthurbrugiere.forgeline.core.model.TimelinePage
import fr.arthurbrugiere.forgeline.core.testing.FakeAccountRepository
import fr.arthurbrugiere.forgeline.core.testing.FakeForgeClients
import fr.arthurbrugiere.forgeline.core.testing.FakeIssueApi
import fr.arthurbrugiere.forgeline.core.testing.InMemoryConversationDao
import fr.arthurbrugiere.forgeline.core.testing.MainDispatcherRule
import fr.arthurbrugiere.forgeline.core.testing.comment
import fr.arthurbrugiere.forgeline.core.testing.issueDetails
import fr.arthurbrugiere.forgeline.repo.Loadable
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import java.time.Clock
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class IssueViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(StandardTestDispatcher())

    private val api = FakeIssueApi()
    private val dao = InMemoryConversationDao()
    private val accounts = FakeAccountRepository()
    private val repository = DefaultIssueRepository(FakeForgeClients(issues = api), accounts, dao, Clock.systemUTC())
    private val ref = IssueRef(RepoId("octo", "repo"), 7)
    private val drafts = IssueDrafts()

    private fun test(block: suspend TestScope.() -> Unit) = runTest(mainDispatcherRule.testDispatcher) { block() }

    @Test
    fun what_the_forge_does_to_comments_comes_from_it() {
        api.editsComments = false
        api.reacts = false

        val state = IssueViewModel(ref, repository, SavedStateHandle(), drafts).state.value

        assertThat(state.editsComments).isFalse()
        assertThat(state.reacts).isFalse()
    }

    @Test
    fun a_conversation_answered_by_email_says_so() {
        assertThat(IssueViewModel(ref, repository, SavedStateHandle(), drafts).state.value.repliesByEmail).isFalse()

        api.repliedByEmail += ref

        assertThat(IssueViewModel(ref, repository, SavedStateHandle(), drafts).state.value.repliesByEmail).isTrue()
    }

    @Test
    fun loads_the_issue_and_its_conversation() = test {
        api.issues[ref] = issueDetails(ref)
        api.pages[ref to 1] = TimelinePage(listOf(comment(1, "First")), nextPage = 2)

        val viewModel = IssueViewModel(ref, repository, SavedStateHandle(), drafts)
        advanceUntilIdle()

        val state = viewModel.state.value
        assertThat(state.issue).isEqualTo(issueDetails(ref))
        assertThat(state.items).containsExactly(comment(1, "First"))
        assertThat(state.nextPage).isEqualTo(2)
        assertThat(state.error).isNull()
    }

    @Test
    fun a_conversation_viewed_in_an_earlier_launch_shows_at_once_while_it_refreshes() = test {
        api.issues[ref] = issueDetails(ref, "Crash on start")
        api.pages[ref to 1] = TimelinePage(listOf(comment(1, "First")), nextPage = null)
        DefaultIssueRepository(FakeForgeClients(issues = api), FakeAccountRepository(), dao, Clock.systemUTC()).run {
            issue(ref)
            timeline(ref, 1)
        }
        api.failure = ForgeError.Network
        val relaunched = DefaultIssueRepository(FakeForgeClients(issues = api), FakeAccountRepository(), dao, Clock.systemUTC())

        val viewModel = IssueViewModel(ref, relaunched, SavedStateHandle(), drafts)
        advanceUntilIdle()

        assertThat(viewModel.state.value.issue?.title).isEqualTo("Crash on start")
        assertThat(viewModel.state.value.items).containsExactly(comment(1, "First"))
        assertThat(viewModel.state.value.error).isEqualTo(ForgeError.Network)
    }

    @Test
    fun more_of_a_long_conversation_loads_on_demand() = test {
        api.issues[ref] = issueDetails(ref)
        api.pages[ref to 1] = TimelinePage(listOf(comment(1, "First")), nextPage = 2)
        api.pages[ref to 2] = TimelinePage(listOf(comment(2, "Second")), nextPage = null)
        val viewModel = IssueViewModel(ref, repository, SavedStateHandle(), drafts)
        advanceUntilIdle()

        viewModel.loadMore()
        advanceUntilIdle()

        assertThat(viewModel.state.value.items).containsExactly(comment(1, "First"), comment(2, "Second")).inOrder()
        assertThat(viewModel.state.value.nextPage).isNull()
    }

    @Test
    fun a_conversation_seen_before_shows_instantly_then_refreshes() = test {
        api.issues[ref] = issueDetails(ref, title = "Old title")
        api.pages[ref to 1] = TimelinePage(listOf(comment(1, "First")), null)
        IssueViewModel(ref, repository, SavedStateHandle(), drafts)
        advanceUntilIdle()
        api.issues[ref] = issueDetails(ref, title = "New title")

        val reopened = IssueViewModel(ref, repository, SavedStateHandle(), drafts)

        assertThat(reopened.state.value.issue?.title).isEqualTo("Old title")
        assertThat(reopened.state.value.items).containsExactly(comment(1, "First"))
        advanceUntilIdle()
        assertThat(reopened.state.value.issue?.title).isEqualTo("New title")
    }

    @Test
    fun a_failure_without_anything_to_show_is_an_error() = test {
        api.failure = ForgeError.Network

        val viewModel = IssueViewModel(ref, repository, SavedStateHandle(), drafts)
        advanceUntilIdle()

        assertThat(viewModel.state.value.error).isEqualTo(ForgeError.Network)
        assertThat(viewModel.state.value.issue).isNull()
    }

    @Test
    fun refresh_reloads_from_the_first_page() = test {
        api.issues[ref] = issueDetails(ref)
        api.pages[ref to 1] = TimelinePage(listOf(comment(1, "First")), nextPage = 2)
        api.pages[ref to 2] = TimelinePage(listOf(comment(2, "Second")), nextPage = null)
        val viewModel = IssueViewModel(ref, repository, SavedStateHandle(), drafts)
        advanceUntilIdle()
        viewModel.loadMore()
        advanceUntilIdle()

        viewModel.refresh()
        advanceUntilIdle()

        assertThat(viewModel.state.value.items).containsExactly(comment(1, "First"))
        assertThat(viewModel.state.value.nextPage).isEqualTo(2)
    }

    private suspend fun TestScope.openedSignedIn(nextPage: Int? = null): IssueViewModel {
        accounts.signIn(ForgeInstance.GitHub, ForgeUser("me", null, null), "tok")
        api.issues[ref] = issueDetails(ref)
        api.pages[ref to 1] = TimelinePage(listOf(comment(1, "First")), nextPage = nextPage)
        return IssueViewModel(ref, repository, SavedStateHandle(), drafts).also { advanceUntilIdle() }
    }

    @Test
    fun a_comment_is_posted_joins_the_conversation_and_empties_the_draft() = test {
        val viewModel = openedSignedIn()

        viewModel.draftChanged("  Thanks, fixed!  ")
        viewModel.sendComment()
        assertThat(viewModel.state.value.isCommenting).isTrue()
        advanceUntilIdle()

        val state = viewModel.state.value
        assertThat(api.posted).containsExactly("octo/repo#7: Thanks, fixed!")
        assertThat(state.items.map { (it as TimelineItem.Comment).body }).containsExactly("First", "Thanks, fixed!").inOrder()
        assertThat(state.issue?.comments).isEqualTo(issueDetails(ref).comments + 1)
        assertThat(state.draft).isEmpty()
        assertThat(state.isCommenting).isFalse()
        assertThat(state.commentError).isNull()
        assertThat(state.commentPostedOutOfSight).isFalse()
    }

    @Test
    fun a_refused_comment_keeps_the_draft_and_says_why() = test {
        val viewModel = openedSignedIn()
        api.commentFailure = ForgeError.Http(403, "locked")

        viewModel.draftChanged("Hello")
        viewModel.sendComment()
        advanceUntilIdle()

        val state = viewModel.state.value
        assertThat(state.draft).isEqualTo("Hello")
        assertThat(state.commentError).isEqualTo(ForgeError.Http(403, "locked"))
        assertThat(state.items).containsExactly(comment(1, "First"))
        viewModel.draftChanged("Hello again")
        assertThat(viewModel.state.value.commentError).isNull()
    }

    @Test
    fun an_empty_comment_is_not_sent() = test {
        val viewModel = openedSignedIn()

        viewModel.draftChanged("   \n ")
        viewModel.sendComment()
        advanceUntilIdle()

        assertThat(api.posted).isEmpty()
    }

    @Test
    fun a_comment_is_sent_once_however_often_send_is_tapped() = test {
        val viewModel = openedSignedIn()

        viewModel.draftChanged("Hello")
        viewModel.sendComment()
        viewModel.sendComment()
        advanceUntilIdle()

        assertThat(api.posted).hasSize(1)
    }

    @Test
    fun a_comment_posted_past_what_is_loaded_is_announced_not_misplaced() = test {
        val viewModel = openedSignedIn(nextPage = 2)

        viewModel.draftChanged("Hello")
        viewModel.sendComment()
        advanceUntilIdle()

        assertThat(viewModel.state.value.items).containsExactly(comment(1, "First"))
        assertThat(viewModel.state.value.commentPostedOutOfSight).isTrue()
        viewModel.commentNoticeShown()
        assertThat(viewModel.state.value.commentPostedOutOfSight).isFalse()
    }

    @Test
    fun a_draft_survives_the_app_being_stopped() = test {
        val saved = SavedStateHandle()
        api.issues[ref] = issueDetails(ref)
        IssueViewModel(ref, repository, saved, drafts).draftChanged("Half a thought")

        val restored = IssueViewModel(ref, repository, saved, drafts)

        assertThat(restored.state.value.draft).isEqualTo("Half a thought")
    }

    @Test
    fun someone_else_s_conversation_in_someone_else_s_repository_can_t_be_closed() = test {
        val viewModel = openedSignedIn()

        assertThat(viewModel.state.value.canChangeState).isFalse()
    }

    @Test
    fun whoever_opened_the_conversation_can_close_it() = test {
        accounts.signIn(ForgeInstance.GitHub, ForgeUser("octocat", null, null), "tok")
        api.issues[ref] = issueDetails(ref)

        val viewModel = IssueViewModel(ref, repository, SavedStateHandle(), drafts)
        advanceUntilIdle()

        assertThat(viewModel.state.value.canChangeState).isTrue()
    }

    @Test
    fun whoever_manages_the_repository_can_close_anyone_s_conversation() = test {
        api.access[ref.repo] = RepoAccess.TRIAGE

        val viewModel = openedSignedIn()

        assertThat(viewModel.state.value.canChangeState).isTrue()
    }

    @Test
    fun signing_in_while_the_conversation_is_open_is_asked_about_again() = test {
        api.issues[ref] = issueDetails(ref)
        api.access[ref.repo] = RepoAccess.TRIAGE
        val viewModel = IssueViewModel(ref, repository, SavedStateHandle(), drafts)
        advanceUntilIdle()
        assertThat(viewModel.state.value.canChangeState).isFalse()

        accounts.signIn(ForgeInstance.GitHub, ForgeUser("me", null, null), "tok")
        viewModel.checkPermissions()
        advanceUntilIdle()

        assertThat(viewModel.state.value.canChangeState).isTrue()
    }

    @Test
    fun closing_shows_at_once_then_reloads_what_the_forge_says_of_it() = test {
        api.access[ref.repo] = RepoAccess.TRIAGE
        val viewModel = openedSignedIn()
        val loadsBefore = api.calls.count { it.startsWith("timeline:") }

        viewModel.toggleOpen()
        assertThat(viewModel.state.value.isChangingState).isTrue()
        advanceUntilIdle()

        assertThat(api.stateChanges).containsExactly("octo/repo#7: closed")
        assertThat(viewModel.state.value.issue?.state).isEqualTo(IssueState.CLOSED)
        assertThat(viewModel.state.value.isChangingState).isFalse()
        assertThat(viewModel.state.value.stateError).isNull()
        assertThat(api.calls.count { it.startsWith("timeline:") }).isEqualTo(loadsBefore + 1)
    }

    @Test
    fun a_written_comment_is_posted_before_the_conversation_closes() = test {
        api.access[ref.repo] = RepoAccess.TRIAGE
        val viewModel = openedSignedIn()
        viewModel.draftChanged("  Fixed in 2026.12  ")

        viewModel.toggleOpen()
        assertThat(viewModel.state.value.isCommenting).isTrue()
        advanceUntilIdle()

        assertThat(api.calls.filter { it.startsWith("comment:") || it.startsWith("setOpen:") })
            .containsExactly("comment:octo/repo#7", "setOpen:octo/repo#7").inOrder()
        assertThat(api.posted).containsExactly("octo/repo#7: Fixed in 2026.12")
        assertThat(api.stateChanges).containsExactly("octo/repo#7: closed")
        assertThat(viewModel.state.value.draft).isEmpty()
        assertThat(drafts.comment(ref)).isEmpty()
        assertThat(viewModel.state.value.issue?.state).isEqualTo(IssueState.CLOSED)
        assertThat(viewModel.state.value.isCommenting).isFalse()
        assertThat(viewModel.state.value.isChangingState).isFalse()
    }

    @Test
    fun a_written_comment_is_posted_before_the_conversation_reopens() = test {
        api.access[ref.repo] = RepoAccess.TRIAGE
        val viewModel = openedSignedIn()
        viewModel.toggleOpen()
        advanceUntilIdle()
        viewModel.draftChanged("Came back on 2026.12")

        viewModel.toggleOpen()
        advanceUntilIdle()

        assertThat(api.posted).containsExactly("octo/repo#7: Came back on 2026.12")
        assertThat(api.stateChanges).containsExactly("octo/repo#7: closed", "octo/repo#7: open").inOrder()
    }

    @Test
    fun a_comment_that_wasn_t_posted_keeps_the_conversation_open_and_the_draft_written() = test {
        api.access[ref.repo] = RepoAccess.TRIAGE
        val viewModel = openedSignedIn()
        viewModel.draftChanged("Fixed")
        api.commentFailure = ForgeError.Http(403, "locked")

        viewModel.toggleOpen()
        advanceUntilIdle()

        assertThat(api.stateChanges).isEmpty()
        assertThat(viewModel.state.value.issue?.state).isEqualTo(IssueState.OPEN)
        assertThat(viewModel.state.value.draft).isEqualTo("Fixed")
        assertThat(viewModel.state.value.commentError).isEqualTo(ForgeError.Http(403, "locked"))
        assertThat(viewModel.state.value.isChangingState).isFalse()
        assertThat(viewModel.state.value.isCommenting).isFalse()
    }

    @Test
    fun a_refused_close_after_its_comment_keeps_the_comment_posted_and_says_why() = test {
        api.access[ref.repo] = RepoAccess.TRIAGE
        val viewModel = openedSignedIn()
        viewModel.draftChanged("Fixed")
        api.stateFailure = ForgeError.Http(403, "no")

        viewModel.toggleOpen()
        advanceUntilIdle()

        assertThat(api.posted).containsExactly("octo/repo#7: Fixed")
        assertThat(viewModel.state.value.draft).isEmpty()
        assertThat(viewModel.state.value.stateError).isEqualTo(ForgeError.Http(403, "no"))
        assertThat(viewModel.state.value.issue?.state).isEqualTo(IssueState.OPEN)
    }

    @Test
    fun a_comment_being_edited_isn_t_posted_when_the_conversation_closes() = test {
        api.access[ref.repo] = RepoAccess.TRIAGE
        accounts.signIn(ForgeInstance.GitHub, ForgeUser("me", null, null), "tok")
        api.issues[ref] = issueDetails(ref)
        api.pages[ref to 1] = TimelinePage(listOf(comment(1, "First", login = "me")), nextPage = null)
        val viewModel = IssueViewModel(ref, repository, SavedStateHandle(), drafts).also { advanceUntilIdle() }
        viewModel.startEditing(1)
        viewModel.draftChanged("First, edited")

        viewModel.toggleOpen()
        advanceUntilIdle()

        assertThat(api.posted).isEmpty()
        assertThat(api.stateChanges).containsExactly("octo/repo#7: closed")
    }

    @Test
    fun a_closed_conversation_reopens() = test {
        api.access[ref.repo] = RepoAccess.TRIAGE
        val viewModel = openedSignedIn()
        viewModel.toggleOpen()
        advanceUntilIdle()

        viewModel.toggleOpen()
        advanceUntilIdle()

        assertThat(api.stateChanges).containsExactly("octo/repo#7: closed", "octo/repo#7: open").inOrder()
        assertThat(viewModel.state.value.issue?.state).isEqualTo(IssueState.OPEN)
    }

    @Test
    fun a_refused_state_change_leaves_the_conversation_as_it_was_and_says_why() = test {
        api.access[ref.repo] = RepoAccess.TRIAGE
        val viewModel = openedSignedIn()
        api.stateFailure = ForgeError.Http(403, "no")

        viewModel.toggleOpen()
        advanceUntilIdle()

        assertThat(viewModel.state.value.issue?.state).isEqualTo(IssueState.OPEN)
        assertThat(viewModel.state.value.stateError).isEqualTo(ForgeError.Http(403, "no"))
        assertThat(viewModel.state.value.isChangingState).isFalse()

        api.stateFailure = null
        viewModel.toggleOpen()
        assertThat(viewModel.state.value.stateError).isNull()
    }

    @Test
    fun a_conversation_is_closed_once_however_often_it_is_tapped() = test {
        api.access[ref.repo] = RepoAccess.TRIAGE
        val viewModel = openedSignedIn()
        api.gate = kotlinx.coroutines.CompletableDeferred()

        viewModel.toggleOpen()
        viewModel.toggleOpen()
        advanceUntilIdle()
        api.gate?.complete(Unit)
        advanceUntilIdle()

        assertThat(api.stateChanges).hasSize(1)
    }

    @Test
    fun a_merged_pull_request_stays_merged() = test {
        api.access[ref.repo] = RepoAccess.TRIAGE
        accounts.signIn(ForgeInstance.GitHub, ForgeUser("me", null, null), "tok")
        api.issues[ref] = issueDetails(ref, state = IssueState.MERGED)
        val viewModel = IssueViewModel(ref, repository, SavedStateHandle(), drafts)
        advanceUntilIdle()

        viewModel.toggleOpen()
        advanceUntilIdle()

        assertThat(api.stateChanges).isEmpty()
    }

    @Test
    fun what_the_reader_may_do_in_the_repository_is_known_once_the_conversation_is() = test {
        api.access[ref.repo] = RepoAccess.WRITE

        val viewModel = openedSignedIn()

        assertThat(viewModel.state.value.access).isEqualTo(RepoAccess.WRITE)
    }

    private suspend fun TestScope.managing(
        access: RepoAccess,
        issue: fr.arthurbrugiere.forgeline.core.model.IssueDetails = issueDetails(ref),
        repository: DefaultIssueRepository = this@IssueViewModelTest.repository,
    ): IssueViewModel {
        accounts.signIn(ForgeInstance.GitHub, ForgeUser("me", null, null), "tok")
        api.access[ref.repo] = access
        api.issues[ref] = issue
        api.pages[ref to 1] = TimelinePage(listOf(comment(1, "First")), nextPage = null)
        return IssueViewModel(ref, repository, SavedStateHandle(), drafts).also { advanceUntilIdle() }
    }

    @Test
    fun a_comment_is_hidden_for_a_reason_and_shown_again() = test {
        val viewModel = managing(RepoAccess.TRIAGE)
        api.pages[ref to 1] = TimelinePage(listOf(comment(1, "First").copy(nodeId = "IC_1", canHide = true)), nextPage = null)
        viewModel.refresh()
        advanceUntilIdle()

        viewModel.setCommentHidden(1, fr.arthurbrugiere.forgeline.core.model.HideReason.OFF_TOPIC)
        advanceUntilIdle()
        assertThat((viewModel.state.value.items.single() as TimelineItem.Comment).hidden).isEqualTo(fr.arthurbrugiere.forgeline.core.model.HideReason.OFF_TOPIC)

        viewModel.setCommentHidden(1, null)
        advanceUntilIdle()
        assertThat((viewModel.state.value.items.single() as TimelineItem.Comment).hidden).isNull()
        assertThat(api.calls.filter { it.startsWith("manage:hide") }).containsExactly("manage:hide octo/repo#7 comment 1: OFF_TOPIC", "manage:hide octo/repo#7 comment 1: null").inOrder()
    }

    @Test
    fun the_pull_requests_that_will_close_an_issue_come_with_it() = test {
        val fix = fr.arthurbrugiere.forgeline.core.model.LinkedIssue(IssueRef(ref.repo, 12, isPullRequest = true), "Fix the crash", fr.arthurbrugiere.forgeline.core.model.IssueState.OPEN)
        api.closers[ref] = listOf(fix)
        api.issues[ref] = issueDetails(ref)

        val viewModel = IssueViewModel(ref, repository, SavedStateHandle(), drafts)
        advanceUntilIdle()

        assertThat(viewModel.state.value.closingPulls).containsExactly(fix)
    }

    @Test
    fun an_issue_s_type_is_chosen_among_those_the_repository_names() = test {
        val viewModel = managing(RepoAccess.TRIAGE)
        assertThat(viewModel.state.value.actions).contains(ConversationAction.TYPE)

        viewModel.loadTypes()
        advanceUntilIdle()
        assertThat((viewModel.state.value.manage.types as Loadable.Loaded).value.map { it.name }).containsExactly("Task", "Bug", "Feature").inOrder()
        viewModel.setIssueType("Bug")
        advanceUntilIdle()

        assertThat(api.calls).contains("manage:type octo/repo#7: Bug")
        assertThat(viewModel.state.value.issue?.type?.name).isEqualTo("Bug")
    }

    @Test
    fun a_pull_request_has_no_type_to_choose() = test {
        val viewModel = managing(RepoAccess.TRIAGE, issueDetails(ref).copy(pullRequest = pullRequest))

        assertThat(viewModel.state.value.actions).doesNotContain(ConversationAction.TYPE)
    }

    @Test
    fun sub_issues_are_read_with_an_issue_and_added_and_taken_out_by_whoever_triages() = test {
        val parent = fr.arthurbrugiere.forgeline.core.model.LinkedIssue(IssueRef(ref.repo, 1, isPullRequest = false), "Epic", fr.arthurbrugiere.forgeline.core.model.IssueState.OPEN)
        api.subs[ref] = fr.arthurbrugiere.forgeline.core.model.SubIssues(parent, emptyList())
        api.issues[IssueRef(ref.repo, 12)] = issueDetails(IssueRef(ref.repo, 12), "A piece of it")
        val viewModel = managing(RepoAccess.TRIAGE)
        assertThat(viewModel.state.value.subIssues?.parent).isEqualTo(parent)

        viewModel.addSubIssue("#12")
        advanceUntilIdle()
        assertThat(viewModel.state.value.subIssues?.children?.map { it.ref.number }).containsExactly(12)

        viewModel.removeSubIssue(viewModel.state.value.subIssues!!.children.single().ref)
        advanceUntilIdle()
        assertThat(viewModel.state.value.subIssues?.children).isEmpty()
        assertThat(api.calls.filter { it.startsWith("manage:sub-issue") }).containsExactly("manage:sub-issue octo/repo#7 + octo/repo#12", "manage:sub-issue octo/repo#7 - octo/repo#12").inOrder()
    }

    private val board = fr.arthurbrugiere.forgeline.core.model.ProjectItem(
        "item", "project", "Roadmap", "Todo", "field",
        listOf(fr.arthurbrugiere.forgeline.core.model.ProjectStatus("a", "Todo"), fr.arthurbrugiere.forgeline.core.model.ProjectStatus("b", "Done")),
        canChange = true,
    )

    @Test
    fun the_boards_a_conversation_is_on_are_read_with_it_and_it_moves_on_them() = test {
        api.projects[ref] = listOf(board)
        val viewModel = managing(RepoAccess.TRIAGE)
        assertThat(viewModel.state.value.projects).containsExactly(board)

        viewModel.setProjectStatus(board, board.statuses[1])
        advanceUntilIdle()

        assertThat(viewModel.state.value.projects?.single()?.status).isEqualTo("Done")
        assertThat(api.calls.filter { it.startsWith("manage:project") }).containsExactly("manage:project Roadmap -> Done")
        viewModel.setProjectStatus(board, null)
        advanceUntilIdle()
        assertThat(viewModel.state.value.projects?.single()?.status).isNull()
    }

    @Test
    fun a_move_the_forge_refuses_says_so_once() = test {
        api.projects[ref] = listOf(board)
        val viewModel = managing(RepoAccess.TRIAGE)
        api.manageFailure = fr.arthurbrugiere.forgeline.core.forge.ForgeError.Http(403, "Forbidden")

        viewModel.setProjectStatus(board, board.statuses[1])
        advanceUntilIdle()

        assertThat(viewModel.state.value.projectError).isNotNull()
        assertThat(viewModel.state.value.projects?.single()?.status).isEqualTo("Todo")
        viewModel.projectErrorShown()
        assertThat(viewModel.state.value.projectError).isNull()
    }

    @Test
    fun a_forge_without_boards_is_never_asked_for_them() = test {
        api.tracksProjects = false
        val viewModel = managing(RepoAccess.TRIAGE)

        assertThat(viewModel.state.value.projects).isNull()
        assertThat(api.calls.none { it.startsWith("projects:") }).isTrue()
    }

    @Test
    fun what_isn_t_an_issue_number_is_not_sent() = test {
        val viewModel = managing(RepoAccess.TRIAGE)

        viewModel.addSubIssue("twelve")
        viewModel.addSubIssue("#7")
        advanceUntilIdle()

        assertThat(api.calls.none { it.startsWith("manage:sub-issue") }).isTrue()
    }

    @Test
    fun a_saved_reply_is_read_once_asked_for_and_goes_after_what_was_written() = test {
        api.replies = listOf(fr.arthurbrugiere.forgeline.core.model.SavedReply("Needs repro", "Could you share the steps?"))
        val viewModel = managing(RepoAccess.NONE)
        assertThat(viewModel.state.value.offersSavedReplies).isTrue()
        assertThat(api.calls).doesNotContain("savedReplies")
        viewModel.draftChanged("Thanks!")

        viewModel.loadSavedReplies()
        advanceUntilIdle()
        viewModel.useSavedReply(api.replies.single())

        assertThat((viewModel.state.value.savedReplies as Loadable.Loaded).value.single().title).isEqualTo("Needs repro")
        assertThat(viewModel.state.value.draft).isEqualTo("Thanks!\n\nCould you share the steps?")
    }

    private val pullRequest = PullRequestInfo(false, false, "main", "fix/it", 12, 3, 2, 1)

    @Test
    fun what_can_be_done_grows_with_the_reader_s_role() = test {
        val anyone = setOf(ConversationAction.TIME_TRACKING)
        val triage = anyone + setOf(
            ConversationAction.LABELS, ConversationAction.ASSIGNEES, ConversationAction.MILESTONE, ConversationAction.CLOSE_REASON,
            ConversationAction.DUE_DATE, ConversationAction.DEPENDENCIES, ConversationAction.TYPE,
        )
        val write = triage + setOf(ConversationAction.LOCK, ConversationAction.PIN, ConversationAction.TRANSFER)

        suspend fun actionsAs(access: RepoAccess): Set<ConversationAction> {
            val session = DefaultIssueRepository(FakeForgeClients(issues = api), accounts, dao, Clock.systemUTC())
            return managing(access, repository = session).state.value.actions
        }

        assertThat(actionsAs(RepoAccess.NONE)).containsExactlyElementsIn(anyone)
        assertThat(actionsAs(RepoAccess.TRIAGE)).containsExactlyElementsIn(triage)
        assertThat(actionsAs(RepoAccess.WRITE)).containsExactlyElementsIn(write)
        assertThat(actionsAs(RepoAccess.ADMIN)).containsExactlyElementsIn(write + ConversationAction.DELETE)
    }

    @Test
    fun whoever_opened_an_issue_may_say_why_they_close_it_and_nothing_more() = test {
        val viewModel = managing(RepoAccess.NONE, issueDetails(ref).copy(author = ForgeUser("me", null, null)))

        assertThat(viewModel.state.value.actions).containsExactly(ConversationAction.CLOSE_REASON, ConversationAction.TIME_TRACKING)
    }

    @Test
    fun a_pull_request_is_triaged_and_locked_but_not_pinned_moved_deleted_or_closed_with_a_reason() = test {
        val viewModel = managing(RepoAccess.ADMIN, issueDetails(ref).copy(pullRequest = pullRequest))

        assertThat(viewModel.state.value.actions).containsExactly(
            ConversationAction.LABELS, ConversationAction.ASSIGNEES, ConversationAction.MILESTONE, ConversationAction.LOCK,
            ConversationAction.DUE_DATE, ConversationAction.TIME_TRACKING, ConversationAction.DEPENDENCIES,
            ConversationAction.REVIEWERS, ConversationAction.DRAFT,
        )
    }

    @Test
    fun someone_who_triages_asks_for_reviews_and_the_author_alone_says_when_it_is_ready() = test {
        val session = { DefaultIssueRepository(FakeForgeClients(issues = api), accounts, dao, Clock.systemUTC()) }
        val someoneElse = issueDetails(ref).copy(pullRequest = pullRequest, author = ForgeUser("octocat", null, null))
        val mine = someoneElse.copy(author = ForgeUser("me", null, null))

        val triaging = managing(RepoAccess.TRIAGE, someoneElse, session()).state.value.actions
        val authoring = managing(RepoAccess.NONE, mine, session()).state.value.actions

        assertThat(triaging).contains(ConversationAction.REVIEWERS)
        assertThat(triaging).doesNotContain(ConversationAction.DRAFT)
        assertThat(authoring).contains(ConversationAction.DRAFT)
        assertThat(authoring).doesNotContain(ConversationAction.REVIEWERS)
    }

    @Test
    fun a_merged_pull_request_is_no_draft_and_an_issue_is_never_reviewed() = test {
        val merged = managing(RepoAccess.ADMIN, issueDetails(ref, state = IssueState.MERGED).copy(pullRequest = pullRequest.copy(isMerged = true))).state.value.actions
        assertThat(merged).doesNotContain(ConversationAction.DRAFT)

        val session = DefaultIssueRepository(FakeForgeClients(issues = api), accounts, dao, Clock.systemUTC())
        val issue = managing(RepoAccess.ADMIN, repository = session).state.value.actions
        assertThat(issue).containsNoneOf(ConversationAction.REVIEWERS, ConversationAction.DRAFT)
    }

    @Test
    fun reviewers_and_the_draft_mark_go_to_the_forge_from_the_sheet() = test {
        val viewModel = managing(RepoAccess.WRITE, issueDetails(ref).copy(pullRequest = pullRequest))

        viewModel.setReviewers(listOf("octocat", "hubot"))
        advanceUntilIdle()
        viewModel.setDraft(true)
        advanceUntilIdle()

        assertThat(api.managed).containsExactly("reviewers octo/repo#7: octocat, hubot", "draft octo/repo#7: true").inOrder()
        assertThat(viewModel.state.value.issue?.pullRequest?.reviewers?.map { it.login }).containsExactly("octocat", "hubot").inOrder()
        assertThat(viewModel.state.value.issue?.pullRequest?.isDraft).isTrue()
    }

    @Test
    fun a_draft_is_marked_ready_from_the_reader_s_turn_without_touching_the_sheet() = test {
        val viewModel = managing(RepoAccess.WRITE, issueDetails(ref).copy(pullRequest = pullRequest.copy(isDraft = true)))

        viewModel.markReady()
        assertThat(viewModel.state.value.isMarkingReady).isTrue()
        advanceUntilIdle()

        assertThat(api.managed).containsExactly("draft octo/repo#7: false")
        assertThat(viewModel.state.value.isMarkingReady).isFalse()
        assertThat(viewModel.state.value.issue?.pullRequest?.isDraft).isFalse()
        assertThat(viewModel.state.value.manage.done).isFalse()
        viewModel.markReady()
        advanceUntilIdle()
        assertThat(api.managed).hasSize(1)
    }

    @Test
    fun a_draft_the_forge_won_t_mark_ready_says_so_under_the_row() = test {
        val viewModel = managing(RepoAccess.WRITE, issueDetails(ref).copy(pullRequest = pullRequest.copy(isDraft = true)))
        api.manageFailure = ForgeError.Http(403, "no")

        viewModel.markReady()
        advanceUntilIdle()

        assertThat(viewModel.state.value.stateError).isEqualTo(ForgeError.Http(403, "no"))
        assertThat(viewModel.state.value.isMarkingReady).isFalse()
        assertThat(viewModel.state.value.issue?.pullRequest?.isDraft).isTrue()
    }

    @Test
    fun anyone_signed_in_subscribes_and_unsubscribes_whatever_their_role() = test {
        val viewModel = managing(RepoAccess.NONE)
        assertThat(api.calls).contains("isSubscribed:me:octo/repo#7")
        assertThat(viewModel.state.value.subscribed).isFalse()

        viewModel.toggleSubscribed()
        assertThat(viewModel.state.value.isSubscribing).isTrue()
        advanceUntilIdle()
        assertThat(viewModel.state.value.subscribed).isTrue()
        viewModel.toggleSubscribed()
        advanceUntilIdle()

        assertThat(api.managed).containsExactly("subscribe me octo/repo#7", "unsubscribe me octo/repo#7").inOrder()
        assertThat(viewModel.state.value.subscribed).isFalse()
        assertThat(viewModel.state.value.isSubscribing).isFalse()
    }

    @Test
    fun a_subscription_that_didn_t_change_stays_as_it_was_and_says_so() = test {
        val viewModel = managing(RepoAccess.NONE)
        api.manageFailure = ForgeError.Network

        viewModel.toggleSubscribed()
        advanceUntilIdle()

        assertThat(viewModel.state.value.subscribed).isFalse()
        assertThat(viewModel.state.value.subscriptionError).isEqualTo(ForgeError.Network)
    }

    @Test
    fun a_forge_without_subscriptions_offers_none() = test {
        api.subscribed = null

        val viewModel = managing(RepoAccess.ADMIN)
        viewModel.toggleSubscribed()
        advanceUntilIdle()

        assertThat(viewModel.state.value.subscribed).isNull()
        assertThat(api.managed).isEmpty()
    }

    @Test
    fun a_closed_issue_offers_no_reason_to_close_it() = test {
        val viewModel = managing(RepoAccess.TRIAGE, issueDetails(ref, state = IssueState.CLOSED))

        assertThat(viewModel.state.value.actions).doesNotContain(ConversationAction.CLOSE_REASON)
    }

    @Test
    fun only_what_the_forge_can_do_is_offered() = test {
        api.actions = setOf(ConversationAction.LABELS, ConversationAction.PIN)

        assertThat(managing(RepoAccess.ADMIN).state.value.actions).containsExactly(ConversationAction.LABELS, ConversationAction.PIN)
    }

    @Test
    fun the_repository_s_labels_load_once_when_their_page_opens() = test {
        val viewModel = managing(RepoAccess.TRIAGE)
        assertThat(viewModel.state.value.manage.labels).isEqualTo(Loadable.Idle)

        viewModel.loadLabels()
        assertThat(viewModel.state.value.manage.labels).isEqualTo(Loadable.Loading)
        advanceUntilIdle()
        viewModel.loadLabels()
        advanceUntilIdle()

        assertThat(viewModel.state.value.manage.labels).isEqualTo(Loadable.Loaded(api.repoLabels))
        assertThat(api.calls.count { it == "labels:octo/repo" }).isEqualTo(1)
    }

    @Test
    fun a_label_made_from_the_picker_joins_the_list_and_is_said_made_without_closing_it() = test {
        val viewModel = managing(RepoAccess.TRIAGE)
        viewModel.loadLabels()
        advanceUntilIdle()

        viewModel.createLabel("  needs repro  ")
        advanceUntilIdle()

        val labels = (viewModel.state.value.manage.labels as Loadable.Loaded).value
        assertThat(labels.map { it.name }).containsExactly("bug", "enhancement", "question", "needs repro").inOrder()
        assertThat(viewModel.state.value.manage.labelMade?.first).isEqualTo("needs repro")
        assertThat(viewModel.state.value.manage.done).isFalse()
        assertThat(api.calls).contains("manage:label made in octo/repo: needs repro")
    }

    @Test
    fun a_label_already_there_is_not_made_twice() = test {
        val viewModel = managing(RepoAccess.TRIAGE)
        viewModel.loadLabels()
        advanceUntilIdle()

        viewModel.createLabel("Bug")
        advanceUntilIdle()

        assertThat(api.calls.none { it.startsWith("manage:label made") }).isTrue()
        assertThat(viewModel.state.value.manage.labelMade?.first).isEqualTo("bug")
    }

    @Test
    fun choices_that_failed_to_load_are_asked_again() = test {
        val viewModel = managing(RepoAccess.TRIAGE)
        api.manageFailure = ForgeError.Network
        viewModel.loadAssignable()
        viewModel.loadMilestones()
        advanceUntilIdle()
        assertThat(viewModel.state.value.manage.assignable).isEqualTo(Loadable.Failed(ForgeError.Network))
        assertThat(viewModel.state.value.manage.milestones).isEqualTo(Loadable.Failed(ForgeError.Network))

        api.manageFailure = null
        viewModel.loadAssignable()
        viewModel.loadMilestones()
        advanceUntilIdle()

        assertThat(viewModel.state.value.manage.assignable).isEqualTo(Loadable.Loaded(api.assignableUsers))
        assertThat(viewModel.state.value.manage.milestones).isEqualTo(Loadable.Loaded(api.repoMilestones))
    }

    @Test
    fun what_it_carries_saved_keeps_the_sheet_open_and_reloads_the_conversation() = test {
        val viewModel = managing(RepoAccess.TRIAGE)
        val loadsBefore = api.calls.count { it.startsWith("issue:") }

        viewModel.setLabels(listOf("bug", "question"))
        assertThat(viewModel.state.value.manage.isWorking).isTrue()
        advanceUntilIdle()

        assertThat(api.managed).containsExactly("labels octo/repo#7: bug, question")
        assertThat(viewModel.state.value.manage.isWorking).isFalse()
        assertThat(viewModel.state.value.manage.done).isFalse()
        assertThat(viewModel.state.value.manage.saved).isEqualTo(1)
        assertThat(viewModel.state.value.issue?.labels?.map { it.name }).containsExactly("bug", "question").inOrder()
        assertThat(api.calls.count { it.startsWith("issue:") }).isEqualTo(loadsBefore + 1)
    }

    @Test
    fun a_change_of_where_it_stands_closes_the_sheet() = test {
        val viewModel = managing(RepoAccess.TRIAGE)

        viewModel.close(fr.arthurbrugiere.forgeline.core.model.CloseReason.COMPLETED)
        advanceUntilIdle()

        assertThat(viewModel.state.value.manage.done).isTrue()
        viewModel.manageDoneShown()
        assertThat(viewModel.state.value.manage.done).isFalse()
    }

    @Test
    fun assignees_milestone_lock_and_close_reason_go_to_the_forge() = test {
        val viewModel = managing(RepoAccess.WRITE)

        viewModel.setAssignees(listOf("octocat"))
        advanceUntilIdle()
        viewModel.setMilestone(Milestone(4, "2026.10"))
        advanceUntilIdle()
        viewModel.setMilestone(null)
        advanceUntilIdle()
        viewModel.toggleLocked()
        advanceUntilIdle()
        assertThat(viewModel.state.value.issue?.isLocked).isTrue()
        viewModel.toggleLocked()
        advanceUntilIdle()
        viewModel.close(CloseReason.NOT_PLANNED)
        advanceUntilIdle()

        assertThat(api.managed).containsExactly(
            "assignees octo/repo#7: octocat", "milestone octo/repo#7: 2026.10", "milestone octo/repo#7: null", "lock octo/repo#7", "unlock octo/repo#7",
        ).inOrder()
        assertThat(api.stateChanges).containsExactly("octo/repo#7: closed as not_planned")
        assertThat(viewModel.state.value.issue?.state).isEqualTo(IssueState.CLOSED)
    }

    @Test
    fun closing_for_a_reason_posts_the_written_comment_first() = test {
        val viewModel = managing(RepoAccess.TRIAGE)
        viewModel.draftChanged("Out of scope for now")

        viewModel.close(CloseReason.NOT_PLANNED)
        advanceUntilIdle()

        assertThat(api.posted).containsExactly("octo/repo#7: Out of scope for now")
        assertThat(api.stateChanges).containsExactly("octo/repo#7: closed as not_planned")
        assertThat(viewModel.state.value.draft).isEmpty()
        assertThat(viewModel.state.value.manage.done).isTrue()
    }

    @Test
    fun closing_for_a_reason_stops_when_its_comment_wasn_t_posted() = test {
        val viewModel = managing(RepoAccess.TRIAGE)
        viewModel.draftChanged("Out of scope for now")
        api.commentFailure = ForgeError.Network

        viewModel.close(CloseReason.NOT_PLANNED)
        advanceUntilIdle()

        assertThat(api.stateChanges).isEmpty()
        assertThat(viewModel.state.value.draft).isEqualTo("Out of scope for now")
        assertThat(viewModel.state.value.manage.error).isEqualTo(ForgeError.Network)
    }

    @Test
    fun a_refused_change_keeps_the_sheet_open_and_says_why() = test {
        val viewModel = managing(RepoAccess.TRIAGE)
        api.manageFailure = ForgeError.Http(403, "no")

        viewModel.setLabels(listOf("bug"))
        advanceUntilIdle()

        assertThat(viewModel.state.value.manage.error).isEqualTo(ForgeError.Http(403, "no"))
        assertThat(viewModel.state.value.manage.done).isFalse()
        assertThat(viewModel.state.value.manage.isWorking).isFalse()

        viewModel.manageOpened()
        assertThat(viewModel.state.value.manage.error).isNull()
    }

    @Test
    fun one_change_at_a_time() = test {
        val viewModel = managing(RepoAccess.TRIAGE)
        api.gate = kotlinx.coroutines.CompletableDeferred()

        viewModel.setLabels(listOf("bug"))
        viewModel.setAssignees(listOf("octocat"))
        advanceUntilIdle()
        api.gate?.complete(Unit)
        advanceUntilIdle()

        assertThat(api.managed).containsExactly("labels octo/repo#7: bug")
    }

    @Test
    fun whether_the_issue_is_pinned_is_asked_when_the_sheet_opens_then_toggled() = test {
        api.pinned += ref
        val viewModel = managing(RepoAccess.WRITE)
        assertThat(viewModel.state.value.manage.pinned).isNull()
        viewModel.togglePinned()
        advanceUntilIdle()
        assertThat(api.managed).isEmpty()

        viewModel.manageOpened()
        advanceUntilIdle()
        assertThat(viewModel.state.value.manage.pinned).isTrue()
        viewModel.manageOpened()
        advanceUntilIdle()
        assertThat(api.calls.count { it.startsWith("isPinned:") }).isEqualTo(1)

        viewModel.togglePinned()
        advanceUntilIdle()

        assertThat(api.managed).containsExactly("unpin octo/repo#7")
        assertThat(viewModel.state.value.manage.pinned).isFalse()
    }

    @Test
    fun whoever_can_t_pin_is_not_asked_about_it() = test {
        val viewModel = managing(RepoAccess.TRIAGE)

        viewModel.manageOpened()
        advanceUntilIdle()

        assertThat(api.calls.none { it.startsWith("isPinned:") }).isTrue()
    }

    @Test
    fun a_transferred_issue_hands_over_to_where_it_went() = test {
        val viewModel = managing(RepoAccess.WRITE)
        api.transferredNumber = 12
        val loadsBefore = api.calls.count { it.startsWith("issue:") }

        viewModel.transfer(" docs ")
        advanceUntilIdle()

        assertThat(api.managed).containsExactly("transfer octo/repo#7 to octo/docs")
        assertThat(viewModel.state.value.movedTo).isEqualTo(IssueRef(RepoId("octo", "docs"), 12))
        assertThat(api.calls.count { it.startsWith("issue:") }).isEqualTo(loadsBefore)
    }

    @Test
    fun a_destination_names_a_repository_of_the_same_owner_or_any_other_by_its_full_name() {
        val from = RepoId("octo", "repo", ForgeInstance.Codeberg)

        assertThat(transferTarget(from, "docs")).isEqualTo(RepoId("octo", "docs", ForgeInstance.Codeberg))
        assertThat(transferTarget(from, " other/docs/ ")).isEqualTo(RepoId("other", "docs", ForgeInstance.Codeberg))
        assertThat(transferTarget(from, "")).isNull()
        assertThat(transferTarget(from, "two words")).isNull()
        assertThat(transferTarget(from, "a/b/c")).isNull()
        assertThat(transferTarget(from, "/docs")).isNull()
        assertThat(transferTarget(from, "Repo")).isNull()
        assertThat(transferTarget(from, "octo/repo")).isNull()
    }

    @Test
    fun a_destination_that_names_nothing_asks_the_forge_nothing() = test {
        val viewModel = managing(RepoAccess.WRITE)

        viewModel.transfer("two words")
        advanceUntilIdle()

        assertThat(api.managed).isEmpty()
        assertThat(viewModel.state.value.manage.isWorking).isFalse()
    }

    @Test
    fun a_deleted_issue_leaves_nothing_to_show() = test {
        val viewModel = managing(RepoAccess.ADMIN)

        viewModel.delete()
        advanceUntilIdle()

        assertThat(api.managed).containsExactly("delete octo/repo#7")
        assertThat(viewModel.state.value.deleted).isTrue()
        assertThat(repository.cached(ref)).isNull()
    }

    @Test
    fun a_refused_deletion_leaves_the_issue_where_it_is() = test {
        val viewModel = managing(RepoAccess.ADMIN)
        api.manageFailure = ForgeError.Http(403, "no")

        viewModel.delete()
        advanceUntilIdle()

        assertThat(viewModel.state.value.deleted).isFalse()
        assertThat(viewModel.state.value.manage.error).isEqualTo(ForgeError.Http(403, "no"))
    }

    @Test
    fun duplicating_starts_a_new_issue_from_this_one_s_title_and_description() = test {
        val viewModel = managing(RepoAccess.NONE, issueDetails(ref, "Crash on start").copy(body = "Steps:\n1. Open it"))

        viewModel.duplicate()

        assertThat(drafts[ref.repo]).isEqualTo(IssueDraft("Crash on start", "Steps:\n1. Open it"))
        assertThat(api.opened).isEmpty()
    }

    @Test
    fun what_a_repository_switches_off_is_not_offered() = test {
        api.switchedOff[ref.repo] = setOf(ConversationAction.TIME_TRACKING, ConversationAction.DEPENDENCIES)

        val actions = managing(RepoAccess.ADMIN).state.value.actions

        assertThat(actions).containsNoneOf(ConversationAction.TIME_TRACKING, ConversationAction.DEPENDENCIES)
        assertThat(actions).contains(ConversationAction.DUE_DATE)
    }

    @Test
    fun a_due_date_is_set_and_taken_away() = test {
        val viewModel = managing(RepoAccess.WRITE)

        viewModel.setDueDate(LocalDate.parse("2026-10-10"))
        advanceUntilIdle()
        assertThat(viewModel.state.value.issue?.dueDate).isEqualTo(LocalDate.parse("2026-10-10"))
        assertThat(viewModel.state.value.manage.saved).isEqualTo(1)

        viewModel.setDueDate(null)
        advanceUntilIdle()

        assertThat(api.managed).containsExactly("due octo/repo#7: 2026-10-10", "due octo/repo#7: null").inOrder()
        assertThat(viewModel.state.value.issue?.dueDate).isNull()
    }

    @Test
    fun the_timer_starts_then_stops_and_the_time_spent_is_asked_again_each_time() = test {
        val viewModel = managing(RepoAccess.NONE)
        viewModel.toggleTimer()
        advanceUntilIdle()
        assertThat(api.managed).isEmpty()

        viewModel.loadTracking()
        advanceUntilIdle()
        assertThat(viewModel.state.value.manage.tracking).isEqualTo(Loadable.Loaded(TimeTracking(0, null)))
        viewModel.toggleTimer()
        advanceUntilIdle()
        assertThat(viewModel.state.value.manage.tracking).isEqualTo(Loadable.Idle)

        viewModel.loadTracking()
        advanceUntilIdle()
        assertThat((viewModel.state.value.manage.tracking as Loadable.Loaded).value.runningSince).isNotNull()
        viewModel.toggleTimer()
        advanceUntilIdle()
        viewModel.loadTracking()
        advanceUntilIdle()

        assertThat(api.managed).containsExactly("start timer octo/repo#7", "stop timer octo/repo#7").inOrder()
        assertThat(viewModel.state.value.manage.tracking).isEqualTo(Loadable.Loaded(TimeTracking(api.timerSeconds, null)))
    }

    @Test
    fun time_already_spent_is_recorded_and_no_time_is_not() = test {
        val viewModel = managing(RepoAccess.NONE)

        viewModel.addTime(0)
        viewModel.addTime(5_400)
        advanceUntilIdle()

        assertThat(api.managed).containsExactly("time octo/repo#7: 5400")
        assertThat(viewModel.state.value.manage.done).isTrue()
    }

    @Test
    fun dependencies_are_listed_added_and_removed() = test {
        val viewModel = managing(RepoAccess.WRITE)
        viewModel.loadDependencies()
        advanceUntilIdle()
        assertThat(viewModel.state.value.manage.dependencies).isEqualTo(Loadable.Loaded(emptyList<LinkedIssue>()))

        viewModel.addDependency("#3")
        advanceUntilIdle()
        viewModel.loadDependencies()
        advanceUntilIdle()
        assertThat((viewModel.state.value.manage.dependencies as Loadable.Loaded).value.map { it.ref }).containsExactly(IssueRef(ref.repo, 3))

        viewModel.removeDependency(IssueRef(ref.repo, 3))
        advanceUntilIdle()
        viewModel.loadDependencies()
        advanceUntilIdle()

        assertThat(api.managed).containsExactly("depend octo/repo#7 on octo/repo#3", "undepend octo/repo#7 on octo/repo#3").inOrder()
        assertThat(viewModel.state.value.manage.dependencies).isEqualTo(Loadable.Loaded(emptyList<LinkedIssue>()))
    }

    @Test
    fun a_dependency_is_named_by_its_number_alone_or_with_its_repository() {
        val codeberg = RepoId("octo", "repo", ForgeInstance.Codeberg)
        val from = IssueRef(codeberg, 7)

        assertThat(dependencyTarget(from, "12")).isEqualTo(IssueRef(codeberg, 12))
        assertThat(dependencyTarget(from, " #12 ")).isEqualTo(IssueRef(codeberg, 12))
        assertThat(dependencyTarget(from, "other/docs#3")).isEqualTo(IssueRef(RepoId("other", "docs", ForgeInstance.Codeberg), 3))
        assertThat(dependencyTarget(from, "")).isNull()
        assertThat(dependencyTarget(from, "twelve")).isNull()
        assertThat(dependencyTarget(from, "#0")).isNull()
        assertThat(dependencyTarget(from, "docs#3")).isNull()
        assertThat(dependencyTarget(from, "7")).isNull()
        assertThat(dependencyTarget(from, "Octo/Repo#7")).isNull()
    }

    @Test
    fun a_dependency_that_names_nothing_asks_the_forge_nothing() = test {
        val viewModel = managing(RepoAccess.WRITE)

        viewModel.addDependency("twelve")
        advanceUntilIdle()

        assertThat(api.managed).isEmpty()
    }

    private fun at(minute: Int) = java.time.Instant.parse("2026-09-26T09:00:00Z").plusSeconds(minute * 60L)

    private fun commentAt(id: Long, minute: Int) = comment(id, "Comment $id").copy(createdAt = at(minute))

    private fun longConversation(pages: Int, counted: Boolean) {
        api.issues[ref] = issueDetails(ref)
        for (page in 1..pages) {
            val first = (page - 1) * 2 + 1L
            api.pages[ref to page] = TimelinePage(
                listOf(commentAt(first, first.toInt()), commentAt(first + 1, first.toInt() + 1)),
                nextPage = (page + 1).takeIf { it <= pages },
                lastPage = pages.takeIf { counted && page < pages },
            )
        }
    }

    private fun IssueViewModel.shownIds() = state.value.items.map { (it as TimelineItem.Comment).id }

    @Test
    fun going_to_the_end_loads_what_is_left_of_the_conversation() = test {
        longConversation(pages = 4, counted = true)
        val viewModel = IssueViewModel(ref, repository, SavedStateHandle(), drafts)
        advanceUntilIdle()
        api.calls.clear()

        viewModel.toEnd()
        advanceUntilIdle()

        assertThat(api.calls).containsExactly("timeline:octo/repo#7@2", "timeline:octo/repo#7@3", "timeline:octo/repo#7@4")
        assertThat(viewModel.shownIds()).containsExactly(1L, 2L, 3L, 4L, 5L, 6L, 7L, 8L).inOrder()
        assertThat(viewModel.state.value.nextPage).isNull()
        assertThat(viewModel.state.value.isLoadingMore).isFalse()
        assertThat(viewModel.state.value.scrollTo).isEqualTo(ScrollTarget.End)

        viewModel.scrolled()

        assertThat(viewModel.state.value.scrollTo).isNull()
    }

    @Test
    fun a_forge_that_doesnt_count_its_pages_is_asked_one_after_the_other() = test {
        longConversation(pages = 3, counted = false)
        val viewModel = IssueViewModel(ref, repository, SavedStateHandle(), drafts)
        advanceUntilIdle()

        viewModel.toEnd()
        advanceUntilIdle()

        assertThat(viewModel.shownIds()).containsExactly(1L, 2L, 3L, 4L, 5L, 6L).inOrder()
        assertThat(viewModel.state.value.scrollTo).isEqualTo(ScrollTarget.End)
    }

    @Test
    fun a_conversation_loaded_whole_goes_to_its_end_without_asking() = test {
        val viewModel = openedSignedIn()
        api.calls.clear()

        viewModel.toEnd()
        advanceUntilIdle()

        assertThat(api.calls.filter { it.startsWith("timeline") }).isEmpty()
        assertThat(viewModel.state.value.scrollTo).isEqualTo(ScrollTarget.End)
    }

    @Test
    fun a_page_that_fails_keeps_what_came_before_it_and_stays_put() = test {
        longConversation(pages = 4, counted = true)
        val viewModel = IssueViewModel(ref, repository, SavedStateHandle(), drafts)
        advanceUntilIdle()
        api.failingPages += 3

        viewModel.toEnd()
        advanceUntilIdle()

        assertThat(viewModel.shownIds()).containsExactly(1L, 2L, 3L, 4L).inOrder()
        assertThat(viewModel.state.value.nextPage).isEqualTo(3)
        assertThat(viewModel.state.value.error).isEqualTo(ForgeError.Network)
        assertThat(viewModel.state.value.scrollTo).isNull()

        api.failingPages.clear()
        viewModel.toEnd()
        advanceUntilIdle()

        assertThat(viewModel.shownIds()).containsExactly(1L, 2L, 3L, 4L, 5L, 6L, 7L, 8L).inOrder()
        assertThat(viewModel.state.value.scrollTo).isEqualTo(ScrollTarget.End)
    }

    @Test
    fun an_unread_conversation_opens_at_the_first_entry_since_it_was_read() = test {
        longConversation(pages = 3, counted = true)
        val viewModel = IssueViewModel(ref, repository, SavedStateHandle(), drafts)

        viewModel.openAtUnread(at(4).plusSeconds(1))
        advanceUntilIdle()

        assertThat(viewModel.shownIds()).hasSize(6)
        assertThat(viewModel.state.value.scrollTo).isEqualTo(ScrollTarget.Item(4))
    }

    @Test
    fun without_knowing_when_it_was_read_it_opens_at_the_latest_entry() = test {
        longConversation(pages = 3, counted = false)
        val viewModel = IssueViewModel(ref, repository, SavedStateHandle(), drafts)

        viewModel.openAtUnread(null)
        advanceUntilIdle()

        assertThat(viewModel.state.value.scrollTo).isEqualTo(ScrollTarget.Item(5))
    }

    @Test
    fun with_nothing_newer_than_the_last_read_it_opens_at_the_latest_entry() = test {
        longConversation(pages = 2, counted = true)
        val viewModel = IssueViewModel(ref, repository, SavedStateHandle(), drafts)

        viewModel.openAtUnread(at(60))
        advanceUntilIdle()

        assertThat(viewModel.state.value.scrollTo).isEqualTo(ScrollTarget.Item(3))
    }

    @Test
    fun a_conversation_without_a_timeline_stays_at_its_description() = test {
        api.issues[ref] = issueDetails(ref)
        val viewModel = IssueViewModel(ref, repository, SavedStateHandle(), drafts)

        viewModel.openAtUnread(null)
        advanceUntilIdle()

        assertThat(viewModel.state.value.scrollTo).isNull()
    }

    @Test
    fun it_opens_at_what_is_new_once_not_each_time_the_screen_comes_back() = test {
        longConversation(pages = 2, counted = true)
        val viewModel = IssueViewModel(ref, repository, SavedStateHandle(), drafts)
        viewModel.openAtUnread(null)
        advanceUntilIdle()
        viewModel.scrolled()

        viewModel.openAtUnread(null)
        advanceUntilIdle()

        assertThat(viewModel.state.value.scrollTo).isNull()
    }

    @Test
    fun what_is_new_is_looked_for_in_the_forges_answer_not_in_the_copy_kept() = test {
        api.issues[ref] = issueDetails(ref)
        api.pages[ref to 1] = TimelinePage(listOf(commentAt(1, 1)), null)
        IssueViewModel(ref, repository, SavedStateHandle(), drafts)
        advanceUntilIdle()
        api.pages[ref to 1] = TimelinePage(listOf(commentAt(1, 1), commentAt(2, 2), commentAt(3, 3)), null)

        val reopened = IssueViewModel(ref, repository, SavedStateHandle(), drafts)
        reopened.openAtUnread(at(1).plusSeconds(1))
        advanceUntilIdle()

        assertThat(reopened.state.value.scrollTo).isEqualTo(ScrollTarget.Item(1))
    }

    @Test
    fun what_the_forge_only_does_to_issues_is_not_offered_on_a_pull_request() = test {
        accounts.signIn(ForgeInstance.GitHub, ForgeUser("me", null, null), "tok")
        api.access[ref.repo] = fr.arthurbrugiere.forgeline.core.model.RepoAccess.ADMIN
        api.issueOnly = setOf(ConversationAction.DUE_DATE)
        api.issues[ref] = issueDetails(ref).copy(pullRequest = fr.arthurbrugiere.forgeline.core.model.PullRequestInfo(false, false, "main", "fix", 1, 1, 1, 1))
        val onPullRequest = IssueViewModel(ref, repository, SavedStateHandle(), drafts).also { advanceUntilIdle() }

        assertThat(onPullRequest.state.value.actions).doesNotContain(ConversationAction.DUE_DATE)
        assertThat(onPullRequest.state.value.actions).contains(ConversationAction.LABELS)

        val other = IssueRef(ref.repo, 8)
        api.issues[other] = issueDetails(other)
        val onIssue = IssueViewModel(other, DefaultIssueRepository(FakeForgeClients(issues = api), accounts, InMemoryConversationDao(), Clock.systemUTC()), SavedStateHandle(), drafts)
            .also { advanceUntilIdle() }

        assertThat(onIssue.state.value.actions).contains(ConversationAction.DUE_DATE)
    }
}
