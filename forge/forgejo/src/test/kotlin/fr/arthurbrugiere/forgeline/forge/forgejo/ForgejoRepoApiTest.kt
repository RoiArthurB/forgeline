package fr.arthurbrugiere.forgeline.forge.forgejo

import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.ConversationAction
import fr.arthurbrugiere.forgeline.core.model.ConversationFilter
import fr.arthurbrugiere.forgeline.core.model.ConversationSort
import fr.arthurbrugiere.forgeline.core.model.FileEdit
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.IssueQuery
import fr.arthurbrugiere.forgeline.core.model.IssueState
import fr.arthurbrugiere.forgeline.core.model.ReleaseDraft
import fr.arthurbrugiere.forgeline.core.model.RepoAccess
import fr.arthurbrugiere.forgeline.core.model.RepoFile
import fr.arthurbrugiere.forgeline.core.model.RepoFileType
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.RepoRights
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.Instant
import java.util.Base64

class ForgejoRepoApiTest {
    private val codeberg = Codeberg()
    private val forgejo = RepoId("forgejo", "forgejo", ForgeInstance.Codeberg)

    private fun api(route: suspend io.ktor.client.engine.mock.MockRequestHandleScope.(String) -> io.ktor.client.request.HttpResponseData) =
        ForgejoRepoApi(codeberg.client { route(it.url.encodedPath) }, ForgeInstance.Codeberg)

    private fun <T> ForgeResult<T>.value(): T = (this as ForgeResult.Success).value

    @Test
    fun a_repository_with_its_issues_switched_off_says_so() = runTest {
        val repo = with(codeberg) { api { json(fixture("repo.json").replace("\"has_issues\":true", "\"has_issues\":false")) } }.repo(null, forgejo).value()

        assertThat(repo.hasIssues).isFalse()
    }

    @Test
    fun a_fork_names_the_repository_it_was_forked_from() = runTest {
        val forked = with(codeberg) { fixture("repo.json") }
            .replace("\"fork\":false", "\"fork\":true")
            .replace("\"parent\":null", "\"parent\":{\"name\":\"gitea\",\"owner\":{\"login\":\"go-gitea\"}}")

        val repo = with(codeberg) { api { json(forked) } }.repo(null, forgejo).value()

        assertThat(repo.isFork).isTrue()
        assertThat(repo.parent).isEqualTo(RepoId("go-gitea", "gitea", ForgeInstance.Codeberg))
    }

    @Test
    fun a_mirror_names_where_it_copies_from_and_another_repository_names_nothing() = runTest {
        val mirrored = with(codeberg) { fixture("repo.json") }.replace("\"mirror\":false", "\"mirror\":true")

        val mirror = with(codeberg) { api { json(mirrored) } }.repo(null, forgejo).value()
        val plain = with(codeberg) { api { json(fixture("repo.json")) } }.repo(null, forgejo).value()

        assertThat(mirror.mirrorOf).isEqualTo("https://github.com/go-gitea/gitea")
        assertThat(plain.mirrorOf).isNull()
        assertThat(plain.parent).isNull()
    }

    @Test
    fun what_the_account_may_do_comes_with_the_repository() = runTest {
        val pushing = with(codeberg) { fixture("repo.json") }.replace("\"permissions\":{\"admin\":false,\"push\":false", "\"permissions\":{\"admin\":false,\"push\":true")

        val (repo, rights) = with(codeberg) { api { json(pushing) } }.repoAndRights("cb_token", forgejo).value()

        assertThat(repo.id).isEqualTo(forgejo)
        assertThat(rights).isEqualTo(RepoRights(RepoAccess.WRITE, setOf(ConversationAction.TIME_TRACKING)))
        assertThat(codeberg.requests).hasSize(1)
    }

    @Test
    fun forks_are_listed_a_page_at_a_time() = runTest {
        val fork = with(codeberg) { fixture("repo.json") }.replace("\"name\":\"forgejo\"", "\"name\":\"forgejo-fork\"")
        val api = with(codeberg) {
            api { json("[$fork]", headers = mapOf("Link" to "<https://codeberg.org/api/v1/repos/forgejo/forgejo/forks?limit=30&page=2>; rel=\"next\"")) }
        }

        val page = api.forks(null, forgejo, 1).value()

        assertThat(page.repos.single().id.name).isEqualTo("forgejo-fork")
        assertThat(page.nextPage).isEqualTo(2)
        assertThat(codeberg.requests.single().url.encodedPath).isEqualTo("/api/v1/repos/forgejo/forgejo/forks")
    }

