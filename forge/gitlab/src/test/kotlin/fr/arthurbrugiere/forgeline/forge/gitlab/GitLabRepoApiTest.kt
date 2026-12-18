package fr.arthurbrugiere.forgeline.forge.gitlab

import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.ConversationFilter
import fr.arthurbrugiere.forgeline.core.model.ConversationSort
import fr.arthurbrugiere.forgeline.core.model.FileEdit
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.IssueQuery
import fr.arthurbrugiere.forgeline.core.model.ReleaseDraft
import fr.arthurbrugiere.forgeline.core.model.RepoAccess
import fr.arthurbrugiere.forgeline.core.model.RepoFileType
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.RepoRights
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

class GitLabRepoApiTest {
    private val requests = java.util.concurrent.CopyOnWriteArrayList<HttpRequestData>()
    private val repo = RepoId("gitlab-org", "gitlab", ForgeInstance.GitLab)

    private fun MockRequestHandleScope.json(body: String, status: HttpStatusCode = HttpStatusCode.OK) =
        respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))

    private fun api(handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData) =
        GitLabRepoApi(gitlabHttpClient(MockEngine { requests += it; handler(it) }))

    private fun <T> ForgeResult<T>.value(): T = (this as ForgeResult.Success).value

    @Test
    fun what_the_account_may_do_comes_with_the_project() = runTest {
        val project = requireNotNull(javaClass.getResource("/gitlab/captured/project.json")).readText()
        val scratch = RepoId("RoiArthurB", "forgeline-scratch", ForgeInstance.GitLab)
        val api = api { request -> if (request.url.encodedPath.endsWith("/merge_requests")) json("[]") else json(project) }

        val (details, rights) = api.repoAndRights("tok", scratch).value()

        assertThat(details.id).isEqualTo(scratch)
        assertThat(rights).isEqualTo(RepoRights(RepoAccess.ADMIN))
        assertThat(requests.filterNot { it.url.encodedPath.endsWith("/merge_requests") }).hasSize(1)
        assertThat(api.repoAndRights(null, scratch).value().second).isNull()
    }

    @Test
    fun project_parses_details_and_handles_url_encoded_path() = runTest {
        val json = """
            {
                "id": 278964,
                "name": "gitlab",
                "path": "gitlab",
                "path_with_namespace": "gitlab-org/gitlab",
                "description": "GitLab CE and EE codebase",
                "default_branch": "master",
                "web_url": "https://gitlab.com/gitlab-org/gitlab",
                "star_count": 25000,
                "forks_count": 6000,
                "last_activity_at": "2026-10-02T12:00:00Z",
                "archived": false,
                "topics": ["devops", "git"],
                "tag_list": [],
                "jobs_enabled": true,
                "issues_enabled": true,
                "merge_requests_enabled": true,
                "open_issues_count": 4821
            }
        """.trimIndent()

        val details = api { request ->
            if (request.url.encodedPath.endsWith("/merge_requests")) {
                respond("[{}]", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType to listOf("application/json"), "X-Total" to listOf("1432")))
            } else {
                json(json)
            }
        }.repo(null, repo).value()
        assertThat(details.openIssues).isEqualTo(4821)
        assertThat(details.openPulls).isEqualTo(1432)
        val counted = requests.single { it.url.encodedPath.endsWith("/merge_requests") }
        assertThat(counted.url.parameters["state"]).isEqualTo("opened")
        assertThat(counted.url.parameters["per_page"]).isEqualTo("1")
        assertThat(details.id).isEqualTo(repo)
        assertThat(details.description).isEqualTo("GitLab CE and EE codebase")
        assertThat(details.defaultBranch).isEqualTo("master")
        assertThat(details.stars).isEqualTo(25000)
        assertThat(details.forks).isEqualTo(6000)
        assertThat(details.topics).containsExactly("devops", "git")
        assertThat(requests.first { !it.url.encodedPath.endsWith("/merge_requests") }.url.toString()).contains("gitlab-org%2Fgitlab")
    }

    @Test
    fun a_project_opens_without_a_count_when_its_merge_requests_cannot_be_counted() = runTest {
        val project = """{"id":1,"name":"gitlab","path":"gitlab","path_with_namespace":"gitlab-org/gitlab","web_url":"https://gitlab.com/gitlab-org/gitlab"}"""

        val details = api { request ->
            if (request.url.encodedPath.endsWith("/merge_requests")) json("{}", HttpStatusCode.Forbidden) else json(project)
        }.repo(null, repo).value()

        assertThat(details.id).isEqualTo(repo)
        assertThat(details.openPulls).isNull()
        assertThat(details.openIssues).isNull()
    }

    @Test
    fun a_fork_says_so_and_names_the_project_it_was_forked_from() = runTest {
        val fork = """{"id":2,"name":"gitlab","path":"gitlab","path_with_namespace":"someone/gitlab","web_url":"https://gitlab.com/someone/gitlab",""" +
            """"forked_from_project":{"id":1,"path":"gitlab","path_with_namespace":"gitlab-org/sub/gitlab"}}"""
        val plain = """{"id":1,"name":"gitlab","path":"gitlab","path_with_namespace":"gitlab-org/gitlab","web_url":"https://gitlab.com/gitlab-org/gitlab"}"""

        val forked = api { request -> if (request.url.encodedPath.endsWith("/merge_requests")) json("[]") else json(fork) }.repo(null, RepoId("someone", "gitlab", ForgeInstance.GitLab)).value()
        val original = api { request -> if (request.url.encodedPath.endsWith("/merge_requests")) json("[]") else json(plain) }.repo(null, repo).value()

        assertThat(forked.isFork).isTrue()
        assertThat(forked.parent).isEqualTo(RepoId("gitlab-org/sub", "gitlab", ForgeInstance.GitLab))
        assertThat(original.isFork).isFalse()
        assertThat(original.parent).isNull()
    }

    @Test
    fun branches_and_tags_are_fetched_and_sorted() = runTest {
        val api = api { req ->
            if (req.url.encodedPath.endsWith("/branches")) {
                json("""[{"name": "main", "default": true}, {"name": "feature", "default": false}]""")
            } else {
                json("""[{"name": "v1.0.0"}, {"name": "v2.0.0"}]""")
            }
        }

        val refs = api.refs(null, repo).value()
        assertThat(refs.branches).containsExactly("feature", "main").inOrder()
        assertThat(refs.tags).containsExactly("v2.0.0", "v1.0.0").inOrder()
    }

    @Test
    fun releases_come_a_page_at_a_time() = runTest {
        val api = api {
            respond(
                """[{"tag_name":"v17.0.0","name":"GitLab 17.0","released_at":"2026-05-16T00:00:00Z"}]""",
                HttpStatusCode.OK,
                headersOf(HttpHeaders.ContentType to listOf("application/json"), "X-Next-Page" to listOf("3")),
            )
        }

        val page = api.releasePage(null, repo, 2).value()

        assertThat(page.releases.map { it.tag }).containsExactly("v17.0.0")
        assertThat(page.nextPage).isEqualTo(3)
        assertThat(requests.single().url.parameters["page"]).isEqualTo("2")
        assertThat(requests.single().url.parameters["per_page"]).isEqualTo("50")
    }

    @Test
    fun forks_are_listed_most_starred_first_a_page_at_a_time() = runTest {
        val api = api {
            respond(
                """[{"id":9,"name":"gitlab","path":"gitlab","path_with_namespace":"ana/gitlab","web_url":"https://gitlab.com/ana/gitlab","star_count":4}]""",
                HttpStatusCode.OK,
                headersOf(HttpHeaders.ContentType to listOf("application/json"), "X-Next-Page" to listOf("2")),
            )
        }

        val page = api.forks(null, repo, 1).value()

        assertThat(page.repos.map { it.id to it.stars }).containsExactly(RepoId("ana", "gitlab", ForgeInstance.GitLab) to 4)
        assertThat(page.nextPage).isEqualTo(2)
        assertThat(requests.single().url.encodedPath).isEqualTo("/api/v4/projects/gitlab-org%2Fgitlab/forks")
        assertThat(requests.single().url.parameters["order_by"]).isEqualTo("star_count")
    }

    @Test
    fun directory_tree_is_listed() = runTest {
        val json = """
            [
                {"id": "1", "name": "src", "type": "tree", "path": "src"},
                {"id": "2", "name": "README.md", "type": "blob", "path": "README.md"}
            ]
        """.trimIndent()

        val files = api { json(json) }.contents(null, repo, "", "main").value()
        assertThat(files).hasSize(2)
        assertThat(files[0].name).isEqualTo("src")
        assertThat(files[0].type).isEqualTo(RepoFileType.DIR)
        assertThat(files[1].name).isEqualTo("README.md")
        assertThat(files[1].type).isEqualTo(RepoFileType.FILE)
    }

    @Test
    fun raw_file_content_is_returned() = runTest {
        val content = api { respond("hello world", HttpStatusCode.OK) }.fileText(null, repo, "README.md", "main").value()
        assertThat(content).isEqualTo("hello world")
    }

    @Test
    fun issues_are_mapped_to_summary() = runTest {
        val json = """
            [
                {
                    "id": 101,
                    "iid": 1,
                    "project_id": 278964,
                    "title": "Bug in pipeline",
                    "state": "opened",
                    "created_at": "2026-10-01T10:00:00Z",
                    "user_notes_count": 3,
                    "labels": ["bug", "ci"]
                }
            ]
        """.trimIndent()

        val issues = api { json(json) }.issues(null, repo, IssueQuery(open = true)).value()
        assertThat(issues).hasSize(1)
        assertThat(issues[0].number).isEqualTo(1)
        assertThat(issues[0].title).isEqualTo("Bug in pipeline")
        assertThat(issues[0].isPullRequest).isFalse()
        assertThat(issues[0].labels.map { it.name }).containsExactly("bug", "ci")
    }

    @Test
    fun merge_requests_are_mapped_to_summary() = runTest {
        val json = """
            [
                {
                    "id": 201,
                    "iid": 42,
                    "project_id": 278964,
                    "title": "Draft: Add GitLab support",
                    "state": "opened",
                    "created_at": "2026-10-02T10:00:00Z",
                    "user_notes_count": 5,
                    "draft": true,
                    "labels": ["feature"]
                }
            ]
        """.trimIndent()

        val prs = api { json(json) }.pullRequests(null, repo, IssueQuery(open = true)).value()
        assertThat(prs).hasSize(1)
        assertThat(prs[0].number).isEqualTo(42)
        assertThat(prs[0].title).isEqualTo("Draft: Add GitLab support")
        assertThat(prs[0].isPullRequest).isTrue()
        assertThat(prs[0].isDraft).isTrue()
    }

    @Test
    fun issues_and_merge_requests_are_ordered_as_asked() = runTest {
        val api = api { request ->
            when {
                request.url.encodedPath.endsWith("/merge_requests") && request.url.parameters["state"] == "merged" -> json(
                    """[{"id":1,"project_id":9,"iid":1,"title":"Old","state":"merged","created_at":"2026-01-01T00:00:00Z","updated_at":"2026-06-01T00:00:00Z"}]""",
                )
                request.url.encodedPath.endsWith("/merge_requests") -> json(
                    """[{"id":2,"project_id":9,"iid":2,"title":"New","state":"closed","created_at":"2026-03-01T00:00:00Z","updated_at":"2026-03-02T00:00:00Z"}]""",
                )
                else -> json("[]")
            }
        }
        assertThat(api.conversationSorts).containsExactly(ConversationSort.NEWEST, ConversationSort.OLDEST, ConversationSort.RECENTLY_UPDATED).inOrder()

        api.issues(null, repo, IssueQuery(sort = ConversationSort.RECENTLY_UPDATED))
        assertThat(requests.last().url.parameters["order_by"] to requests.last().url.parameters["sort"]).isEqualTo("updated_at" to "desc")

        val oldest = api.pullRequests(null, repo, IssueQuery(open = false, sort = ConversationSort.OLDEST)).value()
        val updated = api.pullRequests(null, repo, IssueQuery(open = false, sort = ConversationSort.RECENTLY_UPDATED)).value()

        assertThat(oldest.map { it.number }).containsExactly(1, 2).inOrder()
        assertThat(updated.map { it.number }).containsExactly(1, 2).inOrder()
        assertThat(api.pullRequests(null, repo, IssueQuery(open = false)).value().map { it.number }).containsExactly(2, 1).inOrder()
        assertThat(requests.last().url.parameters["order_by"] to requests.last().url.parameters["sort"]).isEqualTo("created_at" to "desc")
    }

    @Test
    fun issues_and_merge_requests_are_filtered_by_label_author_and_assignee() = runTest {
        val api = api { json("[]") }
        assertThat(api.conversationFilters).containsExactlyElementsIn(ConversationFilter.entries)

        api.issues(null, repo, IssueQuery(label = "type::bug", author = "octocat", assignee = "hubot"))
        assertThat(requests.last().url.parameters["labels"]).isEqualTo("type::bug")
        assertThat(requests.last().url.parameters["author_username"]).isEqualTo("octocat")
        assertThat(requests.last().url.parameters["assignee_username"]).isEqualTo("hubot")

        requests.clear()
        api.pullRequests(null, repo, IssueQuery(open = false, author = "octocat"))
        assertThat(requests.map { it.url.parameters["author_username"] }).containsExactly("octocat", "octocat")
        assertThat(requests.map { it.url.parameters["labels"] }).containsExactly(null, null)
    }

    @Test
    fun a_further_page_of_issues_and_of_merge_requests_is_asked_for_by_its_number() = runTest {
        api { json("[]") }.issues(null, repo, IssueQuery(page = 3))
        assertThat(requests.last().url.parameters["page"]).isEqualTo("3")
        assertThat(requests.last().url.parameters["per_page"]).isEqualTo("30")

        requests.clear()
        api { json("[]") }.pullRequests(null, repo, IssueQuery(open = false, page = 2))
        assertThat(requests.map { it.url.parameters["page"] }).containsExactly("2", "2")
    }

    @Test
    fun a_project_says_whether_its_wiki_is_switched_on() = runTest {
        fun project(wiki: String) = """{"id":1,"name":"gitlab","path":"gitlab","path_with_namespace":"gitlab-org/gitlab","web_url":"https://gitlab.com/gitlab-org/gitlab"$wiki}"""

        assertThat(api { json(project(""","wiki_enabled":true""")) }.repo(null, repo).value().hasWiki).isTrue()
        assertThat(api { json(project(""","wiki_enabled":false""")) }.repo(null, repo).value().hasWiki).isFalse()
        assertThat(api { json(project("")) }.repo(null, repo).value().hasWiki).isFalse()
    }

    @Test
    fun a_project_nothing_was_pushed_to_says_so() = runTest {
        fun project(empty: String) = """{"id":1,"name":"gitlab","path":"gitlab","path_with_namespace":"gitlab-org/gitlab","web_url":"https://gitlab.com/gitlab-org/gitlab"$empty}"""

        assertThat(api { json(project(""","empty_repo":true""")) }.repo(null, repo).value().isEmpty).isTrue()
        assertThat(api { json(project(""","empty_repo":false""")) }.repo(null, repo).value().isEmpty).isFalse()
        assertThat(api { json(project("")) }.repo(null, repo).value().isEmpty).isFalse()
    }

    @Test
    fun a_project_shows_its_own_avatar_before_its_group_s() = runTest {
        fun project(avatars: String) = """{"id":1,"name":"gitlab","path":"gitlab","path_with_namespace":"gitlab-org/gitlab","web_url":"https://gitlab.com/gitlab-org/gitlab"$avatars}"""
        val own = ""","avatar_url":"https://gitlab.com/uploads/-/system/project/avatar/1/logo.png""""
        val group = ""","namespace":{"kind":"group","avatar_url":"/uploads/-/system/group/avatar/9/group.png"}"""

        assertThat(api { json(project(own + group)) }.repo(null, repo).value().ownerAvatarUrl).isEqualTo("https://gitlab.com/uploads/-/system/project/avatar/1/logo.png")
        assertThat(api { json(project(""","avatar_url":null""" + group)) }.repo(null, repo).value().ownerAvatarUrl).isEqualTo("https://gitlab.com/uploads/-/system/group/avatar/9/group.png")
        assertThat(api { json(project("")) }.repo(null, repo).value().ownerAvatarUrl).isNull()
    }

    @Test
    fun languages_come_as_percentages_and_are_shares_all_the_same() = runTest {
        val languages = api { json("""{"Go":98.46,"Shell":0.83,"Makefile":0.44,"HCL":0.13,"PowerShell":0.06}""") }.languages(null, repo).value()

        assertThat(requests.single().url.encodedPath).isEqualTo("/api/v4/projects/gitlab-org%2Fgitlab/languages")
        assertThat(languages.first().name).isEqualTo("Go")
        assertThat(languages.first().share).isWithin(1e-3).of(0.9846)
    }

    private val fdroid = RepoId("fdroid", "wiki", ForgeInstance.GitLab)

    private fun captured(name: String) = requireNotNull(javaClass.getResource("/gitlab/captured/$name")).readText()

    @Test
    fun a_wiki_lists_its_pages_by_slug_and_opens_on_home() = runTest {
        val api = api { json(captured("wiki_pages_fdroid.json")) }

        val pages = api.wikiPages("tok", fdroid).value()

        assertThat(api.wikiHome).isEqualTo("home")
        assertThat(pages).hasSize(10)
        assertThat(pages[3].key).isEqualTo("Build-System/Buildserver")
        assertThat(pages[3].title).isEqualTo("Buildserver")
        assertThat(requests.single().url.encodedPath).isEqualTo("/api/v4/projects/fdroid%2Fwiki/wikis")
    }

    @Test
    fun a_wiki_page_s_slug_is_asked_for_as_one_segment() = runTest {
        val page = api { json(captured("wiki_page_fdroid_home.json")) }.wikiPage("tok", fdroid, "Build-System/CI").value()

        assertThat(page.body).startsWith("Welcome to the F-Droid wiki!\n\n\n# Getting edit access")
        assertThat(page.body).doesNotContain("\r")
        assertThat(page.webUrl).isEqualTo("https://gitlab.com/fdroid/wiki/-/wikis/home")
        assertThat(requests.single().url.encodedPath).isEqualTo("/api/v4/projects/fdroid%2Fwiki/wikis/Build-System%2FCI")
    }

    @Test
    fun a_file_too_large_to_read_on_a_phone_says_so() = runTest {
        val client = gitlabHttpClient(io.ktor.client.engine.mock.MockEngine { respond("x".repeat(fr.arthurbrugiere.forgeline.forge.common.MAX_FILE_TEXT_BYTES + 1)) })

        assertThat(GitLabRepoApi(client).fileText("tok", RepoId("acme", "big", ForgeInstance.GitLab), "dump.sql", "main"))
            .isEqualTo(ForgeResult.Failure(ForgeError.Http(413, "Too large to read")))
    }

    @Test
    fun an_edited_file_is_committed_in_one_call() = runTest {
        val api = api { json("""{"file_path":"docs/README.md","branch":"master"}""") }

        val result = api.commitFile("tok", repo, FileEdit("docs/README.md", "master", "hello\n", "Fix the intro"))

        assertThat(result).isEqualTo(ForgeResult.Success(Unit))
        val request = requests.single()
        assertThat(request.method).isEqualTo(HttpMethod.Put)
        assertThat(request.url.toString()).isEqualTo("https://gitlab.com/api/v4/projects/gitlab-org%2Fgitlab/repository/files/docs%2FREADME.md")
        assertThat((request.body as TextContent).text).isEqualTo("""{"branch":"master","content":"hello\n","commit_message":"Fix the intro"}""")
    }

    @Test
    fun an_edit_on_a_new_branch_names_where_it_starts() = runTest {
        val api = api { json("""{"file_path":"README.md","branch":"edit-readme"}""") }

        api.commitFile("tok", repo, FileEdit("README.md", "edit-readme", "hello", "Fix", fromBranch = "master"))

        assertThat((requests.single().body as TextContent).text).isEqualTo("""{"branch":"edit-readme","start_branch":"master","content":"hello","commit_message":"Fix"}""")
    }

    @Test
    fun a_refused_commit_says_why() = runTest {
        val api = api { json("""{"message":"You are not allowed to push into this branch"}""", HttpStatusCode.Forbidden) }

        val result = api.commitFile("tok", repo, FileEdit("README.md", "master", "hello", "Fix"))

        assertThat((result as ForgeResult.Failure).error).isInstanceOf(ForgeError.Http::class.java)
    }

    @Test
    fun a_release_is_published_with_its_tag_made_from_the_chosen_ref() = runTest {
        val api = api { json("""{"tag_name":"v1.2.0","name":"Spring","description":"Fixes"}""", status = HttpStatusCode.Created) }

        val tag = api.createRelease("tok", repo, ReleaseDraft("v1.2.0", "master", "Spring", "Fixes", isPrerelease = true)).value()

        assertThat(tag).isEqualTo("v1.2.0")
        val request = requests.single()
        assertThat(request.method).isEqualTo(HttpMethod.Post)
        assertThat(request.url.encodedPath).endsWith("/releases")
        assertThat(request.url.toString()).contains("gitlab-org%2Fgitlab")
        assertThat((request.body as TextContent).text)
            .isEqualTo("""{"tag_name":"v1.2.0","ref":"master","name":"Spring","description":"Fixes"}""")
    }

    @Test
    fun a_release_gitlab_refuses_is_a_failure() = runTest {
        val result = api { json("""{"message":"Release already exists"}""", status = HttpStatusCode.Conflict) }
            .createRelease("tok", repo, ReleaseDraft("v1.2.0", "master"))

        assertThat(result).isInstanceOf(ForgeResult.Failure::class.java)
    }

    @Test
    fun a_release_is_edited_and_deleted_by_its_tag() = runTest {
        val api = api { request -> if (request.method == HttpMethod.Delete) json("{}") else json("""{"tag_name":"v1.2.0"}""") }

        api.updateRelease("tok", repo, ReleaseDraft("v1.2.0", "", "Spring", "Fixed notes", isPrerelease = true)).value()
        api.deleteRelease("tok", repo, "v1.2.0").value()

        assertThat(requests.map { it.method }).containsExactly(HttpMethod.Put, HttpMethod.Delete).inOrder()
        assertThat(requests.map { it.url.encodedPath }).containsExactly(
            "/api/v4/projects/gitlab-org%2Fgitlab/releases/v1.2.0",
            "/api/v4/projects/gitlab-org%2Fgitlab/releases/v1.2.0",
        )
        assertThat((requests[0].body as TextContent).text).isEqualTo("""{"name":"Spring","description":"Fixed notes"}""")
    }
}
