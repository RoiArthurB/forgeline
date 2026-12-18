package fr.arthurbrugiere.forgeline.core.testing

import fr.arthurbrugiere.forgeline.core.data.repo.RepoRepository
import fr.arthurbrugiere.forgeline.core.data.repo.RepoSnapshot
import fr.arthurbrugiere.forgeline.core.data.trending.RefreshResult
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.forge.map
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.GitRefs
import fr.arthurbrugiere.forgeline.core.model.IssueQuery
import fr.arthurbrugiere.forgeline.core.model.IssueSummary
import fr.arthurbrugiere.forgeline.core.model.Readme
import fr.arthurbrugiere.forgeline.core.model.Release
import fr.arthurbrugiere.forgeline.core.model.RepoFile
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.WorkflowRun
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

@Suppress("UNCHECKED_CAST")
class FakeRepoRepository : RepoRepository {
    val snapshot = MutableStateFlow(RepoSnapshot(null, null, null))
    var nextRefresh: RefreshResult = RefreshResult.Refreshed
    val refreshes = mutableListOf<Boolean>()
    val calls = mutableListOf<String>()
    var directories = mapOf<String, ForgeResult<List<RepoFile>>>()
    val files = mutableMapOf<String, ForgeResult<String>>()
    var issues: ForgeResult<List<IssueSummary>> = ForgeResult.Success(emptyList())
    var pulls: ForgeResult<List<IssueSummary>> = ForgeResult.Success(emptyList())
    var releases: ForgeResult<List<Release>> = ForgeResult.Success(emptyList())
    var runs: ForgeResult<List<WorkflowRun>> = ForgeResult.Success(emptyList())
    var refs: ForgeResult<GitRefs> = ForgeResult.Success(GitRefs(listOf("main"), emptyList()))
    val readmes = mutableMapOf<String, ForgeResult<Readme?>>()

    override fun observe(id: RepoId): Flow<RepoSnapshot> = snapshot

    var refreshGate: kotlinx.coroutines.CompletableDeferred<Unit>? = null

    override suspend fun refresh(id: RepoId, force: Boolean): RefreshResult {
        refreshes += force
        refreshGate?.await()
        return nextRefresh
    }

    override suspend fun readme(id: RepoId, ref: String): ForgeResult<Readme?> {
        calls += "readme:${id.fullName}@$ref"
        return readmes[ref] ?: ForgeResult.Success(null)
    }

    override suspend fun refs(id: RepoId) = refs.also { calls += "refs:${id.fullName}" }

    override suspend fun contents(id: RepoId, path: String, ref: String): ForgeResult<List<RepoFile>> {
        calls += "contents:${id.fullName}:$path@$ref"
        gate?.await()
        return directories[path] ?: ForgeResult.Success(emptyList())
    }

    override suspend fun fileText(id: RepoId, path: String, ref: String): ForgeResult<String> {
        calls += "file:${id.fullName}:$path@$ref"
        return files[path] ?: ForgeResult.Success("")
    }

    var commitFailure: fr.arthurbrugiere.forgeline.core.forge.ForgeError? = null
    val committed = mutableListOf<fr.arthurbrugiere.forgeline.core.model.FileEdit>()
    val commits = kotlinx.coroutines.flow.MutableSharedFlow<Pair<RepoId, fr.arthurbrugiere.forgeline.core.model.FileEdit>>(extraBufferCapacity = 8)

    override val fileCommits: Flow<Pair<RepoId, fr.arthurbrugiere.forgeline.core.model.FileEdit>> = commits

    override suspend fun commitFile(id: RepoId, change: fr.arthurbrugiere.forgeline.core.model.FileEdit): ForgeResult<Unit> {
        calls += "commitFile:${id.fullName}:${change.path}@${change.branch}"
        gate?.await()
        commitFailure?.let { return ForgeResult.Failure(it) }
        committed += change
        commits.emit(id to change)
        return ForgeResult.Success(Unit)
    }

    val answers = mutableMapOf<IssueQuery, ForgeResult<List<IssueSummary>>>()

    var gate: kotlinx.coroutines.CompletableDeferred<Unit>? = null

