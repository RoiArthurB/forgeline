package fr.arthurbrugiere.forgeline.core.testing

import fr.arthurbrugiere.forgeline.core.data.repo.RepoRepository
import fr.arthurbrugiere.forgeline.core.data.repo.RepoSnapshot
import fr.arthurbrugiere.forgeline.core.data.trending.RefreshResult
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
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

    /** Holds every refresh until completed, like a far forge's answer. */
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

    /** What a list other than the default one answers, by "closed" or its words; [issues] and [pulls] otherwise. */
    val answers = mutableMapOf<IssueQuery, ForgeResult<List<IssueSummary>>>()

    /** When set, lists wait for it: a slow forge. */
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

    /** The pages of discussions, by what asks for each (null for the first); a failure for those not given. */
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

    /** Discussions kept from an earlier read, and the ones read ahead (recorded in [calls]). */
    val cachedDiscussions = mutableMapOf<Int, fr.arthurbrugiere.forgeline.core.model.Discussion>()

    override fun cachedDiscussion(id: RepoId, number: Int) = cachedDiscussions[number]

    override suspend fun prefetchDiscussion(id: RepoId, number: Int, activityAt: java.time.Instant): Boolean {
        calls += "prefetchDiscussion:${id.fullName}#$number"
        return true
    }

    /** A wiki's pages, and each page by its key; a 404 for a page not given. */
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

    /** The pages of comments and of replies, by the cursor that asks for each; a failure for those not given. */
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

    /** What a write to a discussion answers, once recorded in [calls]; it goes through when null. */
    var discussionWriteFailure: fr.arthurbrugiere.forgeline.core.forge.ForgeError? = null

    override suspend fun commentOnDiscussion(id: RepoId, discussion: fr.arthurbrugiere.forgeline.core.model.Discussion, body: String, replyTo: String?): ForgeResult<Unit> {
        calls += "discussionComment:${id.fullName}#${discussion.summary.number}${replyTo?.let { " under $it" }.orEmpty()}:$body"
        gate?.await()
        return discussionWriteFailure?.let { ForgeResult.Failure(it) } ?: ForgeResult.Success(Unit)
    }

    /** Where a discussion may be filed; a failure until given. */
    var discussionCategories: ForgeResult<List<fr.arthurbrugiere.forgeline.core.model.DiscussionCategory>> = ForgeResult.Failure(fr.arthurbrugiere.forgeline.core.forge.ForgeError.Network)

    /** The number a discussion started answers. */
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

    /** What a reaction answers, by what it was given to; the reaction alone, counted once, when not given. */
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

    /** What the session remembers of each list, by the call that would ask for it. */
    val remembered = mutableMapOf<String, Any>()

    override fun rememberedIssues(id: RepoId, query: IssueQuery) = remembered["issues${query.suffix}"] as List<IssueSummary>?

    override fun rememberedPullRequests(id: RepoId, query: IssueQuery) = remembered["pulls${query.suffix}"] as List<IssueSummary>?

    override fun rememberedReleases(id: RepoId) = remembered["releases"] as List<Release>?

    override fun rememberedContents(id: RepoId, path: String, ref: String) = remembered["contents:$path@$ref"] as List<RepoFile>?

    var pinned: ForgeResult<List<IssueSummary>> = ForgeResult.Success(emptyList())

    override suspend fun pinnedIssues(id: RepoId) = pinned.also { calls += "pinned:${id.fullName}" }

    override suspend fun releases(id: RepoId) = releases.also { calls += "releases:${id.fullName}" }

    var languages: ForgeResult<List<fr.arthurbrugiere.forgeline.core.model.RepoLanguage>> = ForgeResult.Success(emptyList())

    /** Not in [calls]: a plain read asked beside the details, which tests of the order of loading needn't list. */
    override suspend fun languages(id: RepoId) = languages

    /** Releases already seen this session, by tag. */
    val seenReleases = mutableMapOf<String, Release>()

    /** What loading one release answers, by tag; 404 otherwise. */
    val releaseAnswers = mutableMapOf<String, ForgeResult<Release>>()

    override fun cachedRelease(id: RepoId, tag: String): Release? = seenReleases[tag]

    override suspend fun release(id: RepoId, tag: String): ForgeResult<Release> {
        calls += "release:${id.fullName}@$tag"
        gate?.await()
        return releaseAnswers[tag] ?: ForgeResult.Failure(fr.arthurbrugiere.forgeline.core.forge.ForgeError.Http(404, "Not Found"))
    }

    /** The reactions a release takes, signed in: none unless a test says. */
    var releaseReactions: List<fr.arthurbrugiere.forgeline.core.model.Reaction> = emptyList()

    /** What giving a release a reaction answers; it is recorded in [calls] either way. */
    var releaseReactionAnswer: ForgeResult<Map<fr.arthurbrugiere.forgeline.core.model.Reaction, Int>> = ForgeResult.Success(emptyMap())

    override suspend fun releaseReactions(forge: fr.arthurbrugiere.forgeline.core.model.ForgeInstance) = releaseReactions

    override suspend fun toggleReleaseReaction(id: RepoId, tag: String, reaction: fr.arthurbrugiere.forgeline.core.model.Reaction): ForgeResult<Map<fr.arthurbrugiere.forgeline.core.model.Reaction, Int>> {
        calls += "react:${id.fullName}@$tag:$reaction"
        gate?.await()
        return releaseReactionAnswer
    }

    override suspend fun workflowRuns(id: RepoId) = runs.also { calls += "runs:${id.fullName}" }

    override fun rawBaseUrl(id: RepoId, ref: String) = "https://raw.example/${id.fullName}/$ref/"

    override fun blobBaseUrl(id: RepoId, ref: String) = "https://blob.example/${id.fullName}/$ref/"

    /** What the forge offers; everything unless a test says otherwise. */
    var history = true
    var settings = true

    override fun hasHistory(forge: ForgeInstance) = history

    override fun hasSettings(forge: ForgeInstance) = settings
}
