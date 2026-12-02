package fr.arthurbrugiere.forgeline.forge.forgejo

import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.forge.SearchApi
import fr.arthurbrugiere.forgeline.core.forge.StarApi
import fr.arthurbrugiere.forgeline.core.forge.UserApi
import fr.arthurbrugiere.forgeline.core.forge.map
import fr.arthurbrugiere.forgeline.core.model.Contributions
import fr.arthurbrugiere.forgeline.core.model.FirstIssueLabels
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.ForgeType
import fr.arthurbrugiere.forgeline.core.model.IssueSearchResult
import fr.arthurbrugiere.forgeline.core.model.PeoplePage
import fr.arthurbrugiere.forgeline.core.model.NewRepo
import fr.arthurbrugiere.forgeline.core.model.ProfileLink
import fr.arthurbrugiere.forgeline.core.model.Relation
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.RepoLicense
import fr.arthurbrugiere.forgeline.core.model.RepoSummary
import fr.arthurbrugiere.forgeline.core.model.SearchPage
import fr.arthurbrugiere.forgeline.core.model.SearchScope
import fr.arthurbrugiere.forgeline.core.model.SearchSort
import fr.arthurbrugiere.forgeline.core.model.UserProfile
import fr.arthurbrugiere.forgeline.core.model.UserSummary
import fr.arthurbrugiere.forgeline.core.model.WorkKind
import fr.arthurbrugiere.forgeline.forge.common.everyPage
import fr.arthurbrugiere.forgeline.forge.common.forgeCall
import fr.arthurbrugiere.forgeline.forge.forgejo.api.Issue
import fr.arthurbrugiere.forgeline.forge.forgejo.api.Organization
import fr.arthurbrugiere.forgeline.forge.forgejo.api.Repository
import fr.arthurbrugiere.forgeline.forge.forgejo.api.RepositoryMeta
import fr.arthurbrugiere.forgeline.forge.forgejo.api.SearchResults
import fr.arthurbrugiere.forgeline.forge.forgejo.api.User
import fr.arthurbrugiere.forgeline.forge.forgejo.api.UserHeatmapData
import fr.arthurbrugiere.forgeline.forge.forgejo.api.UserSearchResults
import fr.arthurbrugiere.forgeline.forge.forgejo.api.WatchInfo
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.Instant
import java.time.ZoneId
import fr.arthurbrugiere.forgeline.forge.forgejo.api.Label as ApiLabel

