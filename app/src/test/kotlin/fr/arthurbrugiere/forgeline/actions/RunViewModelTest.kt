package fr.arthurbrugiere.forgeline.actions

import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.core.data.actions.DefaultActionsRepository
import fr.arthurbrugiere.forgeline.core.forge.ActionsApi
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.ForgeType
import fr.arthurbrugiere.forgeline.core.model.ForgeUser
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.RunConclusion
import fr.arthurbrugiere.forgeline.core.model.RunJob
import fr.arthurbrugiere.forgeline.core.model.RunStatus
import fr.arthurbrugiere.forgeline.core.testing.FakeAccountRepository
import fr.arthurbrugiere.forgeline.core.testing.FakeActionsApi
import fr.arthurbrugiere.forgeline.core.testing.FakeForgeClients
import fr.arthurbrugiere.forgeline.core.testing.MainDispatcherRule
import fr.arthurbrugiere.forgeline.core.testing.workflowRun
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RunViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(StandardTestDispatcher())

    private val api = FakeActionsApi()
    private val accounts = FakeAccountRepository()
    private val settings = fr.arthurbrugiere.forgeline.core.testing.FakeUserSettingsRepository()
    private val repo = RepoId("octo", "repo")
    private val job = RunJob(1, "build", RunStatus.COMPLETED, RunConclusion.FAILURE, null, null, emptyList())

    private fun test(block: suspend TestScope.() -> Unit) = runTest(mainDispatcherRule.testDispatcher) { block() }

    private fun viewModel() = RunViewModel(repo, 7, DefaultActionsRepository(FakeForgeClients(actions = api), accounts), settings)

    private suspend fun signIn() = accounts.signIn(ForgeInstance.GitHub, ForgeUser("octocat", null, null), "ghp_token")

    @Test
    fun loads_the_run_s_artifacts_with_it() = test {
        val report = fr.arthurbrugiere.forgeline.core.model.RunArtifact(1, "report", 1_000, expired = false)
        api.runs[7] = workflowRun(7)
        api.jobs[7] = listOf(job)
        api.artifacts[7] = listOf(report)

        val viewModel = viewModel()
        advanceUntilIdle()

        assertThat(viewModel.state.value.artifacts).containsExactly(report)
    }

    private fun artifact(id: Long, name: String, sizeBytes: Long = 700) = fr.arthurbrugiere.forgeline.core.model.RunArtifact(id, name, sizeBytes, expired = false)

    private fun markdown(words: String) = fr.arthurbrugiere.forgeline.core.model.ArtifactDocument("report.md", words)

    private fun reads() = api.calls.filter { it.startsWith("artifactDocuments") }

    private fun trendingRun() {
        api.runs[7] = workflowRun(7)
        api.jobs[7] = listOf(job)
        api.artifacts[7] = listOf(artifact(1, "github-pages", 1_535_725), artifact(2, "trending-report"))
        api.documents[2] = listOf(markdown("# Trending"))
    }

    @Test
    fun a_finished_run_s_report_is_read_with_it_and_only_once() = test {
        signIn()
        trendingRun()

        val viewModel = viewModel()
        advanceUntilIdle()
        viewModel.refresh()
        advanceUntilIdle()

        assertThat(viewModel.state.value.reports.map { it.document.markdown }).containsExactly("# Trending")
        assertThat(reads()).hasSize(1)
    }

    @Test
    fun turned_off_or_signed_out_no_report_is_shown() = test {
        trendingRun()
        val signedOut = viewModel()
        advanceUntilIdle()
        assertThat(signedOut.state.value.reports).isEmpty()
        assertThat(signedOut.state.value.error).isNull()

        signIn()
        settings.update { it.copy(showRunReports = false) }
        val before = reads().size
        val off = viewModel()
        advanceUntilIdle()
        assertThat(off.state.value.reports).isEmpty()
        assertThat(reads()).hasSize(before)
    }

    @Test
    fun an_artifact_named_as_a_report_that_holds_other_than_one_markdown_file_is_left_among_the_artifacts() = test {
        signIn()
        api.runs[7] = workflowRun(7)
        api.jobs[7] = listOf(job)
        api.artifacts[7] = listOf(artifact(1, "live-test-report"), artifact(2, "html-report"))
        api.documents[1] = listOf(markdown("a"), markdown("b").copy(path = "b.md"))
        api.documents[2] = listOf(markdown("c").copy(path = "index.html"))

        val viewModel = viewModel()
        advanceUntilIdle()

        assertThat(viewModel.state.value.reports).isEmpty()
        assertThat(viewModel.state.value.artifacts).hasSize(2)
    }

    @Test
    fun a_run_still_going_shows_no_report_yet() = test {
        signIn()
        trendingRun()
        api.runs[7] = workflowRun(7, status = RunStatus.IN_PROGRESS, conclusion = null)

        val viewModel = viewModel()
        advanceUntilIdle()

        assertThat(viewModel.state.value.reports).isEmpty()
        assertThat(reads()).isEmpty()
    }

    @Test
    fun loads_the_run_and_its_jobs() = test {
        api.runs[7] = workflowRun(7, conclusion = RunConclusion.FAILURE)
        api.jobs[7] = listOf(job)

        val viewModel = viewModel()
        advanceUntilIdle()

        assertThat(viewModel.state.value.run?.id).isEqualTo(7)
        assertThat(viewModel.state.value.jobs).containsExactly(job)
        assertThat(viewModel.state.value.isFinished).isTrue()
        assertThat(viewModel.state.value.isRefreshing).isFalse()
    }

    @Test
    fun a_missing_run_is_an_error() = test {
        val viewModel = viewModel()
        advanceUntilIdle()

        assertThat(viewModel.state.value.error).isEqualTo(ForgeError.Http(404, "Not Found"))
    }

    @Test
    fun a_failed_poll_keeps_what_is_shown_quietly() = test {
        api.runs[7] = workflowRun(7, status = RunStatus.IN_PROGRESS, conclusion = null)
        api.jobs[7] = listOf(job)
        val viewModel = viewModel()
        advanceUntilIdle()

        api.runs.clear()
        viewModel.poll()
        advanceUntilIdle()

        assertThat(viewModel.state.value.run?.id).isEqualTo(7)
        assertThat(viewModel.state.value.error).isNull()
    }

    @Test
    fun a_rerun_reports_its_result_then_reloads_the_run() = test {
        signIn()
        api.runs[7] = workflowRun(7, conclusion = RunConclusion.FAILURE)
        api.jobs[7] = listOf(job)
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.perform(RunAction.RERUN_FAILED)
        runCurrent()
        assertThat(viewModel.state.value.result).isEqualTo(RunActionResult(RunAction.RERUN_FAILED))
        api.runs[7] = workflowRun(7, status = RunStatus.QUEUED, conclusion = null)
        advanceTimeBy(RunViewModel.SETTLE_MILLIS + 1)
        runCurrent()

        assertThat(api.calls).contains("rerun:octo/repo:7:failed")
        assertThat(viewModel.state.value.run?.status).isEqualTo(RunStatus.QUEUED)
    }

    @Test
    fun a_refused_action_reports_why() = test {
        signIn()
        api.runs[7] = workflowRun(7, status = RunStatus.IN_PROGRESS, conclusion = null)
        api.writeFailure = ForgeError.Http(403, "Must have admin rights to Repository.")
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.perform(RunAction.CANCEL)
        advanceUntilIdle()

        assertThat(viewModel.state.value.result).isEqualTo(RunActionResult(RunAction.CANCEL, ForgeError.Http(403, "Must have admin rights to Repository.")))
        assertThat(viewModel.state.value.pending).isNull()
        viewModel.resultShown()
        assertThat(viewModel.state.value.result).isNull()
    }

    @Test
    fun one_action_at_a_time() = test {
        signIn()
        api.runs[7] = workflowRun(7, status = RunStatus.IN_PROGRESS, conclusion = null)
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.perform(RunAction.CANCEL)
        viewModel.perform(RunAction.CANCEL)
        advanceUntilIdle()

        assertThat(api.calls.count { it.startsWith("cancel:") }).isEqualTo(1)
    }

    @Test
    fun a_run_waiting_for_approval_is_approved_then_reloaded() = test {
        val approving = FakeActionsApi(approvesRuns = true)
        approving.runs[7] = workflowRun(7, conclusion = RunConclusion.ACTION_REQUIRED)
        approving.jobs[7] = emptyList()
        signIn()
        val viewModel = RunViewModel(repo, 7, DefaultActionsRepository(FakeForgeClients(actions = approving), accounts), settings)
        advanceUntilIdle()
        assertThat(viewModel.state.value.canApprove).isTrue()

        viewModel.perform(RunAction.APPROVE)
        runCurrent()
        assertThat(viewModel.state.value.result).isEqualTo(RunActionResult(RunAction.APPROVE))
        approving.runs[7] = workflowRun(7, status = RunStatus.QUEUED, conclusion = null)
        advanceTimeBy(RunViewModel.SETTLE_MILLIS + 1)
        runCurrent()

        assertThat(approving.calls).contains("approve:octo/repo:7")
        assertThat(viewModel.state.value.run?.status).isEqualTo(RunStatus.QUEUED)
    }

    @Test
    fun a_forge_that_cant_approve_offers_no_approval() = test {
        assertThat(viewModel().state.value.canApprove).isFalse()
    }

    @Test
    fun a_forge_without_rerun_says_so() = test {
        val codeberg = RepoId("forgejo", "website", ForgeInstance.Codeberg)
        val clients = FakeForgeClients().also { it.put(ForgeInstance.Codeberg, FakeForgeClients(actions = FakeActionsApi(supportsRerun = false))) }

        assertThat(RunViewModel(codeberg, 7, DefaultActionsRepository(clients, accounts), settings).state.value.canRerun).isFalse()
        assertThat(viewModel().state.value.canRerun).isTrue()
    }

    @Test
    fun a_forge_without_cancel_offers_none() = test {
        val gitea = RepoId("gitea", "tea", ForgeInstance.Gitea)
        val clients = FakeForgeClients().also { it.put(ForgeInstance.Gitea, FakeForgeClients(actions = FakeActionsApi(supportsCancel = false))) }

        assertThat(RunViewModel(gitea, 7, DefaultActionsRepository(clients, accounts), settings).state.value.canCancel).isFalse()
        assertThat(viewModel().state.value.canCancel).isTrue()
    }

    @Test
    fun a_server_that_cant_list_jobs_shows_the_run_without_an_error() = test {
        val codeberg = RepoId("me", "tool", ForgeInstance(ForgeType.FORGEJO, "git.example.org"))
        val forgejo = object : ActionsApi by FakeActionsApi(supportsRerun = false) {
            override suspend fun run(token: String?, id: RepoId, runId: Long) = ForgeResult.Success(workflowRun(runId))
            override suspend fun jobs(token: String?, id: RepoId, runId: Long) = ForgeResult.Failure(ForgeError.Unsupported)
        }
        val clients = FakeForgeClients().also { it.put(codeberg.forge, FakeForgeClients(actions = forgejo)) }

        val viewModel = RunViewModel(codeberg, 7, DefaultActionsRepository(clients, accounts), settings)
        advanceUntilIdle()

        val state = viewModel.state.value
        assertThat(state.run?.id).isEqualTo(7)
        assertThat(state.jobsUnlisted).isTrue()
        assertThat(state.error).isNull()
    }
}
