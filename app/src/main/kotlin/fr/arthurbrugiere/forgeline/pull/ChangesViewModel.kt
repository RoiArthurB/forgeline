package fr.arthurbrugiere.forgeline.pull

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import fr.arthurbrugiere.forgeline.core.data.account.AccountRepository
import fr.arthurbrugiere.forgeline.core.data.draft.Draft
import fr.arthurbrugiere.forgeline.core.data.draft.DraftStore
import fr.arthurbrugiere.forgeline.core.data.draft.reviewDraftKey
import fr.arthurbrugiere.forgeline.core.data.pull.PullRequestRepository
import fr.arthurbrugiere.forgeline.core.data.repo.RepoRepository
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.ChangedFile
import fr.arthurbrugiere.forgeline.core.model.Commit
import fr.arthurbrugiere.forgeline.core.model.DiffGap
import fr.arthurbrugiere.forgeline.core.model.DiffHunk
import fr.arthurbrugiere.forgeline.core.model.DiffLine
import fr.arthurbrugiere.forgeline.core.model.DiffLineKind
import fr.arthurbrugiere.forgeline.core.model.IssueRef
import fr.arthurbrugiere.forgeline.core.model.LineComment
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.ReviewThread
import fr.arthurbrugiere.forgeline.core.model.ReviewVerdict
import fr.arthurbrugiere.forgeline.core.model.diffGaps
import fr.arthurbrugiere.forgeline.core.model.parsePatch
import fr.arthurbrugiere.forgeline.core.model.wordChanges
import fr.arthurbrugiere.forgeline.issue.MentionPeople
import fr.arthurbrugiere.forgeline.issue.MentionTyping
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

sealed interface ChangesTarget {
    val repo: RepoId

    data class Pull(val ref: IssueRef) : ChangesTarget {
        override val repo: RepoId get() = ref.repo
    }

    data class OfCommit(override val repo: RepoId, val sha: String) : ChangesTarget

    data class Compared(override val repo: RepoId, val base: String, val head: String) : ChangesTarget
}

data class FileDiff(val file: ChangedFile, val hunks: List<DiffHunk>) {
    val lines: Int get() = hunks.sumOf { it.lines.size }

    val gaps: List<DiffGap?> by lazy { diffGaps(hunks, file.change) }

    val wordMarks: List<Map<Int, List<IntRange>>> by lazy { hunks.map { wordChanges(it.lines) } }

    val isLarge: Boolean get() = lines > LARGE_LINES

    companion object {
        const val LARGE_LINES = 300
    }
}

data class GapKey(val path: String, val gap: Int)

data class LineTarget(
    val path: String,
    val line: DiffLine?,
    val above: List<DiffLine> = emptyList(),
    val editing: LineComment? = null,
) {
    val reach: Int
        get() = editing?.let { remark -> above.indexOfFirst { it.oldNumber == remark.startOldLine && it.newNumber == remark.startNewLine } + 1 } ?: 0
}

data class ChangesUiState(
    val target: ChangesTarget,
    val files: List<FileDiff>? = null,
    val commit: Commit? = null,
    val nextPage: Int? = null,
    val isLoading: Boolean = true,
    val isLoadingMore: Boolean = false,
    val error: ForgeError? = null,
    val toggled: Set<String> = emptySet(),
    val canReview: Boolean = false,
    val verdicts: Set<ReviewVerdict> = emptySet(),
    val marksFilesViewed: Boolean = false,
    val viewed: Set<String> = emptySet(),
    val remarksOnRanges: Boolean = false,
    val remarksOnFiles: Boolean = false,
    val comments: List<LineComment> = emptyList(),
    val threads: List<ReviewThread> = emptyList(),
    val drafting: LineTarget? = null,
    val isReviewOpen: Boolean = false,
    val isSending: Boolean = false,
    val reviewError: ForgeError? = null,
    val reviewSent: Boolean = false,
    val sources: Map<String, List<String>> = emptyMap(),
    val revealed: Set<GapKey> = emptySet(),
    val revealing: Set<GapKey> = emptySet(),
    val revealFailed: Boolean = false,
) {
    fun revealedLines(diff: FileDiff, gap: Int): List<DiffLine>? {
        if (GapKey(diff.file.path, gap) !in revealed) return null
        val source = sources[diff.file.path] ?: return null
        return diff.gaps.getOrNull(gap)?.lines(source)
    }

    fun isExpanded(diff: FileDiff): Boolean = (diff.isLarge || diff.file.path in viewed) == (diff.file.path in toggled)
}

