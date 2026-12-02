package fr.arthurbrugiere.forgeline.user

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
import fr.arthurbrugiere.forgeline.core.model.Relation
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.UserSummary
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PeopleUiState(
    val login: String,
    val relation: Relation,
    val forge: ForgeInstance = ForgeInstance.GitHub,
    val people: List<UserSummary> = emptyList(),
    val nextPage: Int? = 1,
    val isLoading: Boolean = true,
    val error: ForgeError? = null,
    val repo: RepoId? = null,
) {
    val hasMore: Boolean get() = nextPage != null
}

@HiltViewModel(assistedFactory = PeopleViewModel.Factory::class)
class PeopleViewModel @AssistedInject constructor(
    @Assisted private val forge: ForgeInstance,
    @Assisted private val login: String,
    @Assisted private val relation: Relation,
    private val repository: UserRepository,
    @Assisted private val repo: RepoId? = null,
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(forge: ForgeInstance, login: String, relation: Relation, repo: RepoId?): PeopleViewModel
    }

    private val _state = MutableStateFlow(PeopleUiState(login, relation, forge, repo = repo))
    val state: StateFlow<PeopleUiState> = _state.asStateFlow()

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
            val asked = if (repo != null) repository.repoPeople(repo, relation, page) else repository.people(forge, login, relation, page)
            when (val result = asked) {
                is ForgeResult.Success -> _state.update { state ->
                    val known = state.people.mapTo(HashSet()) { it.login.lowercase() }
                    state.copy(
                        people = state.people + result.value.people.filter { known.add(it.login.lowercase()) },
                        nextPage = result.value.nextPage?.takeIf { it > page && result.value.people.isNotEmpty() },
                        isLoading = false,
                    )
                }
                is ForgeResult.Failure -> _state.update { it.copy(isLoading = false, error = result.error) }
            }
        }
    }
}
