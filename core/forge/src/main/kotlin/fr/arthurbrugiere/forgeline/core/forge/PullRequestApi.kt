package fr.arthurbrugiere.forgeline.core.forge

import fr.arthurbrugiere.forgeline.core.model.BlameRange
import fr.arthurbrugiere.forgeline.core.model.ChangedFiles
import fr.arthurbrugiere.forgeline.core.model.Check
import fr.arthurbrugiere.forgeline.core.model.CheckReport
import fr.arthurbrugiere.forgeline.core.model.CheckState
import fr.arthurbrugiere.forgeline.core.model.Commit
import fr.arthurbrugiere.forgeline.core.model.CommitDetails
import fr.arthurbrugiere.forgeline.core.model.CommitPage
import fr.arthurbrugiere.forgeline.core.model.Comparison
import fr.arthurbrugiere.forgeline.core.model.DeletedBranch
import fr.arthurbrugiere.forgeline.core.model.IssueRef
import fr.arthurbrugiere.forgeline.core.model.IssueTemplate
import fr.arthurbrugiere.forgeline.core.model.LineComment
import fr.arthurbrugiere.forgeline.core.model.MergeInfo
import fr.arthurbrugiere.forgeline.core.model.MergeMethod
import fr.arthurbrugiere.forgeline.core.model.NewPullRequest
import fr.arthurbrugiere.forgeline.core.model.Reaction
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.ReviewThread
import fr.arthurbrugiere.forgeline.core.model.ReviewVerdict
import fr.arthurbrugiere.forgeline.core.model.ThreadComment
import fr.arthurbrugiere.forgeline.core.model.overall
import fr.arthurbrugiere.forgeline.core.model.replaceLines

interface PullRequestApi {
    suspend fun files(token: String?, ref: IssueRef, page: Int = 1): ForgeResult<ChangedFiles>

    suspend fun commits(token: String?, ref: IssueRef): ForgeResult<List<Commit>>

    suspend fun headSha(token: String?, ref: IssueRef): ForgeResult<String> = when (val listed = commits(token, ref)) {
        is ForgeResult.Failure -> listed
        is ForgeResult.Success -> listed.value.lastOrNull()?.sha?.let { ForgeResult.Success(it) } ?: ForgeResult.Failure(ForgeError.Http(404, "No commits"))
    }

    suspend fun checks(token: String?, ref: IssueRef): ForgeResult<List<Check>>

    suspend fun commitChecks(token: String?, ref: IssueRef): ForgeResult<Map<String, CheckState>> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun checkReport(token: String?, repo: RepoId, checkId: Long): ForgeResult<CheckReport> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun mergeInfo(token: String, ref: IssueRef): ForgeResult<MergeInfo>

    suspend fun merge(token: String, ref: IssueRef, method: MergeMethod, deleteBranch: Boolean = false, whenChecksPass: Boolean = false): ForgeResult<Unit>

    suspend fun updateBranch(token: String, ref: IssueRef): ForgeResult<Unit> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun cancelMergeWhenChecksPass(token: String, ref: IssueRef): ForgeResult<Unit> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun restoreBranch(token: String, ref: IssueRef, branch: DeletedBranch): ForgeResult<Unit> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun revert(token: String, ref: IssueRef): ForgeResult<IssueRef> = ForgeResult.Failure(ForgeError.Unsupported)

    val verdicts: Set<ReviewVerdict> get() = ReviewVerdict.entries.toSet()

    val marksFilesViewed: Boolean get() = false

    suspend fun viewedFiles(token: String, ref: IssueRef): ForgeResult<Set<String>> = ForgeResult.Success(emptySet())

    suspend fun setFileViewed(token: String, ref: IssueRef, path: String, viewed: Boolean): ForgeResult<Unit> = ForgeResult.Failure(ForgeError.Unsupported)

    val commentsOnRanges: Boolean get() = false

    val commentsOnFiles: Boolean get() = false

    suspend fun review(token: String, ref: IssueRef, verdict: ReviewVerdict, body: String, comments: List<LineComment>): ForgeResult<Unit>

    suspend fun threads(token: String?, ref: IssueRef): ForgeResult<List<ReviewThread>> = ForgeResult.Success(emptyList())

    val editsThreadComments: Boolean get() = false

    suspend fun editThreadComment(token: String, ref: IssueRef, thread: ReviewThread, comment: ThreadComment, body: String): ForgeResult<Unit> =
        ForgeResult.Failure(ForgeError.Unsupported)

    val deletesThreadComments: Boolean get() = editsThreadComments

    suspend fun deleteThreadComment(token: String, ref: IssueRef, thread: ReviewThread, comment: ThreadComment): ForgeResult<Unit> =
        ForgeResult.Failure(ForgeError.Unsupported)

    val reactsToThreadComments: Boolean get() = false

    suspend fun toggleThreadReaction(token: String, login: String, ref: IssueRef, thread: ReviewThread, comment: ThreadComment, reaction: Reaction): ForgeResult<Map<Reaction, Int>> =
        ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun reply(token: String, ref: IssueRef, thread: ReviewThread, body: String): ForgeResult<Unit> = ForgeResult.Failure(ForgeError.Unsupported)

    val resolvesThreads: Boolean get() = false

    suspend fun setResolved(token: String, ref: IssueRef, thread: ReviewThread, resolved: Boolean): ForgeResult<Unit> = ForgeResult.Failure(ForgeError.Unsupported)

    val appliesSuggestions: Boolean get() = false

    suspend fun applySuggestion(token: String, ref: IssueRef, thread: ReviewThread, suggestion: List<String>, message: String): ForgeResult<Unit> =
        ForgeResult.Failure(ForgeError.Unsupported)

    val dismissesReviews: Boolean get() = false

    suspend fun dismissReview(token: String, ref: IssueRef, reviewId: Long, message: String): ForgeResult<Unit> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun create(token: String, repo: RepoId, request: NewPullRequest): ForgeResult<IssueRef>

    suspend fun pullRequestTemplates(token: String, repo: RepoId, branch: String): ForgeResult<List<IssueTemplate>> = ForgeResult.Success(emptyList())

    suspend fun pullRequestTemplate(token: String, repo: RepoId, template: IssueTemplate): ForgeResult<IssueTemplate> = ForgeResult.Success(template)

    suspend fun history(token: String?, repo: RepoId, ref: String?, path: String?, page: Int = 1): ForgeResult<CommitPage>

    suspend fun commit(token: String?, repo: RepoId, sha: String): ForgeResult<CommitDetails>

    suspend fun compare(token: String?, repo: RepoId, base: String, head: String): ForgeResult<Comparison> = ForgeResult.Failure(ForgeError.Unsupported)

    val supportsBlame: Boolean get() = false

    val supportsHistory: Boolean get() = true

    val historiesPaths: Boolean get() = supportsHistory

    suspend fun blame(token: String?, repo: RepoId, ref: String, path: String): ForgeResult<List<BlameRange>> =
        ForgeResult.Failure(ForgeError.Unsupported)
}

fun suggestionApplied(text: String, thread: ReviewThread, suggestion: List<String>): ForgeResult<String> {
    val over = thread.suggestedOver
    val first = over.firstOrNull()?.newNumber ?: return ForgeResult.Failure(ForgeError.Conflict)
    return replaceLines(text, first, over.map { it.text }, suggestion)?.let { ForgeResult.Success(it) } ?: ForgeResult.Failure(ForgeError.Conflict)
}
