package fr.arthurbrugiere.forgeline.forge.github

import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.ConversationFilter
import fr.arthurbrugiere.forgeline.core.model.ConversationSort
import fr.arthurbrugiere.forgeline.core.model.DiscussionCategory
import fr.arthurbrugiere.forgeline.core.model.DiscussionCommentPage
import fr.arthurbrugiere.forgeline.core.model.DiscussionReactions
import fr.arthurbrugiere.forgeline.core.model.DiscussionUpvotes
import fr.arthurbrugiere.forgeline.core.model.FileEdit
import fr.arthurbrugiere.forgeline.core.model.FundingLink
import fr.arthurbrugiere.forgeline.core.model.FundingPlatform
import fr.arthurbrugiere.forgeline.core.model.IssueQuery
import fr.arthurbrugiere.forgeline.core.model.IssueState
import fr.arthurbrugiere.forgeline.core.model.Reaction
import fr.arthurbrugiere.forgeline.core.model.ReleaseDraft
import fr.arthurbrugiere.forgeline.core.model.RepoAccess
import fr.arthurbrugiere.forgeline.core.model.RepoFileType
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.RepoRights
import fr.arthurbrugiere.forgeline.core.model.RunConclusion
import fr.arthurbrugiere.forgeline.core.model.RunStatus
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.Instant
import java.util.Base64

class GitHubRepoApiTest {
    private val requests = java.util.concurrent.CopyOnWriteArrayList<HttpRequestData>()
    private val paperclip = RepoId("paperclipai", "paperclip")

    private fun fixture(name: String) = requireNotNull(javaClass.getResource("/github/repo/$name")) { name }.readText()

