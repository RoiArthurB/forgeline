package fr.arthurbrugiere.forgeline.core.data.repo

import fr.arthurbrugiere.forgeline.core.data.account.AccountRepository
import fr.arthurbrugiere.forgeline.core.data.account.accountOn
import fr.arthurbrugiere.forgeline.core.data.account.tokenOn
import fr.arthurbrugiere.forgeline.core.data.trending.RefreshResult
import fr.arthurbrugiere.forgeline.core.forge.ForgeClients
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.forge.map
import fr.arthurbrugiere.forgeline.core.model.ConversationFilter
import fr.arthurbrugiere.forgeline.core.model.Discussion
import fr.arthurbrugiere.forgeline.core.model.DiscussionCategory
import fr.arthurbrugiere.forgeline.core.model.DiscussionCommentPage
import fr.arthurbrugiere.forgeline.core.model.DiscussionPage
import fr.arthurbrugiere.forgeline.core.model.DiscussionReactions
import fr.arthurbrugiere.forgeline.core.model.DiscussionSummary
import fr.arthurbrugiere.forgeline.core.model.DiscussionUpvotes
import fr.arthurbrugiere.forgeline.core.model.FileEdit
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.GitRefs
import fr.arthurbrugiere.forgeline.core.model.IssueQuery
import fr.arthurbrugiere.forgeline.core.model.IssueSummary
import fr.arthurbrugiere.forgeline.core.model.Reaction
import fr.arthurbrugiere.forgeline.core.model.Readme
import fr.arthurbrugiere.forgeline.core.model.Release
import fr.arthurbrugiere.forgeline.core.model.ReleaseDraft
import fr.arthurbrugiere.forgeline.core.model.ReleasePage
import fr.arthurbrugiere.forgeline.core.model.RepoDetails
import fr.arthurbrugiere.forgeline.core.model.RepoFile
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.RepoLanguage
import fr.arthurbrugiere.forgeline.core.model.WorkflowRun
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.Clock
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.minutes

data class RepoSnapshot(
    val details: RepoDetails?,
    val readme: Readme?,
    val fetchedAtMillis: Long?,
)

interface RepoRepository {
    fun observe(id: RepoId): Flow<RepoSnapshot>

    suspend fun refresh(id: RepoId, force: Boolean = false): RefreshResult

    suspend fun readme(id: RepoId, ref: String): ForgeResult<Readme?>

    suspend fun refs(id: RepoId): ForgeResult<GitRefs>

    suspend fun contents(id: RepoId, path: String, ref: String): ForgeResult<List<RepoFile>>

    suspend fun fileText(id: RepoId, path: String, ref: String): ForgeResult<String>

    suspend fun commitFile(id: RepoId, change: FileEdit): ForgeResult<Unit> = ForgeResult.Failure(ForgeError.Unsupported)

    val fileCommits: Flow<Pair<RepoId, FileEdit>> get() = emptyFlow()

    suspend fun issues(id: RepoId, query: IssueQuery = IssueQuery()): ForgeResult<List<IssueSummary>>

    suspend fun pullRequests(id: RepoId, query: IssueQuery = IssueQuery()): ForgeResult<List<IssueSummary>>

    suspend fun pinnedIssues(id: RepoId): ForgeResult<List<IssueSummary>>

    suspend fun releases(id: RepoId): ForgeResult<List<Release>>

    suspend fun releasePage(id: RepoId, page: Int): ForgeResult<ReleasePage>

    suspend fun languages(id: RepoId): ForgeResult<List<RepoLanguage>>

    suspend fun funding(id: RepoId, ref: String): List<fr.arthurbrugiere.forgeline.core.model.FundingLink> = emptyList()

    suspend fun forks(id: RepoId, page: Int): ForgeResult<fr.arthurbrugiere.forgeline.core.model.RepoPage> = ForgeResult.Failure(fr.arthurbrugiere.forgeline.core.forge.ForgeError.Unsupported)

    fun cachedRelease(id: RepoId, tag: String): Release?

    suspend fun release(id: RepoId, tag: String): ForgeResult<Release>

    suspend fun releaseReactions(forge: ForgeInstance): List<Reaction> = emptyList()