    @Test
    fun releases_come_a_page_at_a_time() = runTest {
        val api = with(codeberg) {
            api { json(fixture("releases.json"), headers = mapOf("Link" to "<https://codeberg.org/api/v1/repos/forgejo/forgejo/releases?limit=30&page=3>; rel=\"next\"")) }
        }

        val page = api.releasePage(null, forgejo, 2).value()

        assertThat(page.releases).isNotEmpty()
        assertThat(page.releases.none { it.isLatest }).isTrue()
        assertThat(page.nextPage).isEqualTo(3)
        assertThat(codeberg.requests.single().url.parameters["page"]).isEqualTo("2")
        assertThat(codeberg.requests.single().url.parameters["limit"]).isEqualTo("30")
    }

    @Test
    fun signed_out_no_rights_are_read() = runTest {
        assertThat(with(codeberg) { api { json(fixture("repo.json")) } }.repoAndRights(null, forgejo).value().second).isNull()
    }

    @Test
    fun a_repository_shows_its_own_avatar_before_its_owner_s() = runTest {
        val own = with(codeberg) { api { json(fixture("repo.json")) } }.repo(null, forgejo).value()
        assertThat(own.ownerAvatarUrl).isEqualTo("https://codeberg.org/repo-avatars/73144-c883a242dec5299fbc06bbe3ee71d8c6")

        val none = with(codeberg) { fixture("repo.json") }.replace("https://codeberg.org/repo-avatars/73144-c883a242dec5299fbc06bbe3ee71d8c6", "")
        assertThat(with(codeberg) { api { json(none) } }.repo(null, forgejo).value().ownerAvatarUrl).isEqualTo("https://codeberg.org/avatars/dae8ab126a96f6fbd6942cf08ab92382")
    }

    @Test
    fun reads_a_repository_on_its_forge() = runTest {
        val repo = with(codeberg) { api { json(fixture("repo.json")) } }.repo(null, forgejo).value()

        assertThat(repo.id).isEqualTo(forgejo)
        assertThat(repo.description).isEqualTo("Beyond coding. We forge.")
        assertThat(repo.homepage).isEqualTo("https://forgejo.org")
        assertThat(repo.topics).containsExactly("forge", "forgejo", "git", "self-hosted")
        assertThat(repo.defaultBranch).isEqualTo("forgejo")
        assertThat(repo.language).isEqualTo("Go")
        assertThat(repo.license).isNull()
        assertThat(repo.pushedAt).isEqualTo(Instant.parse("2026-09-29T14:34:10Z"))
        assertThat(repo.hasActions).isTrue()
        assertThat(repo.hasIssues).isTrue()
        assertThat(repo.openIssues).isEqualTo(1536)
        assertThat(repo.openPulls).isEqualTo(151)
        assertThat(codeberg.requests.single().url.toString()).isEqualTo("https://codeberg.org/api/v1/repos/forgejo/forgejo")
    }

    @Test
    fun the_readme_is_found_in_the_root_tree_and_read_raw() = runTest {
        val api = with(codeberg) {
            api { path -> if ("/git/trees/" in path) json(fixture("tree_root.json")) else text(fixture("readme.md")) }
        }

        val readme = api.readme(null, forgejo, "v16.0/forgejo").value()!!

        assertThat(readme.path).isEqualTo("README.md")
        assertThat(readme.markdown).startsWith("<div align=\"center\">")
        assertThat(codeberg.requests.map { it.url.toString() }).containsExactly(
            "https://codeberg.org/api/v1/repos/forgejo/forgejo/git/trees/v16.0%2Fforgejo?per_page=1000&page=1",
            "https://codeberg.org/api/v1/repos/forgejo/forgejo/raw/README.md?ref=v16.0%2Fforgejo",
        ).inOrder()
    }

    @Test
    fun the_default_branch_s_readme_is_read_from_head() = runTest {
        with(codeberg) { api { path -> if ("/git/trees/" in path) json(fixture("tree_root.json")) else text(fixture("readme.md")) } }.readme(null, forgejo).value()

        assertThat(codeberg.requests.map { it.url.toString() }).containsExactly(
            "https://codeberg.org/api/v1/repos/forgejo/forgejo/git/trees/HEAD?per_page=1000&page=1",
            "https://codeberg.org/api/v1/repos/forgejo/forgejo/raw/README.md",
        ).inOrder()
    }

