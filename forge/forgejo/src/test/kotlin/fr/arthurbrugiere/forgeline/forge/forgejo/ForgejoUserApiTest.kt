package fr.arthurbrugiere.forgeline.forge.forgejo

import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.NewRepo
import fr.arthurbrugiere.forgeline.core.model.Relation
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.RepoLicense
import fr.arthurbrugiere.forgeline.core.model.RepoOrder
import fr.arthurbrugiere.forgeline.core.model.SearchScope
import fr.arthurbrugiere.forgeline.core.model.SearchSort
import fr.arthurbrugiere.forgeline.core.model.WorkKind
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import org.junit.Test

class ForgejoUserApiTest {
    private val codeberg = Codeberg()

    private fun <T> ForgeResult<T>.value(): T = (this as ForgeResult.Success).value

    @Test
    fun a_profile_s_repositories_are_searched_by_its_id_in_the_order_asked() = runTest {
        val api = with(codeberg) {
            ForgejoUserApi(
                client { request ->
                    if (request.url.encodedPath == "/api/v1/users/forgejo") {
                        json("""{"id":42,"login":"forgejo"}""")
                    } else {
                        json("""{"ok":true,"data":[${fixture("repo.json")}]}""", headers = mapOf("Link" to "<https://codeberg.org/api/v1/repos/search?page=2>; rel=\"next\""))
                    }
                },
                ForgeInstance.Codeberg,
            )
        }

        val page = api.repoPage(null, "forgejo", mine = false, organization = true, order = RepoOrder.MOST_STARS, page = 1).value()
        api.repoPage(null, "forgejo", mine = false, organization = true, order = RepoOrder.LEAST_RECENT, page = 2)

        assertThat(page.repos.map { it.id.fullName }).containsExactly("forgejo/forgejo")
        assertThat(page.nextPage).isEqualTo(2)
        assertThat(codeberg.requests.map { it.url.encodedPath }).containsExactly("/api/v1/users/forgejo", "/api/v1/repos/search", "/api/v1/repos/search").inOrder()
        val stars = codeberg.requests[1].url.parameters
        assertThat(stars["uid"]).isEqualTo("42")
        assertThat(stars["exclusive"]).isEqualTo("true")
        assertThat(stars["sort"]).isEqualTo("stars")
        assertThat(stars["order"]).isEqualTo("desc")
        val oldest = codeberg.requests[2].url.parameters
        assertThat(oldest["sort"]).isEqualTo("updated")
        assertThat(oldest["order"]).isEqualTo("asc")
        assertThat(oldest["page"]).isEqualTo("2")
    }

    @Test
    fun a_profile_s_repositories_are_listed_whole_and_ordered_on_the_phone_when_the_search_is_refused() = runTest {
        fun repo(name: String, stars: Int) = codeberg.fixture("repo.json")
            .replace("\"full_name\":\"forgejo/forgejo\"", "\"full_name\":\"forgejo/$name\"")
            .replace("\"name\":\"forgejo\",", "\"name\":\"$name\",")
            .replace("\"stars_count\":5558", "\"stars_count\":$stars")
        val api = with(codeberg) {
            ForgejoUserApi(
                client { request ->
                    when (request.url.encodedPath) {
                        "/api/v1/users/forgejo" -> json("""{"id":42,"login":"forgejo"}""")
                        "/api/v1/repos/search" -> json("""{"message":"Search and filtering is seeing a high influx of requests"}""", HttpStatusCode.TooManyRequests)
                        else -> json(
                            if (request.url.parameters["page"] == "1") "[${repo("docs", 72)},${repo("forgejo", 5948)}]" else "[${repo("runner", 900)}]",
                            headers = mapOf("X-Total-Count" to "51"),
                        )
                    }
                },
                ForgeInstance.Codeberg,
            )
        }

        val page = api.repoPage(null, "forgejo", mine = false, organization = true, order = RepoOrder.MOST_STARS, page = 1).value()

        assertThat(page.repos.map { it.id.name }).containsExactly("forgejo", "runner", "docs").inOrder()
        assertThat(page.nextPage).isNull()
        assertThat(codeberg.requests.filter { it.url.encodedPath == "/api/v1/users/forgejo/repos" }.map { it.url.parameters["page"] }).containsExactly("1", "2")
    }