class ForgejoUserApi(
    private val httpClient: HttpClient,
    private val forge: ForgeInstance,
    private val zone: ZoneId = ZoneId.systemDefault(),
) : UserApi {
    override suspend fun contributions(token: String?, login: String): ForgeResult<Contributions> = forgeCall {
        httpClient.forgejoApi(forge, token, "users", login, "heatmap").toResult {
            val days = body<List<UserHeatmapData>>().groupBy { Instant.ofEpochSecond(required(it.timestamp, "a heatmap time")).atZone(zone).toLocalDate() }
            Contributions(days.mapValues { (_, quarters) -> quarters.sumOf { it.contributions.count() } })
        }
    }

    override suspend fun user(token: String?, login: String): ForgeResult<UserProfile> = forgeCall {
        coroutineScope {
            val org = async { httpClient.forgejoApi(forge, token, "orgs", login).status == HttpStatusCode.OK }
            val repos = async { httpClient.forgejoApi(forge, token, "users", login, "repos", query = mapOf("limit" to "1")).totalCount() }
            val response = httpClient.forgejoApi(forge, token, "users", login)
            if (response.status != HttpStatusCode.OK) return@coroutineScope response.failure()
            val user = response.body<User>()
            ForgeResult.Success(
                UserProfile(
                    login = user.name,
                    name = user.fullName?.ifBlank { null },
                    avatarUrl = user.avatarUrl,
                    bio = user.description?.ifBlank { null },
                    company = null,
                    location = user.location?.ifBlank { null },
                    website = user.website?.ifBlank { null },
                    followers = user.followersCount.count(),
                    following = user.followingCount.count(),
                    publicRepos = repos.await() ?: 0,
                    isOrganization = org.await(),
                    links = listOfNotNull(ProfileLink.email(user.email)),
                    createdAt = instant(user.created),
                ),
            )
        }
    }

    override suspend fun repos(token: String?, login: String, mine: Boolean, organization: Boolean): ForgeResult<List<RepoSummary>> = forgeCall {
        httpClient.forgejoApi(forge, token, "users", login, "repos", query = mapOf("limit" to "30"))
            .toResult { body<List<Repository>>().map { it.toSummary(forge) }.sortedByDescending { it.updatedAt } }
    }

    override suspend fun reachableRepos(token: String): ForgeResult<List<RepoSummary>> = forgeCall {
        val first = httpClient.forgejoApi(forge, token, "user", "repos", query = mapOf("limit" to "$PAGE", "page" to "1"))
        if (first.status != HttpStatusCode.OK) return@forgeCall first.failure()
        val pages = ((first.totalCount() ?: 0) + PAGE - 1) / PAGE
        val firstRepos = first.body<List<Repository>>()
        everyPage(2..pages.coerceAtMost(MAX_PAGES)) { page ->
            httpClient.forgejoApi(forge, token, "user", "repos", query = mapOf("limit" to "$PAGE", "page" to "$page")).toResult { body<List<Repository>>() }
        }.map { rest -> (firstRepos + rest).map { it.toSummary(forge) }.distinctBy { it.id }.sortedByDescending { it.updatedAt } }
    }

    override suspend fun organizations(token: String): ForgeResult<List<UserSummary>> = forgeCall {
        httpClient.forgejoApi(forge, token, "user", "orgs", query = mapOf("limit" to "$PAGE"))
            .toResult { body<List<Organization>>().map { UserSummary(it.username ?: it.name.orEmpty(), it.avatarUrl, isOrganization = true, forge = forge) }.filter { it.login.isNotEmpty() } }
    }

    override suspend fun starred(token: String?, login: String): ForgeResult<List<RepoSummary>> = forgeCall {
        httpClient.forgejoApi(forge, token, "users", login, "starred", query = mapOf("limit" to "30"))
            .toResult { body<List<Repository>>().map { it.toSummary(forge) } }
    }

    override suspend fun isFollowing(token: String, login: String): ForgeResult<Boolean> = forgeCall {
        val response = httpClient.forgejoApi(forge, token, "user", "following", login)
        when (response.status) {
            HttpStatusCode.NoContent -> ForgeResult.Success(true)
            HttpStatusCode.NotFound -> ForgeResult.Success(false)
            else -> response.failure()
        }
    }

    override suspend fun setFollowing(token: String, login: String, follow: Boolean): ForgeResult<Unit> = forgeCall {
        httpClient.forgejoApi(forge, token, "user", "following", login, method = if (follow) HttpMethod.Put else HttpMethod.Delete).toResult { }
    }

    override suspend fun people(token: String?, login: String, relation: Relation, page: Int): ForgeResult<PeoplePage> = forgeCall {
        val path = if (relation == Relation.FOLLOWERS) "followers" else "following"
        httpClient.forgejoApi(forge, token, "users", login, path, query = mapOf("limit" to "$PEOPLE_PER_PAGE", "page" to "$page")).toResult {
            val people = body<List<User>>()
            PeoplePage(people.map { it.toSummary(forge) }, nextPage() ?: (page + 1).takeIf { people.size == PEOPLE_PER_PAGE })
        }
    }

    override suspend fun repoPeople(token: String?, repo: RepoId, relation: Relation, page: Int): ForgeResult<PeoplePage> = forgeCall {
        if (relation != Relation.STARGAZERS) return@forgeCall ForgeResult.Failure(ForgeError.Unsupported)
        httpClient.forgejoApi(forge, token, "repos", repo.owner, repo.name, "stargazers", query = mapOf("limit" to "$PEOPLE_PER_PAGE", "page" to "$page")).toResult {
            val people = body<List<User>>()
            PeoplePage(people.map { it.toSummary(forge) }, nextPage() ?: (page + 1).takeIf { people.size == PEOPLE_PER_PAGE })
        }
    }
}

class ForgejoStarApi(private val httpClient: HttpClient, private val forge: ForgeInstance) : StarApi {
    override suspend fun starredStatus(token: String, repos: List<RepoId>): ForgeResult<Map<RepoId, Boolean>> = forgeCall {
        val gate = Semaphore(CONCURRENCY)
        val answers = coroutineScope {
            repos.map { repo ->
                async {
                    gate.withPermit {
                        val response = httpClient.forgejoApi(forge, token, "user", "starred", repo.owner, repo.name)
                        when (response.status) {
                            HttpStatusCode.NoContent -> repo to true
                            HttpStatusCode.NotFound -> repo to false
                            else -> null
                        }
                    }
                }
            }.awaitAll()
        }
        ForgeResult.Success(answers.filterNotNull().toMap())
    }