    @Test
    fun a_repository_without_readme_has_none() = runTest {
        val tree = """{"sha":"a","tree":[{"path":"main.go","type":"blob","size":10},{"path":"readme","type":"tree","size":0}]}"""
        val readme = with(codeberg) { api { json(tree) } }.readme(null, forgejo).value()

        assertThat(readme).isNull()
        assertThat(codeberg.requests).hasSize(1)
    }

    @Test
    fun an_empty_repository_has_no_readme() = runTest {
        val readme = with(codeberg) { api { status(HttpStatusCode.NotFound) } }.readme(null, forgejo).value()

        assertThat(readme).isNull()
    }

    @Test
    fun a_ref_without_files_has_no_readme() = runTest {
        val readme = with(codeberg) { api { json("""{"message":"sha not found [HEAD]"}""", HttpStatusCode.BadRequest) } }.readme(null, forgejo).value()

        assertThat(readme).isNull()
    }

    @Test
    fun lists_a_folder_with_folders_first() = runTest {
        val entries = with(codeberg) { api { json(fixture("tree_root.json")) } }.contents(null, forgejo, "", "forgejo").value()

        assertThat(entries).hasSize(68)
        val firstFile = entries.indexOfFirst { it.type == RepoFileType.FILE }
        assertThat(entries.take(firstFile).all { it.type == RepoFileType.DIR }).isTrue()
        assertThat(entries.first().name).isEqualTo(".devcontainer")
        assertThat(entries.first { it.name == ".air.toml" }).isEqualTo(RepoFile(".air.toml", ".air.toml", RepoFileType.FILE, 828))
        assertThat(codeberg.requests.single().url.toString()).isEqualTo("https://codeberg.org/api/v1/repos/forgejo/forgejo/git/trees/forgejo?per_page=1000&page=1")
    }

    @Test
    fun a_folder_is_its_git_tree_at_the_ref() = runTest {
        val tree = """{"sha":"a","total_count":4,"tree":[{"path":"api.go","mode":"100644","type":"blob","size":120},
            {"path":"v1","mode":"040000","type":"tree","size":0},{"path":"latest","mode":"120000","type":"blob","size":2},
            {"path":"vendor","mode":"160000","type":"commit","size":0}]}"""

        val entries = with(codeberg) { api { json(tree) } }.contents(null, forgejo, "routers/api/", "v16.0/forgejo").value()

        assertThat(codeberg.requests.single().url.encodedPath).isEqualTo("/api/v1/repos/forgejo/forgejo/git/trees/v16.0%2Fforgejo:routers%2Fapi")
        assertThat(entries).containsExactly(
            RepoFile("routers/api/v1", "v1", RepoFileType.DIR, 0),
            RepoFile("routers/api/api.go", "api.go", RepoFileType.FILE, 120),
            RepoFile("routers/api/latest", "latest", RepoFileType.SYMLINK, 2),
            RepoFile("routers/api/vendor", "vendor", RepoFileType.SUBMODULE, 0),
        ).inOrder()
    }

    @Test
    fun a_big_folder_is_read_a_thousand_entries_at_a_time() = runTest {
        val entry = { name: String -> """{"path":"$name","mode":"100644","type":"blob","size":1}""" }
        val api = with(codeberg) {
            api {
                val names = if (asked.parameters["page"] == "1") (1..1000).map { "f$it" } else listOf("last")
                json("""{"sha":"a","truncated":true,"total_count":1001,"tree":[${names.joinToString { entry(it) }}]}""")
            }
        }

        val entries = api.contents(null, forgejo, "locale", "forgejo").value()

        assertThat(entries).hasSize(1001)
        assertThat(codeberg.requests.map { it.url.parameters["page"] }).containsExactly("1", "2").inOrder()
    }

    @Test
    fun a_folder_missing_at_the_ref_is_not_found() = runTest {
        val result = with(codeberg) { api { json("""{"message":"sha not found [forgejo:nope]"}""", HttpStatusCode.BadRequest) } }.contents(null, forgejo, "nope", "forgejo")

        assertThat(result).isEqualTo(ForgeResult.Failure(ForgeError.Http(404, "Not Found")))
    }

    @Test
    fun lists_every_branch_and_tag_newest_tags_first() = runTest {
        val refs = with(codeberg) { api { path -> json(fixture(if (path.endsWith("/heads")) "refs_heads.json" else "refs_tags.json")) } }
            .refs(null, forgejo).value()

        assertThat(refs.branches).contains("v9.0/forgejo")
        assertThat(refs.tags.first()).isEqualTo("v9.0.3")
        assertThat(refs.tags.last()).isEqualTo("v0.9.99")
        assertThat(codeberg.requests.map { it.url.encodedPath }).containsExactly(
            "/api/v1/repos/forgejo/forgejo/git/refs/heads",
            "/api/v1/repos/forgejo/forgejo/git/refs/tags",
        )
    }

