package fr.arthurbrugiere.forgeline.core.data.issue

import fr.arthurbrugiere.forgeline.core.data.account.AccountRepository
import fr.arthurbrugiere.forgeline.core.data.account.accountOn
import fr.arthurbrugiere.forgeline.core.data.account.tokenOn
import fr.arthurbrugiere.forgeline.core.data.repo.RepoRightsCache
import fr.arthurbrugiere.forgeline.core.forge.ForgeClients
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.forge.IssueApi
import fr.arthurbrugiere.forgeline.core.model.AttachmentRule
import fr.arthurbrugiere.forgeline.core.model.CloseReason
import fr.arthurbrugiere.forgeline.core.model.ConversationAction
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.ForgeUser
import fr.arthurbrugiere.forgeline.core.model.HideReason
import fr.arthurbrugiere.forgeline.core.model.IssueChooser
import fr.arthurbrugiere.forgeline.core.model.IssueDetails
import fr.arthurbrugiere.forgeline.core.model.IssueRef
import fr.arthurbrugiere.forgeline.core.model.IssueState
import fr.arthurbrugiere.forgeline.core.model.IssueTemplate
import fr.arthurbrugiere.forgeline.core.model.IssueType
import fr.arthurbrugiere.forgeline.core.model.Label
import fr.arthurbrugiere.forgeline.core.model.LinkedIssue
import fr.arthurbrugiere.forgeline.core.model.Milestone
import fr.arthurbrugiere.forgeline.core.model.ProjectItem
import fr.arthurbrugiere.forgeline.core.model.ProjectStatus
import fr.arthurbrugiere.forgeline.core.model.Reaction
import fr.arthurbrugiere.forgeline.core.model.RepoAccess
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.RepoRights
import fr.arthurbrugiere.forgeline.core.model.SavedReply
import fr.arthurbrugiere.forgeline.core.model.SubIssues
import fr.arthurbrugiere.forgeline.core.model.TimeTracking
import fr.arthurbrugiere.forgeline.core.model.TimelineItem
import fr.arthurbrugiere.forgeline.core.model.TimelinePage
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

data class CachedConversation(val issue: IssueDetails?, val firstPage: TimelinePage?)

interface IssueRepository {
    fun cached(ref: IssueRef): CachedConversation?

    suspend fun stored(ref: IssueRef): CachedConversation?

    suspend fun issue(ref: IssueRef): ForgeResult<IssueDetails>

    suspend fun prefetch(ref: IssueRef, activityAt: Instant): Boolean

    suspend fun timeline(ref: IssueRef, page: Int): ForgeResult<TimelinePage>

    suspend fun comment(ref: IssueRef, body: String): ForgeResult<TimelineItem.Comment>

    suspend fun me(forge: ForgeInstance): String?

    suspend fun editComment(ref: IssueRef, commentId: Long, body: String): ForgeResult<Unit>

    suspend fun deleteComment(ref: IssueRef, commentId: Long): ForgeResult<Unit>

    fun attachments(repo: RepoId): AttachmentRule

    suspend fun attach(ref: IssueRef, name: String, mimeType: String, bytes: ByteArray): ForgeResult<String>

    fun attachesToRepository(repo: RepoId): Boolean

    suspend fun attachToRepository(repo: RepoId, name: String, mimeType: String, bytes: ByteArray): ForgeResult<String>

    suspend fun toggleReaction(ref: IssueRef, commentId: Long?, reaction: Reaction): ForgeResult<Map<Reaction, Int>>

    suspend fun edit(ref: IssueRef, title: String, body: String): ForgeResult<Unit>

    suspend fun create(repo: RepoId, title: String, body: String, labels: List<String> = emptyList()): ForgeResult<IssueDetails>

    suspend fun issueTemplates(repo: RepoId): ForgeResult<List<IssueTemplate>>

    suspend fun issueTemplate(repo: RepoId, template: IssueTemplate): ForgeResult<IssueTemplate>

