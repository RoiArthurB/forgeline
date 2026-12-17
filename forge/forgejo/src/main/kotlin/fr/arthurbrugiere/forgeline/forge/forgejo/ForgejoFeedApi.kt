package fr.arthurbrugiere.forgeline.forge.forgejo

import fr.arthurbrugiere.forgeline.core.forge.FeedApi
import fr.arthurbrugiere.forgeline.core.forge.FeedPage
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.FeedAction
import fr.arthurbrugiere.forgeline.core.model.FeedEvent
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.IssueAction
import fr.arthurbrugiere.forgeline.core.model.PullRequestAction
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.ReviewState
import fr.arthurbrugiere.forgeline.forge.common.forgeCall
import fr.arthurbrugiere.forgeline.forge.forgejo.api.Activity
import fr.arthurbrugiere.forgeline.forge.forgejo.api.Repository
import fr.arthurbrugiere.forgeline.forge.forgejo.api.User
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonPrimitive
import java.time.Clock
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import fr.arthurbrugiere.forgeline.forge.forgejo.api.Release as ApiRelease

class ForgejoFeedApi(
    private val httpClient: HttpClient,
    private val forge: ForgeInstance,
    private val clock: Clock = Clock.systemUTC(),
) : FeedApi {
    private val lastRead = ConcurrentHashMap<String, Long>()

    override suspend fun receivedEvents(token: String?, login: String, page: Int, ifModifiedSince: String?): ForgeResult<FeedPage> = forgeCall {
        coroutineScope {
            val followed = if (page == 1 && token != null) async { followedActivity(token) } else null
            val own = httpClient.forgejoApi(forge, token, "users", login, "activities", "feeds", query = mapOf("limit" to "$PAGE_SIZE", "page" to page.toString()))
            if (own.status != HttpStatusCode.OK) {
                followed?.cancel()
                return@coroutineScope own.failure()
            }
            feedPage(own, page, followed?.await().orEmpty())
        }
    }

    private suspend fun feedPage(own: io.ktor.client.statement.HttpResponse, page: Int, followed: List<Activity>): ForgeResult<FeedPage> {
        val activities = own.body<List<Activity>>().toMutableList()
        val hasMore = own.nextPage() != null || (own.totalCount()?.let { it > page * PAGE_SIZE } ?: (activities.size == PAGE_SIZE))
        activities += followed
        val events = activities.distinctBy { it.sameAction() }.mapNotNull { it.toModel() }.sortedByDescending { it.createdAt }
        return ForgeResult.Success(FeedPage(events, nextPage = (page + 1).takeIf { hasMore }))
    }

    private suspend fun followedActivity(token: String): List<Activity> {
        val people = followedPeople(token)
            .sortedBy { lastRead[it] ?: 0L }
            .take(FOLLOWED_PER_REFRESH)
        val gate = Semaphore(CONCURRENCY)
        return coroutineScope {
            people.map { person ->
                async {
                    gate.withPermit {
                        val response = httpClient.forgejoApi(
                            forge, token, "users", person, "activities", "feeds",
                            query = mapOf("only-performed-by" to "true", "limit" to "$PER_PERSON"),
                        )
                        lastRead[person] = clock.millis()
                        if (response.status == HttpStatusCode.OK) response.body<List<Activity>>() else emptyList()
                    }
                }
            }.awaitAll().flatten()
        }
    }

    private suspend fun followedPeople(token: String): List<String> {
        val people = mutableListOf<String>()
        for (page in 1..MAX_FOLLOWING_PAGES) {
            val response = httpClient.forgejoApi(forge, token, "user", "following", query = mapOf("limit" to "$FOLLOWING_PAGE_SIZE", "page" to page.toString()))
            if (response.status != HttpStatusCode.OK) break
            val found = response.body<List<User>>()
            people += found.map { it.name }
            if (found.size < FOLLOWING_PAGE_SIZE) break
        }
        return people.distinct()
    }

    override suspend fun starredActivity(token: String, since: Instant): ForgeResult<List<FeedEvent>> = forgeCall {
        val starred = mutableListOf<Repository>()
        for (page in 1..MAX_STARRED_PAGES) {
            val response = httpClient.forgejoApi(forge, token, "user", "starred", query = mapOf("limit" to "$STARRED_PAGE_SIZE", "page" to page.toString()))
            if (response.status != HttpStatusCode.OK) {
                if (page == 1) return@forgeCall response.failure()
                break
            }
            val repos = response.body<List<Repository>>()
            starred += repos
            if (repos.size < STARRED_PAGE_SIZE) break
        }
        val candidates = starred.filter { repo ->
            repo.archived != true && repo.releaseCounter != 0L && (instant(repo.updatedAt)?.let { it >= since } ?: true)
        }
        val gate = Semaphore(RELEASES_AT_ONCE)
        val events = coroutineScope {
            candidates.map { repo ->
                async {
                    gate.withPermit {
                        val id = repo.id(forge)
                        val response = httpClient.forgejoApi(forge, token, "repos", id.owner, id.name, "releases", query = mapOf("limit" to "1"))
                        if (response.status != HttpStatusCode.OK) return@withPermit null
                        val release = response.body<List<ApiRelease>>().firstOrNull()?.takeIf { !it.isDraft }?.toModel() ?: return@withPermit null
                        val at = release.publishedAt?.takeIf { it >= since } ?: return@withPermit null
                        FeedEvent(
                            "starred-release:${id.fullName}:${release.tag}",
                            release.author ?: required(repo.owner, "a repository's owner").toModel(),
                            id,
                            FeedAction.Released(release.tag, release.name, release.isPrerelease),
                            at,
                        )
                    }
                }
            }.awaitAll().filterNotNull()
        }
        ForgeResult.Success(events)
    }

    private fun Activity.toModel(): FeedEvent? {
        val repo = repo ?: return null
        val actor = actUser?.toModel() ?: return null
        val id = repo.id(forge)
        val parts = runCatching { Json.parseToJsonElement(content.orEmpty()) as? JsonArray }.getOrNull()?.map { it.jsonPrimitive.content }
        val number = parts?.getOrNull(0)?.toIntOrNull()
        val title = parts?.getOrNull(1)?.takeIf { it.isNotBlank() }
        val ref = refName.orEmpty()
        val action: FeedAction = when (required(opType, "an activity's kind")) {
            "create_repo" -> if (repo.fork == true && repo.parent != null) FeedAction.Forked(id) else FeedAction.CreatedRepo(repo.description?.ifBlank { null })
            "create_issue" -> number?.let { FeedAction.Issue(IssueAction.OPENED, it, title.orEmpty()) }
            "close_issue" -> number?.let { FeedAction.Issue(IssueAction.CLOSED, it, title.orEmpty()) }
            "reopen_issue" -> number?.let { FeedAction.Issue(IssueAction.REOPENED, it, title.orEmpty()) }
            "create_pull_request" -> number?.let { FeedAction.PullRequest(PullRequestAction.OPENED, it, title) }
            "close_pull_request" -> number?.let { FeedAction.PullRequest(PullRequestAction.CLOSED, it, title) }
            "reopen_pull_request" -> number?.let { FeedAction.PullRequest(PullRequestAction.REOPENED, it, title) }
            "merge_pull_request", "auto_merge_pull_request" -> number?.let { FeedAction.PullRequest(PullRequestAction.MERGED, it, title) }
            "comment_issue" -> number?.let { FeedAction.Commented(it, null, isPullRequest = false) }
            "comment_pull" -> number?.let { FeedAction.Commented(it, null, isPullRequest = true) }
            "approve_pull_request" -> number?.let { FeedAction.Reviewed(it, ReviewState.APPROVED) }
            "reject_pull_request" -> number?.let { FeedAction.Reviewed(it, ReviewState.CHANGES_REQUESTED) }
            "pull_review_dismissed" -> number?.let { FeedAction.Reviewed(it, ReviewState.DISMISSED) }
            "commit_repo" -> FeedAction.Pushed(ref.removePrefix("refs/heads/"))
            "push_tag" -> FeedAction.Branch(ref.removePrefix("refs/tags/"), isTag = true, deleted = false)
            "delete_tag" -> FeedAction.Branch(ref.removePrefix("refs/tags/"), isTag = true, deleted = true)
            "delete_branch" -> FeedAction.Branch(ref.removePrefix("refs/heads/"), isTag = false, deleted = true)
            "publish_release" -> FeedAction.Released(ref.removePrefix("refs/tags/").ifBlank { title.orEmpty() }, null, prerelease = false)
            else -> null
        } ?: return null
        val subject = if (action is FeedAction.Forked) repo.parent!!.id(forge) else id
        return FeedEvent(required(this.id, "an activity's id").toString(), actor, subject, action, instant(created) ?: return null)
    }

    private companion object {
        const val PAGE_SIZE = 30
        const val PER_PERSON = 20
        const val FOLLOWED_PER_REFRESH = 20
        const val STARRED_PAGE_SIZE = 50
        const val FOLLOWING_PAGE_SIZE = 50
        const val MAX_FOLLOWING_PAGES = 20

        const val MAX_STARRED_PAGES = 10

        const val RELEASES_AT_ONCE = 16

        const val CONCURRENCY = FOLLOWED_PER_REFRESH
    }
}

private fun Activity.sameAction() = listOf(actUserId ?: 0L, opType, repoId ?: 0L, refName, content, created)