    suspend fun toggleReleaseReaction(id: RepoId, tag: String, reaction: Reaction): ForgeResult<Map<Reaction, Int>> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun createRelease(id: RepoId, draft: ReleaseDraft): ForgeResult<String> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun updateRelease(id: RepoId, draft: ReleaseDraft): ForgeResult<Unit> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun deleteRelease(id: RepoId, tag: String): ForgeResult<Unit> = ForgeResult.Failure(ForgeError.Unsupported)

    val releasesChanged: Flow<RepoId> get() = emptyFlow()

    suspend fun workflowRuns(id: RepoId): ForgeResult<List<WorkflowRun>>

    suspend fun discussions(id: RepoId, after: String? = null): ForgeResult<DiscussionPage> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun discussion(id: RepoId, number: Int): ForgeResult<Discussion> = ForgeResult.Failure(ForgeError.Unsupported)

    fun wikiHome(forge: fr.arthurbrugiere.forgeline.core.model.ForgeInstance): String = "Home"

    suspend fun wikiPages(id: RepoId): ForgeResult<List<fr.arthurbrugiere.forgeline.core.model.WikiPageSummary>> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun wikiPage(id: RepoId, key: String): ForgeResult<fr.arthurbrugiere.forgeline.core.model.WikiPage> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun discussionComments(id: RepoId, discussion: Discussion, after: String): ForgeResult<DiscussionCommentPage> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun discussionReplies(id: RepoId, commentId: String, after: String): ForgeResult<DiscussionCommentPage> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun commentOnDiscussion(id: RepoId, discussion: Discussion, body: String, replyTo: String? = null): ForgeResult<Unit> =
        ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun setDiscussionAnswer(id: RepoId, commentId: String, answer: Boolean): ForgeResult<Unit> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun discussionCategories(id: RepoId): ForgeResult<List<DiscussionCategory>> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun startDiscussion(id: RepoId, categoryId: String, title: String, body: String): ForgeResult<Int> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun setDiscussionSubscribed(id: RepoId, discussion: Discussion, subscribed: Boolean): ForgeResult<Unit> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun editDiscussionComment(id: RepoId, commentId: String, body: String): ForgeResult<Unit> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun deleteDiscussionComment(id: RepoId, commentId: String): ForgeResult<Unit> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun editDiscussion(id: RepoId, discussion: Discussion, title: String, body: String): ForgeResult<Unit> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun deleteDiscussion(id: RepoId, discussion: Discussion): ForgeResult<Unit> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun upvoteInDiscussion(id: RepoId, subjectId: String, give: Boolean): ForgeResult<DiscussionUpvotes> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun reactInDiscussion(id: RepoId, subjectId: String, reaction: Reaction, give: Boolean): ForgeResult<DiscussionReactions> = ForgeResult.Failure(ForgeError.Unsupported)

    fun cachedDiscussion(id: RepoId, number: Int): Discussion? = null

    suspend fun prefetchDiscussion(id: RepoId, number: Int, activityAt: java.time.Instant): Boolean = false

    fun rememberedDiscussion(id: RepoId, number: Int): DiscussionSummary? = null

    fun rememberedIssues(id: RepoId, query: IssueQuery = IssueQuery()): List<IssueSummary>? = null

    fun rememberedPullRequests(id: RepoId, query: IssueQuery = IssueQuery()): List<IssueSummary>? = null

    fun rememberedReleases(id: RepoId): List<Release>? = null

    fun rememberedContents(id: RepoId, path: String, ref: String): List<RepoFile>? = null

    fun rawBaseUrl(id: RepoId, ref: String): String

    fun blobBaseUrl(id: RepoId, ref: String): String

    fun hasHistory(forge: ForgeInstance): Boolean = true

    fun conversationFilters(forge: ForgeInstance): Set<ConversationFilter> = emptySet()

    fun conversationSorts(forge: ForgeInstance): List<fr.arthurbrugiere.forgeline.core.model.ConversationSort> = emptyList()

    fun hasPathHistory(forge: ForgeInstance): Boolean = hasHistory(forge)

    fun hasSettings(forge: ForgeInstance): Boolean = true
}

