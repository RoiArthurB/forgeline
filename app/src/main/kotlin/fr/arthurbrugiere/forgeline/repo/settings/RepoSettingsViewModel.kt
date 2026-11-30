package fr.arthurbrugiere.forgeline.repo.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import fr.arthurbrugiere.forgeline.core.data.repo.RepoRepository
import fr.arthurbrugiere.forgeline.core.data.repo.RepoSettingsRepository
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.PagesChange
import fr.arthurbrugiere.forgeline.core.model.PagesSite
import fr.arthurbrugiere.forgeline.core.model.RepoDeletion
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.RepoSettings
import fr.arthurbrugiere.forgeline.core.model.RepoSettingsChange
import fr.arthurbrugiere.forgeline.core.model.with
import fr.arthurbrugiere.forgeline.repo.Loadable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class Applied(
    val id: Int,
    val change: RepoSettingsChange? = null,
    val pages: PagesChange? = null,
    val undo: RepoSettingsChange? = null,
    val pagesUndo: PagesChange? = null,
)

data class RepoSettingsUiState(
    val repo: RepoId,
    val settings: RepoSettings? = null,
    val isRefreshing: Boolean = false,
    val error: ForgeError? = null,
    val saving: RepoSettingsChange? = null,
    val refused: ForgeError? = null,
    val saved: Int = 0,
    val applied: Applied? = null,
    val pages: PagesSite? = null,
    val mayDelete: Boolean? = null,
    val working: Boolean = false,
    val renamedTo: RepoId? = null,
    val deleted: RepoDeletion? = null,
    val branches: Loadable<List<String>> = Loadable.Idle,
)

@HiltViewModel(assistedFactory = RepoSettingsViewModel.Factory::class)
class RepoSettingsViewModel @AssistedInject constructor(
    @Assisted private val repo: RepoId,
    private val repository: RepoSettingsRepository,
    private val repos: RepoRepository,
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(repo: RepoId): RepoSettingsViewModel
    }

    private val _state = MutableStateFlow(RepoSettingsUiState(repo))
    val state: StateFlow<RepoSettingsUiState> = _state.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        _state.update { it.copy(isRefreshing = true, error = null) }
        viewModelScope.launch {
            when (val result = repository.settings(repo)) {
                is ForgeResult.Success -> _state.update { it.copy(settings = result.value, isRefreshing = false) }
                is ForgeResult.Failure -> _state.update { it.copy(isRefreshing = false, error = result.error) }
            }
        }
        viewModelScope.launch {
            val pages = (repository.pages(repo) as? ForgeResult.Success)?.value
            _state.update { it.copy(pages = pages ?: it.pages) }
        }
    }

    fun changePages(change: PagesChange, undoable: Boolean = true) {
        val before = _state.value.pages ?: return
        if (busy()) return
        _state.update { it.copy(working = true, refused = null, applied = null) }
        viewModelScope.launch {
            when (val result = repository.changePages(repo, change)) {
                is ForgeResult.Success -> _state.update {
                    val back = (change as? PagesChange.Https)?.let { before.httpsEnforced?.let(PagesChange::Https) }?.takeIf { undoable }
                    it.copy(working = false, pages = result.value, saved = it.saved + 1, applied = Applied(++serial, pages = change, pagesUndo = back))
                }
                is ForgeResult.Failure -> _state.update { it.copy(working = false, refused = result.error) }
            }
        }
    }

    fun change(change: RepoSettingsChange, undoable: Boolean = true) {
        val before = _state.value.settings ?: return
        if (busy() || before.with(change) == before) return
        _state.update { it.copy(settings = before.with(change), saving = change, refused = null, applied = null) }
        viewModelScope.launch {
            when (val result = repository.change(repo, change)) {
                is ForgeResult.Success -> _state.update {
                    it.copy(
                        settings = result.value, saving = null, saved = it.saved + 1,
                        applied = Applied(++serial, change = change, undo = if (undoable) before.undoOf(change) else null),
                    )
                }
                is ForgeResult.Failure -> _state.update { it.copy(settings = before, saving = null, refused = result.error) }
            }
        }
    }

    fun undo() {
        val applied = _state.value.applied ?: return
        _state.update { it.copy(applied = null) }
        applied.undo?.let { change(it, undoable = false) }
        applied.pagesUndo?.let { changePages(it, undoable = false) }
    }

    fun appliedShown() = _state.update { it.copy(applied = null) }

    private var serial = 0

    fun rename(name: String) {
        if (busy() || name.isBlank() || name == repo.name) return
        _state.update { it.copy(working = true, refused = null) }
        viewModelScope.launch {
            when (val result = repository.rename(repo, name.trim())) {
                is ForgeResult.Success -> _state.update { it.copy(working = false, renamedTo = result.value) }
                is ForgeResult.Failure -> _state.update { it.copy(working = false, refused = result.error) }
            }
        }
    }

    fun checkDelete() {
        _state.update { it.copy(mayDelete = null) }
        viewModelScope.launch {
            val allowed = repository.mayDelete(repo)
            _state.update { it.copy(mayDelete = allowed) }
        }
    }

    fun delete() {
        if (busy()) return
        _state.update { it.copy(working = true, refused = null) }
        viewModelScope.launch {
            when (val result = repository.delete(repo)) {
                is ForgeResult.Success -> _state.update { it.copy(working = false, deleted = result.value) }
                is ForgeResult.Failure -> _state.update { it.copy(working = false, refused = result.error) }
            }
        }
    }

    private fun busy() = _state.value.run { working || saving != null || deleted != null }

    fun loadBranches() {
        if (_state.value.branches is Loadable.Loaded || _state.value.branches == Loadable.Loading) return
        _state.update { it.copy(branches = Loadable.Loading) }
        viewModelScope.launch {
            val branches = when (val result = repos.refs(repo)) {
                is ForgeResult.Success -> Loadable.Loaded(result.value.branches)
                is ForgeResult.Failure -> Loadable.Failed(result.error)
            }
            _state.update { it.copy(branches = branches) }
        }
    }

    fun refusalShown() = _state.update { it.copy(refused = null) }

    fun errorShown() = _state.update { it.copy(error = null) }
}

internal fun RepoSettings.undoOf(change: RepoSettingsChange): RepoSettingsChange? = when (change) {
    is RepoSettingsChange.Switch -> switches[change.switch]?.let { RepoSettingsChange.Switch(change.switch, it) }
    is RepoSettingsChange.Style -> mergeStyle?.let { RepoSettingsChange.Style(it) }
    is RepoSettingsChange.DefaultMerge -> defaultMerge?.let { RepoSettingsChange.DefaultMerge(it) }
    is RepoSettingsChange.DefaultBranch -> RepoSettingsChange.DefaultBranch(defaultBranch)
    else -> null
}
