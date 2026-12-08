package fr.arthurbrugiere.forgeline.issue

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import fr.arthurbrugiere.forgeline.core.data.issue.IssueRepository
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.AttachmentRule
import fr.arthurbrugiere.forgeline.core.model.CloseReason
import fr.arthurbrugiere.forgeline.core.model.ConversationAction
import fr.arthurbrugiere.forgeline.core.model.ForgeUser
import fr.arthurbrugiere.forgeline.core.model.HideReason
import fr.arthurbrugiere.forgeline.core.model.IssueDetails
import fr.arthurbrugiere.forgeline.core.model.IssueRef
import fr.arthurbrugiere.forgeline.core.model.IssueState
import fr.arthurbrugiere.forgeline.core.model.IssueType
import fr.arthurbrugiere.forgeline.core.model.Label
import fr.arthurbrugiere.forgeline.core.model.LinkedIssue
import fr.arthurbrugiere.forgeline.core.model.Milestone
import fr.arthurbrugiere.forgeline.core.model.ProjectItem
import fr.arthurbrugiere.forgeline.core.model.ProjectStatus
import fr.arthurbrugiere.forgeline.core.model.Reaction
import fr.arthurbrugiere.forgeline.core.model.RepoAccess
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.SavedReply
import fr.arthurbrugiere.forgeline.core.model.SubIssues
import fr.arthurbrugiere.forgeline.core.model.TimeTracking
import fr.arthurbrugiere.forgeline.core.model.TimelineItem
import fr.arthurbrugiere.forgeline.repo.Loadable
import fr.arthurbrugiere.forgeline.ui.PickedPicture
import fr.arthurbrugiere.forgeline.ui.unsendable
import fr.arthurbrugiere.forgeline.ui.withPicture
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.LocalDate

sealed interface ScrollTarget {
    data object End : ScrollTarget

    data class Item(val index: Int) : ScrollTarget
}

data class IssueUiState(
    val ref: IssueRef,
    val issue: IssueDetails? = null,
    val items: List<TimelineItem> = emptyList(),
    val nextPage: Int? = null,
    val lastPage: Int? = null,
    val scrollTo: ScrollTarget? = null,
    val isRefreshing: Boolean = false,
    val isLoadingMore: Boolean = false,
    val error: ForgeError? = null,
    val draft: String = "",
    val draftPlaced: Int = 0,
    val isCommenting: Boolean = false,
    val commentError: ForgeError? = null,
    val commentPostedOutOfSight: Boolean = false,
    val canChangeState: Boolean = false,
    val access: RepoAccess = RepoAccess.NONE,
    val isChangingState: Boolean = false,
    val isMarkingReady: Boolean = false,
    val stateError: ForgeError? = null,
    val supported: Set<ConversationAction> = emptySet(),
    val manage: ManageUiState = ManageUiState(),
    val me: String? = null,
    val editing: Long? = null,
    val deleteError: ForgeError? = null,
    val editsComments: Boolean = true,
    val reacts: Boolean = true,
    val repliesByEmail: Boolean = false,
    val reactionError: ForgeError? = null,
    val attachments: AttachmentRule = AttachmentRule.NOBODY,
    val isAttaching: Boolean = false,
    val attachError: ForgeError? = null,
    val movedTo: IssueRef? = null,
    val deleted: Boolean = false,
    val subscribed: Boolean? = null,
    val isSubscribing: Boolean = false,
    val subscriptionError: ForgeError? = null,
    val closingPulls: List<LinkedIssue> = emptyList(),
    val subIssues: SubIssues? = null,
    val subIssueError: ForgeError? = null,
    val projects: List<ProjectItem>? = null,
    val projectError: ForgeError? = null,
    val offersSavedReplies: Boolean = false,
    val savedReplies: Loadable<List<SavedReply>> = Loadable.Idle,
) {
    val isEditingInPlace: Boolean get() = editing != null && items.any { it is TimelineItem.Comment && it.id == editing }

    fun canEdit(comment: TimelineItem.Comment): Boolean = editsComments && wrote(comment.author)

    fun canDelete(comment: TimelineItem.Comment): Boolean = editsComments && (wrote(comment.author) || (me != null && access >= RepoAccess.WRITE))

    val canEditIssue: Boolean get() = issue != null && (wrote(issue.author) || (me != null && access >= RepoAccess.WRITE))

    val canAttach: Boolean
        get() = when (attachments) {
            AttachmentRule.NOBODY -> false
            AttachmentRule.ANYONE -> me != null
            AttachmentRule.AUTHOR_OR_WRITER -> issue != null && (wrote(issue.author) || (me != null && access >= RepoAccess.WRITE))
            AttachmentRule.WRITER -> me != null && access >= RepoAccess.WRITE
        }

    private fun wrote(author: ForgeUser?): Boolean = me != null && author != null && author.login.equals(me, ignoreCase = true)

    val actions: Set<ConversationAction>
        get() {
            val issue = issue ?: return emptySet()
            val isIssue = issue.pullRequest == null
            return supported.filterTo(mutableSetOf()) { action ->
                when (action) {
                    ConversationAction.LABELS, ConversationAction.ASSIGNEES, ConversationAction.MILESTONE -> access >= RepoAccess.TRIAGE
                    ConversationAction.CLOSE_REASON -> isIssue && issue.state == IssueState.OPEN && canChangeState
                    ConversationAction.LOCK -> access >= RepoAccess.WRITE
                    ConversationAction.PIN, ConversationAction.TRANSFER -> isIssue && access >= RepoAccess.WRITE
                    ConversationAction.DELETE -> isIssue && access == RepoAccess.ADMIN
                    ConversationAction.DUE_DATE, ConversationAction.DEPENDENCIES -> access >= RepoAccess.TRIAGE
                    ConversationAction.TYPE -> isIssue && access >= RepoAccess.TRIAGE
                    ConversationAction.REVIEWERS -> !isIssue && access >= RepoAccess.TRIAGE
                    ConversationAction.DRAFT -> !isIssue && issue.state == IssueState.OPEN && canEditIssue
                    ConversationAction.TIME_TRACKING -> true
                }
            }
        }
}