    @Test
    fun starred_repositories_page_on_by_their_total_when_codeberg_sends_no_next_link() = runTest {
        fun repos(count: Int, from: Int) = (from until from + count).joinToString(",", "[", "]") { """{"name":"r$it","owner":{"login":"ana"}}""" }
        val api = with(codeberg) {
            ForgejoUserApi(
                client { request ->
                    when (request.url.parameters["page"]) {
                        "1" -> json(repos(30, 0), headers = mapOf("X-Total-Count" to "163"))
                        "5" -> json(repos(30, 120), headers = mapOf("X-Total-Count" to "150"))
                        else -> json(repos(13, 150), headers = mapOf("X-Total-Count" to "163"))
                    }
                },
                ForgeInstance.Codeberg,
            )
        }

        assertThat(api.starredPage(null, "fnetx", 1).value().nextPage).isEqualTo(2)
        assertThat(api.starredPage(null, "fnetx", 5).value().nextPage).isNull()
        assertThat(api.starredPage(null, "fnetx", 6).value().nextPage).isNull()
    }

    @Test
    fun a_profile_s_repositories_page_on_by_their_total_when_codeberg_sends_no_next_link() = runTest {
        val repos = (0 until 30).joinToString(",", "[", "]") { """{"name":"r$it","owner":{"login":"forgejo"}}""" }
        val api = with(codeberg) {
            ForgejoUserApi(
                client { request ->
                    if (request.url.encodedPath == "/api/v1/users/forgejo") json("""{"id":42,"login":"forgejo"}""") else json("""{"ok":true,"data":$repos}""", headers = mapOf("X-Total-Count" to "41"))
                },
                ForgeInstance.Codeberg,
            )
        }

        assertThat(api.repoPage(null, "forgejo", mine = false, organization = true, order = RepoOrder.NAME, page = 1).value().nextPage).isEqualTo(2)
    }

    @Test
    fun a_repository_s_stargazers_are_read_a_page_at_a_time() = runTest {
        val api = with(codeberg) {
            ForgejoUserApi(
                client { json("""[{"login":"ada","avatar_url":"https://codeberg.org/avatars/ada"}]""") },
                ForgeInstance.Codeberg,
            )
        }
        val repo = fr.arthurbrugiere.forgeline.core.model.RepoId("forgejo", "forgejo", ForgeInstance.Codeberg)

        val stars = api.repoPeople(null, repo, Relation.STARGAZERS, 1).value()

        assertThat(stars.people.map { it.login to it.forge }).containsExactly("ada" to ForgeInstance.Codeberg)
        assertThat(stars.nextPage).isNull()
        assertThat(codeberg.requests.single().url.encodedPath).isEqualTo("/api/v1/repos/forgejo/forgejo/stargazers")
        assertThat(api.repoPeople(null, repo, Relation.CONTRIBUTORS, 1)).isEqualTo(ForgeResult.Failure(fr.arthurbrugiere.forgeline.core.forge.ForgeError.Unsupported))
    }

    @Test
    fun followers_and_following_are_read_a_page_at_a_time() = runTest {
        val api = with(codeberg) {
            ForgejoUserApi(
                client {
                    if (it.url.encodedPath.endsWith("/followers")) {
                        json(
                            """[{"login":"ada","avatar_url":"https://codeberg.org/avatars/ada"}]""",
                            headers = mapOf("Link" to "<https://codeberg.org/api/v1/users/earl-warren/followers?limit=50&page=2>; rel=\"next\""),
                        )
                    } else {
                        json("[]")
                    }
                },
                ForgeInstance.Codeberg,
            )
        }

        val followers = api.people(null, "earl-warren", Relation.FOLLOWERS, 1).value()
        val following = api.people(null, "earl-warren", Relation.FOLLOWING, 1).value()

        assertThat(followers.people.map { it.login to it.forge }).containsExactly("ada" to ForgeInstance.Codeberg)
        assertThat(followers.nextPage).isEqualTo(2)
        assertThat(following.people).isEmpty()
        assertThat(following.nextPage).isNull()
        assertThat(codeberg.requests.map { it.url.encodedPath }).containsExactly("/api/v1/users/earl-warren/followers", "/api/v1/users/earl-warren/following").inOrder()
    }

