package fr.arthurbrugiere.forgeline.repo

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import fr.arthurbrugiere.forgeline.core.data.repo.RepoRepository
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.RepoSummary
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ForksUiState(
    val repo: RepoId,
    val forks: List<RepoSummary> = emptyList(),
    val nextPage: Int? = 1,
    val isLoading: Boolean = true,
    val error: ForgeError? = null,
) {
    val hasMore: Boolean get() = nextPage != null
}

@HiltViewModel(assistedFactory = ForksViewModel.Factory::class)
class ForksViewModel @AssistedInject constructor(
    @Assisted private val repo: RepoId,
    private val repository: RepoRepository,
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(repo: RepoId): ForksViewModel
    }

    private val _state = MutableStateFlow(ForksUiState(repo))
    val state: StateFlow<ForksUiState> = _state.asStateFlow()

    private var loading: Job? = null

    init {
        load()
    }

    fun loadMore() {
        val current = _state.value
        if (current.hasMore && current.error == null) load()
    }

    fun retry() = load()

    private fun load() {
        if (loading?.isActive == true) return
        val page = _state.value.nextPage ?: return
        _state.update { it.copy(isLoading = true, error = null) }
        loading = viewModelScope.launch {
            when (val result = repository.forks(repo, page)) {
                is ForgeResult.Success -> _state.update { state ->
                    val known = state.forks.mapTo(HashSet()) { it.id.key }
                    state.copy(
                        forks = state.forks + result.value.repos.filter { known.add(it.id.key) },
                        nextPage = result.value.nextPage?.takeIf { it > page && result.value.repos.isNotEmpty() },
                        isLoading = false,
                    )
                }
                is ForgeResult.Failure -> _state.update { it.copy(isLoading = false, error = result.error) }
            }
        }
    }
}