    override suspend fun issues(id: RepoId, query: IssueQuery): ForgeResult<List<IssueSummary>> {
        calls += "issues:${id.fullName}${query.suffix}"
        gate?.await()
        return answers[query] ?: issues.takeIf { query.page == 1 } ?: ForgeResult.Success(emptyList())
    }

    override suspend fun pullRequests(id: RepoId, query: IssueQuery): ForgeResult<List<IssueSummary>> {
        calls += "pulls:${id.fullName}${query.suffix}"
        gate?.await()
        return answers[query] ?: pulls.takeIf { query.page == 1 } ?: ForgeResult.Success(emptyList())
    }

    val discussionPages = mutableMapOf<String?, ForgeResult<fr.arthurbrugiere.forgeline.core.model.DiscussionPage>>()
    val discussions = mutableMapOf<Int, ForgeResult<fr.arthurbrugiere.forgeline.core.model.Discussion>>()
    val seenDiscussions = mutableMapOf<Int, fr.arthurbrugiere.forgeline.core.model.DiscussionSummary>()

    override suspend fun discussions(id: RepoId, after: String?): ForgeResult<fr.arthurbrugiere.forgeline.core.model.DiscussionPage> {
        calls += "discussions:${id.fullName}${after?.let { " after $it" }.orEmpty()}"
        gate?.await()
        return discussionPages[after] ?: ForgeResult.Failure(fr.arthurbrugiere.forgeline.core.forge.ForgeError.Http(404, "Not Found"))
    }

    override suspend fun discussion(id: RepoId, number: Int): ForgeResult<fr.arthurbrugiere.forgeline.core.model.Discussion> {
        calls += "discussion:${id.fullName}#$number"
        gate?.await()
        return discussions[number] ?: ForgeResult.Failure(fr.arthurbrugiere.forgeline.core.forge.ForgeError.Http(404, "Not Found"))
    }

    override fun rememberedDiscussion(id: RepoId, number: Int) = seenDiscussions[number]

    val cachedDiscussions = mutableMapOf<Int, fr.arthurbrugiere.forgeline.core.model.Discussion>()

    override fun cachedDiscussion(id: RepoId, number: Int) = cachedDiscussions[number]

    override suspend fun prefetchDiscussion(id: RepoId, number: Int, activityAt: java.time.Instant): Boolean {
        calls += "prefetchDiscussion:${id.fullName}#$number"
        return true
    }

    var wikiPages: ForgeResult<List<fr.arthurbrugiere.forgeline.core.model.WikiPageSummary>> = ForgeResult.Failure(fr.arthurbrugiere.forgeline.core.forge.ForgeError.Unsupported)
    val wikiPageByKey = mutableMapOf<String, ForgeResult<fr.arthurbrugiere.forgeline.core.model.WikiPage>>()

    override suspend fun wikiPages(id: RepoId): ForgeResult<List<fr.arthurbrugiere.forgeline.core.model.WikiPageSummary>> {
        calls += "wikiPages:${id.fullName}"
        gate?.await()
        return wikiPages
    }

    override suspend fun wikiPage(id: RepoId, key: String): ForgeResult<fr.arthurbrugiere.forgeline.core.model.WikiPage> {
        calls += "wikiPage:${id.fullName}:$key"
        gate?.await()
        return wikiPageByKey[key] ?: ForgeResult.Failure(fr.arthurbrugiere.forgeline.core.forge.ForgeError.Http(404, "Not Found"))
    }

    val discussionCommentPages = mutableMapOf<String, ForgeResult<fr.arthurbrugiere.forgeline.core.model.DiscussionCommentPage>>()
    val discussionReplyPages = mutableMapOf<String, ForgeResult<fr.arthurbrugiere.forgeline.core.model.DiscussionCommentPage>>()

    override suspend fun discussionComments(id: RepoId, discussion: fr.arthurbrugiere.forgeline.core.model.Discussion, after: String): ForgeResult<fr.arthurbrugiere.forgeline.core.model.DiscussionCommentPage> {
        calls += "discussionComments:${id.fullName}#${discussion.summary.number} after $after"
        gate?.await()
        return discussionCommentPages[after] ?: ForgeResult.Failure(fr.arthurbrugiere.forgeline.core.forge.ForgeError.Network)
    }

