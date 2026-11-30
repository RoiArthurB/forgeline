package fr.arthurbrugiere.forgeline.pull

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import fr.arthurbrugiere.forgeline.core.data.account.AccountRepository
import fr.arthurbrugiere.forgeline.core.data.pull.PullRequestRepository
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.Check
import fr.arthurbrugiere.forgeline.core.model.CheckState
import fr.arthurbrugiere.forgeline.core.model.IssueRef
import fr.arthurbrugiere.forgeline.core.model.MergeInfo
import fr.arthurbrugiere.forgeline.core.model.MergeMethod
import fr.arthurbrugiere.forgeline.core.model.Reaction
import fr.arthurbrugiere.forgeline.core.model.ReviewThread
import fr.arthurbrugiere.forgeline.core.model.ReviewVerdict
import fr.arthurbrugiere.forgeline.core.model.ThreadComment
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class PullDone {
    MERGED,
    REVIEWED,

    SCHEDULED,

    UNSCHEDULED,

    DISMISSED,

    UPDATED,

    SUGGESTION_COMMITTED,

    BRANCH_RESTORED,
}

data class MergeChoice(val method: MergeMethod, val deleteBranch: Boolean = false, val whenChecksPass: Boolean = false)

data class PullRequestUiState(
    val checks: List<Check>? = null,
    val mergeInfo: MergeInfo? = null,
    val signedIn: Boolean = false,
    val verdicts: Set<ReviewVerdict> = emptySet(),
    val isMerging: Boolean = false,
    val mergeError: ForgeError? = null,
    val threads: List<ReviewThread>? = null,
    val resolvesThreads: Boolean = false,
    val dismissesReviews: Boolean = false,
    val appliesSuggestions: Boolean = false,
    val busyThread: String? = null,
    val replied: Pair<String, Int>? = null,
    val me: String? = null,
    val reactsToThreadComments: Boolean = false,
    val editsThreadComments: Boolean = false,
    val deletesThreadComments: Boolean = false,
    val threadEdited: Pair<Long, Int>? = null,
    val threadError: ForgeError? = null,
    val isUpdating: Boolean = false,
    val updateError: ForgeError? = null,
    val isSending: Boolean = false,
    val reviewError: ForgeError? = null,
    val done: Pair<PullDone, Int>? = null,
    val reverted: IssueRef? = null,
    val isReverting: Boolean = false,
    val revertError: ForgeError? = null,
) {
    val checksRunning: Boolean get() = checks?.any { it.state == CheckState.PENDING } == true
}

