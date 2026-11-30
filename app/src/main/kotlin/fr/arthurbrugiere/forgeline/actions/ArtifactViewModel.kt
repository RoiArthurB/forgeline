package fr.arthurbrugiere.forgeline.actions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import fr.arthurbrugiere.forgeline.core.data.actions.ActionsRepository
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.ArtifactDocument
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.RunArtifact
import fr.arthurbrugiere.forgeline.core.model.entryPoints
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ArtifactUiState(
    val repo: RepoId,
    val runId: Long,
    val artifact: RunArtifact,
    val documents: List<ArtifactDocument>? = null,
    val isLoading: Boolean = true,
    val error: ForgeError? = null,
    val listed: List<ArtifactDocument> = documents.orEmpty().entryPoints(),
    val trail: List<String> = emptyList(),
) {
    val shown: ArtifactDocument? get() = if (trail.isEmpty()) listed.singleOrNull() else documents?.firstOrNull { it.path == trail.last() }
}

@HiltViewModel(assistedFactory = ArtifactViewModel.Factory::class)
class ArtifactViewModel @AssistedInject constructor(
    @Assisted private val repo: RepoId,
    @Assisted private val runId: Long,
    @Assisted private val artifact: RunArtifact,
    private val actions: ActionsRepository,
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(repo: RepoId, runId: Long, artifact: RunArtifact): ArtifactViewModel
    }

    private val _state = MutableStateFlow(ArtifactUiState(repo, runId, artifact))
    val state: StateFlow<ArtifactUiState> = _state.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        _state.update { it.copy(isLoading = true, error = null) }
        viewModelScope.launch {
            val result = actions.artifactDocuments(repo, artifact)
            val read = (result as? ForgeResult.Success)?.value
            val listed = read?.entryPoints()
            _state.update {
                it.copy(
                    isLoading = false,
                    documents = read ?: it.documents,
                    listed = listed ?: it.listed,
                    error = (result as? ForgeResult.Failure)?.error,
                )
            }
        }
    }

    fun select(path: String) = _state.update { state ->
        val opened = state.trail.indexOf(path)
        state.copy(
            trail = when {
                state.listed.singleOrNull()?.path == path -> emptyList()
                opened >= 0 -> state.trail.take(opened + 1)
                else -> state.trail + path
            },
        )
    }

    fun selectBack() = _state.update { it.copy(trail = it.trail.dropLast(1)) }
}