@Singleton
class DefaultRepoRepository @Inject constructor(
    private val dao: RepoDao,
    private val clients: ForgeClients,
    private val accounts: AccountRepository,
    private val clock: Clock,
    private val rights: RepoRightsCache = RepoRightsCache(),
) : RepoRepository {
    override fun observe(id: RepoId): Flow<RepoSnapshot> = dao.observe(id.cacheKey()).map { entity ->
        RepoSnapshot(entity?.decodeDetails(), entity?.readme(), entity?.fetchedAtMillis)
    }

    override suspend fun refresh(id: RepoId, force: Boolean): RefreshResult {
        val fetchedAt = dao.fetchedAt(id.cacheKey())
        if (!force && fetchedAt != null && clock.millis() - fetchedAt < MAX_AGE.inWholeMilliseconds) return RefreshResult.Fresh
        val api = clients.repos(id.forge)
        val account = accounts.accountOn(id.forge)
        val token = account?.let { accounts.token(it.id) }
        val (detailsResult, readmeAsked) = coroutineScope {
            val details = async { api.repoAndRights(token, id) }
            val readme = async { api.readme(token, id) }
            details.await() to readme.await()
        }
        val details = when (detailsResult) {
            is ForgeResult.Failure -> return RefreshResult.Failed(detailsResult.error)
            is ForgeResult.Success -> {
                val (details, granted) = detailsResult.value
                if (account != null && granted != null) rights[account.id, details.id] = granted
                details
            }
        }
        val readmeResult = if (details.id == id) readmeAsked else api.readme(token, details.id)
        val readme = when (val result = readmeResult) {
            is ForgeResult.Failure -> return RefreshResult.Failed(result.error)
            is ForgeResult.Success -> result.value
        }
        dao.upsert(RepoCacheEntity(id.cacheKey(), details.encode(), readme?.path, readme?.markdown, clock.millis()))
        dao.prune(STORED_REPOS)
        return RefreshResult.Refreshed
    }

    override suspend fun readme(id: RepoId, ref: String) = clients.repos(id.forge).readme(accounts.tokenOn(id.forge), id, ref)

    override suspend fun refs(id: RepoId) = clients.repos(id.forge).refs(accounts.tokenOn(id.forge), id)

    private val lists = object : LinkedHashMap<String, List<*>>(REMEMBERED_LISTS, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<*>>?) = size > REMEMBERED_LISTS
    }

    private fun <T> ForgeResult<List<T>>.remember(key: String) = also { if (it is ForgeResult.Success) synchronized(lists) { lists[key] = it.value } }

    @Suppress("UNCHECKED_CAST")
    private fun <T> remembered(key: String): List<T>? = synchronized(lists) { lists[key] } as List<T>?

    private fun listKeyNow(id: RepoId, what: String) = "${lastToken[id.forge]?.hashCode()}|${id.cacheKey()}|$what"

    private val lastToken = ConcurrentHashMap<fr.arthurbrugiere.forgeline.core.model.ForgeInstance, String>()

    private suspend fun token(id: RepoId): String? = accounts.tokenOn(id.forge).also { if (it == null) lastToken.remove(id.forge) else lastToken[id.forge] = it }

    private val IssueQuery.key get() = "$open|${text.trim()}|$page" + if (isFiltered) "|${label.orEmpty()}|${author.orEmpty()}|${assignee.orEmpty()}|${milestone.orEmpty()}" else ""

    override suspend fun contents(id: RepoId, path: String, ref: String) =
        clients.repos(id.forge).contents(token(id), id, path, ref).remember(listKeyNow(id, "contents|$ref|$path"))

    override fun rememberedContents(id: RepoId, path: String, ref: String): List<RepoFile>? = remembered(listKeyNow(id, "contents|$ref|$path"))

    override fun rememberedIssues(id: RepoId, query: IssueQuery): List<IssueSummary>? = remembered(listKeyNow(id, "issues|${query.key}"))

    override fun rememberedPullRequests(id: RepoId, query: IssueQuery): List<IssueSummary>? = remembered(listKeyNow(id, "pulls|${query.key}"))

    override fun rememberedReleases(id: RepoId): List<Release>? = remembered(listKeyNow(id, "releases"))

    override suspend fun fileText(id: RepoId, path: String, ref: String) = clients.repos(id.forge).fileText(accounts.tokenOn(id.forge), id, path, ref)

    private val commits = MutableSharedFlow<Pair<RepoId, FileEdit>>(extraBufferCapacity = 8)

    override val fileCommits: Flow<Pair<RepoId, FileEdit>> = commits.asSharedFlow()

    override suspend fun commitFile(id: RepoId, change: FileEdit): ForgeResult<Unit> {
        val token = accounts.tokenOn(id.forge) ?: return ForgeResult.Failure(ForgeError.Unauthorized)
        return clients.repos(id.forge).commitFile(token, id, change).also { if (it is ForgeResult.Success) commits.emit(id to change) }
    }

    override suspend fun issues(id: RepoId, query: IssueQuery) =
        clients.repos(id.forge).issues(token(id), id, query).remember(listKeyNow(id, "issues|${query.key}"))

    override suspend fun pullRequests(id: RepoId, query: IssueQuery) =
        clients.repos(id.forge).pullRequests(token(id), id, query).remember(listKeyNow(id, "pulls|${query.key}"))

    override suspend fun pinnedIssues(id: RepoId) = clients.repos(id.forge).pinnedIssues(accounts.tokenOn(id.forge), id)

    private val seenReleases = ConcurrentHashMap<Pair<RepoId, String>, Release>()

    override suspend fun languages(id: RepoId) = clients.repos(id.forge).languages(token(id), id)

    override suspend fun funding(id: RepoId, ref: String): List<fr.arthurbrugiere.forgeline.core.model.FundingLink> {
        val api = clients.repos(id.forge)
        val token = token(id)
        (api.fundingLinks(token, id) as? ForgeResult.Success)?.let { return it.value }
        for (path in fr.arthurbrugiere.forgeline.core.model.FundingFile.paths) {
            val text = (api.fileText(token, id, path, ref) as? ForgeResult.Success)?.value ?: continue
            val links = fr.arthurbrugiere.forgeline.core.model.FundingFile.parse(text)
            if (links.isNotEmpty()) return links
        }
        return emptyList()
    }

    override suspend fun forks(id: RepoId, page: Int) = clients.repos(id.forge).forks(token(id), id, page)

    override suspend fun releases(id: RepoId) = releasePage(id, page = 1).map { it.releases }

    override suspend fun releasePage(id: RepoId, page: Int): ForgeResult<ReleasePage> = clients.repos(id.forge).releasePage(token(id), id, page).also { result ->
        if (result is ForgeResult.Success) {
            result.value.releases.forEach { seenReleases[id to it.tag] = it }
            if (page == 1) synchronized(lists) { lists[listKeyNow(id, "releases")] = result.value.releases }
        }
    }

    override fun cachedRelease(id: RepoId, tag: String): Release? = seenReleases[id to tag]

    override suspend fun release(id: RepoId, tag: String): ForgeResult<Release> =
        when (val result = clients.repos(id.forge).release(accounts.tokenOn(id.forge), id, tag)) {
            is ForgeResult.Failure -> result
            is ForgeResult.Success -> ForgeResult.Success(result.value.copy(isLatest = seenReleases[id to tag]?.isLatest == true).also { seenReleases[id to tag] = it })
        }

    override suspend fun releaseReactions(forge: ForgeInstance): List<Reaction> =
        if (accounts.tokenOn(forge) == null) emptyList() else clients.repos(forge).releaseReactions

    override suspend fun toggleReleaseReaction(id: RepoId, tag: String, reaction: Reaction): ForgeResult<Map<Reaction, Int>> {
        val token = accounts.tokenOn(id.forge) ?: return ForgeResult.Failure(ForgeError.Unauthorized)
        return clients.repos(id.forge).toggleReleaseReaction(token, id, tag, reaction).also { result ->
            if (result is ForgeResult.Success) seenReleases.computeIfPresent(id to tag) { _, kept -> kept.copy(reactions = result.value) }
        }
    }

    private val releaseWrites = MutableSharedFlow<RepoId>(extraBufferCapacity = 8)

    override val releasesChanged: Flow<RepoId> = releaseWrites.asSharedFlow()

    override suspend fun createRelease(id: RepoId, draft: ReleaseDraft): ForgeResult<String> {
        val token = accounts.tokenOn(id.forge) ?: return ForgeResult.Failure(ForgeError.Unauthorized)
        return clients.repos(id.forge).createRelease(token, id, draft).also { if (it is ForgeResult.Success) releaseWrites.emit(id) }
    }

    override suspend fun updateRelease(id: RepoId, draft: ReleaseDraft): ForgeResult<Unit> {
        val token = accounts.tokenOn(id.forge) ?: return ForgeResult.Failure(ForgeError.Unauthorized)
        return clients.repos(id.forge).updateRelease(token, id, draft).also { result ->
            if (result is ForgeResult.Success) {
                seenReleases.computeIfPresent(id to draft.tag) { _, kept -> kept.copy(name = draft.name.ifBlank { null }, body = draft.notes.ifBlank { null }, isPrerelease = draft.isPrerelease) }
                releaseWrites.emit(id)
            }
        }
    }

    override suspend fun deleteRelease(id: RepoId, tag: String): ForgeResult<Unit> {
        val token = accounts.tokenOn(id.forge) ?: return ForgeResult.Failure(ForgeError.Unauthorized)
        return clients.repos(id.forge).deleteRelease(token, id, tag).also { result ->
            if (result is ForgeResult.Success) {
                seenReleases.remove(id to tag)
                releaseWrites.emit(id)
            }
        }
    }

    override suspend fun workflowRuns(id: RepoId) = clients.repos(id.forge).workflowRuns(accounts.tokenOn(id.forge), id)

    private val seenDiscussions = ConcurrentHashMap<Pair<RepoId, Int>, DiscussionSummary>()

    override suspend fun discussions(id: RepoId, after: String?) = clients.repos(id.forge).discussions(accounts.tokenOn(id.forge), id, after).also { result ->
        if (result is ForgeResult.Success) result.value.items.forEach { seenDiscussions[id to it.number] = it }
    }

    override suspend fun discussion(id: RepoId, number: Int) = clients.repos(id.forge).discussion(accounts.tokenOn(id.forge), id, number).also { result ->
        if (result is ForgeResult.Success) {
            seenDiscussions[id to number] = result.value.summary
            readDiscussions[id to number] = result.value to clock.millis()
        }
    }

    override fun wikiHome(forge: fr.arthurbrugiere.forgeline.core.model.ForgeInstance) = clients.repos(forge).wikiHome

    override suspend fun wikiPages(id: RepoId) = clients.repos(id.forge).wikiPages(accounts.tokenOn(id.forge), id)

    override suspend fun wikiPage(id: RepoId, key: String) = clients.repos(id.forge).wikiPage(accounts.tokenOn(id.forge), id, key)

    override suspend fun discussionComments(id: RepoId, discussion: Discussion, after: String): ForgeResult<DiscussionCommentPage> {
        val named = discussion.id ?: return ForgeResult.Failure(ForgeError.Unsupported)
        return accounts.tokenOn(id.forge)?.let { clients.repos(id.forge).discussionComments(it, named, after) } ?: ForgeResult.Failure(ForgeError.Unauthorized)
    }

    override suspend fun discussionReplies(id: RepoId, commentId: String, after: String) =
        accounts.tokenOn(id.forge)?.let { clients.repos(id.forge).discussionReplies(it, commentId, after) } ?: ForgeResult.Failure(ForgeError.Unauthorized)

    override suspend fun commentOnDiscussion(id: RepoId, discussion: Discussion, body: String, replyTo: String?) =
        accounts.tokenOn(id.forge)?.let { clients.repos(id.forge).commentOnDiscussion(it, discussion, body, replyTo) } ?: ForgeResult.Failure(ForgeError.Unauthorized)

    override suspend fun setDiscussionAnswer(id: RepoId, commentId: String, answer: Boolean) =
        accounts.tokenOn(id.forge)?.let { clients.repos(id.forge).setDiscussionAnswer(it, commentId, answer) } ?: ForgeResult.Failure(ForgeError.Unauthorized)

    override suspend fun discussionCategories(id: RepoId) = clients.repos(id.forge).discussionCategories(accounts.tokenOn(id.forge), id)

    override suspend fun startDiscussion(id: RepoId, categoryId: String, title: String, body: String) =
        accounts.tokenOn(id.forge)?.let { clients.repos(id.forge).startDiscussion(it, id, categoryId, title, body) } ?: ForgeResult.Failure(ForgeError.Unauthorized)

    override suspend fun setDiscussionSubscribed(id: RepoId, discussion: Discussion, subscribed: Boolean): ForgeResult<Unit> {
        val named = discussion.id ?: return ForgeResult.Failure(ForgeError.Unsupported)
        return accounts.tokenOn(id.forge)?.let { clients.repos(id.forge).setDiscussionSubscribed(it, named, subscribed) } ?: ForgeResult.Failure(ForgeError.Unauthorized)
    }

    override suspend fun editDiscussionComment(id: RepoId, commentId: String, body: String) =
        accounts.tokenOn(id.forge)?.let { clients.repos(id.forge).editDiscussionComment(it, commentId, body) } ?: ForgeResult.Failure(ForgeError.Unauthorized)

    override suspend fun deleteDiscussionComment(id: RepoId, commentId: String) =
        accounts.tokenOn(id.forge)?.let { clients.repos(id.forge).deleteDiscussionComment(it, commentId) } ?: ForgeResult.Failure(ForgeError.Unauthorized)

    override suspend fun editDiscussion(id: RepoId, discussion: Discussion, title: String, body: String): ForgeResult<Unit> {
        val named = discussion.id ?: return ForgeResult.Failure(ForgeError.Unsupported)
        val token = accounts.tokenOn(id.forge) ?: return ForgeResult.Failure(ForgeError.Unauthorized)
        return clients.repos(id.forge).editDiscussion(token, named, title, body).also { result ->
            if (result is ForgeResult.Success) seenDiscussions.computeIfPresent(id to discussion.summary.number) { _, seen -> seen.copy(title = title) }
        }
    }

    override suspend fun deleteDiscussion(id: RepoId, discussion: Discussion): ForgeResult<Unit> {
        val named = discussion.id ?: return ForgeResult.Failure(ForgeError.Unsupported)
        val token = accounts.tokenOn(id.forge) ?: return ForgeResult.Failure(ForgeError.Unauthorized)
        return clients.repos(id.forge).deleteDiscussion(token, named).also { result ->
            if (result is ForgeResult.Success) seenDiscussions.remove(id to discussion.summary.number)
        }
    }

    override suspend fun upvoteInDiscussion(id: RepoId, subjectId: String, give: Boolean) =
        accounts.tokenOn(id.forge)?.let { clients.repos(id.forge).upvoteInDiscussion(it, subjectId, give) } ?: ForgeResult.Failure(ForgeError.Unauthorized)

    override suspend fun reactInDiscussion(id: RepoId, subjectId: String, reaction: Reaction, give: Boolean) =
        accounts.tokenOn(id.forge)?.let { clients.repos(id.forge).reactInDiscussion(it, subjectId, reaction, give) } ?: ForgeResult.Failure(ForgeError.Unauthorized)

    override fun rememberedDiscussion(id: RepoId, number: Int): DiscussionSummary? = seenDiscussions[id to number]

    private val readDiscussions = ConcurrentHashMap<Pair<RepoId, Int>, Pair<Discussion, Long>>()

    override fun cachedDiscussion(id: RepoId, number: Int): Discussion? = readDiscussions[id to number]?.first

    override suspend fun prefetchDiscussion(id: RepoId, number: Int, activityAt: java.time.Instant): Boolean {
        val kept = readDiscussions[id to number]
        if (kept != null && kept.second >= activityAt.toEpochMilli()) return true
        if (accounts.tokenOn(id.forge) == null) return false
        return discussion(id, number) is ForgeResult.Success
    }

    override fun rawBaseUrl(id: RepoId, ref: String) = clients.repos(id.forge).rawBaseUrl(id, ref)

    override fun blobBaseUrl(id: RepoId, ref: String) = clients.repos(id.forge).blobBaseUrl(id, ref)

    override fun hasHistory(forge: ForgeInstance) = clients.pulls(forge).supportsHistory

    override fun conversationFilters(forge: ForgeInstance) = clients.repos(forge).conversationFilters

    override fun conversationSorts(forge: ForgeInstance) = clients.repos(forge).conversationSorts

    override fun hasPathHistory(forge: ForgeInstance) = clients.pulls(forge).historiesPaths

    override fun hasSettings(forge: ForgeInstance) = clients.repoSettings(forge).isSupported

    companion object {
        private val MAX_AGE = 30.minutes

        const val STORED_REPOS = 200

        const val REMEMBERED_LISTS = 96
    }
}
