package fr.arthurbrugiere.forgeline.file

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import fr.arthurbrugiere.forgeline.core.data.issue.IssueRepository
import fr.arthurbrugiere.forgeline.core.data.pull.PullRequestRepository
import fr.arthurbrugiere.forgeline.core.data.repo.RepoRepository
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.markdown.CodeHighlighter
import fr.arthurbrugiere.forgeline.core.markdown.ReadmeContext
import fr.arthurbrugiere.forgeline.core.model.RepoAccess
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.repo.Loadable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class FileTarget(val id: RepoId, val path: String, val ref: String) {
    val name: String get() = path.substringAfterLast('/')
}

sealed interface FileContent {
    data class Text(val text: String) : FileContent

    data class Picture(val url: String) : FileContent

    data object Binary : FileContent
}

private val pictureExtensions = setOf("png", "jpg", "jpeg", "gif", "webp", "bmp", "svg", "avif", "ico")

fun isPicture(name: String): Boolean = name.substringAfterLast('.', "").lowercase() in pictureExtensions

data class FileUiState(
    val target: FileTarget,
    val content: Loadable<FileContent> = Loadable.Loading,
    val webUrl: String,
    val readmeContext: ReadmeContext,
    val canBlame: Boolean = false,
    val hasHistory: Boolean = true,
    val canEdit: Boolean = false,
    val notebook: Notebook? = null,
    val showSource: Boolean = false,
)

@HiltViewModel(assistedFactory = FileViewModel.Factory::class)
class FileViewModel @AssistedInject constructor(
    @Assisted private val target: FileTarget,
    private val repos: RepoRepository,
    pulls: PullRequestRepository,
    private val conversations: IssueRepository,
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(target: FileTarget): FileViewModel
    }

    private val _state = MutableStateFlow(
        FileUiState(
            target = target,
            webUrl = repos.blobBaseUrl(target.id, target.ref) + target.path,
            canBlame = pulls.supportsBlame(target.id.forge),
            hasHistory = repos.hasPathHistory(target.id.forge),
            readmeContext = ReadmeContext(
                rawBaseUrl = repos.rawBaseUrl(target.id, target.ref),
                blobBaseUrl = repos.blobBaseUrl(target.id, target.ref),
                directory = target.path.substringBeforeLast('/', missingDelimiterValue = "").let { if (it.isEmpty()) "" else "$it/" },
            ),
        ),
    )
    val state: StateFlow<FileUiState> = _state.asStateFlow()

    init {
        load()
        if (target.id.forge.type.editsFiles && !isPicture(target.name)) {
            viewModelScope.launch {
                val writes = conversations.access(target.id) >= RepoAccess.WRITE
                val onBranch = writes && (repos.refs(target.id) as? ForgeResult.Success)?.value?.branches?.contains(target.ref) == true
                _state.update { it.copy(canEdit = onBranch) }
            }
            viewModelScope.launch {
                repos.fileCommits.collect { (id, change) ->
                    if (id == target.id && change.path == target.path && change.branch == target.ref) {
                        _state.update { it.copy(content = Loadable.Loaded(FileContent.Text(change.text)), notebook = notebookOf(change.text)) }
                    }
                }
            }
        }
    }

    fun retry() = load()

    fun toggleSource() = _state.update { it.copy(showSource = !it.showSource) }

    private fun notebookOf(text: String): Notebook? = if (Notebooks.isNotebook(target.path)) Notebooks.parse(text) else null

    private fun load() {
        if (isPicture(target.name)) {
            _state.update { it.copy(content = Loadable.Loaded(FileContent.Picture(it.readmeContext.rawBaseUrl + encodedPath(target.path)))) }
            return
        }
        _state.update { it.copy(content = Loadable.Loading) }
        viewModelScope.launch {
            val result = repos.fileText(target.id, target.path, target.ref)
            val content = when (result) {
                is ForgeResult.Failure -> Loadable.Failed(result.error)
                is ForgeResult.Success -> Loadable.Loaded(
                    if (CodeHighlighter.isBinary(result.value)) FileContent.Binary else FileContent.Text(result.value),
                )
            }
            val notebook = (content as? Loadable.Loaded)?.value?.let { it as? FileContent.Text }?.let { notebookOf(it.text) }
            _state.update { it.copy(content = content, notebook = notebook) }
        }
    }
}

private fun encodedPath(path: String): String =
    path.split('/').joinToString("/") { java.net.URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