data class ManageUiState(
    val labels: Loadable<List<Label>> = Loadable.Idle,
    val assignable: Loadable<List<ForgeUser>> = Loadable.Idle,
    val milestones: Loadable<List<Milestone>> = Loadable.Idle,
    val types: Loadable<List<IssueType>> = Loadable.Idle,
    val tracking: Loadable<TimeTracking> = Loadable.Idle,
    val dependencies: Loadable<List<LinkedIssue>> = Loadable.Idle,
    val pinned: Boolean? = null,
    val isWorking: Boolean = false,
    val error: ForgeError? = null,
    val done: Boolean = false,
    val saved: Int = 0,
    val labelMade: Pair<String, Int>? = null,
)

@HiltViewModel(assistedFactory = IssueViewModel.Factory::class)
class IssueViewModel @AssistedInject constructor(
    @Assisted private val ref: IssueRef,
    private val repository: IssueRepository,
    private val savedState: SavedStateHandle,
    private val drafts: IssueDrafts,
    suggestions: ReferenceSuggestions = ReferenceSuggestions(),
    mentionPeople: MentionPeople = MentionPeople(),
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(ref: IssueRef): IssueViewModel
    }

    val references = ReferenceTyping(viewModelScope, suggestions, ref.repo)

    val mentions = MentionTyping(viewModelScope, mentionPeople, ref.repo)

    private val _state = MutableStateFlow(
        repository.cached(ref).let { cached ->
            val draft = savedState.get<String>(DRAFT_KEY)?.takeIf { it.isNotEmpty() } ?: drafts.comment(ref)
            IssueUiState(
                ref, cached?.issue, cached?.firstPage?.items.orEmpty(), cached?.firstPage?.nextPage, cached?.firstPage?.lastPage, draft = draft,
                editsComments = repository.editsComments(ref.repo.forge), reacts = repository.reacts(ref.repo.forge),
                repliesByEmail = repository.repliesByEmail(ref),
            )
        },
    )
    val state: StateFlow<IssueUiState> = _state.asStateFlow()

    private var refreshing: Job? = null
    private val paging = Mutex()
    private var openedAtUnread = false

    private var setAside = ""

    init {
        if (_state.value.issue == null) {
            viewModelScope.launch {
                val stored = repository.stored(ref) ?: return@launch
                _state.update { state ->
                    if (state.issue != null || state.items.isNotEmpty()) {
                        state
                    } else {
                        state.copy(issue = stored.issue, items = stored.firstPage?.items.orEmpty(), nextPage = stored.firstPage?.nextPage, lastPage = stored.firstPage?.lastPage)
                    }
                }
                checkPermissions()
            }
        }
        checkPermissions()
        refresh()
        if (_state.value.draft.isEmpty()) {
            viewModelScope.launch {
                val kept = drafts.storedComment(ref)
                if (kept.isEmpty()) return@launch
                _state.update { if (it.draft.isEmpty() && it.editing == null) it.copy(draft = kept, draftPlaced = it.draftPlaced + 1) else it }
            }
        }
        viewModelScope.launch {
            repository.changed.collect { changed ->
                if (changed == ref) repository.cached(ref)?.issue?.let { issue -> _state.update { it.copy(issue = issue) } }
            }
        }
    }

    fun checkPermissions() {
        val issue = _state.value.issue ?: return
        viewModelScope.launch {
            val access = repository.access(ref.repo)
            val allowed = repository.canChangeState(ref, issue.author?.login)
            val supported = repository.actions(ref.repo) - if (issue.pullRequest != null) repository.issueOnly(ref.repo) else emptySet()
            val me = repository.me(ref.repo.forge)
            _state.update {
                it.copy(
                    canChangeState = allowed, access = access, supported = supported, me = me, attachments = repository.attachments(ref.repo),
                    offersSavedReplies = me != null && repository.keepsSavedReplies(ref.repo.forge),
                )
            }
            val subscribed = if (me != null) (repository.isSubscribed(ref) as? ForgeResult.Success)?.value else null
            _state.update { it.copy(subscribed = subscribed) }
        }
    }

    fun toggleSubscribed() {
        val subscribed = _state.value.subscribed ?: return
        if (_state.value.isSubscribing) return
        _state.update { it.copy(isSubscribing = true, subscriptionError = null) }
        viewModelScope.launch {
            when (val result = repository.setSubscribed(ref, !subscribed)) {
                is ForgeResult.Failure -> _state.update { it.copy(isSubscribing = false, subscriptionError = result.error) }
                is ForgeResult.Success -> _state.update { it.copy(isSubscribing = false, subscribed = !subscribed) }
            }
        }
    }

    fun toggleOpen() {
        val issue = _state.value.issue ?: return
        if (_state.value.isChangingState || issue.state == IssueState.MERGED) return
        if (_state.value.isCommenting) return
        val open = issue.state != IssueState.OPEN
        val comment = commentGoingAlong()
        _state.update { it.copy(isChangingState = true, stateError = null, isCommenting = comment != null || it.isCommenting) }
        viewModelScope.launch {
            if (comment != null && postComment(comment) is ForgeResult.Failure) {
                _state.update { it.copy(isChangingState = false) }
                return@launch
            }
            when (val result = repository.setOpen(ref, open)) {
                is ForgeResult.Failure -> _state.update { it.copy(isChangingState = false, stateError = result.error) }
                is ForgeResult.Success -> {
                    _state.update { state ->
                        state.copy(isChangingState = false, issue = state.issue?.copy(state = if (open) IssueState.OPEN else IssueState.CLOSED))
                    }
                    refresh()
                }
            }
        }
    }

    fun markReady() {
        if (_state.value.isMarkingReady || _state.value.issue?.pullRequest?.isDraft != true) return
        _state.update { it.copy(isMarkingReady = true, stateError = null) }
        viewModelScope.launch {
            when (val result = repository.setDraft(ref, draft = false)) {
                is ForgeResult.Failure -> _state.update { it.copy(isMarkingReady = false, stateError = result.error) }
                is ForgeResult.Success -> {
                    _state.update { state ->
                        state.copy(isMarkingReady = false, issue = state.issue?.let { it.copy(pullRequest = it.pullRequest?.copy(isDraft = false)) })
                    }
                    refresh()
                }
            }
        }
    }

    fun refresh() {
        _state.update { it.copy(isRefreshing = true, error = null) }
        refreshing = viewModelScope.launch {
            val issue = async { repository.issue(ref) }
            val firstPage = async { repository.timeline(ref, page = 1) }
            val issueResult = issue.await()
            val pageResult = firstPage.await()
            _state.update { state ->
                state.copy(
                    issue = (issueResult as? ForgeResult.Success)?.value ?: state.issue,
                    items = (pageResult as? ForgeResult.Success)?.value?.items ?: state.items,
                    nextPage = if (pageResult is ForgeResult.Success) pageResult.value.nextPage else state.nextPage,
                    lastPage = if (pageResult is ForgeResult.Success) pageResult.value.lastPage else state.lastPage,
                    isRefreshing = false,
                    error = (issueResult as? ForgeResult.Failure)?.error ?: (pageResult as? ForgeResult.Failure)?.error,
                )
            }
            checkPermissions()
            loadProjects()
            if (ref.isPullRequest != true && _state.value.issue?.pullRequest == null) {
                (repository.closingPulls(ref) as? ForgeResult.Success)?.let { read -> _state.update { it.copy(closingPulls = read.value) } }
                loadSubIssues()
            }
        }
    }

    private suspend fun loadProjects() {
        if (!repository.tracksProjects(ref.repo.forge)) return
        (repository.projects(ref) as? ForgeResult.Success)?.let { read -> _state.update { it.copy(projects = read.value) } }
    }

    fun setProjectStatus(item: ProjectItem, status: ProjectStatus?) {
        viewModelScope.launch {
            when (val result = repository.setProjectStatus(ref, item, status)) {
                is ForgeResult.Failure -> _state.update { it.copy(projectError = result.error) }
                is ForgeResult.Success -> loadProjects()
            }
        }
    }

    fun projectErrorShown() = _state.update { it.copy(projectError = null) }

    private suspend fun loadSubIssues() {
        if (!repository.tracksSubIssues(ref.repo.forge)) return
        (repository.subIssues(ref) as? ForgeResult.Success)?.let { read -> _state.update { it.copy(subIssues = read.value) } }
    }

    fun addSubIssue(typed: String) {
        val number = typed.trim().removePrefix("#").toIntOrNull()?.takeIf { it > 0 && it != ref.number } ?: return
        subIssueWork { repository.addSubIssue(ref, IssueRef(ref.repo, number, isPullRequest = false)) }
    }

    fun removeSubIssue(sub: IssueRef) = subIssueWork { repository.removeSubIssue(ref, sub) }

    fun subIssueErrorShown() = _state.update { it.copy(subIssueError = null) }

    private fun subIssueWork(change: suspend () -> ForgeResult<Unit>) {
        viewModelScope.launch {
            when (val result = change()) {
                is ForgeResult.Failure -> _state.update { it.copy(subIssueError = result.error) }
                is ForgeResult.Success -> loadSubIssues()
            }
        }
    }

    fun loadMore() {
        if (_state.value.nextPage == null || _state.value.isLoadingMore) return
        viewModelScope.launch {
            paging.withLock {
                val page = _state.value.nextPage ?: return@withLock
                _state.update { it.copy(isLoadingMore = true) }
                when (val result = repository.timeline(ref, page)) {
                    is ForgeResult.Success -> _state.update {
                        it.copy(items = it.items + result.value.items, nextPage = result.value.nextPage, isLoadingMore = false)
                    }
                    is ForgeResult.Failure -> _state.update { it.copy(isLoadingMore = false, error = result.error) }
                }
            }
        }
    }

    fun toEnd() {
        viewModelScope.launch {
            refreshing?.join()
            if (loadRest()) _state.update { it.copy(scrollTo = ScrollTarget.End) }
        }
    }

    fun openAtUnread(lastRead: Instant?) {
        if (openedAtUnread) return
        openedAtUnread = true
        viewModelScope.launch {
            refreshing?.join()
            if (!loadRest()) return@launch
            val items = _state.value.items
            if (items.isEmpty()) return@launch
            val firstNew = if (lastRead == null) -1 else items.indexOfFirst { it.createdAt?.isAfter(lastRead) == true }
            _state.update { it.copy(scrollTo = ScrollTarget.Item(if (firstNew >= 0) firstNew else items.lastIndex)) }
        }
    }

    fun scrolled() = _state.update { it.copy(scrollTo = null) }

    private suspend fun loadRest(): Boolean = paging.withLock {
        while (true) {
            val next = _state.value.nextPage ?: break
            _state.update { it.copy(isLoadingMore = true) }
            val last = _state.value.lastPage?.takeIf { it > next } ?: next
            val results = coroutineScope { (next..last).map { page -> async { repository.timeline(ref, page) } }.awaitAll() }
            val loaded = results.takeWhile { it is ForgeResult.Success }.map { (it as ForgeResult.Success).value }
            val failure = results.firstOrNull { it is ForgeResult.Failure } as? ForgeResult.Failure
            _state.update { state ->
                state.copy(
                    items = state.items + loaded.flatMap { it.items },
                    nextPage = if (failure == null) loaded.last().nextPage?.takeIf { it > last } else next + loaded.size,
                    isLoadingMore = false,
                    error = failure?.error,
                )
            }
            if (failure != null) return@withLock false
        }
        true
    }

    fun errorShown() = _state.update { it.copy(error = null) }

    fun draftChanged(text: String) {
        if (_state.value.editing == null) {
            savedState[DRAFT_KEY] = text
            drafts.keepComment(ref, text)
        }
        _state.update { it.copy(draft = text, commentError = null) }
    }

    fun loadSavedReplies() {
        val now = _state.value.savedReplies
        if (now is Loadable.Loaded || now == Loadable.Loading) return
        _state.update { it.copy(savedReplies = Loadable.Loading) }
        viewModelScope.launch {
            val read = repository.savedReplies(ref.repo.forge)
            _state.update { it.copy(savedReplies = if (read is ForgeResult.Success) Loadable.Loaded(read.value) else Loadable.Failed((read as ForgeResult.Failure).error)) }
        }
    }

    fun useSavedReply(reply: SavedReply) {
        val written = _state.value.draft.trimEnd()
        draftChanged(if (written.isEmpty()) reply.body else "$written\n\n${reply.body}")
        _state.update { it.copy(draftPlaced = it.draftPlaced + 1) }
    }

    fun quote(text: String) {
        if (text.isBlank()) return
        val quoted = text.trim().lines().joinToString("\n") { "> $it".trimEnd() }
        val written = _state.value.draft.trimEnd()
        draftChanged(if (written.isEmpty()) "$quoted\n\n" else "$written\n\n$quoted\n\n")
        _state.update { it.copy(scrollTo = ScrollTarget.End, draftPlaced = it.draftPlaced + 1) }
    }

    fun startEditing(id: Long) {
        val state = _state.value
        if (state.isCommenting) return
        val comment = state.items.firstOrNull { it is TimelineItem.Comment && it.id == id } as? TimelineItem.Comment ?: return
        if (state.editing == null) setAside = state.draft
        val at = ScrollTarget.Item(state.items.indexOf(comment))
        _state.update { it.copy(editing = id, draft = comment.body, commentError = null, scrollTo = at, draftPlaced = it.draftPlaced + 1) }
    }

    fun cancelEditing() {
        if (_state.value.editing == null || _state.value.isCommenting) return
        _state.update { it.copy(editing = null, draft = setAside, commentError = null, draftPlaced = it.draftPlaced + 1) }
        setAside = ""
    }

    fun setCommentHidden(id: Long, reason: HideReason?) {
        val comment = _state.value.items.firstOrNull { it is TimelineItem.Comment && it.id == id } as? TimelineItem.Comment ?: return
        if (!comment.canHide) return
        viewModelScope.launch {
            when (val result = repository.setCommentHidden(ref, comment, reason)) {
                is ForgeResult.Failure -> _state.update { it.copy(deleteError = result.error) }
                is ForgeResult.Success -> _state.update { state ->
                    state.copy(items = state.items.map { if (it is TimelineItem.Comment && it.id == id) it.copy(hidden = reason) else it })
                }
            }
        }
    }

    fun deleteComment(id: Long) {
        viewModelScope.launch {
            when (val result = repository.deleteComment(ref, id)) {
                is ForgeResult.Failure -> _state.update { it.copy(deleteError = result.error) }
                is ForgeResult.Success -> {
                    if (_state.value.editing == id) cancelEditing()
                    _state.update { state ->
                        state.copy(
                            items = state.items.filterNot { it is TimelineItem.Comment && it.id == id },
                            issue = state.issue?.let { it.copy(comments = (it.comments - 1).coerceAtLeast(0)) },
                        )
                    }
                }
            }
        }
    }

    fun deleteErrorShown() = _state.update { it.copy(deleteError = null) }

    private val reacting = mutableSetOf<Long?>()

    fun react(commentId: Long?, reaction: Reaction) {
        if (!reacting.add(commentId)) return
        viewModelScope.launch {
            when (val result = repository.toggleReaction(ref, commentId, reaction)) {
                is ForgeResult.Failure -> _state.update { it.copy(reactionError = result.error) }
                is ForgeResult.Success -> _state.update { state ->
                    if (commentId == null) {
                        state.copy(issue = state.issue?.copy(reactions = result.value))
                    } else {
                        state.copy(items = state.items.map { if (it is TimelineItem.Comment && it.id == commentId) it.copy(reactions = result.value) else it })
                    }
                }
            }
            reacting -= commentId
        }
    }

    fun reactionErrorShown() = _state.update { it.copy(reactionError = null) }

    fun attach(picture: PickedPicture?) {
        if (_state.value.isAttaching) return
        val bytes = picture?.bytes
        if (picture == null || bytes == null) {
            _state.update { it.copy(attachError = picture.unsendable()) }
            return
        }
        _state.update { it.copy(isAttaching = true, attachError = null) }
        viewModelScope.launch {
            when (val result = repository.attach(ref, picture.name, picture.mimeType, bytes)) {
                is ForgeResult.Failure -> _state.update { it.copy(isAttaching = false, attachError = result.error) }
                is ForgeResult.Success -> {
                    draftChanged(withPicture(_state.value.draft, result.value))
                    _state.update { it.copy(isAttaching = false, draftPlaced = it.draftPlaced + 1) }
                }
            }
        }
    }

    fun attachErrorShown() = _state.update { it.copy(attachError = null) }

    private fun sendEdit(id: Long, body: String) {
        _state.update { it.copy(isCommenting = true, commentError = null) }
        viewModelScope.launch {
            when (val result = repository.editComment(ref, id, body)) {
                is ForgeResult.Failure -> _state.update { it.copy(isCommenting = false, commentError = result.error) }
                is ForgeResult.Success -> {
                    _state.update { state ->
                        state.copy(
                            isCommenting = false,
                            editing = null,
                            draft = setAside,
                            draftPlaced = state.draftPlaced + 1,
                            items = state.items.map { if (it is TimelineItem.Comment && it.id == id) it.copy(body = body) else it },
                        )
                    }
                    setAside = ""
                }
            }
        }
    }

    fun sendComment() {
        val body = _state.value.draft.trim()
        if (body.isEmpty() || _state.value.isCommenting) return
        _state.value.editing?.let { return sendEdit(it, body) }
        _state.update { it.copy(isCommenting = true, commentError = null) }
        viewModelScope.launch { postComment(body) }
    }

    private fun commentGoingAlong(): String? = _state.value.takeIf { it.editing == null }?.draft?.trim()?.takeIf { it.isNotEmpty() }

    private suspend fun postComment(body: String): ForgeResult<Unit> {
        _state.update { it.copy(isCommenting = true, commentError = null) }
        return when (val result = repository.comment(ref, body)) {
            is ForgeResult.Failure -> {
                _state.update { it.copy(isCommenting = false, commentError = result.error) }
                result
            }
            is ForgeResult.Success -> {
                savedState[DRAFT_KEY] = ""
                drafts.keepComment(ref, "")
                _state.update { state ->
                    val atEnd = state.nextPage == null
                    state.copy(
                        draft = "",
                        draftPlaced = state.draftPlaced + 1,
                        isCommenting = false,
                        items = if (atEnd) state.items + result.value else state.items,
                        issue = state.issue?.let { it.copy(comments = it.comments + 1) },
                        commentPostedOutOfSight = !atEnd,
                    )
                }
                ForgeResult.Success(Unit)
            }
        }
    }

    fun close(reason: CloseReason) {
        if (_state.value.isCommenting) return
        val comment = commentGoingAlong()
        manage({
            val posted = comment?.let { postComment(it) }
            if (posted is ForgeResult.Failure) posted else repository.setOpen(ref, open = false, reason)
        })
    }

    fun manageOpened() {
        _state.update { it.copy(manage = it.manage.copy(error = null, done = false)) }
        if (ConversationAction.PIN !in _state.value.actions || _state.value.manage.pinned != null) return
        viewModelScope.launch {
            val pinned = (repository.isPinned(ref) as? ForgeResult.Success)?.value
            _state.update { it.copy(manage = it.manage.copy(pinned = pinned)) }
        }
    }

    fun manageDoneShown() = _state.update { it.copy(manage = it.manage.copy(done = false)) }

    fun loadLabels() = load({ it.labels }, { repository.labels(ref.repo) }) { manage, value -> manage.copy(labels = value) }

    fun loadAssignable() = load({ it.assignable }, { repository.assignable(ref.repo) }) { manage, value -> manage.copy(assignable = value) }

    fun loadTypes() = load({ it.types }, { repository.issueTypes(ref.repo) }) { manage, value -> manage.copy(types = value) }

    fun setIssueType(name: String?) = manage({ repository.setIssueType(ref, name) }, stay = true)

    fun loadMilestones() = load({ it.milestones }, { repository.milestones(ref.repo) }) { manage, value -> manage.copy(milestones = value) }

    private fun <T> load(current: (ManageUiState) -> Loadable<T>, ask: suspend () -> ForgeResult<T>, put: (ManageUiState, Loadable<T>) -> ManageUiState) {
        val now = current(_state.value.manage)
        if (now is Loadable.Loaded || now == Loadable.Loading) return
        _state.update { it.copy(manage = put(it.manage, Loadable.Loading)) }
        viewModelScope.launch {
            val loaded = when (val result = ask()) {
                is ForgeResult.Success -> Loadable.Loaded(result.value)
                is ForgeResult.Failure -> Loadable.Failed(result.error)
            }
            _state.update { it.copy(manage = put(it.manage, loaded)) }
        }
    }

    fun loadTracking() = load({ it.tracking }, { repository.timeTracking(ref) }) { manage, value -> manage.copy(tracking = value) }

    fun loadDependencies() = load({ it.dependencies }, { repository.dependencies(ref) }) { manage, value -> manage.copy(dependencies = value) }

    fun setDueDate(date: LocalDate?) = manage({ repository.setDueDate(ref, date) }, stay = true)

    fun toggleTimer() {
        val tracking = (_state.value.manage.tracking as? Loadable.Loaded)?.value ?: return
        manage({ repository.setTimerRunning(ref, tracking.runningSince == null) }) { it.copy(manage = it.manage.copy(tracking = Loadable.Idle)) }
    }

    fun addTime(seconds: Long) {
        if (seconds <= 0) return
        manage({ repository.addTime(ref, seconds) }) { it.copy(manage = it.manage.copy(tracking = Loadable.Idle)) }
    }

    fun addDependency(written: String) {
        val on = dependencyTarget(ref, written) ?: return
        manage({ repository.addDependency(ref, on) }) { it.copy(manage = it.manage.copy(dependencies = Loadable.Idle)) }
    }

    fun removeDependency(on: IssueRef) =
        manage({ repository.removeDependency(ref, on) }) { it.copy(manage = it.manage.copy(dependencies = Loadable.Idle)) }

    fun setLabels(names: List<String>) = manage({ repository.setLabels(ref, names) }, stay = true)

    fun createLabel(name: String) {
        val wanted = name.trim()
        val manage = _state.value.manage
        if (wanted.isEmpty() || manage.isWorking) return
        val listed = (manage.labels as? Loadable.Loaded)?.value.orEmpty()
        listed.firstOrNull { it.name.equals(wanted, ignoreCase = true) }?.let { there ->
            _state.update { it.copy(manage = it.manage.copy(labelMade = there.name to ++labelSerial)) }
            return
        }
        _state.update { it.copy(manage = it.manage.copy(isWorking = true, error = null)) }
        viewModelScope.launch {
            when (val result = repository.createLabel(ref.repo, wanted)) {
                is ForgeResult.Failure -> _state.update { it.copy(manage = it.manage.copy(isWorking = false, error = result.error)) }
                is ForgeResult.Success -> _state.update { state ->
                    val labels = (state.manage.labels as? Loadable.Loaded)?.value.orEmpty() + result.value
                    state.copy(manage = state.manage.copy(isWorking = false, labels = Loadable.Loaded(labels), labelMade = result.value.name to ++labelSerial))
                }
            }
        }
    }

    private var labelSerial = 0

    fun setAssignees(logins: List<String>) = manage({ repository.setAssignees(ref, logins) }, stay = true)

    fun setReviewers(logins: List<String>) = manage({ repository.setReviewers(ref, logins) }, stay = true)

    fun setDraft(draft: Boolean) = manage({ repository.setDraft(ref, draft) })

    fun setMilestone(milestone: Milestone?) = manage({ repository.setMilestone(ref, milestone) }, stay = true)

    fun toggleLocked() {
        val locked = _state.value.issue?.isLocked ?: return
        manage({ repository.setLocked(ref, !locked) })
    }

    fun togglePinned() {
        val pinned = _state.value.manage.pinned ?: return
        manage({ repository.setPinned(ref, !pinned) }) { it.copy(manage = it.manage.copy(pinned = !pinned)) }
    }

    fun transfer(destination: String) {
        val to = transferTarget(ref.repo, destination) ?: return
        manage({ repository.transfer(ref, to) }, reload = false) { state, moved -> state.copy(movedTo = moved) }
    }

    fun delete() = manage({ repository.delete(ref) }, reload = false) { it.copy(deleted = true) }

    fun duplicate() {
        val issue = _state.value.issue ?: return
        drafts.keep(ref.repo, IssueDraft(issue.title, issue.body.orEmpty()))
    }

    private fun manage(change: suspend () -> ForgeResult<Unit>, reload: Boolean = true, stay: Boolean = false, then: (IssueUiState) -> IssueUiState = { it }) =
        manage(change, reload, stay) { state, _ -> then(state) }

    private fun <T> manage(change: suspend () -> ForgeResult<T>, reload: Boolean, stay: Boolean = false, then: (IssueUiState, T) -> IssueUiState) {
        if (_state.value.manage.isWorking) return
        _state.update { it.copy(manage = it.manage.copy(isWorking = true, error = null)) }
        viewModelScope.launch {
            when (val result = change()) {
                is ForgeResult.Failure -> _state.update { it.copy(manage = it.manage.copy(isWorking = false, error = result.error)) }
                is ForgeResult.Success -> {
                    _state.update {
                        val manage = if (stay) it.manage.copy(isWorking = false, saved = it.manage.saved + 1) else it.manage.copy(isWorking = false, done = true)
                        then(it.copy(manage = manage), result.value)
                    }
                    if (reload) refresh()
                }
            }
        }
    }

    fun commentNoticeShown() = _state.update { it.copy(commentPostedOutOfSight = false) }

    private companion object {
        const val DRAFT_KEY = "draft"
    }
}

fun dependencyTarget(from: IssueRef, written: String): IssueRef? {
    val text = written.trim()
    val number = text.substringAfterLast('#').toIntOrNull()?.takeIf { it > 0 } ?: return null
    val repo = when {
        '#' !in text || text.startsWith('#') -> from.repo
        else -> text.substringBeforeLast('#').split('/').takeIf { it.size == 2 && it.none(String::isBlank) }?.let { RepoId(it[0], it[1], from.repo.forge) } ?: return null
    }
    return IssueRef(repo, number).takeUnless { it.number == from.number && it.repo.fullName.equals(from.repo.fullName, ignoreCase = true) }
}

fun transferTarget(from: RepoId, written: String): RepoId? {
    val parts = written.trim().removeSuffix("/").split('/')
    val target = when {
        parts.any { it.isBlank() || it.any(Char::isWhitespace) } -> return null
        parts.size == 1 -> RepoId(from.owner, parts[0], from.forge)
        parts.size == 2 -> RepoId(parts[0], parts[1], from.forge)
        else -> return null
    }
    return target.takeUnless { it.owner.equals(from.owner, ignoreCase = true) && it.name.equals(from.name, ignoreCase = true) }
}