    @Test
    fun a_profile_counts_repositories_and_tells_organizations_apart() = runTest {
        val api = with(codeberg) {
            ForgejoUserApi(
                client {
                    val path = it.url.encodedPath
                    when {
                        path.startsWith("/api/v1/orgs/") -> status(HttpStatusCode.NotFound)
                        path.endsWith("/repos") -> json("[]", headers = mapOf("X-Total-Count" to "12"))
                        else -> json(fixture("user.json"))
                    }
                },
                ForgeInstance.Codeberg,
            )
        }

        val user = api.user(null, "earl-warren").value()

        assertThat(user.name).isEqualTo("Earl Warren")
        assertThat(user.followers).isEqualTo(50)
        assertThat(user.publicRepos).isEqualTo(12)
        assertThat(user.isOrganization).isFalse()
        assertThat(user.bio).isNull()
    }

    @Test
    fun a_person_s_pronouns_show_and_blank_ones_do_not() = runTest {
        fun api(pronouns: String) = with(codeberg) {
            ForgejoUserApi(
                client {
                    when {
                        it.url.encodedPath.startsWith("/api/v1/orgs/") -> status(HttpStatusCode.NotFound)
                        it.url.encodedPath.endsWith("/repos") -> json("[]")
                        else -> json("""{"login":"ana","pronouns":"$pronouns"}""")
                    }
                },
                ForgeInstance.Codeberg,
            )
        }

        assertThat(api("she/her").user(null, "ana").value().pronouns).isEqualTo("she/her")
        assertThat(api(" ").user(null, "ana").value().pronouns).isNull()
    }

    @Test
    fun a_public_email_is_a_link_and_the_server_s_noreply_stand_in_is_not() = runTest {
        fun api(email: String) = with(codeberg) {
            ForgejoUserApi(
                client {
                    when {
                        it.url.encodedPath.startsWith("/api/v1/orgs/") -> status(HttpStatusCode.NotFound)
                        it.url.encodedPath.endsWith("/repos") -> json("[]")
                        else -> json("""{"login":"ana","email":"$email"}""")
                    }
                },
                ForgeInstance.Codeberg,
            )
        }

        assertThat(api("ana@example.org").user(null, "ana").value().links.map { it.label }).containsExactly("ana@example.org")
        assertThat(api("ana@noreply.codeberg.org").user(null, "ana").value().links).isEmpty()
    }

    @Test
    fun an_organization_is_known_by_its_orgs_page() = runTest {
        val api = with(codeberg) {
            ForgejoUserApi(
                client { if (it.url.encodedPath.startsWith("/api/v1/orgs/")) json(fixture("org.json")) else json(fixture("user.json")) },
                ForgeInstance.Codeberg,
            )
        }

        assertThat(api.user(null, "forgejo").value().isOrganization).isTrue()
    }

    @Test
    fun a_persons_repositories_are_on_their_forge() = runTest {
        val repos = with(codeberg) { ForgejoUserApi(client { json(fixture("user_repos.json")) }, ForgeInstance.Codeberg) }
            .repos(null, "earl-warren").value()

        assertThat(repos.map { it.id.fullName }).containsExactly("earl-warren/website", "earl-warren/woodpecker-forgejo", "earl-warren/docker-buildx")
        assertThat(repos.all { it.id.forge == ForgeInstance.Codeberg }).isTrue()
    }

    @Test
    fun following_is_told_by_status_code() = runTest {
        val api = with(codeberg) { ForgejoUserApi(client { status(if (it.method == HttpMethod.Get) HttpStatusCode.NoContent else HttpStatusCode.NoContent) }, ForgeInstance.Codeberg) }

        assertThat(api.isFollowing("t", "alice").value()).isTrue()
        api.setFollowing("t", "alice", follow = false)

        assertThat(codeberg.requests.map { it.method to it.url.encodedPath }).containsExactly(
            HttpMethod.Get to "/api/v1/user/following/alice",
            HttpMethod.Delete to "/api/v1/user/following/alice",
        ).inOrder()
    }