    override suspend fun discussionReplies(id: RepoId, commentId: String, after: String): ForgeResult<fr.arthurbrugiere.forgeline.core.model.DiscussionCommentPage> {
        calls += "discussionReplies:${id.fullName}:$commentId after $after"
        gate?.await()
        return discussionReplyPages[after] ?: ForgeResult.Failure(fr.arthurbrugiere.forgeline.core.forge.ForgeError.Network)
    }

    var discussionWriteFailure: fr.arthurbrugiere.forgeline.core.forge.ForgeError? = null

    override suspend fun commentOnDiscussion(id: RepoId, discussion: fr.arthurbrugiere.forgeline.core.model.Discussion, body: String, replyTo: String?): ForgeResult<Unit> {
        calls += "discussionComment:${id.fullName}#${discussion.summary.number}${replyTo?.let { " under $it" }.orEmpty()}:$body"
        gate?.await()
        return discussionWriteFailure?.let { ForgeResult.Failure(it) } ?: ForgeResult.Success(Unit)
    }

    var discussionCategories: ForgeResult<List<fr.arthurbrugiere.forgeline.core.model.DiscussionCategory>> = ForgeResult.Failure(fr.arthurbrugiere.forgeline.core.forge.ForgeError.Network)

    var startedDiscussion = 42

    override suspend fun discussionCategories(id: RepoId): ForgeResult<List<fr.arthurbrugiere.forgeline.core.model.DiscussionCategory>> {
        calls += "discussionCategories:${id.fullName}"
        gate?.await()
        return discussionCategories
    }

    override suspend fun startDiscussion(id: RepoId, categoryId: String, title: String, body: String): ForgeResult<Int> {
        calls += "startDiscussion:${id.fullName}:$categoryId:$title:$body"
        gate?.await()
        return discussionWriteFailure?.let { ForgeResult.Failure(it) } ?: ForgeResult.Success(startedDiscussion)
    }

    override suspend fun setDiscussionSubscribed(id: RepoId, discussion: fr.arthurbrugiere.forgeline.core.model.Discussion, subscribed: Boolean): ForgeResult<Unit> {
        calls += "discussionSubscribed:${id.fullName}#${discussion.summary.number}:$subscribed"
        gate?.await()
        return discussionWriteFailure?.let { ForgeResult.Failure(it) } ?: ForgeResult.Success(Unit)
    }

    override suspend fun editDiscussionComment(id: RepoId, commentId: String, body: String): ForgeResult<Unit> {
        calls += "discussionEdit:${id.fullName}:$commentId:$body"
        gate?.await()
        return discussionWriteFailure?.let { ForgeResult.Failure(it) } ?: ForgeResult.Success(Unit)
    }

    override suspend fun deleteDiscussionComment(id: RepoId, commentId: String): ForgeResult<Unit> {
        calls += "discussionDelete:${id.fullName}:$commentId"
        gate?.await()
        return discussionWriteFailure?.let { ForgeResult.Failure(it) } ?: ForgeResult.Success(Unit)
    }

    override suspend fun editDiscussion(id: RepoId, discussion: fr.arthurbrugiere.forgeline.core.model.Discussion, title: String, body: String): ForgeResult<Unit> {
        calls += "discussionRewrite:${id.fullName}#${discussion.summary.number}:$title:$body"
        gate?.await()
        return discussionWriteFailure?.let { ForgeResult.Failure(it) } ?: ForgeResult.Success(Unit)
    }

    override suspend fun deleteDiscussion(id: RepoId, discussion: fr.arthurbrugiere.forgeline.core.model.Discussion): ForgeResult<Unit> {
        calls += "discussionRemove:${id.fullName}#${discussion.summary.number}"
        gate?.await()
        return discussionWriteFailure?.let { ForgeResult.Failure(it) } ?: ForgeResult.Success(Unit)
    }

    override suspend fun upvoteInDiscussion(id: RepoId, subjectId: String, give: Boolean): ForgeResult<fr.arthurbrugiere.forgeline.core.model.DiscussionUpvotes> {
        calls += "discussionUpvote:${id.fullName}:$subjectId:$give"
        gate?.await()
        discussionWriteFailure?.let { return ForgeResult.Failure(it) }
        val before = discussions.values.firstNotNullOfOrNull { (it as? ForgeResult.Success)?.value?.upvotesOf(subjectId) }
        val count = (before?.count ?: 0) + if (give) 1 else -1
        return ForgeResult.Success(fr.arthurbrugiere.forgeline.core.model.DiscussionUpvotes(count.coerceAtLeast(0), given = give, canGive = true))
    }

