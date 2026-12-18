package fr.arthurbrugiere.forgeline.core.data.pull

import fr.arthurbrugiere.forgeline.core.data.account.AccountRepository
import fr.arthurbrugiere.forgeline.core.data.account.accountOn
import fr.arthurbrugiere.forgeline.core.data.account.tokenOn
import fr.arthurbrugiere.forgeline.core.forge.ForgeClients
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.forge.PullRequestApi
import fr.arthurbrugiere.forgeline.core.model.AttachmentRule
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
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.IssueRef
import fr.arthurbrugiere.forgeline.core.model.IssueTemplate
import fr.arthurbrugiere.forgeline.core.model.LineComment
import fr.arthurbrugiere.forgeline.core.model.MergeInfo
import fr.arthurbrugiere.forgeline.core.model.MergeMethod
import fr.arthurbrugiere.forgeline.core.model.NewPullRequest
import fr.arthurbrugiere.forgeline.core.model.Reaction
import fr.arthurbrugiere.forgeline.core.model.RepoAccess
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.ReviewThread
import fr.arthurbrugiere.forgeline.core.model.ReviewVerdict
import fr.arthurbrugiere.forgeline.core.model.ThreadComment
import javax.inject.Inject
import javax.inject.Singleton

interface PullRequestRepository {
    suspend fun files(ref: IssueRef, page: Int = 1): ForgeResult<ChangedFiles>

    suspend fun commits(ref: IssueRef): ForgeResult<List<Commit>>

    suspend fun headSha(ref: IssueRef): ForgeResult<String>

    suspend fun checks(ref: IssueRef): ForgeResult<List<Check>>

    suspend fun commitChecks(ref: IssueRef): ForgeResult<Map<String, CheckState>>

    suspend fun checkReport(repo: RepoId, checkId: Long): ForgeResult<CheckReport>

    suspend fun mergeInfo(ref: IssueRef): ForgeResult<MergeInfo>

    suspend fun merge(ref: IssueRef, method: MergeMethod, deleteBranch: Boolean = false, whenChecksPass: Boolean = false): ForgeResult<Unit>

    suspend fun cancelMergeWhenChecksPass(ref: IssueRef): ForgeResult<Unit>

    suspend fun updateBranch(ref: IssueRef): ForgeResult<Unit>

    suspend fun restoreBranch(ref: IssueRef, branch: DeletedBranch): ForgeResult<Unit>

    suspend fun revert(ref: IssueRef): ForgeResult<IssueRef>

    suspend fun threads(ref: IssueRef): ForgeResult<List<ReviewThread>>

    suspend fun reply(ref: IssueRef, thread: ReviewThread, body: String): ForgeResult<Unit>

    fun resolvesThreads(forge: ForgeInstance): Boolean

    fun marksFilesViewed(forge: ForgeInstance): Boolean

    suspend fun viewedFiles(ref: IssueRef): ForgeResult<Set<String>>

    suspend fun setFileViewed(ref: IssueRef, path: String, viewed: Boolean): ForgeResult<Unit>

    fun commentsOnRanges(forge: ForgeInstance): Boolean

    fun commentsOnFiles(forge: ForgeInstance): Boolean

    fun reactsToThreadComments(forge: ForgeInstance): Boolean

    suspend fun toggleThreadReaction(ref: IssueRef, thread: ReviewThread, comment: ThreadComment, reaction: Reaction): ForgeResult<Map<Reaction, Int>>

    fun editsThreadComments(forge: ForgeInstance): Boolean

    fun deletesThreadComments(forge: ForgeInstance): Boolean

    suspend fun editThreadComment(ref: IssueRef, thread: ReviewThread, comment: ThreadComment, body: String): ForgeResult<Unit>

    suspend fun deleteThreadComment(ref: IssueRef, thread: ReviewThread, comment: ThreadComment): ForgeResult<Unit>

    suspend fun setResolved(ref: IssueRef, thread: ReviewThread, resolved: Boolean): ForgeResult<Unit>

    fun appliesSuggestions(forge: ForgeInstance): Boolean

    suspend fun applySuggestion(ref: IssueRef, thread: ReviewThread, suggestion: List<String>, message: String): ForgeResult<Unit>

    fun dismissesReviews(forge: ForgeInstance): Boolean

    suspend fun dismissReview(ref: IssueRef, reviewId: Long, message: String): ForgeResult<Unit>

    fun verdicts(forge: ForgeInstance): Set<ReviewVerdict>

    suspend fun review(ref: IssueRef, verdict: ReviewVerdict, body: String, comments: List<LineComment> = emptyList()): ForgeResult<Unit>

