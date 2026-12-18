package fr.arthurbrugiere.forgeline.forge.gitlab

import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.forge.StarApi
import fr.arthurbrugiere.forgeline.core.forge.UserApi
import fr.arthurbrugiere.forgeline.core.forge.map
import fr.arthurbrugiere.forgeline.core.model.Contributions
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.NewRepo
import fr.arthurbrugiere.forgeline.core.model.PeoplePage
import fr.arthurbrugiere.forgeline.core.model.Relation
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.RepoOrder
import fr.arthurbrugiere.forgeline.core.model.RepoPage
import fr.arthurbrugiere.forgeline.core.model.RepoSummary
import fr.arthurbrugiere.forgeline.core.model.UserProfile
import fr.arthurbrugiere.forgeline.core.model.UserSummary
import fr.arthurbrugiere.forgeline.core.model.WatchLevel
import fr.arthurbrugiere.forgeline.forge.common.everyPage
import fr.arthurbrugiere.forgeline.forge.common.forgeCall
import fr.arthurbrugiere.forgeline.forge.common.orNull
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.encodeURLPathPart
import io.ktor.http.isSuccess
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.LocalDate

class GitLabUserApi(
    private val httpClient: HttpClient,
    private val forge: ForgeInstance = ForgeInstance.GitLab,
) : UserApi {
    override suspend fun user(token: String?, login: String): ForgeResult<UserProfile> = forgeCall {
        val userRes = httpClient.gitlabApi(forge, token, "users", query = mapOf("username" to login))
        if (userRes.status.isSuccess()) {
            val users = userRes.body<List<GitLabUserJson>>()
            val user = users.firstOrNull { it.username.equals(login, ignoreCase = true) }
            if (user != null) {
                return@forgeCall coroutineScope {
                    val full = async {
                        orNull {
                            httpClient.gitlabApi(forge, token, "users", user.id.toString()).takeIf { it.status.isSuccess() }?.body<GitLabUserJson>()
                        }
                    }
                    val status = async {
                        orNull {
                            httpClient.gitlabApi(forge, token, "users", user.id.toString(), "status").takeIf { it.status.isSuccess() }?.body<GitLabUserStatusJson>()
                        }?.toStatus()
                    }
                    val reposRes = httpClient.gitlabApi(forge, token, "users", user.id.toString(), "projects", query = mapOf("per_page" to "1"))
                    val reposCount = reposRes.totalCount() ?: 0
                    ForgeResult.Success((full.await() ?: user).toProfile(reposCount).copy(status = status.await()))
                }
            }
        }

        val groupRes = httpClient.gitlabApi(forge, token, "groups", login)
        if (groupRes.status.isSuccess()) {
            val group = groupRes.body<GitLabGroupJson>()
            val reposRes = httpClient.gitlabApi(forge, token, "groups", login, "projects", query = mapOf("per_page" to "1"))
            val reposCount = reposRes.totalCount() ?: 0
            return@forgeCall ForgeResult.Success(group.toProfile(reposCount))
        }

        ForgeResult.Failure(ForgeError.Http(404, "User or group $login not found"))
    }

    override suspend fun repos(token: String?, login: String, mine: Boolean, organization: Boolean): ForgeResult<List<RepoSummary>> = forgeCall {
        val userProjectsRes = httpClient.gitlabApi(
            forge, token, "users", login, "projects",
            query = mapOf("order_by" to "updated_at", "sort" to "desc", "per_page" to "30"),
        )
        if (userProjectsRes.status.isSuccess()) {
            return@forgeCall ForgeResult.Success(userProjectsRes.body<List<GitLabProjectJson>>().map { it.toSummary(forge) })
        }

        val groupProjectsRes = httpClient.gitlabApi(
            forge, token, "groups", login, "projects",
            query = mapOf("order_by" to "updated_at", "sort" to "desc", "per_page" to "30"),
        )
        groupProjectsRes.toResult { body<List<GitLabProjectJson>>().map { it.toSummary(forge) } }
    }

    override val repoOrders: List<RepoOrder> = RepoOrder.entries

    override suspend fun repoPage(token: String?, login: String, mine: Boolean, organization: Boolean, order: RepoOrder, page: Int): ForgeResult<RepoPage> = forgeCall {
        val query = mapOf(
            "order_by" to when {
                order.byName -> "path"
                order.byStars -> "star_count"
                else -> "last_activity_at"
            },
            "sort" to if (order.descending) "desc" else "asc",
            "per_page" to "$REPOS_PER_PAGE",
            "page" to "$page",
        )
        if (!organization) {
            val own = httpClient.gitlabApi(forge, token, "users", login, "projects", query = query)
            if (own.status.isSuccess()) {
                return@forgeCall ForgeResult.Success(RepoPage(own.body<List<GitLabProjectJson>>().map { it.toSummary(forge) }, own.nextPage()?.takeIf { it > page }))
            }
        }
        httpClient.gitlabApi(forge, token, "groups", login, "projects", query = query)
            .toResult { RepoPage(body<List<GitLabProjectJson>>().map { it.toSummary(forge) }, nextPage()?.takeIf { it > page }) }
    }

    override suspend fun starredPage(token: String?, login: String, page: Int): ForgeResult<RepoPage> = forgeCall {
        val userRes = httpClient.gitlabApi(forge, token, "users", query = mapOf("username" to login))
        if (!userRes.status.isSuccess()) return@forgeCall ForgeResult.Success(RepoPage(emptyList(), nextPage = null))
        val user = userRes.body<List<GitLabUserJson>>().firstOrNull { it.username.equals(login, ignoreCase = true) }
            ?: return@forgeCall ForgeResult.Success(RepoPage(emptyList(), nextPage = null))
        httpClient.gitlabApi(forge, token, "users", user.id.toString(), "starred_projects", query = mapOf("per_page" to "$REPOS_PER_PAGE", "page" to "$page"))
            .toResult { RepoPage(body<List<GitLabProjectJson>>().map { it.toSummary(forge) }, nextPage()?.takeIf { it > page }) }
    }

    override suspend fun reachableRepos(token: String): ForgeResult<List<RepoSummary>> = forgeCall {
        val query = mapOf("membership" to "true", "order_by" to "last_activity_at", "sort" to "desc", "per_page" to "100")
        val first = httpClient.gitlabApi(forge, token, "projects", query = query + ("page" to "1"))
        if (!first.status.isSuccess()) return@forgeCall first.failure()
        val last = (first.lastPage() ?: 1).coerceAtMost(MAX_REACHABLE_PAGES)
        val firstRepos = first.body<List<GitLabProjectJson>>()
        everyPage(2..last) { page ->
            httpClient.gitlabApi(forge, token, "projects", query = query + ("page" to "$page")).toResult { body<List<GitLabProjectJson>>() }
        }.map { rest -> (firstRepos + rest).map { it.toSummary(forge) }.distinctBy { it.id } }
    }

    override suspend fun organizations(token: String): ForgeResult<List<UserSummary>> = forgeCall {
        httpClient.gitlabApi(forge, token, "groups", query = mapOf("min_access_level" to "10", "per_page" to "100"))
            .toResult { body<List<GitLabGroupJson>>().map { it.toSummary(forge) } }
    }

    override suspend fun contributions(token: String?, login: String): ForgeResult<Contributions> = forgeCall {
        val response = httpClient.get("${forge.webUrl}/users/${login.encodeURLPathPart()}/calendar.json") { header(HttpHeaders.Accept, "application/json") }
        response.toResult { Contributions(body<Map<String, Int>>().mapKeys { LocalDate.parse(it.key) }) }
    }

    override suspend fun starred(token: String?, login: String): ForgeResult<List<RepoSummary>> = forgeCall {
        val userRes = httpClient.gitlabApi(forge, token, "users", query = mapOf("username" to login))
        if (!userRes.status.isSuccess()) return@forgeCall ForgeResult.Success(emptyList())

        val users = userRes.body<List<GitLabUserJson>>()
        val user = users.firstOrNull { it.username.equals(login, ignoreCase = true) }
            ?: return@forgeCall ForgeResult.Success(emptyList())

        httpClient.gitlabApi(forge, token, "users", user.id.toString(), "starred_projects", query = mapOf("per_page" to "30"))
            .toResult { body<List<GitLabProjectJson>>().map { it.toSummary(forge) } }
    }

    override suspend fun isFollowing(token: String, login: String): ForgeResult<Boolean> = forgeCall {
        val res = httpClient.gitlabApi(forge, token, "user", "following", query = mapOf("per_page" to "100"))
        if (!res.status.isSuccess()) return@forgeCall ForgeResult.Success(false)
        val following = res.body<List<GitLabUserJson>>()
        ForgeResult.Success(following.any { it.username.equals(login, ignoreCase = true) })
    }

    override suspend fun setFollowing(token: String, login: String, follow: Boolean): ForgeResult<Unit> = forgeCall {
        val userRes = httpClient.gitlabApi(forge, token, "users", query = mapOf("username" to login))
        if (!userRes.status.isSuccess()) return@forgeCall userRes.failure()

        val user = userRes.body<List<GitLabUserJson>>().firstOrNull { it.username.equals(login, ignoreCase = true) }
            ?: return@forgeCall ForgeResult.Failure(ForgeError.Http(404, "User $login not found"))

        val action = if (follow) "follow" else "unfollow"
        val res = httpClient.gitlabApi(forge, token, "users", user.id.toString(), action, method = HttpMethod.Post)
        if (res.status.isSuccess()) ForgeResult.Success(Unit) else res.failure()
    }

    override suspend fun people(token: String?, login: String, relation: Relation, page: Int): ForgeResult<PeoplePage> = forgeCall {
        val userRes = httpClient.gitlabApi(forge, token, "users", query = mapOf("username" to login))
        if (!userRes.status.isSuccess()) return@forgeCall userRes.failure()
        val user = userRes.body<List<GitLabUserJson>>().firstOrNull { it.username.equals(login, ignoreCase = true) }
            ?: return@forgeCall ForgeResult.Failure(ForgeError.Unsupported)
        val path = if (relation == Relation.FOLLOWERS) "followers" else "following"
        httpClient.gitlabApi(forge, token, "users", user.id.toString(), path, query = mapOf("per_page" to "$PEOPLE_PER_PAGE", "page" to "$page")).toResult {
            PeoplePage(body<List<GitLabUserJson>>().map { UserSummary(it.username, it.avatarUrl, isOrganization = false, forge = forge) }, nextPage())
        }
    }

    override suspend fun repoPeople(token: String?, repo: RepoId, relation: Relation, page: Int): ForgeResult<PeoplePage> = forgeCall {
        if (relation != Relation.STARGAZERS) return@forgeCall ForgeResult.Failure(ForgeError.Unsupported)
        httpClient.gitlabApi(forge, token, "projects", repo.fullName, "starrers", query = mapOf("per_page" to "$PEOPLE_PER_PAGE", "page" to "$page")).toResult {
            PeoplePage(body<List<GitLabStarrerJson>>().map { UserSummary(it.user.username, it.user.avatarUrl, isOrganization = false, forge = forge) }, nextPage())
        }
    }
}