    @Test
    fun stars_are_asked_one_repository_at_a_time() = runTest {
        val starred = RepoId("forgejo", "forgejo", ForgeInstance.Codeberg)
        val other = RepoId("alice", "tool", ForgeInstance.Codeberg)
        val api = with(codeberg) { ForgejoStarApi(client { status(if (it.url.encodedPath.contains("forgejo")) HttpStatusCode.NoContent else HttpStatusCode.NotFound) }, ForgeInstance.Codeberg) }

        assertThat(api.starredStatus("t", listOf(starred, other)).value()).containsExactly(starred, true, other, false)
    }

    @Test
    fun searches_read_repositories_and_people() = runTest {
        val api = with(codeberg) {
            ForgejoSearchApi(
                client { json(fixture(if (it.url.encodedPath.startsWith("/api/v1/users")) "search_users.json" else "search_repos.json"), headers = mapOf("X-Total-Count" to "240")) },
                ForgeInstance.Codeberg,
            )
        }

        val repos = api.repositories(null, "forgejo").value()
        val users = api.users(null, "forgejo").value()

        assertThat(repos.items.first().id).isEqualTo(RepoId("rindeal", "__openpgp-proof-forgejo", ForgeInstance.Codeberg))
        assertThat(repos.totalCount).isEqualTo(240)
        assertThat(users.items.map { it.login }).contains("0xllx0-forgejo")
        assertThat(users.items.map { it.forge }.toSet()).containsExactly(ForgeInstance.Codeberg)
    }

    @Test
    fun a_topic_asks_for_repositories_tagged_with_it_the_most_starred_first() = runTest {
        val api = with(codeberg) { ForgejoSearchApi(client { json(fixture("search_repos.json"), headers = mapOf("X-Total-Count" to "75")) }, ForgeInstance.Codeberg) }

        val page = api.topic(null, "SelfHosted").value()

        assertThat(page.items.first().id.forge).isEqualTo(ForgeInstance.Codeberg)
        assertThat(page.totalCount).isEqualTo(75)
        val url = codeberg.requests.single().url
        assertThat(url.encodedPath).isEqualTo("/api/v1/repos/search")
        assertThat(url.parameters["q"]).isEqualTo("selfhosted")
        assertThat(url.parameters["topic"]).isEqualTo("true")
        assertThat(url.parameters["sort"]).isEqualTo("stars")
        assertThat(url.parameters["order"]).isEqualTo("desc")
    }

    @Test
    fun issue_search_results_carry_their_repository() = runTest {
        val issue = """[{"number":3,"title":"Crash","state":"open","created_at":"2026-09-29T15:09:06+02:00","repository":{"owner":"alice","name":"tool"}}]"""
        val results = with(codeberg) { ForgejoSearchApi(client { json(issue) }, ForgeInstance.Codeberg) }.issues("t", "crash").value()

        assertThat(results.items.single().repo).isEqualTo(RepoId("alice", "tool", ForgeInstance.Codeberg))
    }

    @Test
    fun starring_puts_and_unstarring_deletes() = runTest {
        val repo = RepoId("forgejo", "forgejo", ForgeInstance.Codeberg)
        val api = with(codeberg) { ForgejoStarApi(client { status(HttpStatusCode.NoContent) }, ForgeInstance.Codeberg) }

        assertThat(api.setStarred("t", repo, starred = true)).isEqualTo(ForgeResult.Success(Unit))
        assertThat(api.setStarred("t", repo, starred = false)).isEqualTo(ForgeResult.Success(Unit))

        assertThat(codeberg.requests.map { it.method to it.url.encodedPath }).containsExactly(
            HttpMethod.Put to "/api/v1/user/starred/forgejo/forgejo",
            HttpMethod.Delete to "/api/v1/user/starred/forgejo/forgejo",
        ).inOrder()
        assertThat(codeberg.requests.map { it.headers["Authorization"] }.toSet()).containsExactly("token t")
    }