    private fun MockRequestHandleScope.json(body: String, status: HttpStatusCode = HttpStatusCode.OK) =
        respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))

    private fun api(handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData) =
        GitHubRepoApi(gitHubHttpClient(MockEngine { requests += it; handler(it) }))

    private fun <T> ForgeResult<T>.value(): T = (this as ForgeResult.Success).value

    @Test
    fun a_repository_with_its_issues_switched_off_says_so() = runTest {
        val repo = api { json(fixture("repo.json").replace("\"has_issues\":true", "\"has_issues\":false")) }.repo(null, paperclip).value()

        assertThat(repo.hasIssues).isFalse()
    }

    @Test
    fun forks_are_listed_most_starred_first_a_page_at_a_time() = runTest {
        val api = api {
            respond(
                """[{"full_name":"ana/paperclip","owner":{"avatar_url":"https://a/ana","type":"User"},"stargazers_count":12,"forks_count":1,"fork":true}]""",
                HttpStatusCode.OK,
                headersOf(HttpHeaders.ContentType to listOf("application/json"), HttpHeaders.Link to listOf("<https://api.github.com/repositories/1/forks?page=3>; rel=\"next\"")),
            )
        }

        val page = api.forks(null, paperclip, 2).value()

        assertThat(page.repos.map { it.id to it.stars }).containsExactly(RepoId("ana", "paperclip") to 12)
        assertThat(page.repos.single().isFork).isTrue()
        assertThat(page.nextPage).isEqualTo(3)
        assertThat(requests.single().url.encodedPath).isEqualTo("/repos/paperclipai/paperclip/forks")
        assertThat(requests.single().url.parameters["sort"]).isEqualTo("stargazers")
        assertThat(requests.single().url.parameters["page"]).isEqualTo("2")
    }

    @Test
    fun releases_past_the_first_page_come_a_page_at_a_time_without_a_latest_mark() = runTest {
        val api = api {
            respond(
                fixture("releases.json"),
                HttpStatusCode.OK,
                headersOf(HttpHeaders.ContentType to listOf("application/json"), HttpHeaders.Link to listOf("<https://api.github.com/repositories/1/releases?page=3>; rel=\"next\"")),
            )
        }

        val page = api.releasePage(null, paperclip, 2).value()

        assertThat(page.releases).isNotEmpty()
        assertThat(page.releases.none { it.isLatest }).isTrue()
        assertThat(page.nextPage).isEqualTo(3)
        assertThat(requests.single().url.parameters["page"]).isEqualTo("2")
        assertThat(requests.single().url.parameters["per_page"]).isEqualTo("30")
    }

    @Test
    fun the_last_page_of_releases_has_no_next_one() = runTest {
        val page = api { json(fixture("releases.json")) }.releasePage(null, paperclip, 1).value()

        assertThat(page.nextPage).isNull()
        assertThat(page.releases.count { it.isLatest }).isEqualTo(1)
    }

    @Test
    fun parses_repository_details() = runTest {
        val repo = api { json(fixture("repo.json")) }.repo(null, paperclip).value()

        assertThat(repo.id).isEqualTo(paperclip)
        assertThat(repo.defaultBranch).isEqualTo("master")
        assertThat(repo.license).isEqualTo("MIT")
        assertThat(repo.language).isEqualTo("TypeScript")
        assertThat(repo.stars).isGreaterThan(80_000)
        assertThat(repo.ownerAvatarUrl).startsWith("https://avatars.githubusercontent.com/")
        assertThat(repo.isArchived).isFalse()
        assertThat(repo.hasIssues).isTrue()
        assertThat(requests.single().url.toString()).isEqualTo("https://api.github.com/repos/paperclipai/paperclip")
    }

    @Test
    fun a_fork_names_the_repository_it_was_forked_from() = runTest {
        val forked = fixture("repo.json")
            .replace("\"fork\":false", "\"fork\":true")
            .replaceFirst("{", """{"parent":{"name":"upstream","owner":{"login":"someone"}},""")

        val repo = api { json(forked) }.repo(null, paperclip).value()

        assertThat(repo.isFork).isTrue()
        assertThat(repo.parent).isEqualTo(RepoId("someone", "upstream"))
    }

    @Test
    fun a_mirror_names_where_it_copies_from_and_another_repository_names_nothing() = runTest {
        val mirrored = fixture("repo.json").replace("\"mirror_url\":null", "\"mirror_url\":\"https://git.example.org/paperclip.git\"")

        val mirror = api { json(mirrored) }.repo(null, paperclip).value()
        val plain = api { json(fixture("repo.json")) }.repo(null, paperclip).value()

        assertThat(mirror.mirrorOf).isEqualTo("https://git.example.org/paperclip.git")
        assertThat(plain.mirrorOf).isNull()
        assertThat(plain.parent).isNull()
    }

    @Test
    fun what_the_account_may_do_comes_with_the_repository() = runTest {
        val permitted = fixture("repo.json").replaceFirst("{", """{"permissions":{"admin":false,"maintain":false,"push":true,"triage":true,"pull":true},""")
        val api = api { if (it.url.encodedPath.endsWith("/pulls")) json("[]") else json(permitted) }

        val (repo, rights) = api.repoAndRights("tok", paperclip).value()

        assertThat(repo.id).isEqualTo(paperclip)
        assertThat(rights).isEqualTo(RepoRights(RepoAccess.WRITE))
        assertThat(requests.map { it.url.encodedPath }.filter { it == "/repos/paperclipai/paperclip" }).hasSize(1)
    }

    @Test
    fun signed_out_no_rights_are_read() = runTest {
        assertThat(api { json(fixture("repo.json")) }.repoAndRights(null, paperclip).value().second).isNull()
    }

    @Test
    fun a_renamed_repo_reports_its_canonical_name() = runTest {
        val moved = fixture("repo.json")
            .replace("\"full_name\":\"paperclipai/paperclip\"", "\"full_name\":\"newowner/paperclip\"")
            .replaceFirst("\"login\":\"paperclipai\"", "\"login\":\"newowner\"")

        val repo = api { json(moved) }.repo(null, paperclip).value()

        assertThat(repo.id).isEqualTo(RepoId("newowner", "paperclip"))
    }

    @Test
    fun open_pull_requests_are_counted_from_their_list_and_taken_off_the_issues() = runTest {
        val api = api { request ->
            if (request.url.encodedPath.endsWith("/pulls")) {
                respond(
                    "[{}]", HttpStatusCode.OK,
                    headersOf(
                        HttpHeaders.ContentType to listOf("application/json"),
                        HttpHeaders.Link to listOf("<https://api.github.com/repositories/1/pulls?state=open&per_page=1&page=2>; rel=\"next\", <https://api.github.com/repositories/1/pulls?state=open&per_page=1&page=2101>; rel=\"last\""),
                    ),
                )
            } else {
                json(fixture("repo.json"))
            }
        }

        val repo = api.repo("ghp_token", paperclip).value()

        assertThat(repo.openPulls).isEqualTo(2101)
        assertThat(repo.openIssues).isEqualTo(5735 - 2101)
        val pulls = requests.single { it.url.encodedPath.endsWith("/pulls") }
        assertThat(pulls.url.parameters["state"]).isEqualTo("open")
        assertThat(pulls.url.parameters["per_page"]).isEqualTo("1")
    }

    @Test
    fun a_single_page_of_pull_requests_is_counted_by_what_it_holds() = runTest {
        val none = api { request -> if (request.url.encodedPath.endsWith("/pulls")) json("[]") else json(fixture("repo.json")) }.repo("t", paperclip).value()
        val one = api { request -> if (request.url.encodedPath.endsWith("/pulls")) json("[{}]") else json(fixture("repo.json")) }.repo("t", paperclip).value()

        assertThat(none.openPulls to none.openIssues).isEqualTo(0 to 5735)
        assertThat(one.openPulls to one.openIssues).isEqualTo(1 to 5734)
    }

    @Test
    fun a_repository_opens_without_counts_when_its_pull_requests_cannot_be_listed() = runTest {
        val api = api { request -> if (request.url.encodedPath.endsWith("/pulls")) json("{}", HttpStatusCode.InternalServerError) else json(fixture("repo.json")) }

        val repo = api.repo("ghp_token", paperclip).value()

        assertThat(repo.id).isEqualTo(paperclip)
        assertThat(repo.openPulls).isNull()
        assertThat(repo.openIssues).isNull()
    }

    @Test
    fun signed_out_the_count_is_not_asked_for() = runTest {
        val repo = api { json(fixture("repo.json")) }.repo(null, paperclip).value()

        assertThat(requests.map { it.url.encodedPath }).containsExactly("/repos/paperclipai/paperclip")
        assertThat(repo.openPulls).isNull()
        assertThat(repo.openIssues).isNull()
    }

    @Test
    fun anonymous_calls_send_no_credentials_and_signed_in_calls_do() = runTest {
        val api = api { json(fixture("repo.json")) }

        api.repo(null, paperclip)
        api.repo("ghp_token", paperclip)

        assertThat(requests[0].headers[HttpHeaders.Authorization]).isNull()
        assertThat(requests[1].headers[HttpHeaders.Authorization]).isEqualTo("Bearer ghp_token")
        assertThat(requests.all { it.headers["X-GitHub-Api-Version"] == "2022-11-28" }).isTrue()
    }

    @Test
    fun a_missing_repository_is_an_http_404() = runTest {
        val result = api { json("""{"message":"Not Found"}""", HttpStatusCode.NotFound) }.repo(null, paperclip)

        assertThat(result).isEqualTo(ForgeResult.Failure(ForgeError.Http(404, "Not Found")))
    }

    @Test
    fun decodes_the_readme_and_keeps_its_path() = runTest {
        val readme = api { json(fixture("readme.json")) }.readme(null, paperclip).value()!!

        assertThat(readme.path).isEqualTo("README.md")
        assertThat(readme.markdown).startsWith("<p align=\"center\">")
        assertThat(readme.markdown).contains("# Paperclip is the app people use to manage AI agents for work.")
    }

    @Test
    fun a_readme_can_be_read_at_another_ref() = runTest {
        api { json(fixture("readme.json")) }.readme(null, paperclip, ref = "v2026.916.1")

        assertThat(requests.single().url.toString()).isEqualTo("https://api.github.com/repos/paperclipai/paperclip/readme?ref=v2026.916.1")
    }

    @Test
    fun lists_every_branch_and_tag_in_one_request_each() = runTest {
        val refs = api {
            json(fixture(if (it.url.encodedPath.endsWith("/heads")) "matching_refs_heads.json" else "matching_refs_tags.json"))
        }.refs(null, paperclip).value()

        assertThat(refs.branches).containsExactly(
            "LOOA-700-recovery-tightloop",
            "LOOA-956-paperclip-feature-skill-usage-analytics-in-the-skill-browser-and-studio",
            "master",
            "PAP-10015-per-use-join-leave-projects-and-agents",
            "PAP-10026-team-s-based-paperclip-not-always-a-fixed-ceo",
        ).inOrder()
        assertThat(refs.tags).containsExactly(
            "v2026.916.1", "v2026.916.0", "v2026.831.1",
            "@paperclipai/adapter-claude-local@0.2.4", "@paperclipai/adapter-claude-local@0.2.3", "@paperclipai/adapter-claude-local@0.2.2",
        ).inOrder()
        assertThat(requests.map { it.url.encodedPath }).containsExactly(
            "/repos/paperclipai/paperclip/git/matching-refs/heads",
            "/repos/paperclipai/paperclip/git/matching-refs/tags",
        )
    }

    @Test
    fun tags_compare_their_numbers_as_numbers() = runTest {
        val tags = """[{"ref":"refs/tags/v1.9.0"},{"ref":"refs/tags/v1.10.0"},{"ref":"refs/tags/v1.2.0"}]"""

        val refs = api { json(if (it.url.encodedPath.endsWith("/heads")) "[]" else tags) }.refs(null, paperclip).value()

        assertThat(refs.tags).containsExactly("v1.10.0", "v1.9.0", "v1.2.0").inOrder()
    }

    @Test
    fun an_empty_repository_has_no_refs() = runTest {
        val result = api { json("""{"message":"Git Repository is empty."}""", HttpStatusCode.Conflict) }.refs(null, paperclip)

        assertThat(result.value().branches).isEmpty()
        assertThat(result.value().tags).isEmpty()
    }

    @Test
    fun a_repo_without_readme_has_none() = runTest {
        val result = api { json("""{"message":"Not Found"}""", HttpStatusCode.NotFound) }.readme(null, paperclip)

        assertThat(result).isEqualTo(ForgeResult.Success(null))
    }

    @Test
    fun lists_a_directory_with_folders_first() = runTest {
        val entries = api { json(fixture("contents_root.json")) }.contents(null, paperclip, "", "master").value()

        assertThat(entries).hasSize(47)
        val firstFile = entries.indexOfFirst { it.type == RepoFileType.FILE }
        assertThat(entries.take(firstFile).all { it.type == RepoFileType.DIR }).isTrue()
        assertThat(entries.drop(firstFile).none { it.type == RepoFileType.DIR }).isTrue()
        assertThat(entries.first().name).isEqualTo(".agents")
        assertThat(requests.single().url.toString()).isEqualTo("https://api.github.com/repos/paperclipai/paperclip/contents?ref=master")
    }

    @Test
    fun paths_are_encoded_segment_by_segment() = runTest {
        api { json("[]") }.contents(null, paperclip, "docs/my guide", "feature/x")

        assertThat(requests.single().url.toString())
            .isEqualTo("https://api.github.com/repos/paperclipai/paperclip/contents/docs/my%20guide?ref=feature%2Fx")
    }

    @Test
    fun reads_a_text_file() = runTest {
        val text = api { json(fixture("file_package_json.json")) }.fileText(null, paperclip, "package.json", "master").value()

        assertThat(text).startsWith("{")
        assertThat(text).contains("\"name\"")
    }

    @Test
    fun files_too_large_for_the_contents_api_are_reported() = runTest {
        val tooLarge = """{"type":"file","encoding":"none","content":"","size":5000000,"path":"big.bin","name":"big.bin"}"""

        val result = api { json(tooLarge) }.fileText(null, paperclip, "big.bin", "master")

        assertThat(result).isEqualTo(ForgeResult.Failure(ForgeError.Http(413, "File too large to preview")))
    }

    @Test
    fun open_issues_come_from_search_so_pull_requests_never_crowd_them_out() = runTest {
        val issues = api { json(fixture("search_issues.json")) }.issues(null, paperclip).value()

        assertThat(issues).hasSize(5)
        assertThat(issues.first().number).isEqualTo(14127)
        assertThat(issues.all { !it.isPullRequest && it.state == IssueState.OPEN }).isTrue()
        assertThat(issues.first().comments).isNotNull()
        val url = requests.single().url
        assertThat(url.encodedPath).isEqualTo("/search/issues")
        assertThat(url.parameters["q"]).isEqualTo("repo:paperclipai/paperclip is:issue is:open")
        assertThat(url.parameters["sort"]).isEqualTo("created")
    }

    @Test
    fun lists_open_pull_requests() = runTest {
        val pulls = api { json(fixture("pulls.json")) }.pullRequests(null, paperclip).value()

        assertThat(pulls.map { it.number }).containsExactly(14129, 14128, 14126, 14125).inOrder()
        assertThat(pulls.all { it.isPullRequest }).isTrue()
        assertThat(pulls.first().author?.login).isEqualTo("basil-k-aji-dev")
        assertThat(pulls.first().comments).isNull()
    }

    @Test
    fun lists_releases_newest_first() = runTest {
        val releases = api { json(fixture("releases.json")) }.releases(null, paperclip).value()

        assertThat(releases.map { it.tag }).containsExactly("v2026.916.1", "v2026.916.0", "v2026.831.1").inOrder()
        assertThat(releases.first().publishedAt).isEqualTo(Instant.parse("2026-09-21T21:22:44Z"))
        assertThat(releases.first().body).isNotEmpty()
    }

    @Test
    fun lists_workflow_runs_with_status_and_conclusion() = runTest {
        val runs = api { json(fixture("runs.json")) }.workflowRuns(null, paperclip).value()

        assertThat(runs.map { it.status to it.conclusion }).containsExactly(
            RunStatus.QUEUED to null,
            RunStatus.COMPLETED to RunConclusion.SKIPPED,
            RunStatus.COMPLETED to RunConclusion.FAILURE,
            RunStatus.COMPLETED to RunConclusion.SKIPPED,
        ).inOrder()
        assertThat(runs.first().event).isEqualTo("pull_request")
        assertThat(runs.first().runNumber).isEqualTo(39953)
    }

    @Test
    fun readme_urls_point_at_raw_files_and_blob_pages() {
        val api = api { error("no request") }

        assertThat(api.rawBaseUrl(paperclip, "master")).isEqualTo("https://raw.githubusercontent.com/paperclipai/paperclip/master/")
        assertThat(api.blobBaseUrl(paperclip, "master")).isEqualTo("https://github.com/paperclipai/paperclip/blob/master/")
    }

    @Test
    fun an_answer_missing_what_the_api_promises_is_a_failure_not_a_crash() = runTest {
        val result = api { json("""{"name":"paperclip"}""") }.repo(null, paperclip)

        assertThat(result).isEqualTo(ForgeResult.Failure(ForgeError.Unreadable))
    }

    @Test
    fun a_web_page_where_data_was_expected_is_a_failure_not_a_crash() = runTest {
        val result = api { respond("<html>Maintenance</html>", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "text/html")) }.repo(null, paperclip)

        assertThat(result).isEqualTo(ForgeResult.Failure(ForgeError.Unreadable))
    }

    @Test
    fun a_date_that_is_not_one_is_a_failure_not_a_crash() = runTest {
        val body = """{"name":"paperclip","owner":{"login":"paperclipai"},"default_branch":"master","pushed_at":"yesterday"}"""

        assertThat(api { json(body) }.repo(null, paperclip)).isEqualTo(ForgeResult.Failure(ForgeError.Unreadable))
    }

    private val q get() = requests.last().url.parameters["q"]

    @Test
    fun closed_issues_are_asked_for_newest_first() = runTest {
        api { json(fixture("search_issues.json")) }.issues(null, paperclip, IssueQuery(open = false))

        assertThat(q).isEqualTo("repo:paperclipai/paperclip is:issue is:closed")
        assertThat(requests.last().url.parameters["sort"]).isEqualTo("created")
        assertThat(requests.last().url.parameters["order"]).isEqualTo("desc")
    }

    @Test
    fun words_are_looked_for_among_the_repository_s_issues_best_match_first() = runTest {
        api { json(fixture("search_issues.json")) }.issues(null, paperclip, IssueQuery(text = "  heartbeat recovery "))

        assertThat(q).isEqualTo("repo:paperclipai/paperclip is:issue is:open heartbeat recovery")
        assertThat(requests.last().url.parameters["sort"]).isNull()
        assertThat(requests.last().url.parameters["per_page"]).isEqualTo("30")
    }

    @Test
    fun issues_and_pull_requests_are_filtered_by_label_author_and_assignee_through_search() = runTest {
        val api = api { json(fixture("search_issues.json")) }
        assertThat(api.conversationFilters).containsExactlyElementsIn(ConversationFilter.entries)

        api.issues(null, paperclip, IssueQuery(label = "good first issue", author = "octocat", assignee = "hubot"))
        assertThat(q).isEqualTo("repo:paperclipai/paperclip is:issue is:open label:\"good first issue\" author:octocat assignee:hubot")

        api.pullRequests(null, paperclip, IssueQuery(open = false, label = "bug"))
        assertThat(requests.last().url.encodedPath).isEqualTo("/search/issues")
        assertThat(q).isEqualTo("repo:paperclipai/paperclip is:pr is:closed label:bug")
    }

    @Test
    fun issues_and_pull_requests_are_sorted_through_search() = runTest {
        val api = api { json(fixture("search_issues.json")) }
        assertThat(api.conversationSorts).containsExactlyElementsIn(ConversationSort.entries).inOrder()

        api.issues(null, paperclip, IssueQuery(sort = ConversationSort.OLDEST))
        assertThat(requests.last().url.parameters["sort"] to requests.last().url.parameters["order"]).isEqualTo("created" to "asc")

        api.pullRequests(null, paperclip, IssueQuery(sort = ConversationSort.MOST_COMMENTED))
        assertThat(requests.last().url.encodedPath).isEqualTo("/search/issues")
        assertThat(requests.last().url.parameters["sort"] to requests.last().url.parameters["order"]).isEqualTo("comments" to "desc")

        api.issues(null, paperclip, IssueQuery(text = "crash", sort = ConversationSort.RECENTLY_UPDATED))
        assertThat(requests.last().url.parameters["sort"]).isEqualTo("updated")
    }

    @Test
    fun closed_pull_requests_say_which_were_merged() = runTest {
        val merged = fixture("pulls.json").replaceFirst("\"merged_at\":null", "\"merged_at\":\"2026-09-26T10:00:00Z\"").replace("\"state\":\"open\"", "\"state\":\"closed\"")
        val pulls = api { json(merged) }.pullRequests(null, paperclip, IssueQuery(open = false)).value()

        assertThat(pulls.first().state).isEqualTo(IssueState.MERGED)
        assertThat(pulls.drop(1).map { it.state }.distinct()).containsExactly(IssueState.CLOSED)
        assertThat(requests.single().url.encodedPath).isEqualTo("/repos/paperclipai/paperclip/pulls")
        assertThat(requests.single().url.parameters["state"]).isEqualTo("closed")
    }

    @Test
    fun words_among_pull_requests_go_through_search_which_says_merged_differently() = runTest {
        val found = """{"items":[
            {"number":5143,"title":"Fix pager","state":"closed","user":{"login":"octocat"},"comments":3,"created_at":"2022-02-10T16:09:17Z","labels":[],
             "pull_request":{"merged_at":"2022-02-14T16:09:17Z"}},
            {"number":14155,"title":"Pager again","state":"closed","user":{"login":"hubot"},"comments":0,"created_at":"2026-09-10T16:09:17Z","labels":[],
             "pull_request":{"merged_at":null}}]}"""

        val pulls = api { json(found) }.pullRequests(null, paperclip, IssueQuery(open = false, text = "pager")).value()

        assertThat(pulls.map { it.state }).containsExactly(IssueState.MERGED, IssueState.CLOSED).inOrder()
        assertThat(pulls.all { it.isPullRequest }).isTrue()
        assertThat(requests.single().url.encodedPath).isEqualTo("/search/issues")
        assertThat(q).isEqualTo("repo:paperclipai/paperclip is:pr is:closed pager")
    }

    @Test
    fun pinned_issues_come_from_graphql() = runTest {
        val pinned = api { json(fixture("pinned.json")) }.pinnedIssues("tok", RepoId("cli", "cli")).value()

        val issue = pinned.single()
        assertThat(issue.number).isEqualTo(13118)
        assertThat(issue.title).startsWith("Upcoming PGP signing key rotation")
        assertThat(issue.state).isEqualTo(IssueState.OPEN)
        assertThat(issue.author?.login).isEqualTo("babakks")
        assertThat(issue.comments).isEqualTo(43)
        assertThat(issue.labels.map { it.name }).containsExactly("enhancement", "packaging").inOrder()
        assertThat(issue.isPullRequest).isFalse()
        val request = requests.single()
        assertThat(request.url.toString()).isEqualTo("https://api.github.com/graphql")
        assertThat(request.headers[HttpHeaders.Authorization]).isEqualTo("Bearer tok")
        assertThat((request.body as io.ktor.http.content.TextContent).text).contains(""""variables":{"owner":"cli","name":"cli"}""")
    }

    @Test
    fun a_repository_that_pins_nothing_answers_none() = runTest {
        assertThat(api { json("""{"data":{"repository":{"pinnedIssues":{"nodes":[]}}}}""") }.pinnedIssues("tok", paperclip).value()).isEmpty()
        assertThat(api { json("""{"data":{"repository":null},"errors":[{"type":"NOT_FOUND","message":"no"}]}""") }.pinnedIssues("tok", paperclip).value()).isEmpty()
    }

    @Test
    fun funding_links_come_from_graphql_with_the_owner_s_defaults() = runTest {
        val answer = """{"data":{"repository":{"fundingLinks":[{"platform":"GITHUB","url":"https://github.com/sponsors/octocat"},""" +
            """{"platform":"LIBERAPAY","url":"https://liberapay.com/octo"},{"platform":"CUSTOM","url":"https://example.org/give"},""" +
            """{"platform":"SOMETHING_NEW","url":"https://new.example.org/octo"},{"platform":"CUSTOM","url":"javascript:alert(1)"}]}}}"""

        val links = api { json(answer) }.fundingLinks("tok", paperclip).value()

        assertThat(links).containsExactly(
            FundingLink(FundingPlatform.GITHUB, "https://github.com/sponsors/octocat"),
            FundingLink(FundingPlatform.LIBERAPAY, "https://liberapay.com/octo"),
            FundingLink(FundingPlatform.CUSTOM, "https://example.org/give"),
            FundingLink(FundingPlatform.CUSTOM, "https://new.example.org/octo"),
        ).inOrder()
        assertThat((requests.single().body as io.ktor.http.content.TextContent).text).contains("fundingLinks")
    }

    @Test
    fun signed_out_funding_is_left_to_the_files() = runTest {
        assertThat(api { error("no request expected") }.fundingLinks(null, paperclip)).isEqualTo(ForgeResult.Failure(ForgeError.Unauthorized))
        assertThat(requests).isEmpty()
    }

    @Test
    fun signed_out_pinned_issues_are_not_asked_for() = runTest {
        assertThat(api { error("no request expected") }.pinnedIssues(null, paperclip).value()).isEmpty()
        assertThat(requests).isEmpty()
    }

    @Test
    fun a_release_lists_its_files_its_source_and_its_page() = runTest {
        val release = api { json(fixture("releases.json")) }.releases(null, paperclip).value().first()

        val asset = release.assets.first()
        assertThat(asset.name).isEqualTo("feature-catalog.json")
        assertThat(asset.sizeBytes).isEqualTo(2329)
        assertThat(asset.downloads).isEqualTo(144)
        assertThat(asset.url).isEqualTo("https://github.com/paperclipai/paperclip/releases/download/v2026.916.1/feature-catalog.json")
        assertThat(release.zipUrl).isEqualTo("https://github.com/paperclipai/paperclip/archive/refs/tags/v2026.916.1.zip")
        assertThat(release.tarUrl).isEqualTo("https://github.com/paperclipai/paperclip/archive/refs/tags/v2026.916.1.tar.gz")
        assertThat(release.webUrl).isEqualTo("https://github.com/paperclipai/paperclip/releases/tag/v2026.916.1")
    }

    @Test
    fun the_newest_release_that_isn_t_a_pre_release_is_the_latest() = runTest {
        val releases = api { json(fixture("releases.json")) }.releases(null, paperclip).value()
        assertThat(releases.map { it.isLatest }).containsExactly(true, false, false).inOrder()

        val candidateFirst = fixture("releases.json").replaceFirst("\"prerelease\":false", "\"prerelease\":true")
        assertThat(api { json(candidateFirst) }.releases(null, paperclip).value().map { it.isLatest }).containsExactly(false, true, false).inOrder()
    }

    @Test
    fun one_release_is_asked_for_by_its_tag_even_one_with_slashes() = runTest {
        val one = kotlinx.serialization.json.Json.parseToJsonElement(fixture("releases.json")).let { (it as kotlinx.serialization.json.JsonArray).first().toString() }
        val api = api { json(one) }

        val release = api.release(null, paperclip, "v2026.916.1").value()
        api.release(null, paperclip, "desktop/v1.2")

        assertThat(release.tag).isEqualTo("v2026.916.1")
        assertThat(release.assets).isNotEmpty()
        assertThat(release.isLatest).isFalse()
        assertThat(requests.map { it.url.encodedPath }).containsExactly(
            "/repos/paperclipai/paperclip/releases/tags/v2026.916.1", "/repos/paperclipai/paperclip/releases/tags/desktop/v1.2",
        ).inOrder()
    }

    @Test
    fun a_tag_without_a_release_is_not_found() = runTest {
        val result = api { json("""{"message":"Not Found"}""", HttpStatusCode.NotFound) }.release(null, paperclip, "nope")

        assertThat(result).isEqualTo(ForgeResult.Failure(ForgeError.Http(404, "Not Found")))
    }

    @Test
    fun a_release_s_reactions_are_counted() = runTest {
        val reacted = """[{"tag_name":"v1","html_url":"https://github.com/paperclipai/paperclip/releases/tag/v1","assets":[],
            "reactions":{"total_count":7,"+1":4,"-1":0,"laugh":0,"hooray":2,"confused":0,"heart":0,"rocket":1,"eyes":0}}]"""

        val release = api { json(reacted) }.releases(null, paperclip).value().single()

        assertThat(release.reactions).containsExactly(Reaction.THUMBS_UP, 4, Reaction.HOORAY, 2, Reaction.ROCKET, 1)
    }

    @Test
    fun a_further_page_of_issues_and_of_pull_requests_is_asked_for_by_its_number() = runTest {
        api { json(fixture("search_issues.json")) }.issues(null, paperclip, IssueQuery(page = 3))
        assertThat(requests.last().url.parameters["page"]).isEqualTo("3")
        assertThat(requests.last().url.parameters["per_page"]).isEqualTo("30")

        api { json("[]") }.pullRequests(null, paperclip, IssueQuery(open = false, page = 2))
        assertThat(requests.last().url.encodedPath).isEqualTo("/repos/paperclipai/paperclip/pulls")
        assertThat(requests.last().url.parameters["page"]).isEqualTo("2")

        api { json(fixture("search_issues.json")) }.issues(null, paperclip)
        assertThat(requests.last().url.parameters["page"]).isEqualTo("1")
    }

    private val discussionList = """{"data":{"repository":{"discussions":{"pageInfo":{"hasNextPage":true,"endCursor":"Y3Vyc29y"},"nodes":[
        {"__typename":"Discussion","number":99839,"title":"Turbopack Error","createdAt":"2026-10-08T02:05:19Z","upvoteCount":1,"isAnswered":null,"category":{"name":"Turbopack Error Report"},"author":{"login":"Shaffan23","avatarUrl":"https://avatars.example/1"},"comments":{"totalCount":0}},
        {"__typename":"Discussion","number":99836,"title":"App Router PDF downloads","createdAt":"2026-10-07T22:12:26Z","upvoteCount":4,"isAnswered":false,"category":{"name":"Help"},"author":null,"comments":{"totalCount":12}}]}}}}"""

    private val oneDiscussion = """{"data":{"repository":{"discussion":{"__typename":"Discussion","number":7,"title":"How do I page?","body":"I can't find it.","createdAt":"2026-10-01T10:00:00Z","upvoteCount":3,"isAnswered":true,
        "category":{"name":"Q&A"},"author":{"login":"alice","avatarUrl":"https://avatars.example/2"},"id":"D_kwDOA","locked":false,"viewerCanReact":true,"viewerHasUpvoted":true,"viewerCanUpvote":true,"viewerCanUpdate":true,"viewerCanDelete":false,"viewerSubscription":"SUBSCRIBED","viewerCanSubscribe":true,
        "reactionGroups":[{"content":"THUMBS_UP","viewerHasReacted":true,"reactors":{"totalCount":4}},{"content":"HEART","viewerHasReacted":false,"reactors":{"totalCount":1}},{"content":"EYES","viewerHasReacted":false,"reactors":{"totalCount":0}}],"comments":{"totalCount":2,"pageInfo":{"hasNextPage":true,"endCursor":"Y29tbWVudHM"},"nodes":[
        {"__typename":"DiscussionComment","id":"c1","body":"Use the cursor.","createdAt":"2026-10-01T11:00:00Z","upvoteCount":5,"isAnswer":true,"viewerCanMarkAsAnswer":false,"viewerCanUnmarkAsAnswer":true,"viewerHasUpvoted":false,"viewerCanUpvote":true,"viewerCanUpdate":false,"viewerCanDelete":true,"author":{"login":"bob","avatarUrl":"https://avatars.example/2"},"viewerCanReact":true,
         "reactionGroups":[{"content":"ROCKET","viewerHasReacted":true,"reactors":{"totalCount":2}},{"content":"LAUGH","viewerHasReacted":false,"reactors":{"totalCount":0}}],
         "replies":{"totalCount":40,"pageInfo":{"hasNextPage":true,"endCursor":"cmVwbGllcw"},"nodes":[{"__typename":"DiscussionComment","id":"r1","body":"Thanks!","createdAt":"2026-10-01T12:00:00Z","upvoteCount":0,"isAnswer":false,"viewerCanMarkAsAnswer":false,"viewerCanUnmarkAsAnswer":false,"viewerHasUpvoted":false,"viewerCanUpvote":false,"viewerCanUpdate":true,"viewerCanDelete":true,"author":{"login":"alice","avatarUrl":"https://avatars.example/2"},"viewerCanReact":true}]}},
        {"__typename":"DiscussionComment","id":"c2","body":"Same question.","createdAt":"2026-10-02T11:00:00Z","upvoteCount":0,"isAnswer":false,"viewerCanMarkAsAnswer":true,"viewerCanUnmarkAsAnswer":false,"viewerHasUpvoted":false,"viewerCanUpvote":true,"viewerCanUpdate":false,"viewerCanDelete":false,"author":null,"viewerCanReact":false,"replies":{"totalCount":0,"pageInfo":{"hasNextPage":false,"endCursor":null},"nodes":[]}}]}}}}}"""

    private fun body() = (requests.last().body as io.ktor.http.content.TextContent).text

    @Test
    fun discussions_are_listed_with_what_asks_for_the_next_page() = runTest {
        val page = api { json(discussionList) }.discussions("tok", paperclip).value()

        assertThat(page.next).isEqualTo("Y3Vyc29y")
        assertThat(page.items.map { it.number }).containsExactly(99839, 99836).inOrder()
        val first = page.items[0]
        assertThat(first.category).isEqualTo("Turbopack Error Report")
        assertThat(first.author?.login).isEqualTo("Shaffan23")
        assertThat(first.isAnswered).isNull()
        assertThat(page.items[1].isAnswered).isFalse()
        assertThat(page.items[1].comments).isEqualTo(12)
        assertThat(page.items[1].author).isNull()
        assertThat(requests.single().url.encodedPath).isEqualTo("/graphql")
        assertThat(body()).contains("\"owner\":\"paperclipai\"")
        assertThat(body()).doesNotContain("\"after\"")
    }

    @Test
    fun the_next_page_of_discussions_is_asked_for_after_the_last_one_and_the_last_page_has_none() = runTest {
        val last = """{"data":{"repository":{"discussions":{"pageInfo":{"hasNextPage":false,"endCursor":"end"},"nodes":[]}}}}"""

        val page = api { json(last) }.discussions("tok", paperclip, after = "Y3Vyc29y").value()

        assertThat(body()).contains("\"after\":\"Y3Vyc29y\"")
        assertThat(page.next).isNull()
        assertThat(page.items).isEmpty()
    }

    @Test
    fun a_discussion_comes_with_its_comments_their_replies_and_its_answer() = runTest {
        val discussion = api { json(oneDiscussion) }.discussion("tok", paperclip, 7).value()

        assertThat(discussion.summary.title).isEqualTo("How do I page?")
        assertThat(discussion.summary.isAnswered).isTrue()
        assertThat(discussion.body).isEqualTo("I can't find it.")
        assertThat(discussion.comments.map { it.id }).containsExactly("c1", "c2").inOrder()
        assertThat(discussion.comments[0].isAnswer).isTrue()
        assertThat(discussion.comments[0].replies.single().body).isEqualTo("Thanks!")
        assertThat(discussion.comments[1].author).isNull()
        assertThat(discussion.comments[0].replyCount).isEqualTo(40)
        assertThat(discussion.isPartial).isTrue()
        assertThat(body()).contains("\"number\":7")
        assertThat(discussion.id).isEqualTo("D_kwDOA")
        assertThat(discussion.locked).isFalse()
        assertThat(discussion.comments.map { it.canMarkAnswer to it.canUnmarkAnswer }).containsExactly(false to true, true to false).inOrder()
        assertThat(discussion.comments[0].replies.single().canMarkAnswer).isFalse()
    }

    @Test
    fun a_comment_and_a_reply_are_added_to_the_discussion_by_its_id() = runTest {
        val discussion = api { json(oneDiscussion) }.discussion("tok", paperclip, 7).value()
        requests.clear()
        val writing = api { json("""{"data":{"addDiscussionComment":{"comment":{"id":"c3"}}}}""") }

        assertThat(writing.commentOnDiscussion("tok", discussion, "Thanks all.")).isEqualTo(ForgeResult.Success(Unit))
        assertThat(body()).contains("\"operationName\":\"AddDiscussionComment\"")
        assertThat(body()).contains("\"variables\":{\"discussion\":\"D_kwDOA\",\"body\":\"Thanks all.\"}")

        writing.commentOnDiscussion("tok", discussion, "Under yours.", replyTo = "c1")
        assertThat(body()).contains("\"replyTo\":\"c1\"")
        assertThat(requests.map { it.url.encodedPath }).containsExactly("/graphql", "/graphql")
    }

    @Test
    fun a_discussion_and_its_comments_say_what_reactions_they_were_given_and_which_are_the_reader_s() = runTest {
        val discussion = api { json(oneDiscussion) }.discussion("tok", paperclip, 7).value()

        assertThat(discussion.reactions).isEqualTo(DiscussionReactions(mapOf(Reaction.THUMBS_UP to 4, Reaction.HEART to 1), setOf(Reaction.THUMBS_UP), canReact = true))
        assertThat(discussion.comments[0].reactions).isEqualTo(DiscussionReactions(mapOf(Reaction.ROCKET to 2), setOf(Reaction.ROCKET), canReact = true))
        assertThat(discussion.comments[1].reactions).isEqualTo(DiscussionReactions())
    }

    @Test
    fun a_reaction_is_given_and_taken_back_and_answers_what_there_is_then() = runTest {
        val given = api {
            json("""{"data":{"addReaction":{"subject":{"__typename":"DiscussionComment","viewerCanReact":true,"reactionGroups":[{"content":"HEART","viewerHasReacted":true,"reactors":{"totalCount":3}},{"content":"EYES","viewerHasReacted":false,"reactors":{"totalCount":0}}]}}}}""")
        }

        assertThat(given.reactInDiscussion("tok", "c1", Reaction.HEART, give = true).value()).isEqualTo(DiscussionReactions(mapOf(Reaction.HEART to 3), setOf(Reaction.HEART), canReact = true))
        assertThat(body()).contains("\"operationName\":\"AddReaction\"")
        assertThat(body()).contains("\"variables\":{\"id\":\"c1\",\"content\":\"HEART\"}")

        val taken = api { json("""{"data":{"removeReaction":{"subject":{"__typename":"Discussion","viewerCanReact":true,"reactionGroups":[{"content":"HEART","viewerHasReacted":false,"reactors":{"totalCount":2}}]}}}}""") }
        assertThat(taken.reactInDiscussion("tok", "D_kwDOA", Reaction.HEART, give = false).value()).isEqualTo(DiscussionReactions(mapOf(Reaction.HEART to 2), canReact = true))
        assertThat(body()).contains("\"operationName\":\"RemoveReaction\"")
    }

    @Test
    fun a_discussion_and_its_comments_say_whether_the_reader_upvoted_them_and_may() = runTest {
        val discussion = api { json(oneDiscussion) }.discussion("tok", paperclip, 7).value()

        assertThat(discussion.upvoteTally).isEqualTo(DiscussionUpvotes(3, given = true, canGive = true))
        assertThat(discussion.comments[0].upvoteTally).isEqualTo(DiscussionUpvotes(5, given = false, canGive = true))
        assertThat(discussion.comments[0].replies.single().canUpvote).isFalse()
    }

    @Test
    fun an_upvote_is_given_and_taken_back_and_answers_the_count_then() = runTest {
        val given = api { json("""{"data":{"addUpvote":{"subject":{"__typename":"DiscussionComment","upvoteCount":6,"viewerHasUpvoted":true,"viewerCanUpvote":true}}}}""") }

        assertThat(given.upvoteInDiscussion("tok", "c1", give = true).value()).isEqualTo(DiscussionUpvotes(6, given = true, canGive = true))
        assertThat(body()).contains("\"operationName\":\"AddUpvote\"")
        assertThat(body()).contains("\"variables\":{\"id\":\"c1\"}")

        val taken = api { json("""{"data":{"removeUpvote":{"subject":{"__typename":"Discussion","upvoteCount":2,"viewerHasUpvoted":false,"viewerCanUpvote":true}}}}""") }
        assertThat(taken.upvoteInDiscussion("tok", "D_kwDOA", give = false).value()).isEqualTo(DiscussionUpvotes(2, given = false, canGive = true))
        assertThat(body()).contains("\"operationName\":\"RemoveUpvote\"")
    }

    @Test
    fun a_discussion_and_its_comments_say_whether_the_reader_may_rewrite_or_delete_them() = runTest {
        val discussion = api { json(oneDiscussion) }.discussion("tok", paperclip, 7).value()

        assertThat(discussion.canEdit to discussion.canDelete).isEqualTo(true to false)
        assertThat(discussion.comments.map { it.canEdit to it.canDelete }).containsExactly(false to true, false to false).inOrder()
        assertThat(discussion.comments[0].replies.single().let { it.canEdit to it.canDelete }).isEqualTo(true to true)
    }

    @Test
    fun a_comment_and_the_discussion_are_rewritten_and_deleted_by_what_github_names_them() = runTest {
        val writing = api { json("""{"data":{"updateDiscussionComment":{"comment":{"id":"c1"}}}}""") }

        assertThat(writing.editDiscussionComment("tok", "c1", "Use the cursor, not the page.")).isEqualTo(ForgeResult.Success(Unit))
        assertThat(body()).contains("\"operationName\":\"UpdateDiscussionComment\"")
        assertThat(body()).contains("\"variables\":{\"id\":\"c1\",\"body\":\"Use the cursor, not the page.\"}")

        writing.deleteDiscussionComment("tok", "r1")
        assertThat(body()).contains("\"operationName\":\"DeleteDiscussionComment\"")
        assertThat(body()).contains("\"variables\":{\"id\":\"r1\"}")

        writing.editDiscussion("tok", "D_kwDOA", "How do I page through?", "I can't find it.")
        assertThat(body()).contains("\"operationName\":\"UpdateDiscussion\"")
        assertThat(body()).contains("\"variables\":{\"id\":\"D_kwDOA\",\"title\":\"How do I page through?\",\"body\":\"I can't find it.\"}")

        writing.deleteDiscussion("tok", "D_kwDOA")
        assertThat(body()).contains("\"operationName\":\"DeleteDiscussion\"")
    }

    @Test
    fun what_asks_for_the_comments_and_replies_left_out_comes_with_the_first_ones() = runTest {
        val discussion = api { json(oneDiscussion) }.discussion("tok", paperclip, 7).value()

        assertThat(discussion.commentsAfter).isEqualTo("Y29tbWVudHM")
        assertThat(discussion.comments.map { it.repliesAfter }).containsExactly("cmVwbGllcw", null).inOrder()
    }

    @Test
    fun the_comments_after_the_first_are_asked_for_by_the_discussion_s_id_and_the_replies_by_their_comment_s() = runTest {
        val comments = api {
            json(
                """{"data":{"node":{"__typename":"Discussion","comments":{"pageInfo":{"hasNextPage":false,"endCursor":"ZW5k"},"nodes":[
                {"__typename":"DiscussionComment","id":"c3","body":"Late to this.","createdAt":"2026-10-03T11:00:00Z","upvoteCount":0,"isAnswer":false,"viewerCanMarkAsAnswer":false,"viewerCanUnmarkAsAnswer":false,
                 "viewerHasUpvoted":false,"viewerCanUpvote":true,"viewerCanUpdate":false,"viewerCanDelete":false,"author":null,"viewerCanReact":true,"reactionGroups":[],
                 "replies":{"totalCount":0,"pageInfo":{"hasNextPage":false,"endCursor":null},"nodes":[]}}]}}}}""",
            )
        }

        val page = comments.discussionComments("tok", "D_kwDOA", after = "Y29tbWVudHM").value()
        assertThat(page.items.map { it.id }).containsExactly("c3")
        assertThat(page.next).isNull()
        assertThat(body()).contains("\"operationName\":\"DiscussionComments\"")
        assertThat(body()).contains("\"variables\":{\"id\":\"D_kwDOA\",\"after\":\"Y29tbWVudHM\"}")

        val replies = api {
            json(
                """{"data":{"node":{"__typename":"DiscussionComment","replies":{"pageInfo":{"hasNextPage":true,"endCursor":"bW9yZQ"},"nodes":[
                {"__typename":"DiscussionComment","id":"r2","body":"Me too.","createdAt":"2026-10-03T12:00:00Z","upvoteCount":0,"isAnswer":false,"viewerCanMarkAsAnswer":false,"viewerCanUnmarkAsAnswer":false,
                 "viewerHasUpvoted":false,"viewerCanUpvote":false,"viewerCanUpdate":false,"viewerCanDelete":false,"author":null,"viewerCanReact":true,"reactionGroups":[]}]}}}}""",
            )
        }
        val more = replies.discussionReplies("tok", "c1", after = "cmVwbGllcw").value()
        assertThat(more).isEqualTo(DiscussionCommentPage(listOf(more.items.single()), "bW9yZQ"))
        assertThat(more.items.single().id).isEqualTo("r2")
        assertThat(body()).contains("\"operationName\":\"DiscussionReplies\"")
    }

    @Test
    fun a_discussion_says_whether_the_reader_follows_it_and_is_followed_or_left_by_its_id() = runTest {
        assertThat(api { json(oneDiscussion) }.discussion("tok", paperclip, 7).value().subscribed).isTrue()
        assertThat(api { json(oneDiscussion.replace("\"SUBSCRIBED\"", "\"IGNORED\"")) }.discussion("tok", paperclip, 7).value().subscribed).isFalse()
        assertThat(api { json(oneDiscussion.replace("\"viewerCanSubscribe\":true", "\"viewerCanSubscribe\":false")) }.discussion("tok", paperclip, 7).value().subscribed).isNull()

        val writing = api { json("""{"data":{"updateSubscription":{"clientMutationId":null}}}""") }
        assertThat(writing.setDiscussionSubscribed("tok", "D_kwDOA", subscribed = false)).isEqualTo(ForgeResult.Success(Unit))
        assertThat(body()).contains("\"operationName\":\"UpdateSubscription\"")
        assertThat(body()).contains("\"variables\":{\"id\":\"D_kwDOA\",\"state\":\"UNSUBSCRIBED\"}")
    }

    private val categories = """{"data":{"repository":{"id":"R_kgDOA","discussionCategories":{"nodes":[
        {"id":"DIC_1","name":"Help","description":"Ask the community for help","isAnswerable":true},
        {"id":"DIC_2","name":"Feedback","description":"","isAnswerable":false}]}}}}"""

    @Test
    fun the_categories_a_discussion_may_be_filed_under_are_read_in_the_repository_s_order() = runTest {
        val read = api { json(categories) }.discussionCategories("tok", paperclip).value()

        assertThat(read).containsExactly(DiscussionCategory("DIC_1", "Help", "Ask the community for help", isAnswerable = true), DiscussionCategory("DIC_2", "Feedback", null, isAnswerable = false)).inOrder()
        assertThat(body()).contains("\"operationName\":\"DiscussionCategories\"")
    }

    @Test
    fun a_discussion_is_started_in_the_repository_github_names_by_its_id() = runTest {
        var asked = 0
        val starting = api {
            asked++
            json(if (asked == 1) categories else """{"data":{"createDiscussion":{"discussion":{"number":101}}}}""")
        }

        assertThat(starting.startDiscussion("tok", paperclip, "DIC_1", "How do I page?", "Can't find it.").value()).isEqualTo(101)
        assertThat(body()).contains("\"operationName\":\"CreateDiscussion\"")
        assertThat(body()).contains("\"variables\":{\"repository\":\"R_kgDOA\",\"category\":\"DIC_1\",\"title\":\"How do I page?\",\"body\":\"Can't find it.\"}")
    }

    @Test
    fun an_answer_is_picked_and_taken_back() = runTest {
        val writing = api { json("""{"data":{"markDiscussionCommentAsAnswer":{"clientMutationId":null}}}""") }

        writing.setDiscussionAnswer("tok", "c2", answer = true)
        assertThat(body()).contains("\"operationName\":\"MarkDiscussionAnswer\"")
        assertThat(body()).contains("\"id\":\"c2\"")

        writing.setDiscussionAnswer("tok", "c1", answer = false)
        assertThat(body()).contains("\"operationName\":\"UnmarkDiscussionAnswer\"")
    }

    @Test
    fun a_comment_github_refuses_says_why() = runTest {
        val discussion = api { json(oneDiscussion) }.discussion("tok", paperclip, 7).value()
        val refused = api { json("""{"data":{"addDiscussionComment":null},"errors":[{"type":"FORBIDDEN","message":"Discussion is locked"}]}""") }

        assertThat(refused.commentOnDiscussion("tok", discussion, "Hello")).isEqualTo(ForgeResult.Failure(ForgeError.Http(403, "Discussion is locked")))
    }

    @Test
    fun a_discussion_that_is_not_there_is_not_found() = runTest {
        val gone = """{"data":{"repository":{"discussion":null}},"errors":[{"type":"NOT_FOUND","message":"Could not resolve to a Discussion with the number of 9."}]}"""

        assertThat(api { json(gone) }.discussion("tok", paperclip, 9))
            .isEqualTo(ForgeResult.Failure(ForgeError.Http(404, "Could not resolve to a Discussion with the number of 9.")))
    }

    @Test
    fun signed_out_discussions_are_not_asked_for() = runTest {
        assertThat(api { json(discussionList) }.discussions(null, paperclip)).isEqualTo(ForgeResult.Failure(ForgeError.Unauthorized))
        assertThat(api { json(oneDiscussion) }.discussion(null, paperclip, 7)).isEqualTo(ForgeResult.Failure(ForgeError.Unauthorized))
        assertThat(requests).isEmpty()
    }

    @Test
    fun a_revoked_token_fails_discussions_as_unauthorized() = runTest {
        val result = api { respond("""{"message":"Bad credentials"}""", HttpStatusCode.Unauthorized) }.discussions("tok", paperclip)

        assertThat(result).isEqualTo(ForgeResult.Failure(ForgeError.Unauthorized))
    }

    @Test
    fun a_repository_says_whether_it_holds_discussions_and_a_wiki() = runTest {
        val plain = api { json(fixture("repo.json")) }.repo(null, paperclip).value()
        assertThat(plain.hasDiscussions).isTrue()
        assertThat(plain.hasWiki).isFalse()

        val other = api { json(fixture("repo.json").replace("\"has_wiki\":false", "\"has_wiki\":true").replace("\"has_discussions\":true", "\"has_discussions\":false")) }
            .repo(null, paperclip).value()
        assertThat(other.hasDiscussions).isFalse()
        assertThat(other.hasWiki).isTrue()
    }

    @Test
    fun languages_are_bytes_turned_into_shares() = runTest {
        val languages = api { json("""{"TypeScript":6118914,"Dart":3277862,"Svelte":1421462}""") }.languages(null, paperclip).value()

        assertThat(requests.single().url.encodedPath).isEqualTo("/repos/paperclipai/paperclip/languages")
        assertThat(languages.map { it.name }).containsExactly("TypeScript", "Dart", "Svelte").inOrder()
        assertThat(languages.first().share).isWithin(1e-3).of(0.565)
    }

    private val gama = RepoId("gama-platform", "gama")

    @Test
    fun a_wiki_page_is_read_as_a_markdown_file_of_the_wiki_s_repository() = runTest {
        val home = requireNotNull(javaClass.getResource("/github/wiki_home_gama.md")).readText()

        val page = api { respond(home, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "text/plain")) }.wikiPage("tok", gama, "Getting-Started").value()

        assertThat(page.title).isEqualTo("Getting Started")
        assertThat(page.body).startsWith("# GAMA\n\nGAMA is an easy-to-use open source modeling")
        assertThat(page.webUrl).isEqualTo("https://github.com/gama-platform/gama/wiki/Getting-Started")
        assertThat(requests.single().url.toString()).isEqualTo("https://raw.githubusercontent.com/wiki/gama-platform/gama/Getting-Started.md")
        assertThat(requests.single().headers[HttpHeaders.Authorization]).isEqualTo("Bearer tok")
    }

    @Test
    fun a_github_wiki_can_t_list_its_pages_and_a_page_not_in_markdown_is_not_found() = runTest {
        val api = api { respond("404: Not Found", HttpStatusCode.NotFound) }

        assertThat(api.wikiPages("tok", gama)).isEqualTo(ForgeResult.Failure(ForgeError.Unsupported))
        assertThat((api.wikiPage("tok", gama, "Written-in-AsciiDoc") as ForgeResult.Failure).error).isInstanceOf(ForgeError.Http::class.java)
    }

    private fun recordedRelease(heart: Int = 0): String {
        val list = kotlinx.serialization.json.Json.parseToJsonElement(fixture("releases.json")) as kotlinx.serialization.json.JsonArray
        return list.first().toString().replace("\"heart\":0", "\"heart\":$heart")
    }

    private fun reactingToARelease(alreadyThere: Boolean) = api { request ->
        when (request.method.value) {
            "POST" -> json("""{"id":91,"content":"heart"}""", status = if (alreadyThere) HttpStatusCode.OK else HttpStatusCode.Created)
            "DELETE" -> respond("", HttpStatusCode.NoContent)
            else -> json(recordedRelease(heart = if (alreadyThere || request.url.encodedPath.contains("/tags/")) 0 else 1))
        }
    }

    private val sent get() = requests.map { "${it.method.value} ${it.url.encodedPath}" }

    @Test
    fun a_release_is_given_a_reaction_by_its_number_found_from_its_tag_and_its_counts_read_again() = runTest {
        val counts = reactingToARelease(alreadyThere = false).toggleReleaseReaction("tok", paperclip, "v2026.916.1", Reaction.HEART).value()

        assertThat(counts).containsExactly(Reaction.THUMBS_UP, 6, Reaction.HEART, 1)
        assertThat(sent).containsExactly(
            "GET /repos/paperclipai/paperclip/releases/tags/v2026.916.1",
            "POST /repos/paperclipai/paperclip/releases/393306975/reactions",
            "GET /repos/paperclipai/paperclip/releases/393306975",
        ).inOrder()
        assertThat((requests[1].body as io.ktor.http.content.TextContent).text).isEqualTo("""{"content":"heart"}""")
        assertThat(requests[1].headers[HttpHeaders.Authorization]).isEqualTo("Bearer tok")
    }

    @Test
    fun a_reaction_the_reader_had_given_a_release_is_taken_back() = runTest {
        val counts = reactingToARelease(alreadyThere = true).toggleReleaseReaction("tok", paperclip, "v2026.916.1", Reaction.HEART).value()

        assertThat(counts).containsExactly(Reaction.THUMBS_UP, 6)
        assertThat(sent).containsExactly(
            "GET /repos/paperclipai/paperclip/releases/tags/v2026.916.1",
            "POST /repos/paperclipai/paperclip/releases/393306975/reactions",
            "DELETE /repos/paperclipai/paperclip/releases/393306975/reactions/91",
            "GET /repos/paperclipai/paperclip/releases/393306975",
        ).inOrder()
    }

    @Test
    fun a_tag_with_slashes_is_found_part_by_part() = runTest {
        reactingToARelease(alreadyThere = false).toggleReleaseReaction("tok", paperclip, "app/v2", Reaction.ROCKET).value()

        assertThat(requests.first().url.encodedPath).isEqualTo("/repos/paperclipai/paperclip/releases/tags/app/v2")
    }

    @Test
    fun a_release_takes_the_six_reactions_github_allows_it_and_no_others() = runTest {
        val api = reactingToARelease(alreadyThere = false)

        assertThat(api.releaseReactions).containsExactly(Reaction.THUMBS_UP, Reaction.LAUGH, Reaction.HOORAY, Reaction.HEART, Reaction.ROCKET, Reaction.EYES).inOrder()
        for (refused in listOf(Reaction.THUMBS_DOWN, Reaction.CONFUSED)) {
            assertThat(api.toggleReleaseReaction("tok", paperclip, "v2026.916.1", refused)).isEqualTo(ForgeResult.Failure(ForgeError.Unsupported))
        }
        assertThat(requests).isEmpty()
    }

    @Test
    fun a_release_that_isn_t_found_is_a_failure_and_nothing_is_given() = runTest {
        val result = api { json("""{"message":"Not Found"}""", status = HttpStatusCode.NotFound) }.toggleReleaseReaction("tok", paperclip, "v9", Reaction.HEART)

        assertThat(result).isEqualTo(ForgeResult.Failure(ForgeError.Http(404, "Not Found")))
        assertThat(requests).hasSize(1)
    }

    @Test
    fun an_edited_file_is_committed_over_its_current_version() = runTest {
        val api = api {
            when (it.method) {
                HttpMethod.Get -> json("""{"type":"file","name":"README.md","path":"docs/README.md","sha":"abc123","size":5}""")
                else -> json("""{"content":{},"commit":{}}""")
            }
        }

        val result = api.commitFile("tok", paperclip, FileEdit("docs/README.md", "master", "héllo\n", "Fix the intro"))

        assertThat(result).isEqualTo(ForgeResult.Success(Unit))
        assertThat(requests.map { it.method to it.url.toString() }).containsExactly(
            HttpMethod.Get to "https://api.github.com/repos/paperclipai/paperclip/contents/docs/README.md?ref=master",
            HttpMethod.Put to "https://api.github.com/repos/paperclipai/paperclip/contents/docs/README.md",
        ).inOrder()
        val encoded = Base64.getEncoder().encodeToString("héllo\n".encodeToByteArray())
        assertThat((requests.last().body as TextContent).text)
            .isEqualTo("""{"message":"Fix the intro","content":"$encoded","sha":"abc123","branch":"master"}""")
    }

    @Test
    fun an_edit_on_a_new_branch_starts_the_branch_where_the_file_was_read() = runTest {
        val api = api {
            when {
                it.url.encodedPath.endsWith("/git/ref/heads/master") -> json("""{"ref":"refs/heads/master","object":{"sha":"base42","type":"commit"}}""")
                it.url.encodedPath.endsWith("/git/refs") -> json("""{"ref":"refs/heads/edit-readme","object":{"sha":"base42"}}""", HttpStatusCode.Created)
                it.method == HttpMethod.Get -> json("""{"type":"file","name":"README.md","path":"README.md","sha":"abc123","size":5}""")
                else -> json("""{"content":{},"commit":{}}""")
            }
        }

        val result = api.commitFile("tok", paperclip, FileEdit("README.md", "edit-readme", "new", "Fix", fromBranch = "master"))

        assertThat(result).isEqualTo(ForgeResult.Success(Unit))
        assertThat(requests.map { it.method to it.url.toString() }).containsExactly(
            HttpMethod.Get to "https://api.github.com/repos/paperclipai/paperclip/git/ref/heads/master",
            HttpMethod.Post to "https://api.github.com/repos/paperclipai/paperclip/git/refs",
            HttpMethod.Get to "https://api.github.com/repos/paperclipai/paperclip/contents/README.md?ref=edit-readme",
            HttpMethod.Put to "https://api.github.com/repos/paperclipai/paperclip/contents/README.md",
        ).inOrder()
        assertThat((requests[1].body as TextContent).text).isEqualTo("""{"ref":"refs/heads/edit-readme","sha":"base42"}""")
        assertThat((requests.last().body as TextContent).text).contains(""""branch":"edit-readme"""")
    }

    @Test
    fun a_branch_that_already_exists_stops_the_commit() = runTest {
        val api = api {
            when {
                it.url.encodedPath.endsWith("/git/ref/heads/master") -> json("""{"ref":"refs/heads/master","object":{"sha":"base42"}}""")
                else -> json("""{"message":"Reference already exists"}""", HttpStatusCode.UnprocessableEntity)
            }
        }

        val result = api.commitFile("tok", paperclip, FileEdit("README.md", "taken", "new", "Fix", fromBranch = "master"))

        assertThat(result).isInstanceOf(ForgeResult.Failure::class.java)
        assertThat(requests.none { it.method == HttpMethod.Put }).isTrue()
    }

    @Test
    fun a_file_changed_meanwhile_is_refused() = runTest {
        val api = api {
            when (it.method) {
                HttpMethod.Get -> json("""{"type":"file","name":"README.md","path":"README.md","sha":"stale","size":5}""")
                else -> json("""{"message":"README.md does not match stale"}""", HttpStatusCode.Conflict)
            }
        }

        val result = api.commitFile("tok", paperclip, FileEdit("README.md", "master", "new", "Fix"))

        assertThat((result as ForgeResult.Failure).error).isEqualTo(ForgeError.Http(409, "README.md does not match stale"))
    }

    @Test
    fun a_release_is_published_from_its_tag_target_name_and_notes() = runTest {
        val api = api { json("""{"id":7,"tag_name":"v1.2.0","name":"Spring","prerelease":true}""", status = HttpStatusCode.Created) }

        val tag = api.createRelease("tok", paperclip, ReleaseDraft("v1.2.0", "main", "Spring", "Fixes", isPrerelease = true)).value()

        assertThat(tag).isEqualTo("v1.2.0")
        val request = requests.single()
        assertThat(request.method).isEqualTo(HttpMethod.Post)
        assertThat(request.url.encodedPath).isEqualTo("/repos/paperclipai/paperclip/releases")
        assertThat(request.headers[HttpHeaders.Authorization]).isEqualTo("Bearer tok")
        assertThat((request.body as TextContent).text)
            .isEqualTo("""{"tag_name":"v1.2.0","target_commitish":"main","name":"Spring","body":"Fixes","prerelease":true}""")
    }

    @Test
    fun a_release_without_a_name_is_named_after_its_tag() = runTest {
        api { json("""{"id":7,"tag_name":"v1.2.0"}""", status = HttpStatusCode.Created) }.createRelease("tok", paperclip, ReleaseDraft("v1.2.0", "main")).value()

        assertThat((requests.single().body as TextContent).text).contains(""""name":"v1.2.0"""")
    }

    @Test
    fun a_release_github_refuses_is_a_failure() = runTest {
        val result = api { json("""{"message":"Validation Failed"}""", status = HttpStatusCode.UnprocessableEntity) }
            .createRelease("tok", paperclip, ReleaseDraft("v1.2.0", "main"))

        assertThat((result as ForgeResult.Failure).error).isInstanceOf(ForgeError.Http::class.java)
        assertThat((result.error as ForgeError.Http).status).isEqualTo(422)
    }

    @Test
    fun a_release_is_edited_by_its_number_found_from_its_tag() = runTest {
        val api = api { request ->
            if (request.method == HttpMethod.Get) json("""{"id":393306975,"tag_name":"v1.2.0"}""") else json("""{"id":393306975,"tag_name":"v1.2.0"}""")
        }

        api.updateRelease("tok", paperclip, ReleaseDraft("v1.2.0", "", "Spring", "Fixed notes", isPrerelease = false)).value()

        assertThat(sent).containsExactly(
            "GET /repos/paperclipai/paperclip/releases/tags/v1.2.0",
            "PATCH /repos/paperclipai/paperclip/releases/393306975",
        ).inOrder()
        assertThat((requests[1].body as TextContent).text).isEqualTo("""{"name":"Spring","body":"Fixed notes","prerelease":false}""")
    }

    @Test
    fun a_release_is_deleted_by_its_number_found_from_its_tag() = runTest {
        val api = api { request ->
            if (request.method == HttpMethod.Get) json("""{"id":393306975,"tag_name":"v1.2.0"}""") else respond("", HttpStatusCode.NoContent)
        }

        api.deleteRelease("tok", paperclip, "v1.2.0").value()

        assertThat(sent).containsExactly(
            "GET /repos/paperclipai/paperclip/releases/tags/v1.2.0",
            "DELETE /repos/paperclipai/paperclip/releases/393306975",
        ).inOrder()
    }

    @Test
    fun a_release_that_isn_t_found_is_neither_edited_nor_deleted() = runTest {
        val api = api { json("""{"message":"Not Found"}""", status = HttpStatusCode.NotFound) }

        assertThat(api.updateRelease("tok", paperclip, ReleaseDraft("v9", ""))).isEqualTo(ForgeResult.Failure(ForgeError.Http(404, "Not Found")))
        assertThat(api.deleteRelease("tok", paperclip, "v9")).isEqualTo(ForgeResult.Failure(ForgeError.Http(404, "Not Found")))
        assertThat(sent.none { it.startsWith("PATCH") || it.startsWith("DELETE") }).isTrue()
    }
}
