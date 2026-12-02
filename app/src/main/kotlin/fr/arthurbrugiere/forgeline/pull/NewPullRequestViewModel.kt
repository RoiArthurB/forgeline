package fr.arthurbrugiere.forgeline.pull

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import fr.arthurbrugiere.forgeline.core.data.pull.PullRequestRepository
import fr.arthurbrugiere.forgeline.core.data.repo.RepoRepository
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.IssueRef
import fr.arthurbrugiere.forgeline.core.model.IssueTemplate
import fr.arthurbrugiere.forgeline.core.model.NewPullRequest
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.issue.MentionPeople
import fr.arthurbrugiere.forgeline.issue.MentionTyping
import fr.arthurbrugiere.forgeline.repo.Loadable
import fr.arthurbrugiere.forgeline.ui.PickedPicture
import fr.arthurbrugiere.forgeline.ui.unsendable
import fr.arthurbrugiere.forgeline.ui.withPicture
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class NewPullRequestUiState(
    val repo: RepoId,
    val branches: Loadable<List<String>> = Loadable.Loading,
    val base: String? = null,
    val head: String? = null,
    val title: String = "",
    val body: String = "",
    val draft: Boolean = false,
    val isSending: Boolean = false,
    val error: ForgeError? = null,
    val created: IssueRef? = null,
    val templates: List<IssueTemplate> = emptyList(),
    val pickingTemplate: String? = null,
    val templateError: ForgeError? = null,
    val template: String? = null,
    val templateSource: String? = null,
    val templateText: String? = null,
    val attachesPictures: Boolean = false,
    val isAttaching: Boolean = false,
    val attachError: ForgeError? = null,
) {
    val canSend: Boolean get() = !isSending && !isAttaching && title.isNotBlank() && base != null && head != null && head != base

    val canAttach: Boolean get() = attachesPictures && !isSending

    val bodyIsTemplate: Boolean get() = body.isEmpty() || body == templateText

    val offersTemplates: Boolean get() = templates.size > 1 && bodyIsTemplate && !isSending
}

@HiltViewModel(assistedFactory = NewPullRequestViewModel.Factory::class)
class NewPullRequestViewModel @AssistedInject constructor(
    @Assisted private val repo: RepoId,
    @Assisted("head") head: String?,
    @Assisted("base") base: String?,
    @Assisted("title") title: String?,
    private val repos: RepoRepository,
    private val pulls: PullRequestRepository,
    mentionPeople: MentionPeople = MentionPeople(),
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(repo: RepoId, @Assisted("head") head: String?, @Assisted("base") base: String?, @Assisted("title") title: String?): NewPullRequestViewModel
    }

    val mentions = MentionTyping(viewModelScope, mentionPeople, repo)

    private val _state = MutableStateFlow(NewPullRequestUiState(repo, base = base, head = head, title = title.orEmpty()))
    val state: StateFlow<NewPullRequestUiState> = _state.asStateFlow()

    init {
        loadBranches()
        viewModelScope.launch {
            val attaches = pulls.attachesPictures(repo)
            _state.update { it.copy(attachesPictures = attaches) }
        }
    }

    fun loadBranches() {
        _state.update { it.copy(branches = Loadable.Loading) }
        viewModelScope.launch {
            when (val result = repos.refs(repo)) {
                is ForgeResult.Failure -> _state.update { it.copy(branches = Loadable.Failed(result.error)) }
                is ForgeResult.Success -> {
                    val default = repos.observe(repo).first().details?.defaultBranch?.takeIf { it in result.value.branches }
                    val branches = listOfNotNull(default) + (result.value.branches - setOfNotNull(default))
                    _state.update { it.copy(branches = Loadable.Loaded(branches), base = it.base ?: default ?: branches.firstOrNull()) }
                    (_state.value.base ?: default ?: branches.firstOrNull())?.let(::loadTemplates)
                }
            }
        }
    }

    private var templatesAsked = false

    private fun loadTemplates(branch: String) {
        if (templatesAsked) return
        templatesAsked = true
        viewModelScope.launch {
            val templates = (pulls.templates(repo, branch) as? ForgeResult.Success)?.value.orEmpty()
            _state.update { it.copy(templates = templates) }
            val default = templates.singleOrNull() ?: templates.firstOrNull { it.key.substringAfterLast('/').substringBeforeLast('.').lowercase() in DEFAULT_TEMPLATES }
            if (default != null && _state.value.body.isEmpty()) useTemplate(default)
        }
    }

    fun useTemplate(template: IssueTemplate) {
        if (_state.value.pickingTemplate != null) return
        template.body?.let { return fill(template.key, it) }
        _state.update { it.copy(pickingTemplate = template.key, templateError = null) }
        viewModelScope.launch {
            when (val result = pulls.template(repo, template)) {
                is ForgeResult.Failure -> _state.update { it.copy(pickingTemplate = null, templateError = result.error) }
                is ForgeResult.Success -> {
                    _state.update { it.copy(pickingTemplate = null) }
                    fill(template.key, result.value.body.orEmpty())
                }
            }
        }
    }

    private fun fill(key: String, source: String) = _state.update {
        if (!it.bodyIsTemplate) return@update it
        val text = withBranches(source, it.head, it.base)
        it.copy(body = text, template = key, templateSource = source, templateText = text, templateError = null)
    }

    private fun NewPullRequestUiState.branchesPicked(): NewPullRequestUiState {
        val source = templateSource ?: return this
        if (body != templateText) return this
        val text = withBranches(source, head, base)
        return copy(body = text, templateText = text)
    }

    fun baseChanged(branch: String) = _state.update { it.copy(base = branch).branchesPicked() }

    fun headChanged(branch: String) = _state.update {
        it.copy(head = branch, title = it.title.ifBlank { branch.substringAfterLast('/').replace('-', ' ').replace('_', ' ').replaceFirstChar(Char::uppercase) })
            .branchesPicked()
    }

    fun titleChanged(title: String) = _state.update { it.copy(title = title) }

    fun bodyChanged(body: String) = _state.update { it.copy(body = body) }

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
            when (val result = pulls.attachPicture(repo, picture.name, picture.mimeType, bytes)) {
                is ForgeResult.Failure -> _state.update { it.copy(isAttaching = false, attachError = result.error) }
                is ForgeResult.Success -> _state.update { it.copy(isAttaching = false, body = withPicture(it.body, result.value)) }
            }
        }
    }

    fun draftChanged(draft: Boolean) = _state.update { it.copy(draft = draft) }

    fun send() {
        val current = _state.value
        if (!current.canSend) return
        _state.update { it.copy(isSending = true, error = null) }
        viewModelScope.launch {
            val request = NewPullRequest(current.title.trim(), current.body.trim(), head = current.head!!, base = current.base!!, draft = current.draft)
            when (val result = pulls.create(repo, request)) {
                is ForgeResult.Failure -> _state.update { it.copy(isSending = false, error = result.error) }
                is ForgeResult.Success -> _state.update { it.copy(isSending = false, created = result.value) }
            }
        }
    }
}

private val DEFAULT_TEMPLATES = setOf("pull_request_template", "default")

internal fun withBranches(template: String, head: String?, base: String?): String = template
    .replace("%{source_branch}", head.orEmpty())
    .replace("%{target_branch}", base.orEmpty())
    .replace(Regex("""%\{(all_commits|co_authored_by|first_commit|first_multiline_commit)}"""), "")
