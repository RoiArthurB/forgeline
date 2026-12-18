package fr.arthurbrugiere.forgeline.forge.github

import com.apollographql.apollo.api.Optional
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.forge.UserApi
import fr.arthurbrugiere.forgeline.core.forge.map
import fr.arthurbrugiere.forgeline.core.model.Contributions
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.Gist
import fr.arthurbrugiere.forgeline.core.model.GistFile
import fr.arthurbrugiere.forgeline.core.model.GistPage
import fr.arthurbrugiere.forgeline.core.model.GistSummary
import fr.arthurbrugiere.forgeline.core.model.OwnerStatus
import fr.arthurbrugiere.forgeline.core.model.PeoplePage
import fr.arthurbrugiere.forgeline.core.model.ProfileLink
import fr.arthurbrugiere.forgeline.core.model.Relation
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.RepoOrder
import fr.arthurbrugiere.forgeline.core.model.RepoPage
import fr.arthurbrugiere.forgeline.core.model.RepoSummary
import fr.arthurbrugiere.forgeline.core.model.StarList
import fr.arthurbrugiere.forgeline.core.model.UserProfile
import fr.arthurbrugiere.forgeline.core.model.UserSummary
import fr.arthurbrugiere.forgeline.core.model.distinctPlaces
import fr.arthurbrugiere.forgeline.forge.common.ForgeJson
import fr.arthurbrugiere.forgeline.forge.common.everyPage
import fr.arthurbrugiere.forgeline.forge.common.forgeCall
import fr.arthurbrugiere.forgeline.forge.common.orNull
import fr.arthurbrugiere.forgeline.forge.github.graphql.ContributionsQuery
import fr.arthurbrugiere.forgeline.forge.github.graphql.PinnedReposQuery
import fr.arthurbrugiere.forgeline.forge.github.graphql.ProfileExtrasQuery
import fr.arthurbrugiere.forgeline.forge.github.graphql.StarListItemsQuery
import fr.arthurbrugiere.forgeline.forge.github.graphql.StarListsQuery
import fr.arthurbrugiere.forgeline.forge.github.graphql.fragment.ListItems
import fr.arthurbrugiere.forgeline.forge.github.graphql.fragment.PinnedRepoItems
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.time.Instant
import java.time.LocalDate

