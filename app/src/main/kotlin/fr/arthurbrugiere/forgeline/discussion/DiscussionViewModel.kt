package fr.arthurbrugiere.forgeline.discussion

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import fr.arthurbrugiere.forgeline.core.data.issue.IssueRepository
import fr.arthurbrugiere.forgeline.core.data.repo.RepoRepository
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.Discussion
import fr.arthurbrugiere.forgeline.core.model.DiscussionComment
import fr.arthurbrugiere.forgeline.core.model.DiscussionSummary
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.Reaction
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.SavedReply
import fr.arthurbrugiere.forgeline.issue.MentionPeople
import fr.arthurbrugiere.forgeline.issue.MentionTyping
import fr.arthurbrugiere.forgeline.issue.ReferenceSuggestions
import fr.arthurbrugiere.forgeline.issue.ReferenceTyping
import fr.arthurbrugiere.forgeline.repo.Loadable
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import javax.inject.Inject

data class DiscussionUiState(
    val repo: RepoId,
    val number: Int,
    val summary: DiscussionSummary? = null,
    val discussion: Discussion? = null,
    val isLoading: Boolean = true,
    val error: ForgeError? = null,
    val sending: String? = null,
    val sent: Pair<String, Long>? = null,
    val sendError: ForgeError? = null,
    val reactionError: ForgeError? = null,
    val readingRest: Boolean = false,
    val scrollTo: String? = null,
    val isSubscribing: Boolean = false,
    val subscriptionError: ForgeError? = null,
    val offersSavedReplies: Boolean = false,
    val savedReplies: Loadable<List<SavedReply>> = Loadable.Idle,
    val deleted: Boolean = false,
) {
    val canComment: Boolean get() = discussion?.id != null && !discussion.locked

    val webUrl: String get() = "${repo.webUrl}/discussions/$number"
}

