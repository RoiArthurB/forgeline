package fr.arthurbrugiere.forgeline.core.forge

import fr.arthurbrugiere.forgeline.core.model.Discussion
import fr.arthurbrugiere.forgeline.core.model.DiscussionCategory
import fr.arthurbrugiere.forgeline.core.model.DiscussionCommentPage
import fr.arthurbrugiere.forgeline.core.model.DiscussionPage
import fr.arthurbrugiere.forgeline.core.model.DiscussionReactions
import fr.arthurbrugiere.forgeline.core.model.DiscussionUpvotes
import fr.arthurbrugiere.forgeline.core.model.FileEdit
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
import fr.arthurbrugiere.forgeline.core.model.RepoRights
import fr.arthurbrugiere.forgeline.core.model.WikiPage
import fr.arthurbrugiere.forgeline.core.model.WikiPageSummary
import fr.arthurbrugiere.forgeline.core.model.WorkflowRun

interface RepoApi {
    suspend fun repo(token: String?, id: RepoId): ForgeResult<RepoDetails>

    suspend fun repoAndRights(token: String?, id: RepoId): ForgeResult<Pair<RepoDetails, RepoRights?>> = repo(token, id).map { it to null }

    suspend fun readme(token: String?, id: RepoId, ref: String? = null): ForgeResult<Readme?>

    suspend fun refs(token: String?, id: RepoId): ForgeResult<GitRefs>

    suspend fun contents(token: String?, id: RepoId, path: String, ref: String): ForgeResult<List<RepoFile>>

    suspend fun fileText(token: String?, id: RepoId, path: String, ref: String): ForgeResult<String>

    suspend fun commitFile(token: String, id: RepoId, change: FileEdit): ForgeResult<Unit> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun issues(token: String?, id: RepoId, query: IssueQuery = IssueQuery()): ForgeResult<List<IssueSummary>>

    suspend fun pullRequests(token: String?, id: RepoId, query: IssueQuery = IssueQuery()): ForgeResult<List<IssueSummary>>

    val conversationFilters: Set<fr.arthurbrugiere.forgeline.core.model.ConversationFilter> get() = emptySet()

    val conversationSorts: List<fr.arthurbrugiere.forgeline.core.model.ConversationSort> get() = emptyList()

    suspend fun pinnedIssues(token: String?, id: RepoId): ForgeResult<List<IssueSummary>> = ForgeResult.Success(emptyList())

    suspend fun releases(token: String?, id: RepoId): ForgeResult<List<Release>>

    suspend fun releasePage(token: String?, id: RepoId, page: Int): ForgeResult<ReleasePage> =
        if (page == 1) releases(token, id).map { ReleasePage(it, nextPage = null) } else ForgeResult.Success(ReleasePage(emptyList(), nextPage = null))

    suspend fun languages(token: String?, id: RepoId): ForgeResult<List<RepoLanguage>> = ForgeResult.Success(emptyList())

    suspend fun fundingLinks(token: String?, id: RepoId): ForgeResult<List<fr.arthurbrugiere.forgeline.core.model.FundingLink>> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun forks(token: String?, id: RepoId, page: Int): ForgeResult<fr.arthurbrugiere.forgeline.core.model.RepoPage> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun release(token: String?, id: RepoId, tag: String): ForgeResult<Release>

    val releaseReactions: List<Reaction> get() = emptyList()

    suspend fun createRelease(token: String, id: RepoId, draft: ReleaseDraft): ForgeResult<String> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun updateRelease(token: String, id: RepoId, draft: ReleaseDraft): ForgeResult<Unit> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun deleteRelease(token: String, id: RepoId, tag: String): ForgeResult<Unit> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun toggleReleaseReaction(token: String, id: RepoId, tag: String, reaction: Reaction): ForgeResult<Map<Reaction, Int>> =
        ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun workflowRuns(token: String?, id: RepoId): ForgeResult<List<WorkflowRun>>

    suspend fun discussions(token: String?, id: RepoId, after: String? = null): ForgeResult<DiscussionPage> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun discussion(token: String?, id: RepoId, number: Int): ForgeResult<Discussion> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun discussionComments(token: String, discussionId: String, after: String): ForgeResult<DiscussionCommentPage> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun discussionReplies(token: String, commentId: String, after: String): ForgeResult<DiscussionCommentPage> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun commentOnDiscussion(token: String, discussion: Discussion, body: String, replyTo: String? = null): ForgeResult<Unit> =
        ForgeResult.Failure(ForgeError.Unsupported)

    val wikiHome: String get() = "Home"

    suspend fun wikiPages(token: String?, id: RepoId): ForgeResult<List<WikiPageSummary>> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun wikiPage(token: String?, id: RepoId, key: String): ForgeResult<WikiPage> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun setDiscussionAnswer(token: String, commentId: String, answer: Boolean): ForgeResult<Unit> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun discussionCategories(token: String?, id: RepoId): ForgeResult<List<DiscussionCategory>> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun startDiscussion(token: String, id: RepoId, categoryId: String, title: String, body: String): ForgeResult<Int> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun setDiscussionSubscribed(token: String, discussionId: String, subscribed: Boolean): ForgeResult<Unit> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun editDiscussionComment(token: String, commentId: String, body: String): ForgeResult<Unit> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun deleteDiscussionComment(token: String, commentId: String): ForgeResult<Unit> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun editDiscussion(token: String, discussionId: String, title: String, body: String): ForgeResult<Unit> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun deleteDiscussion(token: String, discussionId: String): ForgeResult<Unit> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun upvoteInDiscussion(token: String, subjectId: String, give: Boolean): ForgeResult<DiscussionUpvotes> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun reactInDiscussion(token: String, subjectId: String, reaction: Reaction, give: Boolean): ForgeResult<DiscussionReactions> =
        ForgeResult.Failure(ForgeError.Unsupported)

    fun rawBaseUrl(id: RepoId, ref: String): String

    fun blobBaseUrl(id: RepoId, ref: String): String
}
