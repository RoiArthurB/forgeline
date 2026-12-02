package fr.arthurbrugiere.forgeline.release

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
import fr.arthurbrugiere.forgeline.core.model.Reaction
import fr.arthurbrugiere.forgeline.core.model.Release
import fr.arthurbrugiere.forgeline.core.model.RepoAccess
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.pull.comparesRefs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ReleaseUiState(
    val repo: RepoId,
    val tag: String,
    val release: Release? = null,
    val isRefreshing: Boolean = false,
    val error: ForgeError? = null,
    val reactions: List<Reaction> = emptyList(),
    val reactionError: ForgeError? = null,
    val previousTag: String? = null,
    val canEdit: Boolean = false,
)

@HiltViewModel(assistedFactory = ReleaseViewModel.Factory::class)
class ReleaseViewModel @AssistedInject constructor(
    @Assisted private val repo: RepoId,
    @Assisted private val tag: String,
    private val repos: RepoRepository,
    private val conversations: IssueRepository,
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(repo: RepoId, tag: String): ReleaseViewModel
    }

    private val _state = MutableStateFlow(ReleaseUiState(repo, tag, repos.cachedRelease(repo, tag)))
    val state: StateFlow<ReleaseUiState> = _state.asStateFlow()

    init {
        if (_state.value.release == null) refresh()
        viewModelScope.launch {
            val offered = repos.releaseReactions(repo.forge)
            _state.update { it.copy(reactions = offered) }
        }
        if (repo.forge.type.comparesRefs) {
            viewModelScope.launch {
                val listed = (repos.releases(repo) as? ForgeResult.Success)?.value.orEmpty().map { it.tag }
                val previous = listed.indexOf(tag).takeIf { it >= 0 }?.let { listed.getOrNull(it + 1) }
                _state.update { it.copy(previousTag = previous) }
            }
        }
        if (repo.forge.type.publishesReleases) {
            viewModelScope.launch {
                val writes = conversations.access(repo) >= RepoAccess.WRITE
                _state.update { it.copy(canEdit = writes) }
            }
        }
        viewModelScope.launch {
            repos.releasesChanged.collect { changed -> if (changed == repo) refresh() }
        }
    }

    fun refresh() {
        _state.update { it.copy(isRefreshing = true, error = null) }
        viewModelScope.launch {
            when (val result = repos.release(repo, tag)) {
                is ForgeResult.Success -> _state.update { it.copy(release = result.value, isRefreshing = false) }
                is ForgeResult.Failure -> _state.update { it.copy(isRefreshing = false, error = result.error) }
            }
        }
    }

    fun errorShown() = _state.update { it.copy(error = null) }

    fun react(reaction: Reaction) {
        if (reaction !in state.value.reactions) return
        viewModelScope.launch {
            when (val result = repos.toggleReleaseReaction(repo, tag, reaction)) {
                is ForgeResult.Success -> _state.update { it.copy(release = it.release?.copy(reactions = result.value)) }
                is ForgeResult.Failure -> _state.update { it.copy(reactionError = result.error) }
            }
        }
    }

    fun reactionErrorShown() = _state.update { it.copy(reactionError = null) }
}