    override suspend fun setStarred(token: String, repo: RepoId, starred: Boolean): ForgeResult<Unit> = forgeCall {
        httpClient.forgejoApi(forge, token, "user", "starred", repo.owner, repo.name, method = if (starred) HttpMethod.Put else HttpMethod.Delete)
            .toResult { }
    }

    override suspend fun isWatching(token: String, repo: RepoId): ForgeResult<Boolean> = forgeCall {
        val response = httpClient.forgejoApi(forge, token, "repos", repo.owner, repo.name, "subscription")
        if (response.status == HttpStatusCode.NotFound) ForgeResult.Success(false) else response.toResult { body<WatchInfo>().subscribed == true }
    }

    override suspend fun setWatching(token: String, repo: RepoId, watching: Boolean): ForgeResult<Unit> = forgeCall {
        httpClient.forgejoApi(forge, token, "repos", repo.owner, repo.name, "subscription", method = if (watching) HttpMethod.Put else HttpMethod.Delete)
            .toResult { }
    }

    override suspend fun createRepo(token: String, forge: ForgeInstance, repo: NewRepo): ForgeResult<RepoId> = forgeCall {
        val payload = buildJsonObject {
            put("name", repo.name)
            if (repo.description.isNotBlank()) put("description", repo.description.trim())
            put("private", repo.isPrivate)
            put("auto_init", repo.withReadme || repo.license != null)
            if (repo.withReadme || repo.license != null) put("readme", "Default")
            repo.license?.let {
                put(
                    "license",
                    when (it) {
                        RepoLicense.MIT -> "MIT"
                        RepoLicense.APACHE_2 -> "Apache-2.0"
                        RepoLicense.GPL_3 -> "GPL-3.0-or-later"
                    },
                )
            }
        }
        httpClient.forgejoApi(forge, token, "user", "repos", method = HttpMethod.Post, body = payload).toResult { body<Repository>().id(forge) }
    }

    override suspend fun fork(token: String, repo: RepoId): ForgeResult<RepoId> = forgeCall {
        val response = httpClient.forgejoApi(forge, token, "repos", repo.owner, repo.name, "forks", method = HttpMethod.Post, body = buildJsonObject { })
        response.toResult { body<Repository>().id(forge) }
    }

    private companion object {
        const val CONCURRENCY = 4
    }
}

class ForgejoSearchApi(private val httpClient: HttpClient, private val forge: ForgeInstance) : SearchApi {
    override fun sorts(scope: SearchScope): Set<SearchSort> = when (scope) {
        SearchScope.REPOSITORIES -> setOf(SearchSort.BEST_MATCH, SearchSort.STARS, SearchSort.UPDATED)
        SearchScope.ISSUES -> if (forge.type == ForgeType.GITEA) setOf(SearchSort.BEST_MATCH) else setOf(SearchSort.BEST_MATCH, SearchSort.NEWEST, SearchSort.UPDATED)
        SearchScope.USERS -> setOf(SearchSort.BEST_MATCH)
    }

    override suspend fun repositories(token: String?, query: String, page: Int, sort: SearchSort): ForgeResult<SearchPage<RepoSummary>> = forgeCall {
        val order = when (sort) {
            SearchSort.STARS -> mapOf("sort" to "stars", "order" to "desc")
            SearchSort.UPDATED -> mapOf("sort" to "updated", "order" to "desc")
            SearchSort.BEST_MATCH, SearchSort.NEWEST -> emptyMap()
        }
        val response = httpClient.forgejoApi(forge, token, "repos", "search", query = params(query, page) + order)
        response.toResult {
            val items = body<SearchResults>().`data`.orEmpty().map { it.toSummary(forge) }
            SearchPage(items, totalCount() ?: items.size, nextPage())
        }
    }

    override suspend fun firstIssues(token: String?, repos: List<RepoId>): ForgeResult<List<IssueSearchResult>> = coroutineScope {
        val gate = Semaphore(FIRST_ISSUES_CONCURRENCY)
        val answers = repos.distinct().map { repo -> async { gate.withPermit { firstIssues(token, repo) } } }.awaitAll()
        val read = answers.filterIsInstance<ForgeResult.Success<List<IssueSearchResult>>>()
        if (read.isEmpty() && answers.isNotEmpty()) answers.first() else ForgeResult.Success(read.flatMap { it.value }.sortedByDescending { it.issue.createdAt })
    }