@HiltViewModel(assistedFactory = DiscussionViewModel.Factory::class)
class DiscussionViewModel @AssistedInject constructor(
    @Assisted private val repo: RepoId,
    @Assisted private val number: Int,
    private val repos: RepoRepository,
    suggestions: ReferenceSuggestions = ReferenceSuggestions(),
    private val saved: SavedReplySource = SavedReplySource(),
    mentionPeople: MentionPeople = MentionPeople(),
) : ViewModel() {
    val references = ReferenceTyping(viewModelScope, suggestions, repo)

    val mentions = MentionTyping(viewModelScope, mentionPeople, repo)

    @AssistedFactory
    interface Factory {
        fun create(repo: RepoId, number: Int): DiscussionViewModel
    }

    private val _state = MutableStateFlow(
        repos.cachedDiscussion(repo, number).let { cached ->
            DiscussionUiState(repo, number, summary = cached?.summary ?: repos.rememberedDiscussion(repo, number), discussion = cached)
        },
    )
    val state: StateFlow<DiscussionUiState> = _state.asStateFlow()

    init {
        refresh()
    }

    private var rest: Job? = null
    private var refreshing: Job? = null
    private var openedAtUnread = false

    fun openAtUnread(lastRead: Instant?) {
        if (openedAtUnread) return
        openedAtUnread = true
        viewModelScope.launch {
            refreshing?.join()
            rest?.join()
            val discussion = state.value.discussion ?: return@launch
            if (lastRead != null && discussion.summary.createdAt?.isAfter(lastRead) == true) return@launch
            val firstNew = lastRead?.let { discussion.inReadingOrder().firstOrNull { it.createdAt?.isAfter(lastRead) == true } }
            _state.update { it.copy(scrollTo = firstNew?.id ?: END) }
        }
    }

    fun scrolled() = _state.update { it.copy(scrollTo = null) }
    private var reads = 0

    fun refresh() {
        _state.update { it.copy(isLoading = true, error = null) }
        refreshing = viewModelScope.launch {
            val result = repos.discussion(repo, number)
            if (result is ForgeResult.Success) rest?.cancel()
            _state.update {
                when (result) {
                    is ForgeResult.Success -> it.copy(
                        discussion = result.value.keeping(it.discussion), summary = result.value.summary, isLoading = false,
                        offersSavedReplies = result.value.id != null && saved.keeps(repo.forge),
                    )
                    is ForgeResult.Failure -> it.copy(isLoading = false, error = result.error)
                }
            }
            if (result is ForgeResult.Success) rest = viewModelScope.launch { readRest(result.value) }
        }
    }

    private suspend fun readRest(read: Discussion) {
        if (read.commentsAfter == null && read.comments.none { it.repliesAfter != null }) return
        val mine = ++reads
        _state.update { it.copy(readingRest = true) }
        try {
            val seen = read.comments.mapTo(HashSet()) { it.id }
            var after = read.commentsAfter
            var pages = 0
            while (after != null && pages++ < MAX_PAGES) {
                val discussion = state.value.discussion ?: return
                val page = (repos.discussionComments(repo, discussion, after) as? ForgeResult.Success)?.value ?: return
                page.items.mapTo(seen) { it.id }
                change { it.copy(comments = it.comments.merging(page.items), commentsAfter = page.next) }
                after = page.next
            }
            if (after == null) change { it.copy(comments = it.comments.filter { comment -> comment.id in seen }) }
            state.value.discussion?.comments.orEmpty().filter { it.repliesAfter != null }.forEach { readReplies(it) }
        } finally {
            if (reads == mine) _state.update { it.copy(readingRest = false) }
        }
    }

    private suspend fun readReplies(comment: DiscussionComment) {
        val seen = comment.replies.mapTo(HashSet()) { it.id }
        var after = comment.repliesAfter
        var pages = 0
        while (after != null && pages++ < MAX_PAGES) {
            val page = (repos.discussionReplies(repo, comment.id, after) as? ForgeResult.Success)?.value ?: return
            page.items.mapTo(seen) { it.id }
            val next = page.next
            changeComment(comment.id) { it.copy(replies = it.replies.merging(page.items), repliesAfter = next) }
            after = next
        }
        if (after == null) changeComment(comment.id) { it.copy(replies = it.replies.filter { reply -> reply.id in seen }) }
    }

    private fun change(change: (Discussion) -> Discussion) = _state.update { it.copy(discussion = it.discussion?.let(change)) }

    private fun changeComment(id: String, change: (DiscussionComment) -> DiscussionComment) = change { discussion ->
        discussion.copy(comments = discussion.comments.map { if (it.id == id) change(it) else it })
    }

    fun errorShown() = _state.update { it.copy(error = null) }

    private var serial = 0L

    fun send(body: String, replyTo: DiscussionComment? = null) {
        val discussion = state.value.discussion ?: return
        write(replyTo?.id ?: COMMENT) { repos.commentOnDiscussion(repo, discussion, body.trim(), replyTo?.id) }
    }

    fun setAnswer(comment: DiscussionComment, answer: Boolean) = write("answer:${comment.id}") { repos.setDiscussionAnswer(repo, comment.id, answer) }

    fun editComment(comment: DiscussionComment, body: String) = write("edit:${comment.id}") { repos.editDiscussionComment(repo, comment.id, body.trim()) }

    fun deleteComment(comment: DiscussionComment) = write("delete:${comment.id}") { repos.deleteDiscussionComment(repo, comment.id) }

    fun editDiscussion(title: String, body: String) {
        val discussion = state.value.discussion ?: return
        write(EDIT_DISCUSSION) { repos.editDiscussion(repo, discussion, title.trim(), body.trim()) }
    }

    fun deleteDiscussion() {
        val discussion = state.value.discussion ?: return
        if (state.value.sending != null) return
        _state.update { it.copy(sending = DELETE_DISCUSSION, sendError = null) }
        viewModelScope.launch {
            when (val result = repos.deleteDiscussion(repo, discussion)) {
                is ForgeResult.Success -> _state.update { it.copy(sending = null, deleted = true) }
                is ForgeResult.Failure -> _state.update { it.copy(sending = null, sendError = result.error) }
            }
        }
    }

    fun sendErrorShown() = _state.update { it.copy(sendError = null) }

    fun loadSavedReplies() {
        val now = _state.value.savedReplies
        if (now is Loadable.Loaded || now == Loadable.Loading) return
        _state.update { it.copy(savedReplies = Loadable.Loading) }
        viewModelScope.launch {
            val read = saved.read(repo.forge)
            _state.update { it.copy(savedReplies = if (read is ForgeResult.Success) Loadable.Loaded(read.value) else Loadable.Failed((read as ForgeResult.Failure).error)) }
        }
    }

    fun toggleSubscribed() {
        val discussion = state.value.discussion ?: return
        val subscribed = discussion.subscribed ?: return
        if (state.value.isSubscribing) return
        _state.update { it.copy(isSubscribing = true, subscriptionError = null) }
        viewModelScope.launch {
            when (val result = repos.setDiscussionSubscribed(repo, discussion, !subscribed)) {
                is ForgeResult.Failure -> _state.update { it.copy(isSubscribing = false, subscriptionError = result.error) }
                is ForgeResult.Success -> _state.update { it.copy(isSubscribing = false, discussion = it.discussion?.copy(subscribed = !subscribed)) }
            }
        }
    }

    private val reacting = mutableSetOf<String>()

    fun react(subjectId: String, reaction: Reaction) {
        val given = state.value.discussion?.reactionsOf(subjectId) ?: return
        if (!reacting.add(subjectId)) return
        viewModelScope.launch {
            when (val result = repos.reactInDiscussion(repo, subjectId, reaction, given.gives(reaction))) {
                is ForgeResult.Failure -> _state.update { it.copy(reactionError = result.error) }
                is ForgeResult.Success -> _state.update { it.copy(discussion = it.discussion?.withReactions(subjectId, result.value)) }
            }
            reacting -= subjectId
        }
    }

    fun reactionErrorShown() = _state.update { it.copy(reactionError = null) }

    private val upvoting = mutableSetOf<String>()

    fun upvote(subjectId: String) {
        val upvotes = state.value.discussion?.upvotesOf(subjectId) ?: return
        if (!upvoting.add(subjectId)) return
        viewModelScope.launch {
            when (val result = repos.upvoteInDiscussion(repo, subjectId, !upvotes.given)) {
                is ForgeResult.Failure -> _state.update { it.copy(reactionError = result.error) }
                is ForgeResult.Success -> _state.update { state ->
                    val discussion = state.discussion?.withUpvotes(subjectId, result.value)
                    state.copy(discussion = discussion, summary = discussion?.summary ?: state.summary)
                }
            }
            upvoting -= subjectId
        }
    }

    private fun write(key: String, call: suspend () -> ForgeResult<Unit>) {
        if (state.value.sending != null) return
        _state.update { it.copy(sending = key, sendError = null) }
        viewModelScope.launch {
            when (val result = call()) {
                is ForgeResult.Success -> {
                    _state.update { it.copy(sending = null, sent = key to ++serial) }
                    refresh()
                }
                is ForgeResult.Failure -> _state.update { it.copy(sending = null, sendError = result.error) }
            }
        }
    }

    companion object {
        const val COMMENT = "comment"

        const val END = "end"

        const val MAX_PAGES = 20

        const val EDIT_DISCUSSION = "edit:discussion"
        const val DELETE_DISCUSSION = "delete:discussion"
    }
}