class GitHubUserApi(
    private val httpClient: HttpClient,
    private val apiBaseUrl: String = "https://api.github.com",
) : UserApi {
    override suspend fun pinnedRepos(token: String?, login: String): ForgeResult<List<RepoSummary>> = forgeCall {
        if (token == null) return@forgeCall ForgeResult.Success(emptyList())
        httpClient.gitHubOperation(apiBaseUrl, token, PinnedReposQuery(login)).map { data ->
            val owner = data.repositoryOwner
            (owner?.onUser?.pinnedItems?.pinnedRepoItems ?: owner?.onOrganization?.pinnedItems?.pinnedRepoItems)?.repos().orEmpty()
        }
    }

    override suspend fun starLists(token: String): ForgeResult<List<StarList>> = forgeCall {
        readStarLists(token).map { lists ->
            if (lists.none { EMOJI_CODE.containsMatchIn(it.name) }) return@map lists
            val emojis = emojis(token)
            lists.map { it.copy(name = withEmojis(it.name, emojis)) }
        }
    }

    private suspend fun emojis(token: String): Map<String, String> = orNull {
        httpClient.gitHubApi(apiBaseUrl, token, "emojis").takeIf { it.status == HttpStatusCode.OK }?.body<Map<String, String>>()
    }.orEmpty().mapNotNull { (code, image) -> emojiOfImage(image)?.let { code to it } }.toMap()

    private suspend fun readStarLists(token: String): ForgeResult<List<StarList>> = forgeCall {
        httpClient.gitHubOperation(apiBaseUrl, token, StarListsQuery()).map { data ->
            data.viewer.lists.nodes.orEmpty().filterNotNull().map { list ->
                val repos = list.items.listItems.repos().toMutableList()
                var page = list.items.listItems.pageInfo
                var pages = 1
                while (page.hasNextPage && page.endCursor != null && pages < MAX_LIST_PAGES) {
                    val more = httpClient.gitHubOperation(apiBaseUrl, token, StarListItemsQuery(list.id, Optional.presentIfNotNull(page.endCursor)))
                    val read = (more as? ForgeResult.Success)?.value?.node?.onUserList?.items?.listItems ?: break
                    repos += read.repos()
                    page = read.pageInfo
                    pages++
                }
                StarList(list.id, list.name, list.description?.takeIf { it.isNotBlank() }, repos)
            }
        }
    }

    override suspend fun contributions(token: String?, login: String): ForgeResult<Contributions> {
        if (token == null) return ForgeResult.Failure(fr.arthurbrugiere.forgeline.core.forge.ForgeError.Unauthorized)
        return forgeCall {
            httpClient.gitHubOperation(apiBaseUrl, token, ContributionsQuery(login)).map { data ->
                val weeks = data.user?.contributionsCollection?.contributionCalendar?.weeks.orEmpty()
                Contributions(weeks.flatMap { it.contributionDays }.associate { day -> LocalDate.parse(day.date) to day.contributionCount })
            }
        }
    }

    override suspend fun user(token: String?, login: String): ForgeResult<UserProfile> = forgeCall {
        coroutineScope {
            val social = async {
                orNull {
                    httpClient.gitHubApi(apiBaseUrl, token, "users", login, "social_accounts")
                        .takeIf { it.status == HttpStatusCode.OK }?.body<List<SocialAccountJson>>()
                }.orEmpty()
            }
            val extras = async {
                if (token == null) null else orNull { (httpClient.gitHubOperation(apiBaseUrl, token, ProfileExtrasQuery(login)) as? ForgeResult.Success)?.value?.repositoryOwner }
            }
            httpClient.gitHubApi(apiBaseUrl, token, "users", login).toResult {
                val profile = body<ProfileJson>()
                val owner = extras.await()
                profile.toModel().copy(
                    links = profile.links(social.await()),
                    sponsorsUrl = "https://github.com/sponsors/${profile.login}".takeIf { owner?.sponsorable() == true },
                    pronouns = owner?.onUser?.pronouns?.takeIf { it.isNotBlank() },
                    status = owner?.onUser?.status?.let { OwnerStatus(it.emoji.orEmpty(), it.message.orEmpty(), it.indicatesLimitedAvailability) }?.takeUnless { it.isEmpty },
                )
            }
        }
    }

    override suspend fun repos(token: String?, login: String, mine: Boolean, organization: Boolean): ForgeResult<List<RepoSummary>> = forgeCall {
        val query = mapOf("sort" to "updated", "per_page" to "30")
        val response = when {
            mine && token != null -> httpClient.gitHubApi(apiBaseUrl, token, "user", "repos", query = query + ("affiliation" to "owner"))
            organization -> httpClient.gitHubApi(apiBaseUrl, token, "orgs", login, "repos", query = query + ("type" to "all"))
            else -> httpClient.gitHubApi(apiBaseUrl, token, "users", login, "repos", query = query)
        }
        response.toResult { body<List<RepoJson>>().map { it.toModel() } }
    }

    override val repoOrders: List<RepoOrder> = RepoOrder.entries

    override suspend fun repoPage(token: String?, login: String, mine: Boolean, organization: Boolean, order: RepoOrder, page: Int): ForgeResult<RepoPage> = forgeCall {
        val paging = mapOf("per_page" to "$REPOS_PER_PAGE", "page" to "$page")
        if (order.byStars) {
            val owner = if (organization) "org:$login" else "user:$login"
            val query = paging + mapOf("q" to "$owner fork:true", "sort" to "stars", "order" to if (order.descending) "desc" else "asc")
            return@forgeCall httpClient.gitHubApi(apiBaseUrl, token, "search", "repositories", query = query)
                .toResult { RepoPage(body<RepoSearchJson>().items.map { it.toModel() }, nextPage()?.takeIf { it > page }) }
        }
        val query = paging + mapOf(
            "sort" to if (order.byName) "full_name" else "pushed",
            "direction" to if (order.descending) "desc" else "asc",
        )
        val response = when {
            mine && token != null -> httpClient.gitHubApi(apiBaseUrl, token, "user", "repos", query = query + ("affiliation" to "owner"))
            organization -> httpClient.gitHubApi(apiBaseUrl, token, "orgs", login, "repos", query = query + ("type" to "all"))
            else -> httpClient.gitHubApi(apiBaseUrl, token, "users", login, "repos", query = query)
        }
        response.toResult { RepoPage(body<List<RepoJson>>().map { it.toModel() }, nextPage()?.takeIf { it > page }) }
    }

    override suspend fun starredPage(token: String?, login: String, page: Int): ForgeResult<RepoPage> = forgeCall {
        httpClient.gitHubApi(apiBaseUrl, token, "users", login, "starred", query = mapOf("per_page" to "$REPOS_PER_PAGE", "page" to "$page"))
            .toResult { RepoPage(body<List<RepoJson>>().map { it.toModel() }, nextPage()?.takeIf { it > page }) }
    }

    override suspend fun reachableRepos(token: String): ForgeResult<List<RepoSummary>> = forgeCall {
        val query = mapOf("affiliation" to "owner,collaborator,organization_member", "sort" to "pushed", "per_page" to "100")
        val first = httpClient.gitHubApi(apiBaseUrl, token, "user", "repos", query = query + ("page" to "1"))
        if (first.status != HttpStatusCode.OK) return@forgeCall first.failure()
        val last = (first.lastPage() ?: 1).coerceAtMost(MAX_REACHABLE_PAGES)
        val firstRepos = first.body<List<RepoJson>>()
        everyPage(2..last) { page ->
            httpClient.gitHubApi(apiBaseUrl, token, "user", "repos", query = query + ("page" to "$page")).toResult { body<List<RepoJson>>() }
        }.map { rest -> (firstRepos + rest).map { it.toModel() }.distinctBy { it.id } }
    }

    override suspend fun organizations(token: String): ForgeResult<List<UserSummary>> = forgeCall {
        httpClient.gitHubApi(apiBaseUrl, token, "user", "orgs", query = mapOf("per_page" to "100"))
            .toResult { body<List<OrgJson>>().map { UserSummary(it.login, it.avatarUrl, isOrganization = true, forge = ForgeInstance.GitHub) } }
    }

    override suspend fun starred(token: String?, login: String): ForgeResult<List<RepoSummary>> = forgeCall {
        httpClient.gitHubApi(apiBaseUrl, token, "users", login, "starred", query = mapOf("per_page" to "30"))
            .toResult { body<List<RepoJson>>().map { it.toModel() } }
    }

    override suspend fun isFollowing(token: String, login: String): ForgeResult<Boolean> = forgeCall {
        val response = httpClient.gitHubApi(apiBaseUrl, token, "user", "following", login)
        when (response.status) {
            HttpStatusCode.NoContent -> ForgeResult.Success(true)
            HttpStatusCode.NotFound -> ForgeResult.Success(false)
            else -> response.failure()
        }
    }

    override suspend fun setFollowing(token: String, login: String, follow: Boolean): ForgeResult<Unit> = forgeCall {
        httpClient.gitHubApi(apiBaseUrl, token, "user", "following", login, method = if (follow) HttpMethod.Put else HttpMethod.Delete)
            .toResult { }
    }

    override suspend fun people(token: String?, login: String, relation: Relation, page: Int): ForgeResult<PeoplePage> = forgeCall {
        val path = if (relation == Relation.FOLLOWERS) "followers" else "following"
        httpClient.gitHubApi(apiBaseUrl, token, "users", login, path, query = mapOf("per_page" to "$PEOPLE_PER_PAGE", "page" to "$page")).toResult {
            PeoplePage(body<List<PersonJson>>().map { UserSummary(it.login, it.avatarUrl, isOrganization = it.type == "Organization") }, nextPage())
        }
    }

    override suspend fun gists(token: String?, login: String, page: Int): ForgeResult<GistPage> = forgeCall {
        httpClient.gitHubApi(apiBaseUrl, token, "users", login, "gists", query = mapOf("per_page" to "$GISTS_PER_PAGE", "page" to "$page")).toResult {
            GistPage(body<List<GistJson>>().map { it.toSummary(login) }, nextPage())
        }
    }

    override suspend fun gist(token: String?, id: String): ForgeResult<Gist> = forgeCall {
        httpClient.gitHubApi(apiBaseUrl, token, "gists", id).toResult {
            val gist = body<GistJson>()
            Gist(
                summary = gist.toSummary(gist.owner?.login.orEmpty()),
                files = gist.files.values.map { GistFile(it.filename, it.language, it.content, it.truncated, it.rawUrl) },
                webUrl = gist.htmlUrl ?: "https://gist.github.com/$id",
            )
        }
    }

    override suspend fun repoPeople(token: String?, repo: RepoId, relation: Relation, page: Int): ForgeResult<PeoplePage> = forgeCall {
        val path = when (relation) {
            Relation.STARGAZERS -> "stargazers"
            Relation.CONTRIBUTORS -> "contributors"
            else -> return@forgeCall ForgeResult.Failure(ForgeError.Unsupported)
        }
        val res = httpClient.gitHubApi(apiBaseUrl, token, "repos", repo.owner, repo.name, path, query = mapOf("per_page" to "$PEOPLE_PER_PAGE", "page" to "$page"))
        if (res.status == HttpStatusCode.NoContent) return@forgeCall ForgeResult.Success(PeoplePage(emptyList(), null))
        res.toResult {
            val people = body<List<PersonJson>>().map {
                UserSummary(it.login, it.avatarUrl, isOrganization = it.type == "Organization", contributions = it.contributions)
            }
            PeoplePage(people, nextPage())
        }
    }
}