    private suspend fun firstIssues(token: String?, repo: RepoId): ForgeResult<List<IssueSearchResult>> = forgeCall {
        coroutineScope {
            val shared = async { httpClient.forgejoApi(forge, token, "orgs", repo.owner, "labels", query = mapOf("limit" to "$PAGE_SIZE")) }
            val own = httpClient.forgejoApi(forge, token, "repos", repo.owner, repo.name, "labels", query = mapOf("limit" to "$PAGE_SIZE"))
            if (own.status != HttpStatusCode.OK) {
                shared.cancel()
                return@coroutineScope own.failure()
            }
            val fromOrganisation = shared.await().takeIf { it.status == HttpStatusCode.OK }?.body<List<ApiLabel>>().orEmpty()
            val marking = (own.body<List<ApiLabel>>() + fromOrganisation).mapNotNull { it.name }.filter(FirstIssueLabels::matches).distinct()
            if (marking.isEmpty()) return@coroutineScope ForgeResult.Success(emptyList())
            val query = mapOf("labels" to marking.joinToString(","), "state" to "open", "type" to "issues", "limit" to "$FIRST_ISSUES_PER_REPO")
            httpClient.forgejoApi(forge, token, "repos", repo.owner, repo.name, "issues", query = query).toResult {
                body<List<Issue>>().map { IssueSearchResult(repo, it.toSummary()) }.filter { found -> found.issue.labels.any { FirstIssueLabels.matches(it.name) } }
            }
        }
    }

    override suspend fun topic(token: String?, topic: String, page: Int): ForgeResult<SearchPage<RepoSummary>> = forgeCall {
        val query = params(topic.trim().lowercase(), page) + mapOf("topic" to "true", "sort" to "stars", "order" to "desc")
        val response = httpClient.forgejoApi(forge, token, "repos", "search", query = query)
        response.toResult {
            val items = body<SearchResults>().`data`.orEmpty().map { it.toSummary(forge) }
            SearchPage(items, totalCount() ?: items.size, nextPage())
        }
    }

    override suspend fun issues(token: String?, query: String, page: Int, sort: SearchSort): ForgeResult<SearchPage<IssueSearchResult>> = forgeCall {
        val order = when {
            forge.type == ForgeType.GITEA -> null
            sort == SearchSort.NEWEST -> "latest"
            sort == SearchSort.UPDATED -> "recentupdate"
            else -> "relevance"
        }
        val response = httpClient.forgejoApi(forge, token, "repos", "issues", "search", query = params(query, page) + listOfNotNull(order?.let { "sort" to it }))
        response.toResult {
            val items = body<List<Issue>>().mapNotNull { issue ->
                issue.repository?.repoId(forge)?.let { IssueSearchResult(it, issue.toSummary()) }
            }
            SearchPage(items, totalCount() ?: items.size, nextPage())
        }
    }

    override suspend fun users(token: String?, query: String, page: Int): ForgeResult<SearchPage<UserSummary>> = forgeCall {
        val response = httpClient.forgejoApi(forge, token, "users", "search", query = params(query, page))
        response.toResult {
            val items = body<UserSearchResults>().`data`.orEmpty().map { it.toSummary(forge) }
            SearchPage(items, totalCount() ?: items.size, nextPage())
        }
    }

    override suspend fun work(token: String, login: String, kind: WorkKind): ForgeResult<List<IssueSearchResult>> = forgeCall {
        val mine = when (kind) {
            WorkKind.REVIEW_REQUESTED -> mapOf("review_requested" to "true", "type" to "pulls")
            WorkKind.OWN_PULL_REQUESTS -> mapOf("created" to "true", "type" to "pulls")
            WorkKind.ASSIGNED -> mapOf("assigned" to "true")
        }
        val response = httpClient.forgejoApi(forge, token, "repos", "issues", "search", query = mapOf("state" to "open", "limit" to "$PAGE_SIZE", "sort" to "recentupdate") + mine, patienceMillis = WORK_PATIENCE_MILLIS)
        response.toResult {
            body<List<Issue>>().mapNotNull { issue ->
                issue.repository?.repoId(forge)?.let { IssueSearchResult(it, issue.toSummary()) }
            }
        }
    }

    private fun params(query: String, page: Int) = mapOf("q" to query, "page" to page.toString(), "limit" to "$PAGE_SIZE")

    private companion object {
        const val PAGE_SIZE = 30
        const val FIRST_ISSUES_CONCURRENCY = 4
        const val FIRST_ISSUES_PER_REPO = 10

        const val WORK_PATIENCE_MILLIS = 30_000L
    }
}

private const val PAGE = 50
private const val PEOPLE_PER_PAGE = 50
private const val MAX_PAGES = 20

private fun RepositoryMeta.repoId(forge: ForgeInstance): RepoId? {
    val owner = owner ?: return null
    val name = name ?: return null
    return RepoId(owner, name, forge)
}
