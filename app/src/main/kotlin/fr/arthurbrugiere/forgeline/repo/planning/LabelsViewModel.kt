package fr.arthurbrugiere.forgeline.repo.planning

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import fr.arthurbrugiere.forgeline.core.data.issue.PlanningRepository
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.LabelDraft
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.RepoLabel
import fr.arthurbrugiere.forgeline.repo.Loadable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LabelsUiState(
    val repo: RepoId,
    val labels: Loadable<List<RepoLabel>> = Loadable.Loading,
    val describes: Boolean = true,
    val mayEdit: Boolean = false,
    val working: Boolean = false,
    val refused: ForgeError? = null,
    val done: Int = 0,
    val deleted: String? = null,
)

@HiltViewModel(assistedFactory = LabelsViewModel.Factory::class)
class LabelsViewModel @AssistedInject constructor(
    @Assisted private val repo: RepoId,
    private val planning: PlanningRepository,
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(repo: RepoId): LabelsViewModel
    }

    private val _state = MutableStateFlow(LabelsUiState(repo, describes = planning.describesLabels(repo.forge)))
    val state: StateFlow<LabelsUiState> = _state.asStateFlow()

    init {
        refresh()
        viewModelScope.launch {
            val may = planning.mayManage(repo)
            _state.update { it.copy(mayEdit = may) }
        }
    }

    fun refresh() {
        _state.update { it.copy(labels = (it.labels as? Loadable.Loaded) ?: Loadable.Loading) }
        viewModelScope.launch {
            val labels = when (val result = planning.labels(repo)) {
                is ForgeResult.Success -> Loadable.Loaded(result.value.sortedBy { it.name.lowercase() })
                is ForgeResult.Failure -> Loadable.Failed(result.error)
            }
            _state.update { it.copy(labels = labels) }
        }
    }

    fun save(editing: RepoLabel?, draft: LabelDraft) {
        if (_state.value.working || !draft.isValid) return
        work(
            call = { if (editing == null) planning.createLabel(repo, draft) else planning.updateLabel(repo, editing, draft) },
            apply = { labels, saved -> (labels.filterNot { it.id == editing?.id } + saved).sortedBy { it.name.lowercase() } },
        )
    }

    fun delete(label: RepoLabel) {
        if (_state.value.working) return
        work(
            call = { planning.deleteLabel(repo, label) },
            apply = { labels, _ -> labels.filterNot { it.id == label.id } },
            deleted = label.name,
        )
    }

    private fun <T> work(call: suspend () -> ForgeResult<T>, apply: (List<RepoLabel>, T) -> List<RepoLabel>, deleted: String? = null) {
        _state.update { it.copy(working = true, refused = null, deleted = null) }
        viewModelScope.launch {
            when (val result = call()) {
                is ForgeResult.Success -> _state.update { current ->
                    val labels = (current.labels as? Loadable.Loaded)?.value.orEmpty()
                    current.copy(labels = Loadable.Loaded(apply(labels, result.value)), working = false, done = current.done + 1, deleted = deleted)
                }
                is ForgeResult.Failure -> _state.update { it.copy(working = false, refused = result.error) }
            }
        }
    }

    fun refusalShown() = _state.update { it.copy(refused = null) }

    fun deletedShown() = _state.update { it.copy(deleted = null) }
}