@Serializable
private data class GistOwnerJson(val login: String)

@Serializable
private data class GistFileJson(
    val filename: String,
    val language: String? = null,
    @SerialName("raw_url") val rawUrl: String? = null,
    val content: String? = null,
    val truncated: Boolean = false,
)

@Serializable
private data class GistJson(
    val id: String,
    val description: String? = null,
    val public: Boolean = true,
    val files: Map<String, GistFileJson> = emptyMap(),
    val owner: GistOwnerJson? = null,
    val comments: Int = 0,
    @SerialName("updated_at") val updatedAt: String? = null,
    @SerialName("html_url") val htmlUrl: String? = null,
) {
    fun toSummary(fallbackOwner: String) = GistSummary(
        id = id,
        owner = owner?.login ?: fallbackOwner,
        description = description?.ifBlank { null },
        fileNames = files.values.map { it.filename },
        language = files.values.firstNotNullOfOrNull { it.language },
        isPublic = public,
        comments = comments,
        updatedAt = updatedAt?.let(Instant::parse),
    )
}

private const val GISTS_PER_PAGE = 30

@Serializable
private data class PersonJson(
    val login: String,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    val type: String? = null,
    val contributions: Int? = null,
)

private const val PEOPLE_PER_PAGE = 50

@Serializable
private data class OrgJson(val login: String, @SerialName("avatar_url") val avatarUrl: String? = null)