@HiltViewModel(assistedFactory = PullRequestViewModel.Factory::class)
class PullRequestViewModel @AssistedInject constructor(
    @Assisted private val ref: IssueRef,
    private val repository: PullRequestRepository,
    accounts: AccountRepository,
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(ref: IssueRef): PullRequestViewModel
    }

    private val _state = MutableStateFlow(
        PullRequestUiState(
            verdicts = repository.verdicts(ref.repo.forge),
            resolvesThreads = repository.resolvesThreads(ref.repo.forge),
            dismissesReviews = repository.dismissesReviews(ref.repo.forge),
            appliesSuggestions = repository.appliesSuggestions(ref.repo.forge),
            reactsToThreadComments = repository.reactsToThreadComments(ref.repo.forge),
            editsThreadComments = repository.editsThreadComments(ref.repo.forge),
            deletesThreadComments = repository.deletesThreadComments(ref.repo.forge),
        ),
    )
    val state: StateFlow<PullRequestUiState> = _state.asStateFlow()
    private var serial = 0

    init {
        viewModelScope.launch {
            accounts.accounts.map { signedIn -> signedIn.firstOrNull { it.forge == ref.repo.forge }?.user?.login }.distinctUntilChanged().collect { me ->
                val signedIn = me != null
                _state.update { it.copy(signedIn = signedIn, me = me, mergeInfo = it.mergeInfo.takeIf { signedIn }) }
                refresh()
            }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            val checks = (repository.checks(ref) as? ForgeResult.Success)?.value
            _state.update { it.copy(checks = checks ?: it.checks) }
        }
        loadThreads()
        if (_state.value.signedIn) {
            viewModelScope.launch {
                val info = (repository.mergeInfo(ref) as? ForgeResult.Success)?.value
                _state.update { it.copy(mergeInfo = info ?: it.mergeInfo) }
            }
        }
    }

    fun pollChecks() {
        viewModelScope.launch {
            val checks = (repository.checks(ref) as? ForgeResult.Success)?.value ?: return@launch
            val settled = _state.value.checksRunning && checks.none { it.state == CheckState.PENDING }
            _state.update { it.copy(checks = checks) }
            if (settled && _state.value.signedIn) {
                val info = (repository.mergeInfo(ref) as? ForgeResult.Success)?.value
                _state.update { it.copy(mergeInfo = info ?: it.mergeInfo) }
            }
        }
    }

    fun merge(choice: MergeChoice) = mergeWork(if (choice.whenChecksPass) PullDone.SCHEDULED else PullDone.MERGED) {
        repository.merge(ref, choice.method, choice.deleteBranch, choice.whenChecksPass)
    }

    fun restoreBranch() {
        val branch = _state.value.mergeInfo?.deletedBranch ?: return
        mergeWork(PullDone.BRANCH_RESTORED) { repository.restoreBranch(ref, branch) }
    }

    fun revert() {
        if (_state.value.isReverting || _state.value.mergeInfo?.canRevert != true) return
        _state.update { it.copy(isReverting = true, revertError = null) }
        viewModelScope.launch {
            when (val result = repository.revert(ref)) {
                is ForgeResult.Failure -> _state.update { it.copy(isReverting = false, revertError = result.error) }
                is ForgeResult.Success -> _state.update { it.copy(isReverting = false, reverted = result.value) }
            }
        }
    }

    fun revertedShown() = _state.update { it.copy(reverted = null) }

    fun revertErrorShown() = _state.update { it.copy(revertError = null) }

    fun cancelMergeWhenChecksPass() = mergeWork(PullDone.UNSCHEDULED) { repository.cancelMergeWhenChecksPass(ref) }

    fun updateBranch() {
        if (_state.value.isUpdating) return
        _state.update { it.copy(isUpdating = true, updateError = null) }
        viewModelScope.launch {
            when (val result = repository.updateBranch(ref)) {
                is ForgeResult.Failure -> _state.update { it.copy(isUpdating = false, updateError = result.error) }
                is ForgeResult.Success -> {
                    _state.update { it.copy(isUpdating = false, done = PullDone.UPDATED to ++serial) }
                    refresh()
                }
            }
        }
    }

    fun updateErrorShown() = _state.update { it.copy(updateError = null) }

    private fun loadThreads() {
        viewModelScope.launch {
            val threads = (repository.threads(ref) as? ForgeResult.Success)?.value
            _state.update { it.copy(threads = threads ?: it.threads) }
        }
    }

    fun reply(thread: ReviewThread, body: String) = threadWork(thread.id, onDone = { it.copy(replied = thread.id to ++serial) }) {
        repository.reply(ref, thread, body.trim())
    }

    fun setResolved(thread: ReviewThread, resolved: Boolean) = threadWork(thread.id) { repository.setResolved(ref, thread, resolved) }

    fun editThreadComment(thread: ReviewThread, comment: ThreadComment, body: String) {
        if (!wrote(comment) || body.isBlank()) return
        threadWork(thread.id, onDone = { it.copy(threadEdited = comment.id to ++serial) }) { repository.editThreadComment(ref, thread, comment, body.trim()) }
    }

    fun deleteThreadComment(thread: ReviewThread, comment: ThreadComment) {
        if (!wrote(comment) || !_state.value.deletesThreadComments) return
        threadWork(thread.id) { repository.deleteThreadComment(ref, thread, comment) }
    }

    fun toggleThreadReaction(thread: ReviewThread, comment: ThreadComment, reaction: Reaction) {
        if (!_state.value.signedIn) return
        viewModelScope.launch {
            when (val result = repository.toggleThreadReaction(ref, thread, comment, reaction)) {
                is ForgeResult.Failure -> _state.update { it.copy(threadError = result.error) }
                is ForgeResult.Success -> _state.update { state ->
                    state.copy(
                        threads = state.threads?.map { t ->
                            if (t.id != thread.id) t else t.copy(comments = t.comments.map { if (it.id == comment.id) it.copy(reactions = result.value) else it })
                        },
                    )
                }
            }
        }
    }

    private fun wrote(comment: ThreadComment): Boolean = _state.value.me?.let { comment.author?.login.equals(it, ignoreCase = true) } == true

    fun applySuggestion(thread: ReviewThread, suggestion: List<String>) =
        threadWork(thread.id, onDone = { it.copy(done = PullDone.SUGGESTION_COMMITTED to ++serial) }) {
            repository.applySuggestion(ref, thread, suggestion, SUGGESTION_MESSAGE)
        }

    fun dismissReview(reviewId: Long, message: String) = threadWork("review-$reviewId", onDone = { it.copy(done = PullDone.DISMISSED to ++serial) }) {
        repository.dismissReview(ref, reviewId, message.trim())
    }

    fun threadErrorShown() = _state.update { it.copy(threadError = null) }

    private fun threadWork(id: String, onDone: (PullRequestUiState) -> PullRequestUiState = { it }, ask: suspend () -> ForgeResult<Unit>) {
        if (_state.value.busyThread != null) return
        _state.update { it.copy(busyThread = id, threadError = null) }
        viewModelScope.launch {
            when (val result = ask()) {
                is ForgeResult.Failure -> _state.update { it.copy(busyThread = null, threadError = result.error) }
                is ForgeResult.Success -> {
                    _state.update { onDone(it.copy(busyThread = null)) }
                    loadThreads()
                }
            }
        }
    }

    private fun mergeWork(done: PullDone, ask: suspend () -> ForgeResult<Unit>) {
        if (_state.value.isMerging) return
        _state.update { it.copy(isMerging = true, mergeError = null) }
        viewModelScope.launch {
            when (val result = ask()) {
                is ForgeResult.Failure -> _state.update { it.copy(isMerging = false, mergeError = result.error) }
                is ForgeResult.Success -> {
                    _state.update { it.copy(isMerging = false, done = done to ++serial) }
                    refresh()
                }
            }
        }
    }

    fun mergeErrorShown() = _state.update { it.copy(mergeError = null) }

    fun submitReview(verdict: ReviewVerdict, body: String) {
        if (_state.value.isSending) return
        _state.update { it.copy(isSending = true, reviewError = null) }
        viewModelScope.launch {
            when (val result = repository.review(ref, verdict, body.trim())) {
                is ForgeResult.Failure -> _state.update { it.copy(isSending = false, reviewError = result.error) }
                is ForgeResult.Success -> {
                    _state.update { it.copy(isSending = false, done = PullDone.REVIEWED to ++serial) }
                    refresh()
                }
            }
        }
    }

    fun reviewErrorShown() = _state.update { it.copy(reviewError = null) }

    companion object {
        const val POLL_MILLIS = 30_000L

        private const val SUGGESTION_MESSAGE = "Apply suggestion from code review"
    }
}