    val discussionReactions = mutableMapOf<String, fr.arthurbrugiere.forgeline.core.model.DiscussionReactions>()

    override suspend fun reactInDiscussion(id: RepoId, subjectId: String, reaction: fr.arthurbrugiere.forgeline.core.model.Reaction, give: Boolean): ForgeResult<fr.arthurbrugiere.forgeline.core.model.DiscussionReactions> {
        calls += "discussionReaction:${id.fullName}:$subjectId:$reaction:$give"
        gate?.await()
        discussionWriteFailure?.let { return ForgeResult.Failure(it) }
        return ForgeResult.Success(
            discussionReactions[subjectId]
                ?: if (give) fr.arthurbrugiere.forgeline.core.model.DiscussionReactions(mapOf(reaction to 1), setOf(reaction), canReact = true) else fr.arthurbrugiere.forgeline.core.model.DiscussionReactions(canReact = true),
        )
    }

    override suspend fun setDiscussionAnswer(id: RepoId, commentId: String, answer: Boolean): ForgeResult<Unit> {
        calls += "discussionAnswer:${id.fullName}:$commentId:$answer"
        gate?.await()
        return discussionWriteFailure?.let { ForgeResult.Failure(it) } ?: ForgeResult.Success(Unit)
    }

    val remembered = mutableMapOf<String, Any>()

    override fun rememberedIssues(id: RepoId, query: IssueQuery) = remembered["issues${query.suffix}"] as List<IssueSummary>?

    override fun rememberedPullRequests(id: RepoId, query: IssueQuery) = remembered["pulls${query.suffix}"] as List<IssueSummary>?

    override fun rememberedReleases(id: RepoId) = remembered["releases"] as List<Release>?

    override fun rememberedContents(id: RepoId, path: String, ref: String) = remembered["contents:$path@$ref"] as List<RepoFile>?

    var pinned: ForgeResult<List<IssueSummary>> = ForgeResult.Success(emptyList())

    override suspend fun pinnedIssues(id: RepoId) = pinned.also { calls += "pinned:${id.fullName}" }

    override suspend fun releases(id: RepoId) = releases.also { calls += "releases:${id.fullName}" }

    var releasesNextPage: Int? = null

    val laterReleases = mutableMapOf<Int, ForgeResult<fr.arthurbrugiere.forgeline.core.model.ReleasePage>>()

    override suspend fun releasePage(id: RepoId, page: Int): ForgeResult<fr.arthurbrugiere.forgeline.core.model.ReleasePage> {
        calls += if (page == 1) "releases:${id.fullName}" else "releases:${id.fullName} page $page"
        return if (page == 1) {
            releases.map { fr.arthurbrugiere.forgeline.core.model.ReleasePage(it, releasesNextPage) }
        } else {
            laterReleases[page] ?: ForgeResult.Success(fr.arthurbrugiere.forgeline.core.model.ReleasePage(emptyList(), nextPage = null))
        }
    }

    var languages: ForgeResult<List<fr.arthurbrugiere.forgeline.core.model.RepoLanguage>> = ForgeResult.Success(emptyList())

    override suspend fun languages(id: RepoId) = languages

    var funding: List<fr.arthurbrugiere.forgeline.core.model.FundingLink> = emptyList()
    val fundingAsked = mutableListOf<String>()

    override suspend fun funding(id: RepoId, ref: String): List<fr.arthurbrugiere.forgeline.core.model.FundingLink> {
        fundingAsked += "${id.fullName}@$ref"
        return funding
    }

    var forkPages: List<List<fr.arthurbrugiere.forgeline.core.model.RepoSummary>>? = null
    var forksFailure: fr.arthurbrugiere.forgeline.core.forge.ForgeError? = null
    val forksAsked = mutableListOf<Int>()