    @Test
    fun open_issues_and_pull_requests_are_listed_apart() = runTest {
        val issues = with(codeberg) { api { json(fixture("issues.json")) } }.issues(null, forgejo).value()
        val pulls = with(codeberg) { api { json(fixture("issues-pulls.json")) } }.pullRequests(null, forgejo).value()

        assertThat(issues.map { it.number }).containsExactly(14601, 14600, 14595).inOrder()
        assertThat(issues.none { it.isPullRequest }).isTrue()
        assertThat(issues.first().labels.first().name).isEqualTo("bug/new-report")
        assertThat(pulls.map { it.number }).containsExactly(15462, 15458, 15456, 15428).inOrder()
        assertThat(pulls.all { it.isPullRequest }).isTrue()
        assertThat(pulls.map { it.state }).containsExactly(IssueState.OPEN, IssueState.OPEN, IssueState.MERGED, IssueState.CLOSED).inOrder()
        assertThat(pulls.map { it.isDraft }).containsExactly(false, true, false, false).inOrder()
    }

    @Test
    fun releases_leave_drafts_out() = runTest {
        val releases = with(codeberg) { api { json(fixture("releases.json")) } }.releases(null, forgejo).value()

        assertThat(releases.map { it.tag }).containsExactly("v16.0.5", "v15.0.9", "v16.0.4").inOrder()
    }

    @Test
    fun a_file_is_read_raw_at_its_ref() = runTest {
        val text = with(codeberg) { api { text("package main\n") } }.fileText(null, forgejo, "cmd/main.go", "forgejo").value()

        assertThat(text).isEqualTo("package main\n")
        assertThat(codeberg.requests.single().url.toString()).isEqualTo("https://codeberg.org/api/v1/repos/forgejo/forgejo/raw/cmd/main.go?ref=forgejo")
    }

    @Test
    fun a_token_is_sent_the_forgejo_way() = runTest {
        with(codeberg) { api { json(fixture("repo.json")) } }.repo("cb_token", forgejo)

        assertThat(codeberg.requests.single().headers[HttpHeaders.Authorization]).isEqualTo("token cb_token")
    }

    @Test
    fun a_missing_repository_is_a_404() = runTest {
        val result = with(codeberg) { api { json("""{"message":"The target couldn't be found."}""", HttpStatusCode.NotFound) } }.repo(null, forgejo)

        assertThat(result).isEqualTo(ForgeResult.Failure(ForgeError.Http(404, "The target couldn't be found.")))
    }

    @Test
    fun an_exhausted_rate_limit_is_reported_as_such() = runTest {
        val result = with(codeberg) { api { json("{}", HttpStatusCode.TooManyRequests, mapOf("RateLimit-Remaining" to "0")) } }.repo(null, forgejo)

        assertThat((result as ForgeResult.Failure).error).isInstanceOf(ForgeError.RateLimited::class.java)
    }

    @Test
    fun a_web_page_where_data_was_expected_is_a_failure_not_a_crash() = runTest {
        val result = with(codeberg) { api { text("<html>Maintenance</html>") } }.repo(null, forgejo)

        assertThat(result).isEqualTo(ForgeResult.Failure(ForgeError.Unreadable))
    }

    @Test
    fun an_answer_missing_what_the_api_promises_is_a_failure_not_a_crash() = runTest {
        val result = with(codeberg) { api { json("""{"description":"no name, no owner"}""") } }.repo(null, forgejo)

        assertThat(result).isEqualTo(ForgeResult.Failure(ForgeError.Unreadable))
    }

    private val asked get() = codeberg.requests.last().url

    @Test
    fun closed_issues_and_words_are_asked_of_the_issue_list() = runTest {
        val api = with(codeberg) { api { json(fixture("issues.json")) } }

        api.issues(null, forgejo, IssueQuery(open = false))
        assertThat(asked.encodedPath).isEqualTo("/api/v1/repos/forgejo/forgejo/issues")
        assertThat(asked.parameters["state"]).isEqualTo("closed")
        assertThat(asked.parameters["type"]).isEqualTo("issues")
        assertThat(asked.parameters["q"]).isNull()

        api.issues(null, forgejo, IssueQuery(text = " webhook "))
        assertThat(asked.parameters["state"]).isEqualTo("open")
        assertThat(asked.parameters["q"]).isEqualTo("webhook")
    }

