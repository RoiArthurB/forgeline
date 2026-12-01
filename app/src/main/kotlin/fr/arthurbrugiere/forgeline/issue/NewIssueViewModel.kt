package fr.arthurbrugiere.forgeline.issue

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import fr.arthurbrugiere.forgeline.core.data.draft.Draft
import fr.arthurbrugiere.forgeline.core.data.draft.DraftStore
import fr.arthurbrugiere.forgeline.core.data.draft.InMemoryDraftStore
import fr.arthurbrugiere.forgeline.core.data.draft.commentDraftKey
import fr.arthurbrugiere.forgeline.core.data.draft.issueDraftKey
import fr.arthurbrugiere.forgeline.core.data.issue.IssueRepository
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.forge.formIsAnswered
import fr.arthurbrugiere.forgeline.core.forge.issueFormBody
import fr.arthurbrugiere.forgeline.core.forge.startingAnswers
import fr.arthurbrugiere.forgeline.core.model.AttachmentRule
import fr.arthurbrugiere.forgeline.core.model.FormAnswer
import fr.arthurbrugiere.forgeline.core.model.FormField
import fr.arthurbrugiere.forgeline.core.model.IssueChooser
import fr.arthurbrugiere.forgeline.core.model.IssueRef
import fr.arthurbrugiere.forgeline.core.model.IssueState
import fr.arthurbrugiere.forgeline.core.model.IssueTemplate
import fr.arthurbrugiere.forgeline.core.model.RepoAccess
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.ui.PickedPicture
import fr.arthurbrugiere.forgeline.ui.unsendable
import fr.arthurbrugiere.forgeline.ui.withPicture
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

data class IssueDraft(val title: String = "", val body: String = "")

@Singleton
class IssueDrafts @Inject constructor(private val store: DraftStore) {
    constructor() : this(InMemoryDraftStore())

    operator fun get(repo: RepoId): IssueDraft = store.peek(issueDraftKey(repo)).toIssueDraft()

    suspend fun stored(repo: RepoId): IssueDraft = store.read(issueDraftKey(repo)).toIssueDraft()

    fun keep(repo: RepoId, draft: IssueDraft) = store.write(issueDraftKey(repo), Draft(draft.title, draft.body))

    fun comment(ref: IssueRef): String = store.peek(commentDraftKey(ref))?.body.orEmpty()

    suspend fun storedComment(ref: IssueRef): String = store.read(commentDraftKey(ref))?.body.orEmpty()

    fun keepComment(ref: IssueRef, text: String) = store.write(commentDraftKey(ref), Draft(body = text))

    private fun Draft?.toIssueDraft() = this?.let { IssueDraft(it.title, it.body) } ?: IssueDraft()
}

data class NewIssueUiState(
    val repo: RepoId,
    val title: String = "",
    val body: String = "",
    val isSending: Boolean = false,
    val error: ForgeError? = null,
    val created: IssueRef? = null,
    val editing: IssueRef? = null,
    val isPullRequest: Boolean = false,
    val templates: List<IssueTemplate> = emptyList(),
    val pickingTemplate: String? = null,
    val templateError: ForgeError? = null,
    val chooser: IssueChooser = IssueChooser(),
    val labels: List<String> = emptyList(),
    val base: String? = null,
    val baseWas: String? = null,
    val branches: List<String> = emptyList(),
    val form: List<FormField> = emptyList(),
    val answers: List<FormAnswer> = emptyList(),
    val attachesPictures: Boolean = false,
    val isAttaching: Boolean = false,
    val attachError: ForgeError? = null,
) {
    val canAttach: Boolean get() = attachesPictures && !fillsForm && !isSending

    val fillsForm: Boolean get() = form.isNotEmpty()

    val formAnswered: Boolean get() = !fillsForm || formIsAnswered(form, answers)

    val offersBase: Boolean get() = base != null && branches.size > 1

    val offersTemplates: Boolean get() = editing == null && templates.isNotEmpty() && title.isEmpty() && body.isEmpty() && !isSending

    val offersLinks: Boolean get() = editing == null && chooser.links.isNotEmpty() && title.isEmpty() && body.isEmpty() && !isSending

    val canSend: Boolean get() = title.isNotBlank() && formAnswered && !isSending && !isAttaching
}