    override suspend fun forks(id: RepoId, page: Int): ForgeResult<fr.arthurbrugiere.forgeline.core.model.RepoPage> {
        forksAsked += page
        forksFailure?.let { return ForgeResult.Failure(it) }
        val pages = forkPages ?: return ForgeResult.Failure(fr.arthurbrugiere.forgeline.core.forge.ForgeError.Unsupported)
        return ForgeResult.Success(fr.arthurbrugiere.forgeline.core.model.RepoPage(pages.getOrElse(page - 1) { emptyList() }, (page + 1).takeIf { it <= pages.size }))
    }

    val seenReleases = mutableMapOf<String, Release>()

    val releaseAnswers = mutableMapOf<String, ForgeResult<Release>>()

    override fun cachedRelease(id: RepoId, tag: String): Release? = seenReleases[tag]

    override suspend fun release(id: RepoId, tag: String): ForgeResult<Release> {
        calls += "release:${id.fullName}@$tag"
        gate?.await()
        return releaseAnswers[tag] ?: ForgeResult.Failure(fr.arthurbrugiere.forgeline.core.forge.ForgeError.Http(404, "Not Found"))
    }

    var releaseReactions: List<fr.arthurbrugiere.forgeline.core.model.Reaction> = emptyList()

    var releaseReactionAnswer: ForgeResult<Map<fr.arthurbrugiere.forgeline.core.model.Reaction, Int>> = ForgeResult.Success(emptyMap())

    override suspend fun releaseReactions(forge: fr.arthurbrugiere.forgeline.core.model.ForgeInstance) = releaseReactions

    override suspend fun toggleReleaseReaction(id: RepoId, tag: String, reaction: fr.arthurbrugiere.forgeline.core.model.Reaction): ForgeResult<Map<fr.arthurbrugiere.forgeline.core.model.Reaction, Int>> {
        calls += "react:${id.fullName}@$tag:$reaction"
        gate?.await()
        return releaseReactionAnswer
    }

    var releaseWriteFailure: fr.arthurbrugiere.forgeline.core.forge.ForgeError? = null

    val releaseWrites = kotlinx.coroutines.flow.MutableSharedFlow<RepoId>(extraBufferCapacity = 8)

    override val releasesChanged: kotlinx.coroutines.flow.Flow<RepoId> = releaseWrites

    override suspend fun createRelease(id: RepoId, draft: fr.arthurbrugiere.forgeline.core.model.ReleaseDraft): ForgeResult<String> {
        calls += "createRelease:${id.fullName}:${draft.tag}:${draft.target}:${draft.name}:${draft.notes}:${draft.isPrerelease}"
        gate?.await()
        return releaseWriteFailure?.let { ForgeResult.Failure(it) } ?: ForgeResult.Success(draft.tag)
    }

    override suspend fun updateRelease(id: RepoId, draft: fr.arthurbrugiere.forgeline.core.model.ReleaseDraft): ForgeResult<Unit> {
        calls += "updateRelease:${id.fullName}:${draft.tag}:${draft.name}:${draft.notes}:${draft.isPrerelease}"
        gate?.await()
        return releaseWriteFailure?.let { ForgeResult.Failure(it) } ?: ForgeResult.Success(Unit)
    }

    override suspend fun deleteRelease(id: RepoId, tag: String): ForgeResult<Unit> {
        calls += "deleteRelease:${id.fullName}:$tag"
        gate?.await()
        return releaseWriteFailure?.let { ForgeResult.Failure(it) } ?: ForgeResult.Success(Unit)
    }

    override suspend fun workflowRuns(id: RepoId) = runs.also { calls += "runs:${id.fullName}" }

    override fun rawBaseUrl(id: RepoId, ref: String) = "https://raw.example/${id.fullName}/$ref/"

    override fun blobBaseUrl(id: RepoId, ref: String) = "https://blob.example/${id.fullName}/$ref/"

    var history = true
    var settings = true

    override fun hasHistory(forge: ForgeInstance) = history

    var filters: Set<fr.arthurbrugiere.forgeline.core.model.ConversationFilter> = emptySet()

    override fun conversationFilters(forge: ForgeInstance) = filters

    var sorts: List<fr.arthurbrugiere.forgeline.core.model.ConversationSort> = emptyList()

    override fun conversationSorts(forge: ForgeInstance) = sorts

    var pathHistory: Boolean? = null

    override fun hasPathHistory(forge: ForgeInstance) = pathHistory ?: history

    override fun hasSettings(forge: ForgeInstance) = settings
}