    @Test
    fun issues_and_pull_requests_are_filtered_by_label_author_and_assignee() = runTest {
        val api = with(codeberg) { api { json(fixture("issues.json")) } }
        assertThat(api.conversationFilters).containsExactlyElementsIn(ConversationFilter.entries)

        api.issues(null, forgejo, IssueQuery(label = "Kind/Bug", author = "octocat", assignee = "hubot"))
        assertThat(asked.parameters["labels"]).isEqualTo("Kind/Bug")
        assertThat(asked.parameters["created_by"]).isEqualTo("octocat")
        assertThat(asked.parameters["assigned_by"]).isEqualTo("hubot")

        api.pullRequests(null, forgejo, IssueQuery(assignee = "hubot"))
        assertThat(asked.parameters["type"]).isEqualTo("pulls")
        assertThat(asked.parameters["assigned_by"]).isEqualTo("hubot")
        assertThat(asked.parameters["labels"]).isNull()
    }

    @Test
    fun forgejo_sorts_issues_and_pull_requests_and_gitea_offers_no_sort() = runTest {
        val api = with(codeberg) { api { json(fixture("issues.json")) } }
        assertThat(api.conversationSorts).containsExactlyElementsIn(ConversationSort.entries).inOrder()

        api.issues(null, forgejo, IssueQuery())
        assertThat(asked.parameters["sort"]).isNull()
        api.issues(null, forgejo, IssueQuery(sort = ConversationSort.MOST_COMMENTED))
        assertThat(asked.parameters["sort"]).isEqualTo("mostcomment")
        api.pullRequests(null, forgejo, IssueQuery(sort = ConversationSort.OLDEST))
        assertThat(asked.parameters["sort"]).isEqualTo("oldest")

        assertThat(ForgejoRepoApi(io.ktor.client.HttpClient(io.ktor.client.engine.mock.MockEngine { error("unused") }), ForgeInstance.Gitea).conversationSorts).isEmpty()
    }

    @Test
    fun pull_requests_are_asked_of_the_issue_list_which_codeberg_answers_sooner_than_its_pulls_one() = runTest {
        with(codeberg) { api { json(fixture("issues-pulls.json")) } }.pullRequests(null, forgejo, IssueQuery(open = false))

        assertThat(asked.encodedPath).isEqualTo("/api/v1/repos/forgejo/forgejo/issues")
        assertThat(asked.parameters["type"]).isEqualTo("pulls")
        assertThat(asked.parameters["state"]).isEqualTo("closed")
        assertThat(asked.parameters["q"]).isNull()
    }

    @Test
    fun words_among_pull_requests_go_through_the_issue_list_which_says_merged() = runTest {
        val found = """[{"number":14609,"title":"fix: Slack PR notifications","state":"closed","created_at":"2026-09-30T05:00:00+02:00",
            "pull_request":{"merged":true,"draft":false}},
            {"number":14599,"title":"fix: Slack again","state":"closed","created_at":"2026-09-30T03:00:00+02:00","pull_request":{"merged":false,"draft":false}}]"""

        val pulls = with(codeberg) { api { json(found) } }.pullRequests(null, forgejo, IssueQuery(open = false, text = "slack")).value()

        assertThat(pulls.map { it.state }).containsExactly(IssueState.MERGED, IssueState.CLOSED).inOrder()
        assertThat(pulls.all { it.isPullRequest }).isTrue()
        assertThat(asked.encodedPath).isEqualTo("/api/v1/repos/forgejo/forgejo/issues")
        assertThat(asked.parameters["type"]).isEqualTo("pulls")
        assertThat(asked.parameters["q"]).isEqualTo("slack")
        assertThat(asked.parameters["state"]).isEqualTo("closed")
    }

    @Test
    fun pinned_issues_are_listed() = runTest {
        val pinned = with(codeberg) { api { json(fixture("pinned.json")) } }.pinnedIssues(null, forgejo).value()

        assertThat(pinned.map { it.number }).containsExactly(2779)
        assertThat(pinned.single().title).isEqualTo("Dependency Dashboard")
        assertThat(pinned.single().author?.login).isEqualTo("forgejo-renovate-action")
        assertThat(asked.encodedPath).isEqualTo("/api/v1/repos/forgejo/forgejo/issues/pinned")
    }

