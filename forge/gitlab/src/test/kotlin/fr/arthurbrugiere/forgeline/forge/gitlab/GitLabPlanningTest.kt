package fr.arthurbrugiere.forgeline.forge.gitlab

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
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.LocalDate

class GitLabPlanningTest {
    private val requests = java.util.concurrent.CopyOnWriteArrayList<HttpRequestData>()
    private val repo = RepoId("gitlab-org", "gitlab", ForgeInstance.GitLab)
    private val project = "/api/v4/projects/gitlab-org%2Fgitlab"
    private val bodies get() = requests.map { (it.body as? TextContent)?.text }
    private val calls get() = requests.map { "${it.method.value} ${it.url.encodedPath.removePrefix(project)}" }

    private fun MockRequestHandleScope.json(body: String, status: HttpStatusCode = HttpStatusCode.OK) =
        respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))

    private fun MockRequestHandleScope.nothing() = respond("", HttpStatusCode.NoContent)

    private fun engine(handle: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData) = MockEngine { requests += it; handle(it) }

    private fun api(handle: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData) = GitLabIssueApi(gitlabHttpClient(engine(handle)))

    private fun <T> ForgeResult<T>.value(): T = (this as ForgeResult.Success).value

    private val label = """{"id":7,"name":"needs repro","color":"#0E8A16","description":"Steps wanted"}"""

    @Test
    fun only_the_project_s_own_labels_are_listed_keyed_by_id() = runTest {
        val labels = api { json("[$label]") }.repoLabels("tok", repo).value()

        assertThat(labels).containsExactly(RepoLabel("7", "needs repro", "0e8a16", "Steps wanted"))
        assertThat(requests.single().url.parameters["include_ancestor_groups"]).isEqualTo("false")
    }

    @Test
    fun a_label_is_made_renamed_recoloured_described_and_deleted() = runTest {
        val api = api { request -> if (request.method.value == "DELETE") nothing() else json(label) }
        val bug = RepoLabel("3", "bug", "d73a4a")

        api.createLabel("tok", repo, LabelDraft("needs repro", "0e8a16", "Steps wanted")).value()
        api.updateLabel("tok", repo, bug, LabelDraft("needs repro", "#0e8a16", "Steps wanted")).value()
        api.updateLabel("tok", repo, bug, LabelDraft("bug", "fff", "")).value()
        assertThat(api.deleteLabel("tok", repo, bug)).isEqualTo(ForgeResult.Success(Unit))

        assertThat(calls).containsExactly("POST /labels", "PUT /labels/3", "PUT /labels/3", "DELETE /labels/3").inOrder()
        assertThat(bodies.take(3)).containsExactly(
            """{"name":"needs repro","color":"#0e8a16","description":"Steps wanted"}""",
            """{"new_name":"needs repro","color":"#0e8a16","description":"Steps wanted"}""",
            """{"color":"#ffffff","description":""}""",
        ).inOrder()
    }

    @Test
    fun milestones_are_counted_from_the_issue_statistics_and_sorted_by_due_date() = runTest {
        val api = api { request ->
            when {
                request.url.encodedPath.endsWith("/milestones") -> json(
                    """[{"id":11,"iid":1,"title":"Someday","state":"active"},{"id":12,"iid":2,"title":"16.0","state":"active","description":"Big one","due_date":"2026-12-20"}]""",
                )
                request.url.parameters["milestone"] == "16.0" -> json("""{"statistics":{"counts":{"all":4,"closed":1,"opened":3}}}""")
                else -> json("""{"message":"403 Forbidden"}""", HttpStatusCode.Forbidden)
            }
        }

        val listed = api.milestoneDetails(null, repo, MilestoneState.OPEN).value()

        assertThat(listed).containsExactly(
            MilestoneDetails(12, "16.0", "Big one", LocalDate.of(2026, 12, 20), MilestoneState.OPEN, 3, 1),
            MilestoneDetails(11, "Someday"),
        ).inOrder()
        assertThat(requests.first().url.parameters["state"]).isEqualTo("active")
        assertThat(requests.filter { it.url.encodedPath.endsWith("/issues_statistics") }.map { it.url.parameters["scope"] }).containsExactly("all", "all")
    }

    @Test
    fun a_milestone_is_made_edited_closed_reopened_and_deleted() = runTest {
        val api = api { request ->
            if (request.method.value == "DELETE") nothing() else json("""{"id":12,"iid":2,"title":"16.0","state":"closed","due_date":"2026-12-20"}""")
        }
        val details = MilestoneDetails(12, "16.0", openIssues = 3, closedIssues = 1)

        val made = api.createMilestone("tok", repo, MilestoneDraft("16.0", "Big one", LocalDate.of(2026, 12, 20))).value()
        api.updateMilestone("tok", repo, details, MilestoneDraft("16.0", "", null)).value()
        val closed = api.setMilestoneState("tok", repo, details, MilestoneState.CLOSED).value()
        api.setMilestoneState("tok", repo, details, MilestoneState.OPEN).value()
        assertThat(api.deleteMilestone("tok", repo, details)).isEqualTo(ForgeResult.Success(Unit))

        assertThat(made.total).isEqualTo(0)
        assertThat(closed.state).isEqualTo(MilestoneState.CLOSED)
        assertThat(closed.openIssues to closed.closedIssues).isEqualTo(3 to 1)
        assertThat(calls).containsExactly("POST /milestones", "PUT /milestones/12", "PUT /milestones/12", "PUT /milestones/12", "DELETE /milestones/12").inOrder()
        assertThat(bodies.take(4)).containsExactly(
            """{"title":"16.0","description":"Big one","due_date":"2026-12-20"}""",
            """{"title":"16.0","description":"","due_date":null}""",
            """{"state_event":"close"}""",
            """{"state_event":"activate"}""",
        ).inOrder()
    }

    @Test
    fun a_milestone_s_issues_are_filtered_by_its_title() = runTest {
        GitLabRepoApi(gitlabHttpClient(engine { json("[]") })).issues(null, repo, IssueQuery(milestone = "16.0"))

        assertThat(requests.single().url.parameters["milestone"]).isEqualTo("16.0")
    }
}
