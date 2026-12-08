package fr.arthurbrugiere.forgeline.forge.github

import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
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

class GitHubPlanningTest {
    private val requests = java.util.concurrent.CopyOnWriteArrayList<HttpRequestData>()
    private val repo = RepoId("paperclipai", "paperclip")
    private val bodies get() = requests.map { (it.body as? TextContent)?.text }
    private val calls get() = requests.map { "${it.method.value} ${it.url.encodedPath}" }

    private fun MockRequestHandleScope.json(body: String, status: HttpStatusCode = HttpStatusCode.OK) =
        respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))

    private fun MockRequestHandleScope.nothing() = respond("", HttpStatusCode.NoContent)

    private fun handler(handle: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData) = MockEngine { requests += it; handle(it) }

    private fun issues(handle: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData) = GitHubIssueApi(gitHubHttpClient(handler(handle)))

    private fun <T> ForgeResult<T>.value(): T = (this as ForgeResult.Success).value

    private val milestone = """{"number":4,"title":"v1.0","description":"First cut","due_on":"2026-12-31T08:00:00Z","state":"open","open_issues":3,"closed_issues":7}"""

    @Test
    fun labels_are_listed_with_their_descriptions_and_keyed_by_name() = runTest {
        val labels = issues { json("""[{"id":1,"name":"bug","color":"d73a4a","description":"Something is wrong"},{"id":2,"name":"wontfix","color":"ffffff","description":""}]""") }
            .repoLabels("tok", repo).value()

        assertThat(labels).containsExactly(RepoLabel("bug", "bug", "d73a4a", "Something is wrong"), RepoLabel("wontfix", "wontfix", "ffffff", null)).inOrder()
        assertThat(requests.single().url.parameters["per_page"]).isEqualTo("100")
    }

    @Test
    fun a_label_is_made_renamed_recoloured_described_and_deleted() = runTest {
        val api = issues { request ->
            if (request.method.value == "DELETE") nothing() else json("""{"name":"needs repro","color":"0e8a16","description":"Steps wanted"}""")
        }

        val made = api.createLabel("tok", repo, LabelDraft(" needs repro ", "#0E8A16", " Steps wanted ")).value()
        val changed = api.updateLabel("tok", repo, RepoLabel("bug", "bug", "d73a4a"), LabelDraft("needs repro", "0e8a16", "Steps wanted")).value()
        val deleted = api.deleteLabel("tok", repo, RepoLabel("good first issue", "good first issue", "7057ff"))

        assertThat(made).isEqualTo(RepoLabel("needs repro", "needs repro", "0e8a16", "Steps wanted"))
        assertThat(changed).isEqualTo(made)
        assertThat(deleted).isEqualTo(ForgeResult.Success(Unit))
        assertThat(calls).containsExactly(
            "POST /repos/paperclipai/paperclip/labels",
            "PATCH /repos/paperclipai/paperclip/labels/bug",
            "DELETE /repos/paperclipai/paperclip/labels/good%20first%20issue",
        ).inOrder()
        assertThat(bodies.take(2)).containsExactly(
            """{"name":"needs repro","color":"0e8a16","description":"Steps wanted"}""",
            """{"new_name":"needs repro","color":"0e8a16","description":"Steps wanted"}""",
        ).inOrder()
    }

    @Test
    fun milestones_are_listed_by_state_with_their_progress() = runTest {
        val api = issues { json("[$milestone]") }

        val open = api.milestoneDetails(null, repo, MilestoneState.OPEN).value()
        api.milestoneDetails("tok", repo, MilestoneState.CLOSED)

        assertThat(open).containsExactly(MilestoneDetails(4, "v1.0", "First cut", LocalDate.of(2026, 12, 31), MilestoneState.OPEN, 3, 7))
        assertThat(open.single().progress).isWithin(0.001f).of(0.7f)
        assertThat(requests.map { it.url.parameters["state"] }).containsExactly("open", "closed").inOrder()
        assertThat(requests.map { it.url.parameters["direction"] }).containsExactly("asc", "desc").inOrder()
        assertThat(requests.first().headers[HttpHeaders.Authorization]).isNull()
        assertThat(requests.last().headers[HttpHeaders.Authorization]).isEqualTo("Bearer tok")
    }

    @Test
    fun a_milestone_is_made_edited_closed_reopened_and_deleted() = runTest {
        val api = issues { request -> if (request.method.value == "DELETE") nothing() else json(milestone) }
        val details = MilestoneDetails(4, "v1.0")

        api.createMilestone("tok", repo, MilestoneDraft(" v1.0 ", "First cut", LocalDate.of(2026, 12, 31))).value()
        api.updateMilestone("tok", repo, details, MilestoneDraft("v1.0", "", null)).value()
        api.setMilestoneState("tok", repo, details, MilestoneState.CLOSED).value()
        api.setMilestoneState("tok", repo, details, MilestoneState.OPEN).value()
        assertThat(api.deleteMilestone("tok", repo, details)).isEqualTo(ForgeResult.Success(Unit))

        assertThat(calls).containsExactly(
            "POST /repos/paperclipai/paperclip/milestones",
            "PATCH /repos/paperclipai/paperclip/milestones/4",
            "PATCH /repos/paperclipai/paperclip/milestones/4",
            "PATCH /repos/paperclipai/paperclip/milestones/4",
            "DELETE /repos/paperclipai/paperclip/milestones/4",
        ).inOrder()
        assertThat(bodies.take(4)).containsExactly(
            """{"title":"v1.0","description":"First cut","due_on":"2026-12-31T12:00:00Z"}""",
            """{"title":"v1.0","description":"","due_on":null}""",
            """{"state":"closed"}""",
            """{"state":"open"}""",
        ).inOrder()
    }

    @Test
    fun a_milestone_s_issues_are_searched_for_by_its_title() = runTest {
        GitHubRepoApi(gitHubHttpClient(handler { json("""{"total_count":0,"items":[]}""") }))
            .issues(null, repo, IssueQuery(open = false, milestone = "v1.0 \"beta\""))

        assertThat(requests.single().url.parameters["q"]).isEqualTo("repo:paperclipai/paperclip is:issue is:closed milestone:\"v1.0 beta\"")
    }
}