    @Test
    fun a_pinned_pull_request_is_not_an_issue() = runTest {
        val mixed = """[{"number":1,"title":"Pinned issue","state":"open","created_at":"2026-09-30T05:00:00+02:00"},
            {"number":2,"title":"Pinned pull","state":"open","created_at":"2026-09-30T05:00:00+02:00","pull_request":{"merged":false,"draft":false}}]"""

        assertThat(with(codeberg) { api { json(mixed) } }.pinnedIssues(null, forgejo).value().map { it.number }).containsExactly(1)
    }

    @Test
    fun a_release_lists_its_files_its_source_and_its_page() = runTest {
        val releases = with(codeberg) { api { json(fixture("releases.json")) } }.releases(null, forgejo).value()
        val release = releases.first()

        val asset = release.assets.first()
        assertThat(asset.name).isEqualTo("forgejo-16.0.5-linux-amd64")
        assertThat(asset.sizeBytes).isEqualTo(122_204_040)
        assertThat(asset.downloads).isEqualTo(4321)
        assertThat(asset.url).isEqualTo("https://codeberg.org/forgejo/forgejo/releases/download/v16.0.5/forgejo-16.0.5-linux-amd64")
        assertThat(release.zipUrl).isEqualTo("https://codeberg.org/forgejo/forgejo/archive/v16.0.5.zip")
        assertThat(release.tarUrl).isEqualTo("https://codeberg.org/forgejo/forgejo/archive/v16.0.5.tar.gz")
        assertThat(release.webUrl).isEqualTo("https://codeberg.org/forgejo/forgejo/releases/tag/v16.0.5")
        assertThat(releases.map { it.isLatest }.first()).isTrue()
        assertThat(releases.count { it.isLatest }).isEqualTo(1)
    }

    @Test
    fun a_release_that_hides_its_archives_offers_no_source() = runTest {
        val hidden = codeberg.fixture("releases.json").replace("\"hide_archive_links\":false", "\"hide_archive_links\":true")

        val release = with(codeberg) { api { json(hidden) } }.releases(null, forgejo).value().first()

        assertThat(release.zipUrl).isNull()
        assertThat(release.tarUrl).isNull()
    }

    @Test
    fun one_release_is_asked_for_by_its_tag_even_one_with_slashes() = runTest {
        val one = kotlinx.serialization.json.Json.parseToJsonElement(codeberg.fixture("releases.json")).let { (it as kotlinx.serialization.json.JsonArray).first().toString() }
        val api = with(codeberg) { api { json(one) } }

        val release = api.release(null, forgejo, "v16.0.5").value()
        api.release(null, forgejo, "v16.0/forgejo")

        assertThat(release.tag).isEqualTo("v16.0.5")
        assertThat(release.assets).isNotEmpty()
        assertThat(codeberg.requests.map { it.url.encodedPath }).containsExactly(
            "/api/v1/repos/forgejo/forgejo/releases/tags/v16.0.5", "/api/v1/repos/forgejo/forgejo/releases/tags/v16.0/forgejo",
        ).inOrder()
    }

    @Test
    fun a_further_page_of_issues_and_of_pull_requests_is_asked_for_by_its_number() = runTest {
        with(codeberg) { api { json(fixture("issues.json")) } }.issues(null, forgejo, IssueQuery(page = 3))
        assertThat(asked.parameters["page"]).isEqualTo("3")
        assertThat(asked.parameters["limit"]).isEqualTo("30")

        with(codeberg) { api { json(fixture("issues-pulls.json")) } }.pullRequests(null, forgejo, IssueQuery(open = false, page = 2))
        assertThat(asked.parameters["type"]).isEqualTo("pulls")
        assertThat(asked.parameters["page"]).isEqualTo("2")
    }

    @Test
    fun a_repository_with_releases_switched_off_says_so() = runTest {
        val with = with(codeberg) { api { json(fixture("repo.json")) } }.repo(null, forgejo).value()
        assertThat(with.listsReleases).isTrue()

        val without = with(codeberg) { api { json(fixture("repo.json").replace("\"has_releases\":true", "\"has_releases\":false")) } }.repo(null, forgejo).value()
        assertThat(without.listsReleases).isFalse()
    }

    @Test
    fun a_repository_says_whether_it_has_a_wiki_and_never_holds_discussions() = runTest {
        val without = with(codeberg) { api { json(fixture("repo.json")) } }.repo(null, forgejo).value()
        assertThat(without.hasWiki).isFalse()

        val with = with(codeberg) { api { json(fixture("repo.json").replace("\"has_wiki\":false", "\"has_wiki\":true")) } }.repo(null, forgejo).value()
        assertThat(with.hasWiki).isTrue()
        assertThat(with.hasDiscussions).isFalse()
    }

