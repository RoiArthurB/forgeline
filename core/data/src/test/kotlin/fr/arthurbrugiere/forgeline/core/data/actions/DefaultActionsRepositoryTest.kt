package fr.arthurbrugiere.forgeline.core.data.actions

import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.ForgeUser
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.Workflow
import fr.arthurbrugiere.forgeline.core.testing.FakeAccountRepository
import fr.arthurbrugiere.forgeline.core.testing.FakeActionsApi
import fr.arthurbrugiere.forgeline.core.testing.FakeForgeClients
import fr.arthurbrugiere.forgeline.core.testing.workflowRun
import kotlinx.coroutines.test.runTest
import org.junit.Test

class DefaultActionsRepositoryTest {
    private val api = FakeActionsApi()
    private val accounts = FakeAccountRepository()
    private val repository = DefaultActionsRepository(FakeForgeClients(actions = api), accounts)
    private val repo = RepoId("octo", "repo")

    @Test
    fun runs_and_jobs_are_readable_signed_out() = runTest {
        api.runs[7] = workflowRun(7)

        assertThat(repository.run(repo, 7)).isEqualTo(ForgeResult.Success(workflowRun(7)))
    }

    @Test
    fun signed_out_writes_fail_without_reaching_the_forge() = runTest {
        assertThat(repository.rerun(repo, 7, failedJobsOnly = true)).isEqualTo(ForgeResult.Failure(ForgeError.Unauthorized))
        assertThat(repository.cancel(repo, 7)).isEqualTo(ForgeResult.Failure(ForgeError.Unauthorized))
        assertThat(repository.dispatch(repo, Workflow(1, "CI", ".github/workflows/ci.yml"), "main", emptyMap()))
            .isEqualTo(ForgeResult.Failure(ForgeError.Unauthorized))
        assertThat(api.calls).isEmpty()
    }

    @Test
    fun signed_in_writes_reach_the_forge() = runTest {
        accounts.signIn(ForgeInstance.GitHub, ForgeUser("octocat", null, null), "ghp_token")

        repository.rerun(repo, 7, failedJobsOnly = true)

        assertThat(api.calls).containsExactly("rerun:octo/repo:7:failed")
    }

    @Test
    fun a_run_s_artifacts_list_to_anyone_and_read_to_the_account() = runTest {
        val report = fr.arthurbrugiere.forgeline.core.model.RunArtifact(1, "report", 1_000, expired = false)
        api.artifacts[7] = listOf(report)
        api.documents[1] = listOf(fr.arthurbrugiere.forgeline.core.model.ArtifactDocument("report.md", "# Report"))

        assertThat(repository.artifacts(repo, 7)).isEqualTo(ForgeResult.Success(listOf(report)))
        assertThat(repository.artifactDocuments(repo, report)).isEqualTo(ForgeResult.Failure(ForgeError.Unauthorized))

        accounts.signIn(ForgeInstance.GitHub, ForgeUser("octocat", null, null), "ghp_token")
        assertThat((repository.artifactDocuments(repo, report) as ForgeResult.Success).value.single().markdown).isEqualTo("# Report")
    }

    @Test
    fun a_waiting_run_is_approved_only_signed_in() = runTest {
        val approving = FakeActionsApi(approvesRuns = true)
        val repository = DefaultActionsRepository(FakeForgeClients(actions = approving), accounts)

        assertThat(repository.approve(repo, 7)).isEqualTo(ForgeResult.Failure(ForgeError.Unauthorized))
        assertThat(approving.calls).isEmpty()

        accounts.signIn(ForgeInstance.GitHub, ForgeUser("octocat", null, null), "ghp_token")

        assertThat(repository.approve(repo, 7)).isEqualTo(ForgeResult.Success(Unit))
        assertThat(approving.calls).containsExactly("approve:octo/repo:7")
    }

    @Test
    fun a_refused_approval_is_passed_on() = runTest {
        val approving = FakeActionsApi(approvesRuns = true).apply { writeFailure = ForgeError.Http(403, "Must have admin rights to Repository.") }
        accounts.signIn(ForgeInstance.GitHub, ForgeUser("octocat", null, null), "ghp_token")

        val result = DefaultActionsRepository(FakeForgeClients(actions = approving), accounts).approve(repo, 7)

        assertThat(result).isEqualTo(ForgeResult.Failure(ForgeError.Http(403, "Must have admin rights to Repository.")))
    }

    @Test
    fun only_a_forge_that_approves_runs_is_said_to() {
        val codeberg = RepoId("forgejo", "forgejo", ForgeInstance.Codeberg)
        val clients = FakeForgeClients(actions = FakeActionsApi(approvesRuns = true)).apply {
            put(ForgeInstance.Codeberg, FakeForgeClients(actions = FakeActionsApi()))
            put(ForgeInstance.GitLab, FakeForgeClients(actions = null))
        }
        val repository = DefaultActionsRepository(clients, accounts)

        assertThat(repository.approvesRuns(repo)).isTrue()
        assertThat(repository.approvesRuns(codeberg)).isFalse()
        assertThat(repository.approvesRuns(RepoId("gitlab-org", "gitlab", ForgeInstance.GitLab))).isFalse()
    }

    @Test
    fun a_forge_without_actions_says_so() = runTest {
        val repository = DefaultActionsRepository(FakeForgeClients().apply { put(ForgeInstance.Codeberg, FakeForgeClients(actions = null)) }, accounts)

        assertThat(repository.run(RepoId("forgejo", "forgejo", ForgeInstance.Codeberg), 7)).isEqualTo(ForgeResult.Failure(ForgeError.Unsupported))
    }
}
