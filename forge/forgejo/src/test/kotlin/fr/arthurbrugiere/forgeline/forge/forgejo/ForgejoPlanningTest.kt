package fr.arthurbrugiere.forgeline.forge.forgejo

import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.IssueQuery
import fr.arthurbrugiere.forgeline.core.model.LabelDraft
import fr.arthurbrugiere.forgeline.core.model.MilestoneDetails
import fr.arthurbrugiere.forgeline.core.model.MilestoneDraft
import fr.arthurbrugiere.forgeline.core.model.MilestoneState
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.RepoLabel
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.LocalDate

class ForgejoPlanningTest {
    private val codeberg = Codeberg()
    private val repo = RepoId("forgejo", "forgejo", ForgeInstance.Codeberg)
    private val bodies get() = codeberg.requests.map { (it.body as? TextContent)?.text }
    private val calls get() = codeberg.requests.map { "${it.method.value} ${it.url.encodedPath.removePrefix("/api/v1/repos/forgejo/forgejo")}" }

    private fun api(handle: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData) = ForgejoIssueApi(codeberg.client(handle), ForgeInstance.Codeberg)

    private fun <T> ForgeResult<T>.value(): T = (this as ForgeResult.Success).value

    private val label = """{"id":5,"name":"needs repro","color":"#0E8A16","description":"Steps wanted"}"""

    private val milestone = """{"id":9,"title":"v12","description":"","due_on":"2026-12-31T23:59:59Z","state":"open","open_issues":2,"closed_issues":2}"""

    @Test
    fun only_the_repository_s_own_labels_are_listed_keyed_by_id() = runTest {
        val labels = api { with(codeberg) { json("[$label]") } }.repoLabels("tok", repo).value()

        assertThat(labels).containsExactly(RepoLabel("5", "needs repro", "0e8a16", "Steps wanted"))
        assertThat(calls).containsExactly("GET /labels")
    }

    @Test
    fun a_label_is_made_renamed_recoloured_described_and_deleted() = runTest {
        val api = api { request -> with(codeberg) { if (request.method.value == "DELETE") status(HttpStatusCode.NoContent) else json(label) } }
        val bug = RepoLabel("3", "bug", "d73a4a")

        api.createLabel("tok", repo, LabelDraft("needs repro", "0e8a16", "Steps wanted")).value()
        api.updateLabel("tok", repo, bug, LabelDraft("needs repro", "0E8A16", "Steps wanted")).value()
        assertThat(api.deleteLabel("tok", repo, bug)).isEqualTo(ForgeResult.Success(Unit))

        assertThat(calls).containsExactly("POST /labels", "PATCH /labels/3", "DELETE /labels/3").inOrder()
        assertThat(bodies.take(2).distinct()).containsExactly("""{"name":"needs repro","color":"#0e8a16","description":"Steps wanted"}""")
    }

    @Test
    fun milestones_are_listed_by_state_with_their_progress() = runTest {
        val api = api { with(codeberg) { json("[$milestone]") } }

        val listed = api.milestoneDetails(null, repo, MilestoneState.CLOSED).value()

        assertThat(listed).containsExactly(MilestoneDetails(9, "v12", null, LocalDate.of(2026, 12, 31), MilestoneState.OPEN, 2, 2))
        assertThat(listed.single().progress).isEqualTo(0.5f)
        assertThat(codeberg.requests.single().url.parameters["state"]).isEqualTo("closed")
    }

    @Test
    fun a_milestone_is_made_edited_closed_reopened_and_deleted() = runTest {
        val api = api { request -> with(codeberg) { if (request.method.value == "DELETE") status(HttpStatusCode.NoContent) else json(milestone) } }
        val details = MilestoneDetails(9, "v12")

        api.createMilestone("tok", repo, MilestoneDraft("v12", "Next", LocalDate.of(2026, 12, 31))).value()
        api.updateMilestone("tok", repo, details, MilestoneDraft("v12", "")).value()
        api.setMilestoneState("tok", repo, details, MilestoneState.CLOSED).value()
        api.setMilestoneState("tok", repo, details, MilestoneState.OPEN).value()
        assertThat(api.deleteMilestone("tok", repo, details)).isEqualTo(ForgeResult.Success(Unit))

        assertThat(calls).containsExactly("POST /milestones", "PATCH /milestones/9", "PATCH /milestones/9", "PATCH /milestones/9", "DELETE /milestones/9").inOrder()
        assertThat(bodies.take(4)).containsExactly(
            """{"title":"v12","description":"Next","due_on":"2026-12-31T12:00:00Z"}""",
            """{"title":"v12","description":""}""",
            """{"state":"closed"}""",
            """{"state":"open"}""",
        ).inOrder()
    }

    @Test
    fun a_milestone_s_issues_are_filtered_by_its_title() = runTest {
        ForgejoRepoApi(codeberg.client { with(codeberg) { json("[]") } }, ForgeInstance.Codeberg).issues(null, repo, IssueQuery(milestone = "v12"))

        assertThat(codeberg.requests.single().url.parameters["milestones"]).isEqualTo("v12")
    }
}
