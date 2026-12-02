package fr.arthurbrugiere.forgeline.gist

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import fr.arthurbrugiere.forgeline.core.data.user.UserRepository
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.ForgeType
import fr.arthurbrugiere.forgeline.core.model.GistSummary
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

val ForgeType.listsGists: Boolean get() = this == ForgeType.GITHUB

data class GistsUiState(
    val login: String,
    val forge: ForgeInstance = ForgeInstance.GitHub,
    val gists: List<GistSummary> = emptyList(),
    val nextPage: Int? = 1,
    val isLoading: Boolean = true,
    val error: ForgeError? = null,
) {
    val hasMore: Boolean get() = nextPage != null
}

@HiltViewModel(assistedFactory = GistsViewModel.Factory::class)
class GistsViewModel @AssistedInject constructor(
    @Assisted private val forge: ForgeInstance,
    @Assisted private val login: String,
    private val repository: UserRepository,
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(forge: ForgeInstance, login: String): GistsViewModel
    }

    private val _state = MutableStateFlow(GistsUiState(login, forge))
    val state: StateFlow<GistsUiState> = _state.asStateFlow()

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
            when (val result = repository.gists(forge, login, page)) {
                is ForgeResult.Success -> _state.update { state ->
                    val known = state.gists.mapTo(HashSet()) { it.id }
                    state.copy(
                        gists = state.gists + result.value.gists.filter { known.add(it.id) },
                        nextPage = result.value.nextPage?.takeIf { it > page && result.value.gists.isNotEmpty() },
                        isLoading = false,
                    )
                }
                is ForgeResult.Failure -> _state.update { it.copy(isLoading = false, error = result.error) }
            }
        }
    }
}