internal fun Discussion.keeping(before: Discussion?): Discussion {
    if (before == null) return this
    val earlier = before.comments.associateBy { it.id }
    val firstIds = comments.mapTo(HashSet()) { it.id }
    val first = comments.map { comment -> earlier[comment.id]?.let { comment.keepingReplies(it) } ?: comment }
    return copy(comments = if (commentsAfter == null) first else first + before.comments.filter { it.id !in firstIds })
}

private fun DiscussionComment.keepingReplies(before: DiscussionComment): DiscussionComment {
    if (repliesAfter == null) return this
    val ids = replies.mapTo(HashSet()) { it.id }
    return copy(replies = replies + before.replies.filter { it.id !in ids })
}

internal fun List<DiscussionComment>.merging(page: List<DiscussionComment>): List<DiscussionComment> {
    val fresh = page.associateBy { it.id }
    val here = mapTo(HashSet()) { it.id }
    return map { old -> fresh[old.id]?.keepingReplies(old) ?: old } + page.filter { it.id !in here }
}

internal fun Discussion.inReadingOrder(): List<DiscussionComment> = comments.flatMap { listOf(it) + it.replies }

class SavedReplySource(val keeps: (ForgeInstance) -> Boolean, val read: suspend (ForgeInstance) -> ForgeResult<List<SavedReply>>) {
    @Inject
    constructor(issues: IssueRepository) : this(issues::keepsSavedReplies, { issues.savedReplies(it) })

    constructor() : this({ false }, { ForgeResult.Success(emptyList()) })
}