@Serializable
private data class GitLabStarrerJson(val user: GitLabUserJson)

private const val PEOPLE_PER_PAGE = 50

class GitLabStarApi(
    private val httpClient: HttpClient,
    private val forge: ForgeInstance = ForgeInstance.GitLab,
) : StarApi {
    override suspend fun starredStatus(token: String, repos: List<RepoId>): ForgeResult<Map<RepoId, Boolean>> = forgeCall {
        if (repos.isEmpty()) return@forgeCall ForgeResult.Success(emptyMap())
        val starred = mutableSetOf<String>()
        var page: Int? = 1
        while (page != null && page <= MAX_PAGES) {
            val response = httpClient.gitlabApi(
                forge, token, "projects",
                query = mapOf("starred" to "true", "simple" to "true", "per_page" to "100", "page" to page.toString()),
            )
            if (!response.status.isSuccess()) return@forgeCall response.failure()
            response.body<List<GitLabProjectJson>>().mapTo(starred) { it.pathWithNamespace.lowercase() }
            page = response.nextPage()
        }
        ForgeResult.Success(repos.distinct().associateWith { it.fullName.lowercase() in starred })
    }

    override suspend fun setStarred(token: String, repo: RepoId, starred: Boolean): ForgeResult<Unit> = forgeCall {
        val action = if (starred) "star" else "unstar"
        val response = httpClient.gitlabApi(repo.forge, token, "projects", repo.fullName, action, method = HttpMethod.Post)
        if (response.status.isSuccess() || response.status == HttpStatusCode.NotModified) {
            ForgeResult.Success(Unit)
        } else {
            response.failure()
        }
    }

    override suspend fun isWatching(token: String, repo: RepoId): ForgeResult<Boolean> = forgeCall {
        httpClient.gitlabApi(repo.forge, token, "projects", repo.fullName, "notification_settings")
            .toResult { body<GitLabNotificationLevelJson>().level == WATCH }
    }

    override suspend fun setWatching(token: String, repo: RepoId, watching: Boolean): ForgeResult<Unit> = forgeCall {
        httpClient.gitlabApi(
            repo.forge, token, "projects", repo.fullName, "notification_settings",
            method = HttpMethod.Put, body = buildJsonObject { put("level", if (watching) WATCH else "global") },
        ).toResult { }
    }

    override val watchLevels: List<WatchLevel> = listOf(WatchLevel.DEFAULT, WatchLevel.PARTICIPATING, WatchLevel.MENTIONS, WatchLevel.WATCHING, WatchLevel.IGNORING)

    override suspend fun watchLevel(token: String, repo: RepoId): ForgeResult<WatchLevel> = forgeCall {
        httpClient.gitlabApi(repo.forge, token, "projects", repo.fullName, "notification_settings")
            .toResult { body<GitLabNotificationLevelJson>().level.let { level -> GITLAB_LEVELS.entries.firstOrNull { it.value == level }?.key ?: WatchLevel.CUSTOM } }
    }

    override suspend fun setWatchLevel(token: String, repo: RepoId, level: WatchLevel): ForgeResult<Unit> = forgeCall {
        val named = GITLAB_LEVELS[level] ?: return@forgeCall ForgeResult.Failure(ForgeError.Unsupported)
        httpClient.gitlabApi(
            repo.forge, token, "projects", repo.fullName, "notification_settings",
            method = HttpMethod.Put, body = buildJsonObject { put("level", named) },
        ).toResult { }
    }

    override suspend fun createRepo(token: String, forge: ForgeInstance, repo: NewRepo): ForgeResult<RepoId> = forgeCall {
        val payload = buildJsonObject {
            put("name", repo.name)
            put("path", repo.name)
            if (repo.description.isNotBlank()) put("description", repo.description.trim())
            put("visibility", if (repo.isPrivate) "private" else "public")
            put("initialize_with_readme", repo.withReadme)
        }
        httpClient.gitlabApi(forge, token, "projects", method = HttpMethod.Post, body = payload)
            .toResult { body<GitLabProjectJson>().pathWithNamespace.let { path -> RepoId(path.substringBeforeLast('/'), path.substringAfterLast('/'), forge) } }
    }

    override suspend fun fork(token: String, repo: RepoId): ForgeResult<RepoId> = forgeCall {
        httpClient.gitlabApi(repo.forge, token, "projects", repo.fullName, "fork", method = HttpMethod.Post)
            .toResult { body<GitLabProjectJson>().pathWithNamespace.let { path -> RepoId(path.substringBeforeLast('/'), path.substringAfterLast('/'), repo.forge) } }
    }

    private companion object {
        const val WATCH = "watch"

        const val MAX_PAGES = 10
    }
}

@Serializable
private data class GitLabNotificationLevelJson(val level: String = "")

private const val MAX_REACHABLE_PAGES = 10

private val GITLAB_LEVELS = mapOf(
    WatchLevel.DEFAULT to "global",
    WatchLevel.PARTICIPATING to "participating",
    WatchLevel.MENTIONS to "mention",
    WatchLevel.WATCHING to "watch",
    WatchLevel.IGNORING to "disabled",
)

private const val REPOS_PER_PAGE = 30