    suspend fun create(repo: RepoId, request: NewPullRequest): ForgeResult<IssueRef>

    suspend fun attachesPictures(repo: RepoId): Boolean

    suspend fun attachPicture(repo: RepoId, name: String, mimeType: String, bytes: ByteArray): ForgeResult<String>

    suspend fun templates(repo: RepoId, branch: String): ForgeResult<List<IssueTemplate>>

    suspend fun template(repo: RepoId, template: IssueTemplate): ForgeResult<IssueTemplate>

    suspend fun history(repo: RepoId, ref: String?, path: String?, page: Int = 1): ForgeResult<CommitPage>

    suspend fun commit(repo: RepoId, sha: String): ForgeResult<CommitDetails>

    suspend fun compare(repo: RepoId, base: String, head: String, fresh: Boolean = false): ForgeResult<Comparison>

    fun supportsBlame(forge: ForgeInstance): Boolean

    suspend fun blame(repo: RepoId, ref: String, path: String): ForgeResult<List<BlameRange>>
}

@Singleton
class DefaultPullRequestRepository @Inject constructor(
    private val clients: ForgeClients,
    private val accounts: AccountRepository,
) : PullRequestRepository {
    private suspend fun <T> read(forge: ForgeInstance, call: suspend PullRequestApi.(token: String?) -> ForgeResult<T>): ForgeResult<T> =
        clients.pulls(forge).call(accounts.tokenOn(forge))

    private suspend fun <T> signedIn(forge: ForgeInstance, call: suspend PullRequestApi.(token: String) -> ForgeResult<T>): ForgeResult<T> {
        val token = accounts.tokenOn(forge) ?: return ForgeResult.Failure(ForgeError.Unauthorized)
        return clients.pulls(forge).call(token)
    }

    override suspend fun files(ref: IssueRef, page: Int) = read(ref.repo.forge) { files(it, ref, page) }

    override suspend fun commits(ref: IssueRef) = read(ref.repo.forge) { commits(it, ref) }

    override suspend fun headSha(ref: IssueRef) = read(ref.repo.forge) { headSha(it, ref) }

    override suspend fun checks(ref: IssueRef) = read(ref.repo.forge) { checks(it, ref) }

    override suspend fun commitChecks(ref: IssueRef) = read(ref.repo.forge) { commitChecks(it, ref) }

    override suspend fun checkReport(repo: RepoId, checkId: Long) = read(repo.forge) { checkReport(it, repo, checkId) }

    override suspend fun mergeInfo(ref: IssueRef) = signedIn(ref.repo.forge) { mergeInfo(it, ref) }

    override suspend fun merge(ref: IssueRef, method: MergeMethod, deleteBranch: Boolean, whenChecksPass: Boolean) =
        signedIn(ref.repo.forge) { merge(it, ref, method, deleteBranch, whenChecksPass) }

    override suspend fun cancelMergeWhenChecksPass(ref: IssueRef) = signedIn(ref.repo.forge) { cancelMergeWhenChecksPass(it, ref) }

    override suspend fun updateBranch(ref: IssueRef) = signedIn(ref.repo.forge) { updateBranch(it, ref) }

    override suspend fun restoreBranch(ref: IssueRef, branch: DeletedBranch) = signedIn(ref.repo.forge) { restoreBranch(it, ref, branch) }

    override suspend fun revert(ref: IssueRef) = signedIn(ref.repo.forge) { revert(it, ref) }

    override suspend fun threads(ref: IssueRef) = read(ref.repo.forge) { threads(it, ref) }

    override suspend fun reply(ref: IssueRef, thread: ReviewThread, body: String) = signedIn(ref.repo.forge) { reply(it, ref, thread, body) }

    override fun resolvesThreads(forge: ForgeInstance) = clients.pulls(forge).resolvesThreads

    override fun reactsToThreadComments(forge: ForgeInstance) = clients.pulls(forge).reactsToThreadComments

    override fun commentsOnRanges(forge: ForgeInstance) = clients.pulls(forge).commentsOnRanges

    override fun marksFilesViewed(forge: ForgeInstance) = clients.pulls(forge).marksFilesViewed

    override suspend fun viewedFiles(ref: IssueRef) = signedIn(ref.repo.forge) { viewedFiles(it, ref) }

    override suspend fun setFileViewed(ref: IssueRef, path: String, viewed: Boolean) = signedIn(ref.repo.forge) { setFileViewed(it, ref, path, viewed) }

    override fun commentsOnFiles(forge: ForgeInstance) = clients.pulls(forge).commentsOnFiles

    override suspend fun toggleThreadReaction(ref: IssueRef, thread: ReviewThread, comment: ThreadComment, reaction: Reaction): ForgeResult<Map<Reaction, Int>> {
        val account = accounts.accountOn(ref.repo.forge) ?: return ForgeResult.Failure(ForgeError.Unauthorized)
        return signedIn(ref.repo.forge) { toggleThreadReaction(it, account.user.login, ref, thread, comment, reaction) }
    }

    override fun editsThreadComments(forge: ForgeInstance) = clients.pulls(forge).editsThreadComments

    override fun deletesThreadComments(forge: ForgeInstance) = clients.pulls(forge).deletesThreadComments

    override suspend fun editThreadComment(ref: IssueRef, thread: ReviewThread, comment: ThreadComment, body: String) =
        signedIn(ref.repo.forge) { editThreadComment(it, ref, thread, comment, body) }

    override suspend fun deleteThreadComment(ref: IssueRef, thread: ReviewThread, comment: ThreadComment) =
        signedIn(ref.repo.forge) { deleteThreadComment(it, ref, thread, comment) }

    override suspend fun setResolved(ref: IssueRef, thread: ReviewThread, resolved: Boolean) = signedIn(ref.repo.forge) { setResolved(it, ref, thread, resolved) }

    override fun appliesSuggestions(forge: ForgeInstance) = clients.pulls(forge).appliesSuggestions

    override suspend fun applySuggestion(ref: IssueRef, thread: ReviewThread, suggestion: List<String>, message: String) =
        signedIn(ref.repo.forge) { applySuggestion(it, ref, thread, suggestion, message) }

    override fun dismissesReviews(forge: ForgeInstance) = clients.pulls(forge).dismissesReviews

    override suspend fun dismissReview(ref: IssueRef, reviewId: Long, message: String) = signedIn(ref.repo.forge) { dismissReview(it, ref, reviewId, message) }

    override fun verdicts(forge: ForgeInstance) = clients.pulls(forge).verdicts

    override suspend fun review(ref: IssueRef, verdict: ReviewVerdict, body: String, comments: List<LineComment>) =
        signedIn(ref.repo.forge) { review(it, ref, verdict, body, comments) }

    override suspend fun create(repo: RepoId, request: NewPullRequest) = signedIn(repo.forge) { create(it, repo, request) }

    override suspend fun attachesPictures(repo: RepoId): Boolean {
        val issues = clients.issues(repo.forge)
        if (!issues.attachesToRepository) return false
        if (issues.attachments != AttachmentRule.WRITER) return true
        val token = accounts.tokenOn(repo.forge) ?: return false
        return (issues.access(token, repo) as? ForgeResult.Success)?.value?.access?.let { it >= RepoAccess.WRITE } == true
    }

    override suspend fun attachPicture(repo: RepoId, name: String, mimeType: String, bytes: ByteArray): ForgeResult<String> {
        val token = accounts.tokenOn(repo.forge) ?: return ForgeResult.Failure(ForgeError.Unauthorized)
        return clients.issues(repo.forge).attachToRepository(token, repo, name, mimeType, bytes)
    }

    override suspend fun templates(repo: RepoId, branch: String) = signedIn(repo.forge) { pullRequestTemplates(it, repo, branch) }

    override suspend fun template(repo: RepoId, template: IssueTemplate) = signedIn(repo.forge) { pullRequestTemplate(it, repo, template) }

    override suspend fun history(repo: RepoId, ref: String?, path: String?, page: Int) = read(repo.forge) { history(it, repo, ref, path, page) }

    override suspend fun commit(repo: RepoId, sha: String) = read(repo.forge) { commit(it, repo, sha) }

    private val comparisons = object : LinkedHashMap<Triple<RepoId, String, String>, Comparison>(KEPT_COMPARISONS, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Triple<RepoId, String, String>, Comparison>?) = size > KEPT_COMPARISONS
    }

    override suspend fun compare(repo: RepoId, base: String, head: String, fresh: Boolean): ForgeResult<Comparison> {
        val key = Triple(repo, base, head)
        if (!fresh) synchronized(comparisons) { comparisons[key] }?.let { return ForgeResult.Success(it) }
        return read(repo.forge) { compare(it, repo, base, head) }.also { result ->
            if (result is ForgeResult.Success) synchronized(comparisons) { comparisons[key] = result.value }
        }
    }

    override fun supportsBlame(forge: ForgeInstance) = clients.pulls(forge).supportsBlame

    override suspend fun blame(repo: RepoId, ref: String, path: String) = read(repo.forge) { blame(it, repo, ref, path) }
}

private const val KEPT_COMPARISONS = 8