private const val MAX_REACHABLE_PAGES = 10

@Serializable
private data class SocialAccountJson(val provider: String = "generic", val url: String)

@Serializable
private data class ProfileJson(
    val login: String,
    val name: String? = null,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    val bio: String? = null,
    val company: String? = null,
    val location: String? = null,
    val blog: String? = null,
    val followers: Int = 0,
    val following: Int = 0,
    @SerialName("public_repos") val publicRepos: Int = 0,
    @SerialName("public_gists") val publicGists: Int = 0,
    val type: String = "User",
    @SerialName("created_at") val createdAt: String? = null,
    val email: String? = null,
    @SerialName("twitter_username") val twitterUsername: String? = null,
) {
    fun links(social: List<SocialAccountJson>): List<ProfileLink> = (
        listOfNotNull(ProfileLink.email(email)) +
            social.mapNotNull { ProfileLink.of(it.url, mastodon = it.provider == "mastodon") } +
            listOfNotNull(twitterUsername?.ifBlank { null }?.let { ProfileLink.of("https://x.com/$it") })
        ).distinctPlaces()

    fun toModel() = UserProfile(
        login = login,
        name = name?.ifBlank { null },
        avatarUrl = avatarUrl,
        bio = bio?.ifBlank { null },
        company = company?.ifBlank { null },
        location = location?.ifBlank { null },
        website = blog?.ifBlank { null },
        followers = followers,
        following = following,
        publicRepos = publicRepos,
        isOrganization = type == "Organization",
        createdAt = createdAt?.let(Instant::parse),
        publicGists = publicGists,
    )
}