    suspend fun issueChooser(repo: RepoId): ForgeResult<IssueChooser>

    suspend fun access(repo: RepoId): RepoAccess

    suspend fun canChangeState(ref: IssueRef, author: String?): Boolean

    suspend fun setOpen(ref: IssueRef, open: Boolean, reason: CloseReason? = null): ForgeResult<Unit>

    suspend fun actions(repo: RepoId): Set<ConversationAction>

    fun issueOnly(repo: RepoId): Set<ConversationAction>

    suspend fun labels(repo: RepoId): ForgeResult<List<Label>>

    fun managesLabels(forge: ForgeInstance): Boolean = false

    fun managesMilestones(forge: ForgeInstance): Boolean = false

    fun keepsSavedReplies(forge: ForgeInstance): Boolean

    fun editsComments(forge: ForgeInstance): Boolean = true

    fun reacts(forge: ForgeInstance): Boolean = true

    fun repliesByEmail(ref: IssueRef): Boolean = false

    suspend fun savedReplies(forge: ForgeInstance): ForgeResult<List<SavedReply>>

    suspend fun issueTypes(repo: RepoId): ForgeResult<List<IssueType>>

    suspend fun setIssueType(ref: IssueRef, name: String?): ForgeResult<Unit>

    fun tracksSubIssues(forge: ForgeInstance): Boolean

    suspend fun subIssues(ref: IssueRef): ForgeResult<SubIssues>

    suspend fun addSubIssue(ref: IssueRef, sub: IssueRef): ForgeResult<Unit>

    suspend fun removeSubIssue(ref: IssueRef, sub: IssueRef): ForgeResult<Unit>

    suspend fun closingPulls(ref: IssueRef): ForgeResult<List<LinkedIssue>>

    fun tracksProjects(forge: ForgeInstance): Boolean

    suspend fun projects(ref: IssueRef): ForgeResult<List<ProjectItem>>

    suspend fun setProjectStatus(ref: IssueRef, item: ProjectItem, status: ProjectStatus?): ForgeResult<Unit>

    fun hidesComments(forge: ForgeInstance): Boolean

    suspend fun setCommentHidden(ref: IssueRef, comment: TimelineItem.Comment, reason: HideReason?): ForgeResult<Unit>

    suspend fun createLabel(repo: RepoId, name: String): ForgeResult<Label>

    suspend fun setLabels(ref: IssueRef, names: List<String>): ForgeResult<Unit>

    suspend fun assignable(repo: RepoId): ForgeResult<List<ForgeUser>>

    suspend fun setAssignees(ref: IssueRef, logins: List<String>): ForgeResult<Unit>

    suspend fun setReviewers(ref: IssueRef, logins: List<String>): ForgeResult<Unit>

    suspend fun setDraft(ref: IssueRef, draft: Boolean): ForgeResult<Unit>

    suspend fun milestones(repo: RepoId): ForgeResult<List<Milestone>>

    suspend fun setMilestone(ref: IssueRef, milestone: Milestone?): ForgeResult<Unit>

    suspend fun setLocked(ref: IssueRef, locked: Boolean): ForgeResult<Unit>

    suspend fun isPinned(ref: IssueRef): ForgeResult<Boolean>

    suspend fun setPinned(ref: IssueRef, pinned: Boolean): ForgeResult<Unit>

    suspend fun setBase(ref: IssueRef, branch: String): ForgeResult<Unit>

    suspend fun isSubscribed(ref: IssueRef): ForgeResult<Boolean>

    suspend fun setSubscribed(ref: IssueRef, subscribed: Boolean): ForgeResult<Unit>

    suspend fun transfer(ref: IssueRef, to: RepoId): ForgeResult<IssueRef>

    suspend fun delete(ref: IssueRef): ForgeResult<Unit>

    suspend fun setDueDate(ref: IssueRef, date: LocalDate?): ForgeResult<Unit>