    @Test
    fun a_repository_nothing_was_pushed_to_says_so() = runTest {
        assertThat(with(codeberg) { api { json(fixture("repo.json")) } }.repo(null, forgejo).value().isEmpty).isFalse()
        val empty = with(codeberg) { api { json(fixture("repo.json").replace("\"empty\":false", "\"empty\":true")) } }.repo(null, forgejo).value()
        assertThat(empty.isEmpty).isTrue()
    }

    @Test
    fun languages_are_bytes_turned_into_shares() = runTest {
        val languages = with(codeberg) {
            api { path -> if (path.endsWith("/languages")) json("""{"Go":18410439,"go-html-template":2332759,"TypeScript":607109}""") else status(io.ktor.http.HttpStatusCode.NotFound) }
        }.languages(null, forgejo).value()

        assertThat(languages.map { it.name }).containsExactly("Go", "go-html-template", "TypeScript").inOrder()
    }

    private val foot = RepoId("dnkl", "foot", ForgeInstance.Codeberg)

    @Test
    fun a_wiki_lists_its_pages_without_the_sidebar_and_footer() = runTest {
        val asked = mutableListOf<String>()
        val pages = with(codeberg) { api { path -> asked += path; json(fixture("wiki_pages_foot.json")) } }.wikiPages(null, foot).value()

        assertThat(pages.map { it.title }).containsExactly("Home", "Joypixels", "Performance").inOrder()
        assertThat(pages.first().key).isEqualTo("Home")
        assertThat(asked.single()).isEqualTo("/api/v1/repos/dnkl/foot/wiki/pages")
    }

    @Test
    fun a_wiki_page_is_read_from_its_base64() = runTest {
        val asked = mutableListOf<String>()
        val page = with(codeberg) { api { path -> asked += path; json(fixture("wiki_page_foot_home.json")) } }.wikiPage(null, foot, "Home").value()

        assertThat(page.title).isEqualTo("Home")
        assertThat(page.body).startsWith("# Index\n\n1. [Troubleshooting](#troubleshooting)")
        assertThat(page.webUrl).isEqualTo("https://codeberg.org/dnkl/foot/wiki/Home")
        assertThat(asked.single()).isEqualTo("/api/v1/repos/dnkl/foot/wiki/page/Home")
    }

    @Test
    fun a_repository_without_a_wiki_has_no_page() = runTest {
        val none = with(codeberg) { api { json("""{"message":"The target couldn't be found.","url":"https://codeberg.org/api/swagger","errors":[]}""", io.ktor.http.HttpStatusCode.NotFound) } }

        assertThat((none.wikiPage(null, forgejo, "Home") as ForgeResult.Failure).error).isInstanceOf(fr.arthurbrugiere.forgeline.core.forge.ForgeError.Http::class.java)
    }

    @Test
    fun a_file_too_large_to_read_on_a_phone_says_so() = runTest {
        val api = with(codeberg) { ForgejoRepoApi(client { respond("x".repeat(fr.arthurbrugiere.forgeline.forge.common.MAX_FILE_TEXT_BYTES + 1)) }, ForgeInstance.Codeberg) }

        assertThat(api.fileText("tok", RepoId("ana", "big", ForgeInstance.Codeberg), "dump.sql", "main")).isEqualTo(ForgeResult.Failure(ForgeError.Http(413, "Too large to read")))
    }

    private fun committing(answer: suspend io.ktor.client.engine.mock.MockRequestHandleScope.(io.ktor.client.request.HttpRequestData) -> io.ktor.client.request.HttpResponseData) =
        ForgejoRepoApi(codeberg.client(answer), ForgeInstance.Codeberg)