    @Test
    fun a_refused_star_is_an_error_and_an_unclear_answer_leaves_the_state_unknown() = runTest {
        val repo = RepoId("forgejo", "forgejo", ForgeInstance.Codeberg)
        val api = with(codeberg) { ForgejoStarApi(client { status(HttpStatusCode.InternalServerError) }, ForgeInstance.Codeberg) }

        assertThat(api.setStarred("t", repo, starred = true)).isInstanceOf(ForgeResult.Failure::class.java)
        assertThat(api.starredStatus("t", listOf(repo)).value()).isEmpty()
    }

    @Test
    fun a_persons_stars_are_on_their_forge_and_need_an_account_on_codeberg() = runTest {
        val signedIn = with(codeberg) { ForgejoUserApi(client { json(fixture("user_repos.json")) }, ForgeInstance.Codeberg) }
            .starred("t", "alice").value()
        assertThat(signedIn).isNotEmpty()
        assertThat(signedIn.all { it.id.forge == ForgeInstance.Codeberg }).isTrue()
        assertThat(codeberg.requests.last().url.encodedPath).isEqualTo("/api/v1/users/alice/starred")

        val anonymous = with(codeberg) { ForgejoUserApi(client { status(HttpStatusCode.Unauthorized) }, ForgeInstance.Codeberg) }
            .starred(null, "alice")
        assertThat(anonymous).isEqualTo(ForgeResult.Failure(ForgeError.Unauthorized))
    }

    private val forgejoRepo = RepoId("forgejo", "forgejo", ForgeInstance.Codeberg)

    @Test
    fun a_repository_is_watched_when_its_subscription_says_so_and_not_when_there_is_none() = runTest {
        val watched = with(codeberg) { ForgejoStarApi(client { json("""{"subscribed":true,"ignored":false}""") }, ForgeInstance.Codeberg) }
            .isWatching("t", forgejoRepo)
        assertThat(watched).isEqualTo(ForgeResult.Success(true))
        assertThat(codeberg.requests.last().url.encodedPath).isEqualTo("/api/v1/repos/forgejo/forgejo/subscription")

        val unwatched = with(codeberg) { ForgejoStarApi(client { status(HttpStatusCode.NotFound) }, ForgeInstance.Codeberg) }
            .isWatching("t", forgejoRepo)
        assertThat(unwatched).isEqualTo(ForgeResult.Success(false))
    }

    @Test
    fun watching_puts_and_no_longer_watching_deletes() = runTest {
        val api = with(codeberg) { ForgejoStarApi(client { json("""{"subscribed":true}""") }, ForgeInstance.Codeberg) }

        assertThat(api.setWatching("t", forgejoRepo, watching = true)).isEqualTo(ForgeResult.Success(Unit))
        assertThat(api.setWatching("t", forgejoRepo, watching = false)).isEqualTo(ForgeResult.Success(Unit))

        assertThat(codeberg.requests.map { it.method to it.url.encodedPath }).containsExactly(
            HttpMethod.Put to "/api/v1/repos/forgejo/forgejo/subscription",
            HttpMethod.Delete to "/api/v1/repos/forgejo/forgejo/subscription",
        ).inOrder()
    }

    @Test
    fun a_fork_says_where_the_copy_is_on_the_same_forge() = runTest {
        val fork = with(codeberg) { ForgejoStarApi(client { json("""{"name":"forgejo","owner":{"login":"me"}}""") }, ForgeInstance.Codeberg) }
            .fork("t", forgejoRepo)

        assertThat(fork).isEqualTo(ForgeResult.Success(RepoId("me", "forgejo", ForgeInstance.Codeberg)))
        assertThat(codeberg.requests.single().method).isEqualTo(HttpMethod.Post)
        assertThat(codeberg.requests.single().url.encodedPath).isEqualTo("/api/v1/repos/forgejo/forgejo/forks")
    }

    @Test
    fun a_fork_the_account_already_has_is_refused() = runTest {
        val fork = with(codeberg) { ForgejoStarApi(client { status(HttpStatusCode.Conflict) }, ForgeInstance.Codeberg) }.fork("t", forgejoRepo)

        assertThat(fork).isEqualTo(ForgeResult.Failure(ForgeError.Http(409, null)))
    }

