package fr.arthurbrugiere.forgeline.repo.planning

import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.core.data.issue.DefaultPlanningRepository
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.ForgeUser
import fr.arthurbrugiere.forgeline.core.model.IssueQuery
import fr.arthurbrugiere.forgeline.core.model.LabelDraft
import fr.arthurbrugiere.forgeline.core.model.MilestoneDraft
import fr.arthurbrugiere.forgeline.core.model.MilestoneState
import fr.arthurbrugiere.forgeline.core.model.RepoAccess
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.testing.FakeAccountRepository
import fr.arthurbrugiere.forgeline.core.testing.FakeForgeClients
import fr.arthurbrugiere.forgeline.core.testing.FakeIssueApi
import fr.arthurbrugiere.forgeline.core.testing.FakeRepoRepository
import fr.arthurbrugiere.forgeline.core.testing.MainDispatcherRule
import fr.arthurbrugiere.forgeline.core.testing.issueSummary
import fr.arthurbrugiere.forgeline.repo.Loadable
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class PlanningViewModelsTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(StandardTestDispatcher())

    private val issues = FakeIssueApi()
    private val accounts = FakeAccountRepository()
    private val planning = DefaultPlanningRepository(FakeForgeClients(issues = issues), accounts)
    private val repos = FakeRepoRepository()
    private val repo = RepoId("octo", "repo")

    private fun test(access: RepoAccess = RepoAccess.WRITE, block: suspend TestScope.() -> Unit) = runTest(mainDispatcherRule.testDispatcher) {
        issues.access[repo] = access
        accounts.signIn(ForgeInstance.GitHub, ForgeUser("octocat", null, null), "tok")
        block()
    }

    private fun <T> Loadable<T>.value(): T = (this as Loadable.Loaded).value

    @Test
    fun labels_are_listed_by_name_and_a_writer_may_edit_them() = test {
        issues.managedLabels = issues.managedLabels.reversed()
        val viewModel = LabelsViewModel(repo, planning)
        advanceUntilIdle()

        assertThat(viewModel.state.value.labels.value().map { it.name }).containsExactly("bug", "enhancement").inOrder()
        assertThat(viewModel.state.value.mayEdit).isTrue()
        assertThat(viewModel.state.value.describes).isTrue()
    }

    @Test
    fun a_triager_sees_the_labels_but_may_not_edit_them() = test(RepoAccess.TRIAGE) {
        issues.describesLabels = false
        val viewModel = LabelsViewModel(repo, planning)
        advanceUntilIdle()

        assertThat(viewModel.state.value.mayEdit).isFalse()
        assertThat(viewModel.state.value.describes).isFalse()
    }

    @Test
    fun a_label_is_made_edited_and_deleted_and_the_list_follows() = test {
        val viewModel = LabelsViewModel(repo, planning)
        advanceUntilIdle()
        val bug = viewModel.state.value.labels.value().first()

        viewModel.save(null, LabelDraft("docs", "0075ca", "Documentation"))
        advanceUntilIdle()
        viewModel.save(bug, LabelDraft("defect", "#B60205"))
        advanceUntilIdle()
        val docs = viewModel.state.value.labels.value().first { it.name == "docs" }
        viewModel.delete(docs)
        advanceUntilIdle()

        assertThat(issues.managed).containsExactly(
            "create label docs #0075ca Documentation", "update label bug to defect #b60205", "delete label docs",
        ).inOrder()
        assertThat(viewModel.state.value.labels.value().map { it.name to it.color }).containsExactly("defect" to "b60205", "enhancement" to "a2eeef").inOrder()
        assertThat(viewModel.state.value.done).isEqualTo(3)
        assertThat(viewModel.state.value.deleted).isEqualTo("docs")
    }

    @Test
    fun a_refused_label_change_keeps_the_list_and_says_why() = test {
        val viewModel = LabelsViewModel(repo, planning)
        advanceUntilIdle()
        issues.manageFailure = ForgeError.Http(422, "Validation Failed")

        viewModel.save(null, LabelDraft("bug", "d73a4a"))
        advanceUntilIdle()

        assertThat(viewModel.state.value.refused).isEqualTo(ForgeError.Http(422, "Validation Failed"))
        assertThat(viewModel.state.value.done).isEqualTo(0)
        assertThat(viewModel.state.value.labels.value()).hasSize(2)
        viewModel.refusalShown()
        assertThat(viewModel.state.value.refused).isNull()
    }

    @Test
    fun an_invalid_label_is_never_sent() = test {
        val viewModel = LabelsViewModel(repo, planning)
        advanceUntilIdle()

        viewModel.save(null, LabelDraft("docs", "blue"))
        viewModel.save(null, LabelDraft("  ", "0075ca"))
        advanceUntilIdle()

        assertThat(issues.managed).isEmpty()
    }

    @Test
    fun milestones_are_listed_open_then_closed_with_their_progress() = test {
        val viewModel = MilestonesViewModel(repo, planning)
        advanceUntilIdle()
        assertThat(viewModel.state.value.milestones.value().map { it.title }).containsExactly("2026.10", "2026.11").inOrder()
        assertThat(viewModel.state.value.milestones.value().first().progress).isEqualTo(0.75f)

        viewModel.show(MilestoneState.CLOSED)
        advanceUntilIdle()

        assertThat(viewModel.state.value.milestones.value().map { it.title }).containsExactly("2026.09")
        assertThat(viewModel.state.value.mayEdit).isTrue()
    }

    @Test
    fun a_new_milestone_joins_the_open_list() = test {
        val viewModel = MilestonesViewModel(repo, planning)
        advanceUntilIdle()

        viewModel.create(MilestoneDraft("2026.12", "Winter", LocalDate.of(2026, 12, 31)))
        advanceUntilIdle()

        assertThat(issues.managed).containsExactly("create milestone 2026.12 2026-12-31 Winter")
        assertThat(viewModel.state.value.milestones.value().map { it.title }).containsExactly("2026.10", "2026.11", "2026.12").inOrder()
        assertThat(viewModel.state.value.done).isEqualTo(1)
    }

    @Test
    fun milestones_are_read_signed_out_but_nobody_may_edit_them() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = MilestonesViewModel(repo, planning)
        advanceUntilIdle()

        assertThat(viewModel.state.value.milestones.value()).hasSize(2)
        assertThat(viewModel.state.value.mayEdit).isFalse()
        assertThat(issues.milestonesAsked).containsExactly(null)
    }

    @Test
    fun a_milestone_lists_its_issues_by_its_title_open_then_closed() = test {
        repos.answers[IssueQuery(milestone = "2026.10")] = ForgeResult.Success(listOf(issueSummary(1, "Crash"), issueSummary(2, "Docs", isPullRequest = true)))
        repos.answers[IssueQuery(open = false, milestone = "2026.10")] = ForgeResult.Success(listOf(issueSummary(3, "Fixed")))
        val viewModel = MilestoneViewModel(repo, 4, closed = false, planning, repos)
        advanceUntilIdle()

        assertThat(viewModel.state.value.milestone.value().title).isEqualTo("2026.10")
        assertThat(viewModel.state.value.issues.value().map { it.number }).containsExactly(1, 2).inOrder()
        assertThat(viewModel.state.value.hasMore).isFalse()

        viewModel.showOpen(false)
        advanceUntilIdle()

        assertThat(viewModel.state.value.issues.value().map { it.number }).containsExactly(3)
    }

    @Test
    fun a_full_page_of_issues_offers_the_next_one() = test {
        repos.answers[IssueQuery(milestone = "2026.10")] = ForgeResult.Success((1..IssueQuery.PAGE_SIZE).map { issueSummary(it, "Issue $it") })
        repos.answers[IssueQuery(page = 2, milestone = "2026.10")] = ForgeResult.Success(listOf(issueSummary(99, "Last")))
        val viewModel = MilestoneViewModel(repo, 4, closed = false, planning, repos)
        advanceUntilIdle()
        assertThat(viewModel.state.value.hasMore).isTrue()

        viewModel.loadMore()
        advanceUntilIdle()

        assertThat(viewModel.state.value.issues.value()).hasSize(IssueQuery.PAGE_SIZE + 1)
        assertThat(viewModel.state.value.hasMore).isFalse()
    }

    @Test
    fun a_milestone_found_among_the_other_state_still_opens() = test {
        val viewModel = MilestoneViewModel(repo, 3, closed = false, planning, repos)
        advanceUntilIdle()

        assertThat(viewModel.state.value.milestone.value().state).isEqualTo(MilestoneState.CLOSED)
    }

    @Test
    fun a_missing_milestone_says_so() = test {
        val viewModel = MilestoneViewModel(repo, 42, closed = false, planning, repos)
        advanceUntilIdle()

        assertThat(viewModel.state.value.milestone).isInstanceOf(Loadable.Failed::class.java)
    }

    @Test
    fun a_milestone_is_edited_closed_reopened_and_deleted() = test {
        val viewModel = MilestoneViewModel(repo, 4, closed = false, planning, repos)
        advanceUntilIdle()

        viewModel.edit(MilestoneDraft("2026.10.1", "Patch", null))
        advanceUntilIdle()
        assertThat(viewModel.state.value.milestone.value().title).isEqualTo("2026.10.1")
        assertThat(repos.calls.last()).contains("milestone:2026.10.1")

        viewModel.setState(MilestoneState.CLOSED)
        advanceUntilIdle()
        assertThat(viewModel.state.value.milestone.value().state).isEqualTo(MilestoneState.CLOSED)
        viewModel.setState(MilestoneState.OPEN)
        advanceUntilIdle()
        viewModel.delete()
        advanceUntilIdle()

        assertThat(issues.managed).containsExactly(
            "update milestone 2026.10 to 2026.10.1 - Patch", "milestone 2026.10.1 CLOSED", "milestone 2026.10.1 OPEN", "delete milestone 2026.10.1",
        ).inOrder()
        assertThat(viewModel.state.value.deleted).isTrue()
    }

    @Test
    fun a_refused_milestone_change_keeps_it_as_it_was() = test {
        val viewModel = MilestoneViewModel(repo, 4, closed = false, planning, repos)
        advanceUntilIdle()
        issues.manageFailure = ForgeError.Http(403, "Forbidden")

        viewModel.setState(MilestoneState.CLOSED)
        advanceUntilIdle()

        assertThat(viewModel.state.value.milestone.value().state).isEqualTo(MilestoneState.OPEN)
        assertThat(viewModel.state.value.refused).isEqualTo(ForgeError.Http(403, "Forbidden"))
        assertThat(viewModel.state.value.deleted).isFalse()
    }
}