@HiltViewModel(assistedFactory = ChangesViewModel.Factory::class)
class ChangesViewModel @AssistedInject constructor(
    @Assisted private val target: ChangesTarget,
    private val repository: PullRequestRepository,
    private val accounts: AccountRepository,
    private val drafts: DraftStore,
    private val repos: RepoRepository,
    mentionPeople: MentionPeople = MentionPeople(),
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(target: ChangesTarget): ChangesViewModel
    }

    val mentions = MentionTyping(viewModelScope, mentionPeople, target.repo)

    private val _state = MutableStateFlow(
        ChangesUiState(
            target,
            verdicts = repository.verdicts(target.repo.forge),
            remarksOnRanges = repository.commentsOnRanges(target.repo.forge),
            marksFilesViewed = target is ChangesTarget.Pull && repository.marksFilesViewed(target.repo.forge),
            remarksOnFiles = repository.commentsOnFiles(target.repo.forge),
        ),
    )
    val state: StateFlow<ChangesUiState> = _state.asStateFlow()

    private val draftKey = (target as? ChangesTarget.Pull)?.let { reviewDraftKey(it.ref) }

    init {
        refresh()
        if (draftKey != null) {
            val kept = drafts.peek(draftKey)
            if (kept != null) {
                _state.update { it.copy(comments = decodeRemarks(kept.body)) }
            } else {
                viewModelScope.launch {
                    drafts.read(draftKey)?.let { read -> _state.update { it.copy(comments = decodeRemarks(read.body) + it.comments) } }
                }
            }
        }
        if (target is ChangesTarget.Pull) {
            viewModelScope.launch {
                accounts.accounts.collect { signedIn ->
                    val canReview = signedIn.any { account -> account.forge == target.repo.forge }
                    _state.update { it.copy(canReview = canReview) }
                    if (canReview && _state.value.marksFilesViewed) {
                        (repository.viewedFiles(target.ref) as? ForgeResult.Success)?.let { read -> _state.update { it.copy(viewed = read.value) } }
                    }
                }
            }
        }
    }

    fun refresh() {
        _state.update { it.copy(isLoading = true, error = null) }
        viewModelScope.launch {
            when (target) {
                is ChangesTarget.Pull -> {
                    val threads = async { (repository.threads(target.ref) as? ForgeResult.Success)?.value }
                    when (val result = repository.files(target.ref)) {
                        is ForgeResult.Failure -> _state.update { it.copy(isLoading = false, error = result.error) }
                        is ForgeResult.Success -> _state.update {
                            it.copy(isLoading = false, files = result.value.files.map(::read), nextPage = result.value.nextPage)
                        }
                    }
                    threads.await()?.let { read -> _state.update { it.copy(threads = read) } }
                }
                is ChangesTarget.OfCommit -> when (val result = repository.commit(target.repo, target.sha)) {
                    is ForgeResult.Failure -> _state.update { it.copy(isLoading = false, error = result.error) }
                    is ForgeResult.Success -> _state.update {
                        it.copy(isLoading = false, files = result.value.files.map(::read), commit = result.value.commit, nextPage = null)
                    }
                }
                is ChangesTarget.Compared -> when (val result = repository.compare(target.repo, target.base, target.head)) {
                    is ForgeResult.Failure -> _state.update { it.copy(isLoading = false, error = result.error) }
                    is ForgeResult.Success -> _state.update { it.copy(isLoading = false, files = result.value.files.orEmpty().map(::read), nextPage = null) }
                }
            }
        }
    }

    fun loadMore() {
        val current = _state.value
        val page = current.nextPage ?: return
        if (current.isLoadingMore || target !is ChangesTarget.Pull) return
        _state.update { it.copy(isLoadingMore = true) }
        viewModelScope.launch {
            when (val result = repository.files(target.ref, page)) {
                is ForgeResult.Failure -> _state.update { it.copy(isLoadingMore = false, error = result.error) }
                is ForgeResult.Success -> _state.update {
                    it.copy(isLoadingMore = false, files = it.files.orEmpty() + result.value.files.map(::read), nextPage = result.value.nextPage)
                }
            }
        }
    }

    fun errorShown() = _state.update { it.copy(error = null) }

    fun toggleViewed(path: String) {
        val state = _state.value
        if (!state.canReview || !state.marksFilesViewed || target !is ChangesTarget.Pull) return
        val viewed = path !in state.viewed
        _state.update { it.copy(viewed = if (viewed) it.viewed + path else it.viewed - path, toggled = it.toggled - path) }
        viewModelScope.launch {
            val result = repository.setFileViewed(target.ref, path, viewed)
            if (result is ForgeResult.Failure) {
                _state.update { it.copy(viewed = if (viewed) it.viewed - path else it.viewed + path, error = result.error) }
            }
        }
    }

    fun toggle(path: String) = _state.update { it.copy(toggled = if (path in it.toggled) it.toggled - path else it.toggled + path) }

    fun startComment(path: String, line: DiffLine) {
        val state = _state.value
        if (!state.canReview) return
        _state.update { it.copy(drafting = LineTarget(path, line, if (state.remarksOnRanges) linesAbove(path, line) else emptyList())) }
    }

    fun startFileComment(path: String) {
        val state = _state.value
        if (state.canReview && state.remarksOnFiles) _state.update { it.copy(drafting = LineTarget(path, null)) }
    }

    private fun linesAbove(path: String, line: DiffLine): List<DiffLine> {
        val hunk = _state.value.files.orEmpty().firstOrNull { it.file.path == path }?.hunks?.firstOrNull { line in it.lines } ?: return emptyList()
        val other = if (line.kind == DiffLineKind.REMOVED) DiffLineKind.ADDED else DiffLineKind.REMOVED
        return hunk.lines.subList(0, hunk.lines.indexOf(line)).filter { it.kind != other }.reversed()
    }

    fun editComment(comment: LineComment) {
        if (comment !in _state.value.comments) return
        if (comment.onFile) {
            _state.update { it.copy(drafting = LineTarget(comment.path, null, editing = comment)) }
            return
        }
        val line = _state.value.files.orEmpty().firstOrNull { it.file.path == comment.path }?.hunks.orEmpty()
            .flatMap { it.lines }.firstOrNull { it.oldNumber == comment.oldLine && it.newNumber == comment.newLine } ?: return
        val above = if (_state.value.remarksOnRanges) linesAbove(comment.path, line) else emptyList()
        _state.update { it.copy(drafting = LineTarget(comment.path, line, above, editing = comment)) }
    }

    fun cancelComment() = _state.update { it.copy(drafting = null) }

    fun addComment(body: String, start: DiffLine? = null) {
        val drafting = _state.value.drafting ?: return
        if (body.isBlank()) return
        val file = _state.value.files.orEmpty().firstOrNull { it.file.path == drafting.path }?.file
        val line = drafting.line
        val comment = if (line == null) {
            LineComment(drafting.path, oldLine = null, newLine = null, body = body.trim(), previousPath = file?.previousPath, onFile = true)
        } else {
            val from = start?.takeIf { it in drafting.above }
            LineComment(drafting.path, line.oldNumber, line.newNumber, body.trim(), file?.previousPath, startOldLine = from?.oldNumber, startNewLine = from?.newNumber)
        }
        val editing = drafting.editing
        setComments { comments -> if (editing != null && editing in comments) comments.map { if (it == editing) comment else it } else comments + comment }
        _state.update { it.copy(drafting = null) }
    }

    fun removeComment(comment: LineComment) = setComments { it - comment }

    private fun setComments(change: (List<LineComment>) -> List<LineComment>) {
        val comments = _state.updateAndGet { it.copy(comments = change(it.comments)) }.comments
        draftKey?.let { key -> drafts.write(key, Draft(body = encodeRemarks(comments))) }
    }

    fun openReview() = _state.update { it.copy(isReviewOpen = true, reviewError = null) }

    fun closeReview() = _state.update { if (it.isSending) it else it.copy(isReviewOpen = false) }

    fun submitReview(verdict: ReviewVerdict, body: String) {
        val current = _state.value
        if (current.isSending || target !is ChangesTarget.Pull) return
        _state.update { it.copy(isSending = true, reviewError = null) }
        viewModelScope.launch {
            when (val result = repository.review(target.ref, verdict, body.trim(), current.comments)) {
                is ForgeResult.Failure -> _state.update { it.copy(isSending = false, reviewError = result.error) }
                is ForgeResult.Success -> {
                    setComments { emptyList() }
                    _state.update { it.copy(isSending = false, isReviewOpen = false, reviewSent = true) }
                }
            }
        }
    }

    fun reviewSentShown() = _state.update { it.copy(reviewSent = false) }

    private var head: String? = when (target) {
        is ChangesTarget.Pull -> null
        is ChangesTarget.OfCommit -> target.sha
        is ChangesTarget.Compared -> target.head
    }

    fun reveal(path: String, gap: Int) {
        val key = GapKey(path, gap)
        val current = _state.value
        if (key in current.revealed || key in current.revealing) return
        if (path in current.sources) {
            _state.update { it.copy(revealed = it.revealed + key) }
            return
        }
        _state.update { it.copy(revealing = it.revealing + key) }
        viewModelScope.launch {
            val text = headCommit()?.let { ref -> repos.fileText(target.repo, path, ref) }
            _state.update {
                when (text) {
                    is ForgeResult.Success -> it.copy(
                        sources = it.sources + (path to text.value.removeSuffix("\n").lines()),
                        revealed = it.revealed + key,
                        revealing = it.revealing - key,
                    )
                    else -> it.copy(revealing = it.revealing - key, revealFailed = true)
                }
            }
        }
    }

    fun revealFailedShown() = _state.update { it.copy(revealFailed = false) }

    private suspend fun headCommit(): String? {
        head?.let { return it }
        if (target !is ChangesTarget.Pull) return null
        return (repository.commits(target.ref) as? ForgeResult.Success)?.value?.lastOrNull()?.sha?.also { head = it }
    }

    private fun read(file: ChangedFile) = FileDiff(file, file.patch?.let(::parsePatch).orEmpty())
}

@Serializable
private data class StoredRemark(
    val path: String,
    val oldLine: Int? = null,
    val newLine: Int? = null,
    val body: String,
    val previousPath: String? = null,
    val startOldLine: Int? = null,
    val startNewLine: Int? = null,
    val onFile: Boolean = false,
)

private val remarkJson = Json { ignoreUnknownKeys = true }

private fun encodeRemarks(comments: List<LineComment>): String = if (comments.isEmpty()) {
    ""
} else {
    remarkJson.encodeToString(comments.map { StoredRemark(it.path, it.oldLine, it.newLine, it.body, it.previousPath, it.startOldLine, it.startNewLine, it.onFile) })
}

private fun decodeRemarks(text: String): List<LineComment> = runCatching { remarkJson.decodeFromString<List<StoredRemark>>(text) }.getOrDefault(emptyList())
    .map { LineComment(it.path, it.oldLine, it.newLine, it.body, it.previousPath, it.startOldLine, it.startNewLine, it.onFile) }
