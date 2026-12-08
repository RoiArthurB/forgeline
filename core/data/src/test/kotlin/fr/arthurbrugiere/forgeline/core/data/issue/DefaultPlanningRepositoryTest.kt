package fr.arthurbrugiere.forgeline.core.data.issue

import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.ForgeUser
import fr.arthurbrugiere.forgeline.core.model.LabelDraft
import fr.arthurbrugiere.forgeline.core.model.MilestoneDraft
import fr.arthurbrugiere.forgeline.core.model.MilestoneState
import fr.arthurbrugiere.forgeline.core.model.RepoAccess
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.testing.FakeAccountRepository
import fr.arthurbrugiere.forgeline.core.testing.FakeForgeClients
import fr.arthurbrugiere.forgeline.core.testing.FakeIssueApi
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.LocalDate

class DefaultPlanningRepositoryTest {
    private val issues = FakeIssueApi()
    private val accounts = FakeAccountRepository()
    private val repository = DefaultPlanningRepository(FakeForgeClients(issues = issues), accounts)
    private val repo = RepoId("octocat", "hello")

    private suspend fun signIn() = accounts.signIn(ForgeInstance.GitHub, ForgeUser("octocat", null, null), "tok")

    @Test
    fun every_label_write_goes_to_the_forge_with_the_token() = runTest {
        signIn()
        val bug = issues.managedLabels.first()

        repository.createLabel(repo, LabelDraft("docs", "#0075CA", "Docs work"))
        repository.updateLabel(repo, bug, LabelDraft("defect", "b60205"))
        repository.deleteLabel(repo, bug)

        assertThat(issues.managed).containsExactly(
            "create label docs #0075ca Docs work", "update label bug to defect #b60205", "delete label bug",
        ).inOrder()
        assertThat(issues.tokens.distinct()).containsExactly("tok")
        assertThat((repository.labels(repo) as ForgeResult.Success).value.map { it.name }).containsExactly("enhancement", "docs").inOrder()
    }

    @Test
    fun every_milestone_write_goes_to_the_forge_with_the_token() = runTest {
        signIn()
        val october = issues.milestoneList.first()

        repository.createMilestone(repo, MilestoneDraft("2026.12", "", LocalDate.of(2026, 12, 31)))
        repository.updateMilestone(repo, october, MilestoneDraft("2026.10", "Autumn"))
        repository.setMilestoneState(repo, october, MilestoneState.CLOSED)
        repository.deleteMilestone(repo, october)

        assertThat(issues.managed).containsExactly(
            "create milestone 2026.12 2026-12-31", "update milestone 2026.10 to 2026.10 - Autumn", "milestone 2026.10 CLOSED", "delete milestone 2026.10",
        ).inOrder()
        assertThat((repository.milestones(repo, MilestoneState.OPEN) as ForgeResult.Success).value.map { it.title }).containsExactly("2026.11", "2026.12").inOrder()
    }

    @Test
    fun an_invalid_draft_is_refused_before_the_forge_is_asked() = runTest {
        signIn()

        assertThat(repository.createLabel(repo, LabelDraft("docs", "blue"))).isInstanceOf(ForgeResult.Failure::class.java)
        assertThat(repository.updateLabel(repo, issues.managedLabels.first(), LabelDraft(" ", "d73a4a"))).isInstanceOf(ForgeResult.Failure::class.java)
        assertThat(repository.createMilestone(repo, MilestoneDraft(""))).isInstanceOf(ForgeResult.Failure::class.java)
        assertThat(issues.managed).isEmpty()
    }

    @Test
    fun signed_out_milestones_are_still_read_but_nothing_is_written() = runTest {
        assertThat(repository.milestones(repo, MilestoneState.OPEN)).isInstanceOf(ForgeResult.Success::class.java)
        assertThat(issues.milestonesAsked).containsExactly(null)
        assertThat(repository.labels(repo)).isEqualTo(ForgeResult.Failure(ForgeError.Unauthorized))
        assertThat(repository.createMilestone(repo, MilestoneDraft("v1"))).isEqualTo(ForgeResult.Failure(ForgeError.Unauthorized))
        assertThat(issues.managed).isEmpty()
    }

    @Test
    fun only_people_who_can_write_to_the_repository_may_manage_its_labels_and_milestones() = runTest {
        assertThat(repository.mayManage(repo)).isFalse()
        signIn()

        issues.access[repo] = RepoAccess.TRIAGE
        assertThat(repository.mayManage(repo)).isFalse()
        issues.access[repo] = RepoAccess.WRITE
        assertThat(repository.mayManage(repo)).isTrue()
        issues.access[repo] = RepoAccess.ADMIN
        assertThat(repository.mayManage(repo)).isTrue()
    }

    @Test
    fun what_a_forge_manages_comes_from_its_client() {
        issues.managesLabels = false
        issues.describesLabels = false

        assertThat(repository.managesLabels(ForgeInstance.GitHub)).isFalse()
        assertThat(repository.describesLabels(ForgeInstance.GitHub)).isFalse()
        assertThat(repository.managesMilestones(ForgeInstance.GitHub)).isTrue()
    }
}