@HiltViewModel(assistedFactory = NewIssueViewModel.Factory::class)
class NewIssueViewModel @AssistedInject constructor(
    @Assisted private val repo: RepoId,
    private val repository: IssueRepository,
    private val drafts: IssueDrafts,
    @Assisted private val editing: IssueRef? = null,
    suggestions: ReferenceSuggestions = ReferenceSuggestions(),
    private val branches: Branches = Branches(),
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(repo: RepoId, editing: IssueRef?): NewIssueViewModel
    }

    val references = ReferenceTyping(viewModelScope, suggestions, repo)

    private val _state = MutableStateFlow(
        if (editing == null) {
            drafts[repo].let { NewIssueUiState(repo, it.title, it.body) }
        } else {
            val issue = repository.cached(editing)?.issue
            val base = issue?.pullRequest?.baseRef?.takeIf { issue.state == IssueState.OPEN }
            NewIssueUiState(repo, issue?.title.orEmpty(), issue?.body.orEmpty(), editing = editing, isPullRequest = issue?.pullRequest != null, base = base, baseWas = base)
        },
    )
    val state: StateFlow<NewIssueUiState> = _state.asStateFlow()

    init {
        val rule = repository.attachments(repo)
        val attaches = if (editing == null) repository.attachesToRepository(repo) else rule != AttachmentRule.NOBODY
        if (attaches && rule == AttachmentRule.WRITER) {
            viewModelScope.launch {
                val writes = repository.access(repo) >= RepoAccess.WRITE
                _state.update { it.copy(attachesPictures = writes) }
            }
        } else {
            _state.update { it.copy(attachesPictures = attaches) }
        }
        if (editing == null) {
            viewModelScope.launch {
                val templates = (repository.issueTemplates(repo) as? ForgeResult.Success)?.value.orEmpty()
                _state.update { it.copy(templates = templates) }
            }
            viewModelScope.launch {
                val chooser = (repository.issueChooser(repo) as? ForgeResult.Success)?.value ?: return@launch
                _state.update { it.copy(chooser = chooser) }
            }
        }
        if (_state.value.base != null) {
            viewModelScope.launch {
                val listed = (branches(repo) as? ForgeResult.Success)?.value.orEmpty()
                _state.update { it.copy(branches = listed) }
            }
        }
        if (editing == null && _state.value.run { title.isEmpty() && body.isEmpty() }) {
            viewModelScope.launch {
                val kept = drafts.stored(repo)
                _state.update { if (it.title.isEmpty() && it.body.isEmpty()) it.copy(title = kept.title, body = kept.body) else it }
            }
        }
    }

    fun useTemplate(template: IssueTemplate) {
        if (_state.value.pickingTemplate != null) return
        if (template.fields.isNotEmpty()) {
            val answers = startingAnswers(template.fields)
            write {
                it.copy(
                    title = template.title, body = issueFormBody(template.fields, answers), templateError = null, labels = template.labels,
                    form = template.fields, answers = answers,
                )
            }
            return
        }
        val body = template.body
        if (body != null) {
            write { it.copy(title = template.title, body = body, templateError = null, labels = template.labels) }
            return
        }
        _state.update { it.copy(pickingTemplate = template.key, templateError = null) }
        viewModelScope.launch {
            when (val result = repository.issueTemplate(repo, template)) {
                is ForgeResult.Failure -> _state.update { it.copy(pickingTemplate = null, templateError = result.error) }
                is ForgeResult.Success -> {
                    _state.update { it.copy(pickingTemplate = null) }
                    write { it.copy(title = result.value.title, body = result.value.body.orEmpty(), labels = result.value.labels) }
                }
            }
        }
    }

    fun baseChanged(branch: String) = _state.update { it.copy(base = branch, error = null) }

    fun titleChanged(text: String) = write { it.copy(title = text) }

    fun bodyChanged(text: String) = write { it.copy(body = text) }

    fun answer(index: Int, answer: FormAnswer) {
        val state = _state.value
        if (!state.fillsForm || index !in state.form.indices || state.isSending) return
        write { before ->
            val answers = before.answers.toMutableList().also { it[index] = answer }
            before.copy(answers = answers, body = issueFormBody(before.form, answers))
        }
    }

    /** Puts a picture in the description: kept by the conversation when it is edited, or by the repository before a new one exists. */
    fun attach(picture: PickedPicture?) {
        val state = _state.value
        if (state.isAttaching || !state.canAttach) return
        val bytes = picture?.bytes
        if (picture == null || bytes == null) {
            _state.update { it.copy(attachError = picture.unsendable()) }
            return
        }
        _state.update { it.copy(isAttaching = true, attachError = null) }
        viewModelScope.launch {
            val result = if (editing != null) {
                repository.attach(editing, picture.name, picture.mimeType, bytes)
            } else {
                repository.attachToRepository(repo, picture.name, picture.mimeType, bytes)
            }
            when (result) {
                is ForgeResult.Failure -> _state.update { it.copy(isAttaching = false, attachError = result.error) }
                is ForgeResult.Success -> {
                    _state.update { it.copy(isAttaching = false) }
                    write { it.copy(body = withPicture(it.body, result.value)) }
                }
            }
        }
    }

    fun writeAsText() = _state.update { it.copy(form = emptyList(), answers = emptyList()) }

    fun dropLabels() = _state.update { it.copy(labels = emptyList()) }

    private fun write(change: (NewIssueUiState) -> NewIssueUiState) {
        val written = _state.updateAndGet { before ->
            val changed = change(before).copy(error = null)
            if (changed.title.isEmpty() && changed.body.isEmpty()) changed.copy(labels = emptyList()) else changed
        }
        if (editing == null) drafts.keep(repo, IssueDraft(written.title, written.body))
    }

    fun send() {
        val state = _state.value
        if (!state.canSend) return
        _state.update { it.copy(isSending = true, error = null) }
        if (editing != null) {
            viewModelScope.launch {
                val base = state.base
                if (base != null && base != state.baseWas) {
                    when (val moved = repository.setBase(editing, base)) {
                        is ForgeResult.Failure -> {
                            _state.update { it.copy(isSending = false, error = moved.error) }
                            return@launch
                        }
                        is ForgeResult.Success -> _state.update { it.copy(baseWas = base) }
                    }
                }
                when (val result = repository.edit(editing, state.title.trim(), state.body.trim())) {
                    is ForgeResult.Failure -> _state.update { it.copy(isSending = false, error = result.error) }
                    is ForgeResult.Success -> _state.update { it.copy(isSending = false, created = editing) }
                }
            }
            return
        }
        viewModelScope.launch {
            when (val result = repository.create(repo, state.title.trim(), state.body.trim(), state.labels)) {
                is ForgeResult.Failure -> _state.update { it.copy(isSending = false, error = result.error) }
                is ForgeResult.Success -> {
                    drafts.keep(repo, IssueDraft())
                    _state.update { it.copy(isSending = false, created = result.value.ref) }
                }
            }
        }
    }
}