@Serializable
internal data class RepoJsonOwner(@SerialName("avatar_url") val avatarUrl: String? = null, val type: String? = null)

@Serializable
internal data class RepoJson(
    @SerialName("full_name") val fullName: String,
    val owner: RepoJsonOwner? = null,
    val description: String? = null,
    val language: String? = null,
    @SerialName("stargazers_count") val stars: Int = 0,
    @SerialName("forks_count") val forks: Int = 0,
    val fork: Boolean = false,
    @SerialName("updated_at") val updatedAt: String? = null,
    val private: Boolean = false,
    @SerialName("pushed_at") val pushedAt: String? = null,
) {
    fun toModel(): RepoSummary {
        val (owner, name) = fullName.split('/', limit = 2)
        return RepoSummary(RepoId(owner, name, ForgeInstance.GitHub), description, language, stars, forks, fork, updatedAt?.let(Instant::parse), this.owner?.avatarUrl, private, pushedAt?.let(Instant::parse), this.owner?.type?.let { it == "Organization" })
    }
}

private const val MAX_LIST_PAGES = 10

private const val REPOS_PER_PAGE = 30

@Serializable
private data class RepoSearchJson(val items: List<RepoJson> = emptyList())

private fun PinnedRepoItems.repos(): List<RepoSummary> = nodes.orEmpty().mapNotNull { it?.onRepository }.mapNotNull { repo ->
    val (owner, name) = repo.nameWithOwner.split('/').takeIf { it.size == 2 } ?: return@mapNotNull null
    val pushed = repo.pushedAt?.let(Instant::parse)
    RepoSummary(
        RepoId(owner, name, ForgeInstance.GitHub), repo.description, repo.primaryLanguage?.name, repo.stargazerCount, repo.forkCount, repo.isFork, pushed,
        repo.owner.avatarUrl, repo.isPrivate, pushed,
    )
}

private fun ListItems.repos(): List<RepoSummary> = nodes.orEmpty().mapNotNull { it?.onRepository }.mapNotNull { repo ->
    val (owner, name) = repo.nameWithOwner.split('/').takeIf { it.size == 2 } ?: return@mapNotNull null
    RepoSummary(
        RepoId(owner, name, ForgeInstance.GitHub), repo.description, repo.primaryLanguage?.name, repo.stargazerCount, repo.forkCount, repo.isFork, null,
        repo.owner.avatarUrl, repo.isPrivate,
    )
}

private val EMOJI_CODE = Regex(":([a-z0-9_+-]+):")

internal fun withEmojis(name: String, emojis: Map<String, String>): String =
    EMOJI_CODE.replace(name) { match -> emojis[match.groupValues[1]] ?: match.value }

internal fun emojiOfImage(image: String): String? {
    val name = image.substringAfter("/unicode/", "").substringBefore('.').takeIf { it.isNotEmpty() } ?: return null
    val points = name.split('-').map { it.toIntOrNull(16) ?: return null }
    val plain = points.all { it in 0x1F1E6..0x1F1FF } || points.any { it == 0x20E3 || it in 0x1F3FB..0x1F3FF } || points.size == 1
    return points.joinToString(if (plain) "" else "\u200D") { String(Character.toChars(it)) }
}

private fun ProfileExtrasQuery.RepositoryOwner.sponsorable(): Boolean = onUser?.hasSponsorsListing ?: onOrganization?.hasSponsorsListing ?: false