    @Test
    fun each_kind_of_work_asks_the_search_for_what_is_open_and_the_signed_in_person_s() = runTest {
        val issue = """[{"number":3,"title":"Crash","state":"open","created_at":"2026-09-29T15:09:06+02:00","repository":{"owner":"alice","name":"tool"}}]"""
        val api = with(codeberg) { ForgejoSearchApi(client { json(issue) }, ForgeInstance.Codeberg) }

        val found = api.work("t", "alice", WorkKind.REVIEW_REQUESTED).value()
        api.work("t", "alice", WorkKind.OWN_PULL_REQUESTS)
        api.work("t", "alice", WorkKind.ASSIGNED)

        assertThat(found.single().repo).isEqualTo(RepoId("alice", "tool", ForgeInstance.Codeberg))
        val asked = codeberg.requests.map { it.url.parameters }
        assertThat(codeberg.requests.map { it.url.encodedPath }.toSet()).containsExactly("/api/v1/repos/issues/search")
        assertThat(asked.map { it["state"] }.toSet()).containsExactly("open")
        assertThat(asked.map { it["sort"] }.toSet()).containsExactly("recentupdate")
        assertThat(asked.map { Triple(it["review_requested"], it["created"], it["assigned"]) }).containsExactly(
            Triple("true", null, null),
            Triple(null, "true", null),
            Triple(null, null, "true"),
        ).inOrder()
        assertThat(asked.map { it["type"] }).containsExactly("pulls", "pulls", null).inOrder()
        assertThat(codeberg.requests.map { it.headers["Authorization"] }.toSet()).containsExactly("token t")
    }

    @Test
    fun work_the_server_refuses_is_a_failure() = runTest {
        val api = with(codeberg) { ForgejoSearchApi(client { status(HttpStatusCode.InternalServerError) }, ForgeInstance.Codeberg) }

        assertThat(api.work("t", "alice", WorkKind.ASSIGNED)).isInstanceOf(ForgeResult.Failure::class.java)
    }

    @Test
    fun work_is_given_the_time_codeberg_takes_to_search_every_repository() = runTest {
        val api = with(codeberg) { ForgejoSearchApi(client { json("[]") }, ForgeInstance.Codeberg) }

        api.work("t", "alice", WorkKind.REVIEW_REQUESTED)
        api.issues("t", "crash")

        val patience = codeberg.requests.map { it.getCapabilityOrNull(io.ktor.client.plugins.HttpTimeoutCapability)?.socketTimeoutMillis }
        assertThat(patience).containsExactly(30_000L, null).inOrder()
    }

    @Test
    fun every_reachable_repository_is_read_fifty_at_a_time() = runTest {
        val pages = java.util.concurrent.CopyOnWriteArrayList<String>()
        val repo = { name: String -> """{"name":"$name","owner":{"login":"ana"},"updated_at":"2026-10-0${name.last()}T10:00:00Z"}""" }
        val api = with(codeberg) {
            ForgejoUserApi(
                client {
                    when (it.url.encodedPath) {
                        "/api/v1/user/repos" -> {
                            val page = it.url.parameters["page"]!!
                            pages += page
                            json(if (page == "1") "[${repo("r1")}]" else "[${repo("r2")}]", headers = mapOf("X-Total-Count" to "51"))
                        }
                        else -> json("""[{"username":"forgejo","avatar_url":"https://codeberg.org/avatars/forgejo"}]""")
                    }
                },
                ForgeInstance.Codeberg,
            )
        }

        val repos = api.reachableRepos("tok").value()

        assertThat(pages).containsExactly("1", "2")
        assertThat(repos.map { it.id.name }).containsExactly("r2", "r1").inOrder()
        assertThat(api.organizations("tok").value().map { it.login }).containsExactly("forgejo")
    }

