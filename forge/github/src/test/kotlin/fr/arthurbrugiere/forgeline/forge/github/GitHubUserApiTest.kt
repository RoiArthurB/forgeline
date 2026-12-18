package fr.arthurbrugiere.forgeline.forge.github

import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.LinkKind
import fr.arthurbrugiere.forgeline.core.model.Relation
import fr.arthurbrugiere.forgeline.core.model.RepoOrder
import fr.arthurbrugiere.forgeline.core.model.UserSummary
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

class GitHubUserApiTest {
    private val requests = java.util.concurrent.CopyOnWriteArrayList<HttpRequestData>()

    private fun fixture(name: String) = requireNotNull(javaClass.getResource("/github/user/$name")) { name }.readText()

    private fun MockRequestHandleScope.json(body: String, status: HttpStatusCode = HttpStatusCode.OK) =
        respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))

    private fun api(handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData) =
        GitHubUserApi(gitHubHttpClient(MockEngine { requests += it; handler(it) }))

    private fun <T> ForgeResult<T>.value(): T = (this as ForgeResult.Success).value

    @Test
    fun stargazers_and_contributors_are_read_a_page_at_a_time_with_commit_counts() = runTest {
        val api = api { request ->
            if (request.url.encodedPath.endsWith("/stargazers")) {
                respond(
                    """[{"login":"ada","avatar_url":"https://a/ada","type":"User"}]""",
                    HttpStatusCode.OK,
                    headersOf(HttpHeaders.ContentType to listOf("application/json"), HttpHeaders.Link to listOf("<https://api.github.com/repositories/1/stargazers?per_page=50&page=2>; rel=\"next\"")),
                )
            } else {
                json("""[{"login":"bob","type":"User","contributions":42}]""")
            }
        }
        val repo = fr.arthurbrugiere.forgeline.core.model.RepoId("octo", "rocket")

        val stars = api.repoPeople(null, repo, Relation.STARGAZERS, 1).value()
        val contributors = api.repoPeople("tok", repo, Relation.CONTRIBUTORS, 1).value()

        assertThat(stars.people).containsExactly(UserSummary("ada", "https://a/ada", isOrganization = false))
        assertThat(stars.nextPage).isEqualTo(2)
        assertThat(contributors.people).containsExactly(UserSummary("bob", null, isOrganization = false, contributions = 42))
        assertThat(contributors.nextPage).isNull()
        assertThat(requests.map { it.url.encodedPath }).containsExactly("/repos/octo/rocket/stargazers", "/repos/octo/rocket/contributors").inOrder()
    }

    @Test
    fun a_profile_s_repositories_come_a_page_at_a_time_in_the_order_asked() = runTest {
        val api = api {
            respond(
                """[{"full_name":"octocat/Hello-World","stargazers_count":3,"pushed_at":"2026-12-01T10:00:00Z"}]""",
                HttpStatusCode.OK,
                headersOf(HttpHeaders.ContentType to listOf("application/json"), HttpHeaders.Link to listOf("<https://api.github.com/user/583231/repos?page=3>; rel=\"next\"")),
            )
        }

        val recent = api.repoPage(null, "octocat", mine = false, organization = false, order = RepoOrder.RECENT, page = 2).value()
        api.repoPage(null, "github", mine = false, organization = true, order = RepoOrder.NAME_DESC, page = 1)

        assertThat(recent.repos.map { it.id.fullName }).containsExactly("octocat/Hello-World")
        assertThat(recent.nextPage).isEqualTo(3)
        assertThat(requests[0].url.encodedPath).isEqualTo("/users/octocat/repos")
        assertThat(requests[0].url.parameters["sort"]).isEqualTo("pushed")
        assertThat(requests[0].url.parameters["direction"]).isEqualTo("desc")
        assertThat(requests[0].url.parameters["page"]).isEqualTo("2")
        assertThat(requests[1].url.encodedPath).isEqualTo("/orgs/github/repos")
        assertThat(requests[1].url.parameters["sort"]).isEqualTo("full_name")
        assertThat(requests[1].url.parameters["direction"]).isEqualTo("desc")
        assertThat(api.repoOrders).containsExactlyElementsIn(RepoOrder.entries)
    }

    @Test
    fun a_profile_s_repositories_by_stars_are_searched_with_its_forks() = runTest {
        val api = api { json("""{"total_count":1,"items":[{"full_name":"github/docs","stargazers_count":17000}]}""") }

        val page = api.repoPage(null, "github", mine = false, organization = true, order = RepoOrder.FEWEST_STARS, page = 1).value()

        assertThat(page.repos.map { it.stars }).containsExactly(17000)
        assertThat(page.nextPage).isNull()
        val request = requests.single()
        assertThat(request.url.encodedPath).isEqualTo("/search/repositories")
        assertThat(request.url.parameters["q"]).isEqualTo("org:github fork:true")
        assertThat(request.url.parameters["sort"]).isEqualTo("stars")
        assertThat(request.url.parameters["order"]).isEqualTo("asc")
    }

    @Test
    fun starred_repositories_come_a_page_at_a_time() = runTest {
        val api = api {
            respond(
                """[{"full_name":"JetBrains/kotlin"}]""",
                HttpStatusCode.OK,
                headersOf(HttpHeaders.ContentType to listOf("application/json"), HttpHeaders.Link to listOf("<https://api.github.com/user/1/starred?page=2>; rel=\"next\"")),
            )
        }

        val page = api.starredPage(null, "octocat", 1).value()

        assertThat(page.repos.map { it.id.fullName }).containsExactly("JetBrains/kotlin")
        assertThat(page.nextPage).isEqualTo(2)
        assertThat(requests.single().url.encodedPath).isEqualTo("/users/octocat/starred")
    }

    @Test
    fun an_empty_repository_has_no_contributors_rather_than_an_error() = runTest {
        val result = api { respond("", HttpStatusCode.NoContent) }
            .repoPeople(null, fr.arthurbrugiere.forgeline.core.model.RepoId("octo", "empty"), Relation.CONTRIBUTORS, 1)

        assertThat(result).isEqualTo(ForgeResult.Success(fr.arthurbrugiere.forgeline.core.model.PeoplePage(emptyList(), null)))
    }

    @Test
    fun followers_and_following_are_read_a_page_at_a_time() = runTest {
        val api = api { request ->
            if (request.url.encodedPath.endsWith("/followers")) {
                respond(
                    """[{"login":"ada","avatar_url":"https://a/ada","type":"User"},{"login":"acme","type":"Organization"}]""",
                    HttpStatusCode.OK,
                    headersOf(HttpHeaders.ContentType to listOf("application/json"), HttpHeaders.Link to listOf("<https://api.github.com/user/1/followers?per_page=50&page=3>; rel=\"next\"")),
                )
            } else {
                json("""[{"login":"bob"}]""")
            }
        }

        val followers = api.people(null, "octocat", Relation.FOLLOWERS, 2).value()
        val following = api.people("tok", "octocat", Relation.FOLLOWING, 1).value()

        assertThat(followers.people).containsExactly(
            UserSummary("ada", "https://a/ada", isOrganization = false),
            UserSummary("acme", null, isOrganization = true),
        ).inOrder()
        assertThat(followers.nextPage).isEqualTo(3)
        assertThat(following.people.map { it.login }).containsExactly("bob")
        assertThat(following.nextPage).isNull()
        assertThat(requests.map { it.url.encodedPath }).containsExactly("/users/octocat/followers", "/users/octocat/following").inOrder()
        assertThat(requests.first().url.parameters["page"]).isEqualTo("2")
    }

    @Test
    fun parses_a_user_profile() = runTest {
        val user = api { json(fixture("user.json")) }.user(null, "octocat").value()

        assertThat(user.login).isEqualTo("octocat")
        assertThat(user.name).isEqualTo("The Octocat")
        assertThat(user.website).isEqualTo("https://github.blog")
        assertThat(user.publicRepos).isEqualTo(8)
        assertThat(user.followers).isGreaterThan(20_000)
        assertThat(user.isOrganization).isFalse()
    }

    @Test
    fun a_person_s_links_are_their_public_email_social_accounts_and_x_name() = runTest {
        val api = api { request ->
            when (request.url.encodedPath) {
                "/users/ana/social_accounts" -> json(
                    """[{"provider":"generic","url":"https://signal.me/#eu/abc"},{"provider":"generic","url":"https://matrix.to/#/@ana:matrix.org"},""" +
                        """{"provider":"mastodon","url":"https://social.example.org/users/ana"},{"provider":"twitter","url":"https://twitter.com/ana"}]""",
                )
                else -> json("""{"login":"ana","type":"User","email":"ana@example.org","twitter_username":"ana"}""")
            }
        }

        val links = api.user("tok", "ana").value().links

        assertThat(links.map { it.kind to it.label }).containsExactly(
            LinkKind.EMAIL to "ana@example.org",
            LinkKind.SIGNAL to "Signal",
            LinkKind.MATRIX to "@ana:matrix.org",
            LinkKind.MASTODON to "@ana@social.example.org",
            LinkKind.X to "@ana",
        ).inOrder()
    }

    @Test
    fun an_organisation_has_no_social_accounts_to_list_and_still_loads() = runTest {
        val api = api { request ->
            if (request.url.encodedPath.endsWith("social_accounts")) json("""{"message":"Not Found"}""", HttpStatusCode.NotFound) else json(fixture("org.json"))
        }

        val org = api.user(null, "github").value()

        assertThat(org.isOrganization).isTrue()
        assertThat(org.links.map { it.kind }).doesNotContain(LinkKind.SIGNAL)
    }

    @Test
    fun a_person_or_organisation_with_a_sponsors_listing_can_be_sponsored() = runTest {
        fun api(listed: String) = api { request ->
            when (request.url.encodedPath) {
                "/graphql" -> json(listed)
                "/users/octocat/social_accounts" -> json("[]")
                else -> json(fixture("user.json"))
            }
        }

        val person = api("""{"data":{"repositoryOwner":{"__typename":"User","hasSponsorsListing":true}}}""").user("tok", "octocat").value()
        val org = api("""{"data":{"repositoryOwner":{"__typename":"Organization","hasSponsorsListing":true}}}""").user("tok", "octocat").value()
        val unlisted = api("""{"data":{"repositoryOwner":{"__typename":"User","hasSponsorsListing":false}}}""").user("tok", "octocat").value()
        val broken = api("""{"message":"Bad credentials"}""").user("tok", "octocat").value()

        assertThat(person.sponsorsUrl).isEqualTo("https://github.com/sponsors/octocat")
        assertThat(org.sponsorsUrl).isEqualTo("https://github.com/sponsors/octocat")
        assertThat(unlisted.sponsorsUrl).isNull()
        assertThat(broken.sponsorsUrl).isNull()
        assertThat(broken.login).isEqualTo("octocat")
    }

    @Test
    fun signed_out_nobody_is_asked_about_sponsors() = runTest {
        val user = api { json(fixture("user.json")) }.user(null, "octocat").value()

        assertThat(user.sponsorsUrl).isNull()
        assertThat(requests.map { it.url.encodedPath }).doesNotContain("/graphql")
    }

    @Test
    fun recognizes_organizations() = runTest {
        assertThat(api { json(fixture("org.json")) }.user(null, "github").value().isOrganization).isTrue()
    }

    @Test
    fun lists_repos_by_last_update_and_starred_repos() = runTest {
        val api = api { request -> json(fixture(if (request.url.encodedPath.endsWith("starred")) "starred.json" else "repos.json")) }

        val repos = api.repos(null, "octocat").value()
        val starred = api.starred(null, "octocat").value()

        assertThat(repos.first().id.fullName).isEqualTo("octocat/Hello-World")
        assertThat(starred.map { it.id.fullName }).containsExactly("violet-org/boysenberry-repo", "octocat/Spoon-Knife", "octocat/Hello-World").inOrder()
        assertThat(starred.first().ownerAvatarUrl).isEqualTo("https://avatars.githubusercontent.com/u/20708333?v=4")
        assertThat(requests[0].url.parameters["sort"]).isEqualTo("updated")
    }

    @Test
    fun one_s_own_and_an_organisation_s_lists_hold_their_private_repositories() = runTest {
        val api = api { json("""[{"full_name":"me/secret","private":true},{"full_name":"me/open"}]""") }

        val mine = api.repos("tok", "me", mine = true).value()
        api.repos("tok", "ACROSS-Lab", organization = true)
        api.repos("tok", "octocat")

        assertThat(requests.map { it.url.encodedPath }).containsExactly("/user/repos", "/orgs/ACROSS-Lab/repos", "/users/octocat/repos").inOrder()
        assertThat(requests[0].url.parameters["affiliation"]).isEqualTo("owner")
        assertThat(requests[1].url.parameters["type"]).isEqualTo("all")
        assertThat(mine.map { it.isPrivate }).containsExactly(true, false).inOrder()
    }

    @Test
    fun signed_out_one_s_own_list_is_the_public_one() = runTest {
        api { json("[]") }.repos(null, "me", mine = true)

        assertThat(requests.single().url.encodedPath).isEqualTo("/users/me/repos")
    }

    @Test
    fun following_state_comes_from_the_status_code() = runTest {
        assertThat(api { respond("", HttpStatusCode.NoContent) }.isFollowing("t", "octocat")).isEqualTo(ForgeResult.Success(true))
        assertThat(api { respond("", HttpStatusCode.NotFound) }.isFollowing("t", "octocat")).isEqualTo(ForgeResult.Success(false))
        assertThat(requests.first().url.encodedPath).isEqualTo("/user/following/octocat")
    }

    @Test
    fun follow_and_unfollow_use_put_and_delete() = runTest {
        val api = api { respond("", HttpStatusCode.NoContent) }

        api.setFollowing("t", "octocat", follow = true)
        api.setFollowing("t", "octocat", follow = false)

        assertThat(requests.map { it.method }).containsExactly(HttpMethod.Put, HttpMethod.Delete).inOrder()
        assertThat(requests.all { it.headers[HttpHeaders.Authorization] == "Bearer t" }).isTrue()
    }

    @Test
    fun an_unknown_user_is_a_404() = runTest {
        assertThat(api { json("""{"message":"Not Found"}""", HttpStatusCode.NotFound) }.user(null, "nobody"))
            .isEqualTo(ForgeResult.Failure(ForgeError.Http(404, "Not Found")))
    }

    @Test
    fun every_reachable_repository_is_read_page_by_page_by_last_push() = runTest {
        val api = api { request ->
            val page = request.url.parameters["page"]
            val link = """<https://api.github.com/user/repos?page=3>; rel="last""""
            when (page) {
                "1" -> respond(
                    """[{"full_name":"me/forgeline","pushed_at":"2026-10-16T13:58:28Z","owner":{"type":"User"}},{"full_name":"ACROSS-Lab/GamaWebPlayer","private":false,"owner":{"type":"Organization"}}]""",
                    HttpStatusCode.OK, headersOf(HttpHeaders.ContentType to listOf("application/json"), HttpHeaders.Link to listOf(link)),
                )
                "2" -> json("""[{"full_name":"gama-platform/gama"}]""")
                else -> json("""[{"full_name":"ACROSS-Lab/a-private-one","private":true}]""")
            }
        }

        val repos = api.reachableRepos("tok").value()

        assertThat(repos.map { it.id.fullName }).containsExactly("me/forgeline", "ACROSS-Lab/GamaWebPlayer", "gama-platform/gama", "ACROSS-Lab/a-private-one").inOrder()
        assertThat(repos.first().pushedAt).isEqualTo(java.time.Instant.parse("2026-10-16T13:58:28Z"))
        assertThat(repos.take(2).map { it.ownerIsOrganization }).containsExactly(false, true).inOrder()
        assertThat(requests.first().url.parameters["affiliation"]).isEqualTo("owner,collaborator,organization_member")
        assertThat(requests.first().url.parameters["sort"]).isEqualTo("pushed")
        assertThat(requests.map { it.url.parameters["page"] }).containsExactly("1", "2", "3")
    }

    @Test
    fun one_s_organisations_are_listed() = runTest {
        val orgs = api { json("""[{"login":"ACROSS-Lab","avatar_url":"https://avatars.example/across"}]""") }.organizations("tok").value()

        assertThat(requests.single().url.encodedPath).isEqualTo("/user/orgs")
        assertThat(orgs.single().login).isEqualTo("ACROSS-Lab")
        assertThat(orgs.single().isOrganization).isTrue()
    }

    @Test
    fun a_year_of_contributions_reads_from_the_calendar_day_by_day() = runTest {
        val answer = """{"data": {"user": {"contributionsCollection": {"contributionCalendar": {"weeks": [
            {"contributionDays": [{"date": "2026-10-25", "contributionCount": 0}, {"date": "2026-10-26", "contributionCount": 7}]},
            {"contributionDays": [{"date": "2026-10-27", "contributionCount": 2}]}
        ]}}}}}"""

        val contributions = api { json(answer) }.contributions("tok", "octocat").value()

        assertThat(contributions.total).isEqualTo(9)
        assertThat(contributions.days[java.time.LocalDate.parse("2026-10-26")]).isEqualTo(7)
        assertThat(requests.single().url.encodedPath).isEqualTo("/graphql")
    }

    @Test
    fun a_calendar_day_without_its_count_makes_the_calendar_unreadable() = runTest {
        val answer = """{"data": {"user": {"contributionsCollection": {"contributionCalendar": {"weeks": [{"contributionDays": [{"date": "2026-10-25"}]}]}}}}}"""

        val result = api { json(answer) }.contributions("tok", "octocat")

        assertThat(result).isEqualTo(ForgeResult.Failure(fr.arthurbrugiere.forgeline.core.forge.ForgeError.Unreadable))
        assertThat((requests.single().body as io.ktor.http.content.TextContent).text).contains(""""operationName":"Contributions","variables":{"login":"octocat"}""")
    }

    @Test
    fun signed_out_github_tells_no_contributions() = runTest {
        assertThat(api { json("{}") }.contributions(null, "octocat")).isEqualTo(ForgeResult.Failure(fr.arthurbrugiere.forgeline.core.forge.ForgeError.Unauthorized))
        assertThat(requests).isEmpty()
    }

    @Test
    fun a_person_s_or_organisation_s_pinned_repositories_are_read_in_their_order() = runTest {
        val person = """{"data": {"repositoryOwner": {"__typename": "User", "pinnedItems": {"__typename": "PinnableItemConnection", "nodes": [
            {"__typename": "Repository", "nameWithOwner": "octocat/hello", "description": "Hi", "stargazerCount": 3, "forkCount": 1, "isFork": false, "isPrivate": false, "pushedAt": "2026-12-01T10:00:00Z", "primaryLanguage": {"name": "Kotlin"}, "owner": {"avatarUrl": "https://a/o"}},
            {"__typename": "Gist"},
            {"__typename": "Repository", "nameWithOwner": "other/fork", "description": null, "stargazerCount": 0, "forkCount": 0, "isFork": true, "isPrivate": false, "pushedAt": null, "primaryLanguage": null, "owner": {"avatarUrl": "https://a/x"}}
        ]}}}}"""
        val org = """{"data": {"repositoryOwner": {"__typename": "Organization", "pinnedItems": {"__typename": "PinnableItemConnection", "nodes": [
            {"__typename": "Repository", "nameWithOwner": "github/docs", "description": null, "stargazerCount": 9, "forkCount": 2, "isFork": false, "isPrivate": false, "pushedAt": null, "primaryLanguage": null, "owner": {"avatarUrl": "https://a/g"}}
        ]}}}}"""

        val pinned = api { json(person) }.pinnedRepos("tok", "octocat").value()
        val orgPinned = api { json(org) }.pinnedRepos("tok", "github").value()

        assertThat(pinned.map { it.id.fullName }).containsExactly("octocat/hello", "other/fork").inOrder()
        assertThat(pinned.first().language).isEqualTo("Kotlin")
        assertThat(pinned.first().pushedAt).isEqualTo(java.time.Instant.parse("2026-12-01T10:00:00Z"))
        assertThat(orgPinned.map { it.id.fullName }).containsExactly("github/docs")
        assertThat((requests.first().body as io.ktor.http.content.TextContent).text).contains(""""operationName":"PinnedRepos","variables":{"login":"octocat"}""")
    }

    @Test
    fun signed_out_github_shows_no_pinned_repositories_without_asking() = runTest {
        assertThat(api { json("{}") }.pinnedRepos(null, "octocat").value()).isEmpty()
        assertThat(requests).isEmpty()
    }

    @Test
    fun star_lists_read_with_their_repositories_and_a_long_one_is_read_on() = runTest {
        val first = """{"data": {"viewer": {"lists": {"nodes": [
            {"id": "UL_1", "name": "⛓️ Matrix tools", "description": "", "items": {"__typename": "UserListItemsConnection", "totalCount": 2, "nodes": [
                {"__typename": "Repository", "nameWithOwner": "matrix-org/synapse", "description": "Homeserver", "stargazerCount": 12000, "forkCount": 2000, "isFork": false, "isPrivate": false, "primaryLanguage": {"name": "Python"}, "owner": {"avatarUrl": "https://a/m"}},
                {"__typename": "Gist"}
            ], "pageInfo": {"hasNextPage": true, "endCursor": "c1"}}}
        ]}}}}"""
        val more = """{"data": {"node": {"__typename": "UserList", "items": {"__typename": "UserListItemsConnection", "totalCount": 2, "nodes": [
            {"__typename": "Repository", "nameWithOwner": "maunium/stickerpicker", "description": null, "stargazerCount": 500, "forkCount": 40, "isFork": false, "isPrivate": false, "primaryLanguage": null, "owner": {"avatarUrl": "https://a/s"}}
        ], "pageInfo": {"hasNextPage": false, "endCursor": null}}}}}"""
        var asked = 0

        val lists = api { json(if (asked++ == 0) first else more) }.starLists("tok").value()

        val list = lists.single()
        assertThat(list.name).isEqualTo("⛓️ Matrix tools")
        assertThat(list.description).isNull()
        assertThat(list.repos.map { it.id.fullName }).containsExactly("matrix-org/synapse", "maunium/stickerpicker").inOrder()
        assertThat(list.repos.first().language).isEqualTo("Python")
        assertThat(requests).hasSize(2)
        assertThat((requests[1].body as io.ktor.http.content.TextContent).text).contains(""""operationName":"StarListItems","variables":{"id":"UL_1","after":"c1"}""")
    }

    @Test
    fun a_list_s_emoji_codes_are_written_as_the_emoji_they_stand_for() = runTest {
        val lists = """{"data": {"viewer": {"lists": {"nodes": [
            {"id": "UL_1", "name": ":goggles: Oculus Quest stuff", "description": null, "items": {"__typename": "UserListItemsConnection", "totalCount": 0, "nodes": [], "pageInfo": {"hasNextPage": false, "endCursor": null}}},
            {"id": "UL_2", "name": ":octocat: and :not_an_emoji: stay", "description": null, "items": {"__typename": "UserListItemsConnection", "totalCount": 0, "nodes": [], "pageInfo": {"hasNextPage": false, "endCursor": null}}}
        ]}}}}"""
        val emojis = """{"goggles": "https://github.githubassets.com/images/icons/emoji/unicode/1f97d.png?v8",
            "octocat": "https://github.githubassets.com/images/icons/emoji/octocat.png?v8"}"""

        val read = api { if (it.url.encodedPath == "/emojis") json(emojis) else json(lists) }.starLists("tok").value()

        assertThat(read.map { it.name }).containsExactly("\uD83E\uDD7D Oculus Quest stuff", ":octocat: and :not_an_emoji: stay").inOrder()
        assertThat(requests.map { it.url.encodedPath }).containsExactly("/graphql", "/emojis").inOrder()
    }

    @Test
    fun an_emoji_is_read_from_the_name_of_github_s_picture_of_it() {
        assertThat(emojiOfImage("https://github.githubassets.com/images/icons/emoji/unicode/1f97d.png?v8")).isEqualTo("\uD83E\uDD7D")
        assertThat(emojiOfImage("https://github.githubassets.com/images/icons/emoji/unicode/1f1eb-1f1f7.png?v8")).isEqualTo("\uD83C\uDDEB\uD83C\uDDF7")
        assertThat(emojiOfImage("https://github.githubassets.com/images/icons/emoji/unicode/1f9d1-1f3ed.png?v8")).isEqualTo("\uD83E\uDDD1\u200D\uD83C\uDFED")
        assertThat(emojiOfImage("https://github.githubassets.com/images/icons/emoji/octocat.png?v8")).isNull()
        assertThat(withEmojis("⛓️ Matrix tools, no code", emptyMap())).isEqualTo("⛓️ Matrix tools, no code")
    }

    @Test
    fun a_page_of_reachable_repositories_that_fails_fails_them_all_rather_than_pass_for_the_whole() = runTest {
        val api = api { request ->
            if (request.url.parameters["page"] == "1") {
                val link = """<https://api.github.com/user/repos?page=2>; rel="last""""
                respond("""[{"full_name":"me/forgeline"}]""", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType to listOf("application/json"), HttpHeaders.Link to listOf(link)))
            } else {
                respond("{}", HttpStatusCode.BadGateway)
            }
        }

        assertThat(api.reachableRepos("tok")).isInstanceOf(ForgeResult.Failure::class.java)
    }

    @Test
    fun someone_s_gists_are_read_a_page_at_a_time() = runTest {
        val api = api {
            respond(
                """[{"id":"aa5a315d61ae9438b18d","description":"Hello World Examples","public":true,"comments":2,"updated_at":"2026-11-30T08:00:00Z",
                   "owner":{"login":"octocat"},
                   "files":{"hello_world.rb":{"filename":"hello_world.rb","language":"Ruby","raw_url":"https://gist.githubusercontent.com/raw/hello_world.rb"},
                            "hello_world.py":{"filename":"hello_world.py","language":"Python"}}},
                   {"id":"bb12","description":"","public":false,"files":{"notes.md":{"filename":"notes.md","language":"Markdown"}}}]""",
                HttpStatusCode.OK,
                headersOf(HttpHeaders.ContentType to listOf("application/json"), HttpHeaders.Link to listOf("<https://api.github.com/user/1/gists?per_page=30&page=2>; rel=\"next\"")),
            )
        }

        val page = api.gists("tok", "octocat", 1).value()

        assertThat(page.nextPage).isEqualTo(2)
        val (hello, notes) = page.gists
        assertThat(hello.id).isEqualTo("aa5a315d61ae9438b18d")
        assertThat(hello.title).isEqualTo("Hello World Examples")
        assertThat(hello.fileNames).containsExactly("hello_world.rb", "hello_world.py").inOrder()
        assertThat(hello.language).isEqualTo("Ruby")
        assertThat(hello.comments).isEqualTo(2)
        assertThat(notes.description).isNull()
        assertThat(notes.title).isEqualTo("notes.md")
        assertThat(notes.isPublic).isFalse()
        assertThat(notes.owner).isEqualTo("octocat")
        assertThat(requests.single().url.encodedPath).isEqualTo("/users/octocat/gists")
        assertThat(requests.single().headers[HttpHeaders.Authorization]).isEqualTo("Bearer tok")
    }

    @Test
    fun a_gist_comes_with_its_files_text() = runTest {
        val api = api {
            json(
                """{"id":"aa5a315d61ae9438b18d","description":"Hello","html_url":"https://gist.github.com/aa5a315d61ae9438b18d","owner":{"login":"octocat"},
                   "files":{"hello.kt":{"filename":"hello.kt","language":"Kotlin","content":"fun main() = println(1)","truncated":false},
                            "big.log":{"filename":"big.log","content":"start","truncated":true,"raw_url":"https://gist.githubusercontent.com/raw/big.log"}}}""",
            )
        }

        val gist = api.gist(null, "aa5a315d61ae9438b18d").value()

        assertThat(gist.webUrl).isEqualTo("https://gist.github.com/aa5a315d61ae9438b18d")
        assertThat(gist.summary.owner).isEqualTo("octocat")
        assertThat(gist.files.map { it.name }).containsExactly("hello.kt", "big.log").inOrder()
        assertThat(gist.files[0].text).isEqualTo("fun main() = println(1)")
        assertThat(gist.files[1].isTruncated).isTrue()
        assertThat(gist.files[1].rawUrl).isEqualTo("https://gist.githubusercontent.com/raw/big.log")
        assertThat(requests.single().url.encodedPath).isEqualTo("/gists/aa5a315d61ae9438b18d")
    }

    @Test
    fun a_profile_says_how_many_public_gists_it_has() = runTest {
        val user = api { json(fixture("user.json")) }.user(null, "octocat").value()

        assertThat(user.publicGists).isEqualTo(8)
    }
}
