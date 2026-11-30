package fr.arthurbrugiere.forgeline.wiki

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
import fr.arthurbrugiere.forgeline.core.model.WikiPage
import fr.arthurbrugiere.forgeline.core.model.WikiPageSummary
import fr.arthurbrugiere.forgeline.core.model.wikiBaseUrl
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class WikiUiState(
    val repo: RepoId,
    val key: String,
    val page: WikiPage? = null,
    val pages: List<WikiPageSummary>? = null,
    val isLoading: Boolean = true,
    val error: ForgeError? = null,
) {
    val webUrl: String get() = page?.webUrl ?: "${repo.wikiBaseUrl}$key"
}

@HiltViewModel(assistedFactory = WikiViewModel.Factory::class)
class WikiViewModel @AssistedInject constructor(
    @Assisted private val repo: RepoId,
    @Assisted page: String?,
    private val repos: RepoRepository,
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(repo: RepoId, page: String?): WikiViewModel
    }

    private val _state = MutableStateFlow(WikiUiState(repo, page ?: repos.wikiHome(repo.forge)))
    val state: StateFlow<WikiUiState> = _state.asStateFlow()

    init {
        refresh()
        viewModelScope.launch {
            val pages = (repos.wikiPages(repo) as? ForgeResult.Success)?.value
            _state.update { it.copy(pages = pages) }
        }
    }

    fun refresh() {
        _state.update { it.copy(isLoading = true, error = null) }
        viewModelScope.launch {
            val result = repos.wikiPage(repo, state.value.key)
            _state.update {
                when (result) {
                    is ForgeResult.Success -> it.copy(page = result.value, isLoading = false)
                    is ForgeResult.Failure -> it.copy(isLoading = false, error = result.error)
                }
            }
        }
    }

    fun errorShown() = _state.update { it.copy(error = null) }
}