    suspend fun timeTracking(ref: IssueRef): ForgeResult<TimeTracking>

    suspend fun setTimerRunning(ref: IssueRef, running: Boolean): ForgeResult<Unit>

    suspend fun addTime(ref: IssueRef, seconds: Long): ForgeResult<Unit>

    suspend fun dependencies(ref: IssueRef): ForgeResult<List<LinkedIssue>>

    suspend fun addDependency(ref: IssueRef, on: IssueRef): ForgeResult<Unit>

    suspend fun removeDependency(ref: IssueRef, on: IssueRef): ForgeResult<Unit>

    val changed: Flow<IssueRef>

    suspend fun forget(forge: ForgeInstance)
}

@Singleton
class DefaultIssueRepository @Inject constructor(
    private val clients: ForgeClients,
    private val accounts: AccountRepository,
    private val dao: ConversationDao,
    private val clock: Clock,
    private val rightsCache: RepoRightsCache = RepoRightsCache(),
) : IssueRepository {
    private val cache = object : LinkedHashMap<IssueRef, CachedConversation>(CACHE_SIZE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<IssueRef, CachedConversation>) = size > CACHE_SIZE
    }

    override fun cached(ref: IssueRef): CachedConversation? = synchronized(cache) { cache[ref] }

    override suspend fun stored(ref: IssueRef): CachedConversation? {
        cached(ref)?.let { return it }
        val entity = dao.get(ref.repo.forge.host, ref.repo.owner, ref.repo.name, ref.number, ref.storedKind) ?: return null
        val stored = CachedConversation(entity.issue?.let(::decodeIssue), entity.firstPage?.let(::decodePage))
        if (stored.issue == null && stored.firstPage == null) return null
        return synchronized(cache) { cache[ref] ?: stored.also { cache[ref] = it } }
    }

    override suspend fun prefetch(ref: IssueRef, activityAt: Instant): Boolean {
        val saved = dao.get(ref.repo.forge.host, ref.repo.owner, ref.repo.name, ref.number, ref.storedKind)
        val complete = saved?.issue != null && saved.firstPage != null
        val gone = saved != null && saved.issue == null && saved.firstPage == null
        if (saved != null && (complete || gone) && saved.viewedAtMillis >= activityAt.toEpochMilli()) return false
        val (result, _) = coroutineScope {
            val issue = async { issue(ref) }
            val timeline = async { timeline(ref, page = 1) }
            issue.await() to timeline.await()
        }
        if (result is ForgeResult.Failure) {
            val error = result.error
            if (error is ForgeError.Http && error.status in setOf(403, 404, 410)) {
                synchronized(cache) { cache.remove(ref) }
                dao.upsert(ConversationEntity(ref.repo.forge.host, ref.repo.owner, ref.repo.name, ref.number, ref.storedKind, null, null, clock.millis()))
            }
        }
        return true
    }

    override suspend fun issue(ref: IssueRef): ForgeResult<IssueDetails> = clients.issues(ref.repo.forge).issue(accounts.tokenOn(ref.repo.forge), ref).also { result ->
        if (result is ForgeResult.Success) update(ref) { it.copy(issue = result.value) }
    }

    override suspend fun timeline(ref: IssueRef, page: Int): ForgeResult<TimelinePage> = clients.issues(ref.repo.forge).timeline(accounts.tokenOn(ref.repo.forge), ref, page).also { result ->
        if (result is ForgeResult.Success && page == 1) update(ref) { it.copy(firstPage = result.value) }
    }

    override suspend fun comment(ref: IssueRef, body: String): ForgeResult<TimelineItem.Comment> {
        val token = accounts.tokenOn(ref.repo.forge) ?: return ForgeResult.Failure(ForgeError.Unauthorized)
        return clients.issues(ref.repo.forge).comment(token, ref, body).also { result ->
            if (result is ForgeResult.Success && cached(ref) != null) {
                update(ref) { kept ->
                    kept.copy(
                        issue = kept.issue?.let { it.copy(comments = it.comments + 1) },
                        firstPage = kept.firstPage?.let { page -> if (page.nextPage == null) page.copy(items = page.items + result.value) else page },
                    )
                }
            }
        }
    }

    override suspend fun me(forge: ForgeInstance): String? = accounts.accountOn(forge)?.user?.login

    override suspend fun editComment(ref: IssueRef, commentId: Long, body: String): ForgeResult<Unit> =
        signedIn(ref.repo.forge) { editComment(it, ref, commentId, body) }.also { result ->
            if (result is ForgeResult.Success) {
                keptPage(ref) { items -> items.map { if (it is TimelineItem.Comment && it.id == commentId) it.copy(body = body) else it } }
            }
        }

    override suspend fun deleteComment(ref: IssueRef, commentId: Long): ForgeResult<Unit> =
        signedIn(ref.repo.forge) { deleteComment(it, ref, commentId) }.also { result ->
            if (result is ForgeResult.Success && cached(ref) != null) {
                update(ref) { kept ->
                    kept.copy(
                        issue = kept.issue?.let { it.copy(comments = (it.comments - 1).coerceAtLeast(0)) },
                        firstPage = kept.firstPage?.let { page -> page.copy(items = page.items.filterNot { it is TimelineItem.Comment && it.id == commentId }) },
                    )
                }
            }
        }

    override fun attachments(repo: RepoId): AttachmentRule = clients.issues(repo.forge).attachments

    override suspend fun attach(ref: IssueRef, name: String, mimeType: String, bytes: ByteArray): ForgeResult<String> =
        signedIn(ref.repo.forge) { attach(it, ref, name, mimeType, bytes) }

    override fun attachesToRepository(repo: RepoId): Boolean = clients.issues(repo.forge).attachesToRepository

    override suspend fun attachToRepository(repo: RepoId, name: String, mimeType: String, bytes: ByteArray): ForgeResult<String> =
        signedIn(repo.forge) { attachToRepository(it, repo, name, mimeType, bytes) }

    override suspend fun toggleReaction(ref: IssueRef, commentId: Long?, reaction: Reaction): ForgeResult<Map<Reaction, Int>> {
        val account = accounts.accountOn(ref.repo.forge) ?: return ForgeResult.Failure(ForgeError.Unauthorized)
        val token = accounts.token(account.id) ?: return ForgeResult.Failure(ForgeError.Unauthorized)
        return clients.issues(ref.repo.forge).toggleReaction(token, account.user.login, ref, commentId, reaction).also { result ->
            if (result !is ForgeResult.Success) return@also
            if (commentId != null) {
                keptPage(ref) { items -> items.map { if (it is TimelineItem.Comment && it.id == commentId) it.copy(reactions = result.value) else it } }
            } else if (cached(ref)?.issue != null) {
                update(ref) { kept -> kept.copy(issue = kept.issue?.copy(reactions = result.value)) }
            }
        }
    }

    private suspend fun keptPage(ref: IssueRef, change: (List<TimelineItem>) -> List<TimelineItem>) {
        if (cached(ref)?.firstPage == null) return
        update(ref) { kept -> kept.copy(firstPage = kept.firstPage?.let { it.copy(items = change(it.items)) }) }
    }

    override suspend fun edit(ref: IssueRef, title: String, body: String): ForgeResult<Unit> =
        signedIn(ref.repo.forge) { edit(it, ref, title, body) }.also { result ->
            if (result is ForgeResult.Success) {
                if (cached(ref)?.issue != null) update(ref) { kept -> kept.copy(issue = kept.issue?.copy(title = title, body = body.ifBlank { null })) }
                changes.tryEmit(ref)
            }
        }

    private val changes = MutableSharedFlow<IssueRef>(extraBufferCapacity = 8)

    override val changed: Flow<IssueRef> = changes.asSharedFlow()

    override suspend fun access(repo: RepoId): RepoAccess = rights(repo).access

    private suspend fun rights(repo: RepoId): RepoRights {
        val account = accounts.accountOn(repo.forge) ?: return RepoRights(RepoAccess.NONE)
        rightsCache[account.id, repo]?.let { return it }
        val token = accounts.token(account.id) ?: return RepoRights(RepoAccess.NONE)
        val answer = clients.issues(repo.forge).access(token, repo) as? ForgeResult.Success ?: return RepoRights(RepoAccess.NONE)
        rightsCache[account.id, repo] = answer.value
        return answer.value
    }

    override suspend fun canChangeState(ref: IssueRef, author: String?): Boolean {
        val account = accounts.accountOn(ref.repo.forge) ?: return false
        if (author != null && author.equals(account.user.login, ignoreCase = true)) return true
        return access(ref.repo) >= RepoAccess.TRIAGE
    }

    override suspend fun setOpen(ref: IssueRef, open: Boolean, reason: CloseReason?): ForgeResult<Unit> {
        val token = accounts.tokenOn(ref.repo.forge) ?: return ForgeResult.Failure(ForgeError.Unauthorized)
        return clients.issues(ref.repo.forge).setOpen(token, ref, open, reason).also { result ->
            if (result is ForgeResult.Success) {
                if (cached(ref)?.issue != null) {
                    update(ref) { kept ->
                        kept.copy(
                            issue = kept.issue?.copy(
                                state = if (open) IssueState.OPEN else IssueState.CLOSED,
                                closedAt = if (open) null else clock.instant(),
                            ),
                        )
                    }
                }
                changes.tryEmit(ref)
            }
        }
    }

    override suspend fun issueTemplates(repo: RepoId) = signedIn(repo.forge) { issueTemplates(it, repo) }

    override suspend fun issueTemplate(repo: RepoId, template: IssueTemplate) = signedIn(repo.forge) { issueTemplate(it, repo, template) }

    override suspend fun issueChooser(repo: RepoId) = signedIn(repo.forge) { issueChooser(it, repo) }

    override suspend fun create(repo: RepoId, title: String, body: String, labels: List<String>): ForgeResult<IssueDetails> {
        val token = accounts.tokenOn(repo.forge) ?: return ForgeResult.Failure(ForgeError.Unauthorized)
        return clients.issues(repo.forge).create(token, repo, title, body, labels).also { result ->
            if (result is ForgeResult.Success) {
                update(result.value.ref) { CachedConversation(result.value, TimelinePage(emptyList(), nextPage = null)) }
                changes.tryEmit(result.value.ref)
            }
        }
    }

    override suspend fun actions(repo: RepoId): Set<ConversationAction> = clients.issues(repo.forge).actions - rights(repo).switchedOff

    override fun issueOnly(repo: RepoId): Set<ConversationAction> = clients.issues(repo.forge).issueOnly

    override suspend fun setDueDate(ref: IssueRef, date: LocalDate?) = changing(ref) { setDueDate(it, ref, date) }

    override suspend fun timeTracking(ref: IssueRef) = signedIn(ref.repo.forge) { timeTracking(it, ref) }

    override suspend fun setTimerRunning(ref: IssueRef, running: Boolean) = changing(ref) { setTimerRunning(it, ref, running) }

    override suspend fun addTime(ref: IssueRef, seconds: Long) = changing(ref) { addTime(it, ref, seconds) }

    override suspend fun dependencies(ref: IssueRef) = signedIn(ref.repo.forge) { dependencies(it, ref) }

    override suspend fun addDependency(ref: IssueRef, on: IssueRef) = changing(ref) { addDependency(it, ref, on) }

    override suspend fun removeDependency(ref: IssueRef, on: IssueRef) = changing(ref) { removeDependency(it, ref, on) }

    private suspend fun <T> signedIn(forge: ForgeInstance, call: suspend IssueApi.(token: String) -> ForgeResult<T>): ForgeResult<T> {
        val token = accounts.tokenOn(forge) ?: return ForgeResult.Failure(ForgeError.Unauthorized)
        return clients.issues(forge).call(token)
    }

    private suspend fun <T> asMe(forge: ForgeInstance, call: suspend IssueApi.(token: String, login: String) -> ForgeResult<T>): ForgeResult<T> {
        val login = me(forge) ?: return ForgeResult.Failure(ForgeError.Unauthorized)
        return signedIn(forge) { token -> call(token, login) }
    }

    private suspend fun <T> changing(ref: IssueRef, call: suspend IssueApi.(token: String) -> ForgeResult<T>): ForgeResult<T> =
        signedIn(ref.repo.forge, call).also { if (it is ForgeResult.Success) changes.tryEmit(ref) }

    override suspend fun labels(repo: RepoId) = signedIn(repo.forge) { labels(it, repo) }

    override fun managesLabels(forge: ForgeInstance) = clients.issues(forge).managesLabels

    override fun managesMilestones(forge: ForgeInstance) = clients.issues(forge).managesMilestones

    override fun keepsSavedReplies(forge: ForgeInstance) = clients.issues(forge).keepsSavedReplies

    override fun editsComments(forge: ForgeInstance) = clients.issues(forge).editsComments

    override fun reacts(forge: ForgeInstance) = clients.issues(forge).reacts

    override fun repliesByEmail(ref: IssueRef) = clients.issues(ref.repo.forge).repliesByEmail(ref)

    override suspend fun savedReplies(forge: ForgeInstance) = signedIn(forge) { savedReplies(it) }

    override suspend fun issueTypes(repo: RepoId) = signedIn(repo.forge) { issueTypes(it, repo) }

    override suspend fun setIssueType(ref: IssueRef, name: String?) = changing(ref) { setIssueType(it, ref, name) }

    override fun tracksSubIssues(forge: ForgeInstance) = clients.issues(forge).tracksSubIssues

    override suspend fun subIssues(ref: IssueRef) = clients.issues(ref.repo.forge).subIssues(accounts.tokenOn(ref.repo.forge), ref)

    override suspend fun addSubIssue(ref: IssueRef, sub: IssueRef) = changing(ref) { addSubIssue(it, ref, sub) }

    override suspend fun removeSubIssue(ref: IssueRef, sub: IssueRef) = changing(ref) { removeSubIssue(it, ref, sub) }

    override suspend fun closingPulls(ref: IssueRef) = clients.issues(ref.repo.forge).closingPulls(accounts.tokenOn(ref.repo.forge), ref)

    override fun tracksProjects(forge: ForgeInstance) = clients.issues(forge).tracksProjects

    override suspend fun projects(ref: IssueRef) = signedIn(ref.repo.forge) { projects(it, ref) }

    override suspend fun setProjectStatus(ref: IssueRef, item: ProjectItem, status: ProjectStatus?) = changing(ref) { setProjectStatus(it, item, status) }

    override fun hidesComments(forge: ForgeInstance) = clients.issues(forge).hidesComments

    override suspend fun setCommentHidden(ref: IssueRef, comment: TimelineItem.Comment, reason: HideReason?) =
        changing(ref) { setCommentHidden(it, ref, comment, reason) }

    override suspend fun createLabel(repo: RepoId, name: String) = signedIn(repo.forge) { createLabel(it, repo, name, labelColor(name)) }

    override suspend fun setLabels(ref: IssueRef, names: List<String>) = changing(ref) { setLabels(it, ref, names) }

    override suspend fun assignable(repo: RepoId) = signedIn(repo.forge) { assignable(it, repo) }

    override suspend fun setAssignees(ref: IssueRef, logins: List<String>) = changing(ref) { setAssignees(it, ref, logins) }

    override suspend fun setReviewers(ref: IssueRef, logins: List<String>) = changing(ref) { setReviewers(it, ref, logins) }

    override suspend fun setDraft(ref: IssueRef, draft: Boolean) = changing(ref) { setDraft(it, ref, draft) }

    override suspend fun milestones(repo: RepoId) = signedIn(repo.forge) { milestones(it, repo) }

    override suspend fun setMilestone(ref: IssueRef, milestone: Milestone?) = changing(ref) { setMilestone(it, ref, milestone) }

    override suspend fun setLocked(ref: IssueRef, locked: Boolean) = changing(ref) { setLocked(it, ref, locked) }

    override suspend fun isPinned(ref: IssueRef) = signedIn(ref.repo.forge) { isPinned(it, ref) }

    override suspend fun setPinned(ref: IssueRef, pinned: Boolean) = changing(ref) { setPinned(it, ref, pinned) }

    override suspend fun setBase(ref: IssueRef, branch: String): ForgeResult<Unit> =
        signedIn(ref.repo.forge) { setBase(it, ref, branch) }.also { result ->
            if (result is ForgeResult.Success) {
                if (cached(ref)?.issue != null) update(ref) { kept -> kept.copy(issue = kept.issue?.let { it.copy(pullRequest = it.pullRequest?.copy(baseRef = branch)) }) }
                changes.tryEmit(ref)
            }
        }

    override suspend fun isSubscribed(ref: IssueRef) = asMe(ref.repo.forge) { token, login -> isSubscribed(token, login, ref) }

    override suspend fun setSubscribed(ref: IssueRef, subscribed: Boolean) = asMe(ref.repo.forge) { token, login -> setSubscribed(token, login, ref, subscribed) }

    override suspend fun transfer(ref: IssueRef, to: RepoId): ForgeResult<IssueRef> {
        val result = signedIn(ref.repo.forge) { transfer(it, ref, to) }
        if (result is ForgeResult.Success) {
            drop(ref)
            changes.tryEmit(ref)
        }
        return result
    }

    override suspend fun delete(ref: IssueRef): ForgeResult<Unit> {
        val result = signedIn(ref.repo.forge) { delete(it, ref) }
        if (result is ForgeResult.Success) {
            drop(ref)
            changes.tryEmit(ref)
        }
        return result
    }

    private suspend fun drop(ref: IssueRef) {
        synchronized(cache) { cache.remove(ref) }
        dao.delete(ref.repo.forge.host, ref.repo.owner, ref.repo.name, ref.number, ref.storedKind)
    }

    override suspend fun forget(forge: ForgeInstance) {
        rightsCache.forget(forge)
        synchronized(cache) { cache.keys.removeAll { it.repo.forge == forge } }
        dao.clear(forge.host)
    }

    private suspend fun update(ref: IssueRef, change: (CachedConversation) -> CachedConversation) {
        val updated = synchronized(cache) { change(cache[ref] ?: CachedConversation(null, null)).also { cache[ref] = it } }
        dao.upsert(
            ConversationEntity(
                ref.repo.forge.host, ref.repo.owner, ref.repo.name, ref.number,
                ref.storedKind,
                updated.issue?.encode(), updated.firstPage?.encode(), clock.millis(),
            ),
        )
        dao.prune(STORED_CONVERSATIONS)
    }

    companion object {
        const val CACHE_SIZE = 50

        const val STORED_CONVERSATIONS = 300
    }
}

private val IssueRef.storedKind: Boolean get() = repo.forge.type.numbersMergeRequestsApart && isPullRequest == true

val LABEL_COLORS = listOf("#d73a4a", "#0075ca", "#a2eeef", "#7057ff", "#008672", "#e4e669", "#d876e3", "#0e8a16", "#fbca04", "#b60205", "#5319e7", "#c5def5")

fun labelColor(name: String): String = LABEL_COLORS[Math.floorMod(name.trim().lowercase().hashCode(), LABEL_COLORS.size)]