    @Test
    fun an_edited_file_is_committed_over_its_current_version() = runTest {
        val api = with(codeberg) {
            committing { if (it.method == HttpMethod.Get) json("""{"name":"README.md","path":"README.md","sha":"abc123","type":"file"}""") else json("""{"content":{}}""") }
        }

        val result = api.commitFile("cb_token", forgejo, FileEdit("README.md", "forgejo", "hello", "Fix the intro"))

        assertThat(result).isEqualTo(ForgeResult.Success(Unit))
        assertThat(codeberg.requests.map { it.method to it.url.toString() }).containsExactly(
            HttpMethod.Get to "https://codeberg.org/api/v1/repos/forgejo/forgejo/contents/README.md?ref=forgejo",
            HttpMethod.Put to "https://codeberg.org/api/v1/repos/forgejo/forgejo/contents/README.md",
        ).inOrder()
        val encoded = Base64.getEncoder().encodeToString("hello".encodeToByteArray())
        assertThat((codeberg.requests.last().body as TextContent).text)
            .isEqualTo("""{"message":"Fix the intro","content":"$encoded","sha":"abc123","branch":"forgejo"}""")
    }

    @Test
    fun an_edit_on_a_new_branch_reads_the_file_where_the_branch_starts() = runTest {
        val api = with(codeberg) {
            committing { if (it.method == HttpMethod.Get) json("""{"name":"README.md","path":"docs/README.md","sha":"abc123","type":"file"}""") else json("""{"content":{}}""", HttpStatusCode.Created) }
        }

        val result = api.commitFile("cb_token", forgejo, FileEdit("docs/README.md", "edit-readme", "hello", "Fix", fromBranch = "forgejo"))

        assertThat(result).isEqualTo(ForgeResult.Success(Unit))
        assertThat(codeberg.requests.first().url.toString()).isEqualTo("https://codeberg.org/api/v1/repos/forgejo/forgejo/contents/docs/README.md?ref=forgejo")
        assertThat((codeberg.requests.last().body as TextContent).text).endsWith(""""sha":"abc123","branch":"forgejo","new_branch":"edit-readme"}""")
    }

    @Test
    fun a_file_that_cannot_be_read_is_not_committed() = runTest {
        val api = with(codeberg) { committing { status(HttpStatusCode.NotFound) } }

        val result = api.commitFile("cb_token", forgejo, FileEdit("gone.md", "forgejo", "hello", "Fix"))

        assertThat(result).isInstanceOf(ForgeResult.Failure::class.java)
        assertThat(codeberg.requests).hasSize(1)
    }

    @Test
    fun a_release_is_published_and_never_left_a_draft() = runTest {
        val api = with(codeberg) { api { json("""{"id":3,"tag_name":"v1.2.0","name":"Spring"}""", status = HttpStatusCode.Created) } }

        val tag = api.createRelease("cb_token", forgejo, ReleaseDraft("v1.2.0", "forgejo", "Spring", "Fixes", isPrerelease = false)).value()

        assertThat(tag).isEqualTo("v1.2.0")
        val request = codeberg.requests.single()
        assertThat(request.method).isEqualTo(HttpMethod.Post)
        assertThat(request.url.encodedPath).isEqualTo("/api/v1/repos/forgejo/forgejo/releases")
        assertThat((request.body as TextContent).text)
            .isEqualTo("""{"tag_name":"v1.2.0","target_commitish":"forgejo","name":"Spring","body":"Fixes","prerelease":false,"draft":false}""")
    }

    @Test
    fun a_release_forgejo_refuses_is_a_failure() = runTest {
        val result = with(codeberg) { api { status(HttpStatusCode.Forbidden) } }.createRelease("cb_token", forgejo, ReleaseDraft("v1.2.0", "forgejo"))

        assertThat(result).isInstanceOf(ForgeResult.Failure::class.java)
    }

    @Test
    fun a_release_is_edited_by_its_number_found_from_its_tag_and_deleted_by_its_tag() = runTest {
        val api = with(codeberg) {
            ForgejoRepoApi(client { request -> if (request.method == HttpMethod.Delete) status(HttpStatusCode.NoContent) else json("""{"id":3,"tag_name":"v1.2.0"}""") }, ForgeInstance.Codeberg)
        }

        api.updateRelease("cb_token", forgejo, ReleaseDraft("v1.2.0", "", "Spring", "Fixed notes", isPrerelease = true)).value()
        api.deleteRelease("cb_token", forgejo, "v1.2.0").value()

        assertThat(codeberg.requests.map { "${it.method.value} ${it.url.encodedPath}" }).containsExactly(
            "GET /api/v1/repos/forgejo/forgejo/releases/tags/v1.2.0",
            "PATCH /api/v1/repos/forgejo/forgejo/releases/3",
            "DELETE /api/v1/repos/forgejo/forgejo/releases/tags/v1.2.0",
        ).inOrder()
        assertThat((codeberg.requests[1].body as TextContent).text).isEqualTo("""{"name":"Spring","body":"Fixed notes","prerelease":true}""")
    }
}