    @Test
    fun the_heatmap_s_quarters_of_an_hour_add_up_to_days_where_the_reader_is() = runTest {
        val heatmap = """[{"timestamp": 1792452600, "contributions": 2}, {"timestamp": 1792455300, "contributions": 3}, {"timestamp": 1792540800, "contributions": 1}]"""
        val paris = with(codeberg) { ForgejoUserApi(client { json(heatmap) }, ForgeInstance.Codeberg, java.time.ZoneId.of("Europe/Paris")) }
        val utc = with(Codeberg()) { ForgejoUserApi(client { json(heatmap) }, ForgeInstance.Codeberg, java.time.ZoneOffset.UTC) }

        val inParis = paris.contributions(null, "earl-warren").value()
        val inUtc = utc.contributions(null, "earl-warren").value()

        assertThat(inParis.total).isEqualTo(6)
        assertThat(inParis.days.size).isEqualTo(2)
        assertThat(inUtc.days.size).isEqualTo(3)
        assertThat(codeberg.requests.single().url.encodedPath).isEqualTo("/api/v1/users/earl-warren/heatmap")
    }

    @Test
    fun a_sorted_search_asks_forgejo_for_that_order() = runTest {
        val api = with(codeberg) { ForgejoSearchApi(client { if (it.url.encodedPath.endsWith("/repos/search")) json("{\"data\": []}") else json("[]") }, ForgeInstance.Codeberg) }

        api.repositories(null, "tool").value()
        api.repositories(null, "tool", sort = SearchSort.STARS).value()
        api.repositories(null, "tool", sort = SearchSort.UPDATED).value()
        api.issues(null, "crash").value()
        api.issues(null, "crash", sort = SearchSort.NEWEST).value()
        api.issues(null, "crash", sort = SearchSort.UPDATED).value()

        val asked = codeberg.requests.map { it.url.parameters["sort"] to it.url.parameters["order"] }
        assertThat(asked).containsExactly(
            null to null,
            "stars" to "desc",
            "updated" to "desc",
            "relevance" to null,
            "latest" to null,
            "recentupdate" to null,
        ).inOrder()
    }

    @Test
    fun gitea_s_issue_search_takes_no_order() = runTest {
        val api = with(codeberg) { ForgejoSearchApi(client { json("[]") }, ForgeInstance.Gitea) }

        api.issues(null, "crash", sort = SearchSort.UPDATED).value()

        assertThat(codeberg.requests.single().url.parameters["sort"]).isNull()
        assertThat(api.sorts(SearchScope.ISSUES)).containsExactly(SearchSort.BEST_MATCH)
        assertThat(api.sorts(SearchScope.REPOSITORIES)).containsExactly(SearchSort.BEST_MATCH, SearchSort.STARS, SearchSort.UPDATED)
    }

    @Test
    fun a_page_of_reachable_repositories_that_fails_fails_them_all_rather_than_pass_for_the_whole() = runTest {
        val api = with(codeberg) {
            ForgejoUserApi(
                client {
                    if (it.url.parameters["page"] == "1") {
                        json("""[{"name":"r1","owner":{"login":"ana"},"updated_at":"2026-10-01T10:00:00Z"}]""", headers = mapOf("X-Total-Count" to "51"))
                    } else {
                        json("{}", HttpStatusCode.BadGateway)
                    }
                },
                ForgeInstance.Codeberg,
            )
        }

        assertThat(api.reachableRepos("tok")).isInstanceOf(ForgeResult.Failure::class.java)
    }

    @Test
    fun a_new_repository_is_made_under_the_account_with_its_readme_and_license() = runTest {
        val api = with(codeberg) { ForgejoStarApi(client { json("""{"name":"notes","owner":{"login":"me"}}""", HttpStatusCode.Created) }, ForgeInstance.Codeberg) }

        val made = api.createRepo("t", ForgeInstance.Codeberg, NewRepo("notes", "Field notes", license = RepoLicense.GPL_3))

        assertThat(made).isEqualTo(ForgeResult.Success(RepoId("me", "notes", ForgeInstance.Codeberg)))
        val request = codeberg.requests.single()
        assertThat(request.method).isEqualTo(HttpMethod.Post)
        assertThat(request.url.encodedPath).isEqualTo("/api/v1/user/repos")
        assertThat((request.body as io.ktor.http.content.TextContent).text)
            .isEqualTo("""{"name":"notes","description":"Field notes","private":false,"auto_init":true,"readme":"Default","license":"GPL-3.0-or-later"}""")
    }
}
