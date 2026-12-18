package fr.arthurbrugiere.forgeline.forge.gitlab

import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.NewRepo
import fr.arthurbrugiere.forgeline.core.model.Relation
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.RepoOrder
import fr.arthurbrugiere.forgeline.core.model.WatchLevel
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import org.junit.Test

class GitLabUserApiTest {
    private val requests = java.util.concurrent.CopyOnWriteArrayList<HttpRequestData>()
    private val repo = RepoId("gitlab-org", "gitlab", ForgeInstance.GitLab)

    private fun MockRequestHandleScope.json(body: String, status: HttpStatusCode = HttpStatusCode.OK) =
        respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))

    private fun userApi(handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData) =
        GitLabUserApi(gitlabHttpClient(MockEngine { requests += it; handler(it) }))

    private fun starApi(handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData) =
        GitLabStarApi(gitlabHttpClient(MockEngine { requests += it; handler(it) }))

    private fun <T> ForgeResult<T>.value(): T = (this as ForgeResult.Success).value

    @Test
    fun a_profile_s_projects_come_a_page_at_a_time_in_the_order_asked() = runTest {
        val api = userApi { request ->
            if (request.url.encodedPath.startsWith("/api/v4/users/")) {
                json("""{"message":"404 User Not Found"}""", HttpStatusCode.NotFound)
            } else {
                respond(
                    """[{"id":9,"name":"gitlab","path":"gitlab","path_with_namespace":"gitlab-org/gitlab","web_url":"https://gitlab.com/gitlab-org/gitlab","star_count":4}]""",
                    HttpStatusCode.OK,
                    headersOf(HttpHeaders.ContentType to listOf("application/json"), "X-Next-Page" to listOf("2")),
                )
            }
        }

        val page = api.repoPage(null, "gitlab-org", mine = false, organization = false, order = RepoOrder.MOST_STARS, page = 1).value()

        assertThat(page.repos.map { it.id.fullName }).containsExactly("gitlab-org/gitlab")
        assertThat(page.nextPage).isEqualTo(2)
        assertThat(requests.map { it.url.encodedPath }).containsExactly("/api/v4/users/gitlab-org/projects", "/api/v4/groups/gitlab-org/projects").inOrder()
        assertThat(requests.last().url.parameters["order_by"]).isEqualTo("star_count")
        assertThat(requests.last().url.parameters["sort"]).isEqualTo("desc")
    }

    @Test
    fun a_group_s_projects_are_asked_of_the_group_alone_by_the_path_shown() = runTest {
        val api = userApi { json("[]") }

        api.repoPage(null, "gitlab-org", mine = false, organization = true, order = RepoOrder.NAME, page = 3)

        val request = requests.single()
        assertThat(request.url.encodedPath).isEqualTo("/api/v4/groups/gitlab-org/projects")
        assertThat(request.url.parameters["order_by"]).isEqualTo("path")
        assertThat(request.url.parameters["sort"]).isEqualTo("asc")
        assertThat(request.url.parameters["page"]).isEqualTo("3")
    }

    @Test
    fun followers_and_following_are_read_a_page_at_a_time_by_the_person_s_id() = runTest {
        val api = userApi { request ->
            when {
                request.url.encodedPath.endsWith("/followers") -> respond(
                    """[{"id":7,"username":"ada","avatar_url":"https://gitlab.com/ada.png"}]""",
                    HttpStatusCode.OK,
                    headersOf(HttpHeaders.ContentType to listOf("application/json"), "X-Next-Page" to listOf("3")),
                )
                request.url.encodedPath.endsWith("/following") -> json("[]")
                else -> json("""[{"id":123,"username":"tanuki"}]""")
            }
        }

        val followers = api.people(null, "tanuki", Relation.FOLLOWERS, 2).value()
        val following = api.people(null, "tanuki", Relation.FOLLOWING, 1).value()

        assertThat(followers.people.map { it.login to it.forge }).containsExactly("ada" to ForgeInstance.GitLab)
        assertThat(followers.nextPage).isEqualTo(3)
        assertThat(following.people).isEmpty()
        assertThat(following.nextPage).isNull()
        assertThat(requests.map { it.url.encodedPath }.filter { it.contains("/123/") }).containsExactly("/api/v4/users/123/followers", "/api/v4/users/123/following").inOrder()
    }

    @Test
    fun a_project_s_starrers_are_read_a_page_at_a_time_and_it_lists_no_contributors() = runTest {
        val api = userApi {
            respond(
                """[{"starred_since":"2026-11-01T10:00:00Z","user":{"id":7,"username":"ada","avatar_url":"https://gitlab.com/ada.png"}}]""",
                HttpStatusCode.OK,
                headersOf(HttpHeaders.ContentType to listOf("application/json"), "X-Next-Page" to listOf("2")),
            )
        }
        val repo = fr.arthurbrugiere.forgeline.core.model.RepoId("gitlab-org", "gitlab-runner", ForgeInstance.GitLab)

        val stars = api.repoPeople(null, repo, Relation.STARGAZERS, 1).value()
        val contributors = api.repoPeople(null, repo, Relation.CONTRIBUTORS, 1)

        assertThat(stars.people.map { it.login to it.avatarUrl }).containsExactly("ada" to "https://gitlab.com/ada.png")
        assertThat(stars.nextPage).isEqualTo(2)
        assertThat(contributors).isEqualTo(ForgeResult.Failure(fr.arthurbrugiere.forgeline.core.forge.ForgeError.Unsupported))
        assertThat(requests.map { it.url.encodedPath }).containsExactly("/api/v4/projects/gitlab-org%2Fgitlab-runner/starrers")
    }

    @Test
    fun a_group_has_no_followers_to_list() = runTest {
        val result = userApi { json("[]") }.people(null, "gitlab-org", Relation.FOLLOWERS, 1)

        assertThat(result).isEqualTo(ForgeResult.Failure(fr.arthurbrugiere.forgeline.core.forge.ForgeError.Unsupported))
    }

    @Test
    fun fetches_user_profile() = runTest {
        val userJson = """
            [
                {
                    "id": 123,
                    "username": "tanuki",
                    "name": "Tanuki GitLab",
                    "avatar_url": "https://gitlab.com/avatar.png",
                    "bio": "GitLab mascot",
                    "location": "Remote",
                    "followers": 100,
                    "following": 50,
                    "created_at": "2020-01-01T00:00:00Z"
                }
            ]
        """.trimIndent()

        val api = userApi { req ->
            if (req.url.encodedPath.endsWith("/projects")) {
                respond("[]", HttpStatusCode.OK, headersOf("X-Total" to listOf("12")))
            } else {
                json(userJson)
            }
        }

        val profile = api.user(null, "tanuki").value()
        assertThat(profile.login).isEqualTo("tanuki")
        assertThat(profile.name).isEqualTo("Tanuki GitLab")
        assertThat(profile.bio).isEqualTo("GitLab mascot")
        assertThat(profile.publicRepos).isEqualTo(12)
        assertThat(profile.isOrganization).isFalse()
    }

    @Test
    fun a_person_s_pronouns_and_status_are_read_with_their_profile() = runTest {
        val api = userApi { req ->
            when {
                req.url.encodedPath.endsWith("/projects") -> respond("[]", HttpStatusCode.OK, headersOf("X-Total" to listOf("0")))
                req.url.encodedPath == "/api/v4/users/123/status" -> json("""{"emoji":"coffee","message":"On a break","availability":"busy","clear_status_at":null}""")
                req.url.encodedPath == "/api/v4/users/123" -> json("""{"id":123,"username":"tanuki","pronouns":"they/them"}""")
                else -> json("""[{"id":123,"username":"tanuki"}]""")
            }
        }

        val profile = api.user(null, "tanuki").value()

        assertThat(profile.pronouns).isEqualTo("they/them")
        assertThat(profile.status).isEqualTo(fr.arthurbrugiere.forgeline.core.model.OwnerStatus(":coffee:", "On a break", busy = true))
    }

    @Test
    fun an_empty_status_is_no_status() = runTest {
        val api = userApi { req ->
            when {
                req.url.encodedPath.endsWith("/projects") -> respond("[]", HttpStatusCode.OK, headersOf("X-Total" to listOf("0")))
                req.url.encodedPath == "/api/v4/users/123/status" -> json("""{"emoji":null,"message":"","availability":"not_set"}""")
                req.url.encodedPath == "/api/v4/users/123" -> json("""{"id":123,"username":"tanuki","pronouns":""}""")
                else -> json("""[{"id":123,"username":"tanuki"}]""")
            }
        }

        val profile = api.user(null, "tanuki").value()

        assertThat(profile.pronouns).isNull()
        assertThat(profile.status).isNull()
    }

    @Test
    fun a_person_s_full_profile_and_links_come_from_their_id() = runTest {
        val api = userApi { req ->
            when {
                req.url.encodedPath.endsWith("/projects") -> respond("[]", HttpStatusCode.OK, headersOf("X-Total" to listOf("3")))
                req.url.encodedPath == "/api/v4/users/123" -> json(
                    """{"id":123,"username":"tanuki","name":"Tanuki","bio":"GitLab mascot","website_url":"https://tanuki.dev","organization":"GitLab",""" +
                        """"public_email":"tanuki@example.org","twitter":"tanuki","linkedin":"","discord":"81384788765712384","github":"tanuki-gh"}""",
                )
                else -> json("""[{"id":123,"username":"tanuki","name":"Tanuki"}]""")
            }
        }

        val profile = api.user("tok", "tanuki").value()

        assertThat(profile.bio).isEqualTo("GitLab mascot")
        assertThat(profile.company).isEqualTo("GitLab")
        assertThat(profile.website).isEqualTo("https://tanuki.dev")
        assertThat(profile.links.map { it.kind to it.url }).containsExactly(
            fr.arthurbrugiere.forgeline.core.model.LinkKind.EMAIL to "mailto:tanuki@example.org",
            fr.arthurbrugiere.forgeline.core.model.LinkKind.X to "https://x.com/tanuki",
            fr.arthurbrugiere.forgeline.core.model.LinkKind.GITHUB to "https://github.com/tanuki-gh",
            fr.arthurbrugiere.forgeline.core.model.LinkKind.DISCORD to "https://discord.com/users/81384788765712384",
        ).inOrder()
    }

    @Test
    fun fetches_group_profile_when_user_not_found() = runTest {
        val api = userApi { req ->
            if (req.url.encodedPath == "/api/v4/users") {
                json("[]")
            } else if (req.url.encodedPath.endsWith("/projects")) {
                respond("[]", HttpStatusCode.OK, headersOf("X-Total" to listOf("45")))
            } else {
                json(
                    """
                    {
                        "id": 999,
                        "name": "GitLab Org",
                        "path": "gitlab-org",
                        "full_path": "gitlab-org",
                        "description": "GitLab organization",
                        "avatar_url": "https://gitlab.com/org.png"
                    }
                    """.trimIndent()
                )
            }
        }

        val profile = api.user(null, "gitlab-org").value()
        assertThat(profile.login).isEqualTo("gitlab-org")
        assertThat(profile.name).isEqualTo("GitLab Org")
        assertThat(profile.isOrganization).isTrue()
        assertThat(profile.publicRepos).isEqualTo(45)
    }

    @Test
    fun follows_and_unfollows_user() = runTest {
        val api = userApi { req ->
            if (req.url.encodedPath == "/api/v4/users") {
                json("""[{"id": 123, "username": "tanuki"}]""")
            } else {
                json("""{"id": 123}""")
            }
        }

        val followRes = api.setFollowing("token", "tanuki", true)
        assertThat(followRes).isInstanceOf(ForgeResult.Success::class.java)
        assertThat(requests.last().url.encodedPath).isEqualTo("/api/v4/users/123/follow")

        val unfollowRes = api.setFollowing("token", "tanuki", false)
        assertThat(unfollowRes).isInstanceOf(ForgeResult.Success::class.java)
        assertThat(requests.last().url.encodedPath).isEqualTo("/api/v4/users/123/unfollow")
    }

    @Test
    fun checks_starred_status() = runTest {
        val json = """
            [
                {
                    "id": 278964,
                    "name": "gitlab",
                    "path": "gitlab",
                    "path_with_namespace": "gitlab-org/gitlab",
                    "web_url": "https://gitlab.com/gitlab-org/gitlab"
                }
            ]
        """.trimIndent()

        val api = starApi { json(json) }
        val status = api.starredStatus("token", listOf(repo)).value()
        assertThat(status[repo]).isTrue()
    }

    @Test
    fun stars_and_unstars_project() = runTest {
        val api = starApi { json("""{"id": 278964, "star_count": 25001}""") }

        val starRes = api.setStarred("token", repo, true)
        assertThat(starRes).isInstanceOf(ForgeResult.Success::class.java)
        assertThat(requests[0].method).isEqualTo(HttpMethod.Post)
        assertThat(requests[0].url.encodedPath).contains("/star")

        val unstarRes = api.setStarred("token", repo, false)
        assertThat(unstarRes).isInstanceOf(ForgeResult.Success::class.java)
        assertThat(requests[1].method).isEqualTo(HttpMethod.Post)
        assertThat(requests[1].url.encodedPath).contains("/unstar")
    }

    @Test
    fun a_project_is_watched_only_when_it_notifies_of_everything() = runTest {
        assertThat(starApi { json("""{"level":"watch"}""") }.isWatching("token", repo).value()).isTrue()
        assertThat(starApi { json("""{"level":"global"}""") }.isWatching("token", repo).value()).isFalse()
        assertThat(starApi { json("""{"level":"participating"}""") }.isWatching("token", repo).value()).isFalse()

        assertThat(requests.last().url.encodedPath).endsWith("/notification_settings")
    }

    @Test
    fun watching_sets_the_level_and_no_longer_watching_gives_it_back_to_the_account_s_setting() = runTest {
        val api = starApi { json("""{"level":"watch"}""") }

        assertThat(api.setWatching("token", repo, true)).isEqualTo(ForgeResult.Success(Unit))
        assertThat(api.setWatching("token", repo, false)).isEqualTo(ForgeResult.Success(Unit))

        assertThat(requests.map { it.method }.distinct()).containsExactly(HttpMethod.Put)
        assertThat(requests.map { (it.body as io.ktor.http.content.TextContent).text })
            .containsExactly("""{"level":"watch"}""", """{"level":"global"}""").inOrder()
    }

    @Test
    fun a_fork_says_where_the_copy_is_even_in_a_subgroup() = runTest {
        val fork = starApi { json("""{"id":9,"name":"tool","path":"tool","path_with_namespace":"me/sub/tool","web_url":"https://gitlab.com/me/sub/tool"}""") }
            .fork("token", repo).value()

        assertThat(fork).isEqualTo(RepoId("me/sub", "tool", repo.forge))
        assertThat(requests.single().method).isEqualTo(HttpMethod.Post)
        assertThat(requests.single().url.encodedPath).endsWith("/fork")
    }

    @Test
    fun every_project_one_is_a_member_of_and_one_s_groups() = runTest {
        val project = """{"id":1,"name":"runner","path":"runner","path_with_namespace":"acme/runner","web_url":"https://gitlab.com/acme/runner","visibility":"private","namespace":{"kind":"group"}}"""
        val api = userApi { req ->
            when (req.url.encodedPath) {
                "/api/v4/projects" -> respond("[$project]", HttpStatusCode.OK, headersOf(io.ktor.http.HttpHeaders.ContentType to listOf("application/json"), "X-Total-Pages" to listOf("1")))
                else -> json("""[{"id":7,"name":"Acme","path":"acme","full_path":"acme"}]""")
            }
        }

        val repos = api.reachableRepos("tok").value()
        val groups = api.organizations("tok").value()

        assertThat(requests.first().url.parameters["membership"]).isEqualTo("true")
        assertThat(repos.single().id.fullName).isEqualTo("acme/runner")
        assertThat(repos.single().isPrivate).isTrue()
        assertThat(repos.single().ownerIsOrganization).isTrue()
        assertThat(groups.single().login).isEqualTo("acme")
    }

    @Test
    fun contributions_read_from_the_profile_s_own_calendar() = runTest {
        val contributions = userApi { json("""{"2026-10-26": 14, "2026-10-27": 3}""") }.contributions(null, "dzaporozhets").value()

        assertThat(contributions.total).isEqualTo(17)
        assertThat(requests.single().url.toString()).isEqualTo("https://gitlab.com/users/dzaporozhets/calendar.json")
    }

    @Test
    fun a_page_of_reachable_repositories_that_fails_fails_them_all_rather_than_pass_for_the_whole() = runTest {
        val api = userApi { request ->
            if (request.url.parameters["page"] == "1") {
                respond("[]", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType to listOf("application/json"), "X-Total-Pages" to listOf("2"), HttpHeaders.Link to listOf("""<https://gitlab.com/api/v4/projects?page=2>; rel="last"""")))
            } else {
                respond("{}", HttpStatusCode.BadGateway)
            }
        }

        assertThat(api.reachableRepos("tok")).isInstanceOf(ForgeResult.Failure::class.java)
    }

    @Test
    fun each_gitlab_notification_level_reads_as_a_watch_level() = runTest {
        val read = mapOf(
            "watch" to WatchLevel.WATCHING,
            "participating" to WatchLevel.PARTICIPATING,
            "mention" to WatchLevel.MENTIONS,
            "global" to WatchLevel.DEFAULT,
            "disabled" to WatchLevel.IGNORING,
            "custom" to WatchLevel.CUSTOM,
        )
        for ((level, expected) in read) {
            assertThat(starApi { json("""{"level":"$level"}""") }.watchLevel("token", repo).value()).isEqualTo(expected)
        }
    }

    @Test
    fun a_watch_level_is_put_as_the_project_s_notification_level() = runTest {
        val api = starApi { json("""{"level":"mention"}""") }

        for (level in api.watchLevels) assertThat(api.setWatchLevel("token", repo, level)).isEqualTo(ForgeResult.Success(Unit))

        assertThat(requests.map { it.method }.distinct()).containsExactly(HttpMethod.Put)
        assertThat(requests.map { (it.body as io.ktor.http.content.TextContent).text }).containsExactly(
            """{"level":"global"}""", """{"level":"participating"}""", """{"level":"mention"}""", """{"level":"watch"}""", """{"level":"disabled"}""",
        ).inOrder()
        assertThat(api.setWatchLevel("token", repo, WatchLevel.CUSTOM)).isInstanceOf(ForgeResult.Failure::class.java)
    }

    @Test
    fun the_viewer_reads_the_level_once() = runTest {
        val api = starApi { request -> if (request.url.encodedPath.endsWith("/notification_settings")) json("""{"level":"disabled"}""") else json("[]") }

        val viewer = api.viewer("token", repo)

        assertThat(viewer.watchLevel).isEqualTo(WatchLevel.IGNORING)
        assertThat(viewer.watching).isFalse()
        assertThat(requests.count { it.url.encodedPath.endsWith("/notification_settings") }).isEqualTo(1)
    }

    @Test
    fun a_new_project_is_made_in_the_account_s_namespace() = runTest {
        val api = starApi { json("""{"id":9,"name":"notes","path":"notes","path_with_namespace":"me/notes","web_url":"https://gitlab.com/me/notes"}""") }

        val made = api.createRepo("token", ForgeInstance.GitLab, NewRepo("notes", "Field notes", isPrivate = true))

        assertThat(made.value()).isEqualTo(RepoId("me", "notes", ForgeInstance.GitLab))
        assertThat(requests.single().method).isEqualTo(HttpMethod.Post)
        assertThat(requests.single().url.encodedPath).isEqualTo("/api/v4/projects")
        assertThat((requests.single().body as io.ktor.http.content.TextContent).text)
            .isEqualTo("""{"name":"notes","path":"notes","description":"Field notes","visibility":"private","initialize_with_readme":true}""")
    }
}
