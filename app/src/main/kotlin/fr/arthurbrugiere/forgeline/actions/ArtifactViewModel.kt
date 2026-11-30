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
    /** The files to read the artifact holds; null until read. */
    val documents: List<ArtifactDocument>? = null,
    val isLoading: Boolean = true,
    val error: ForgeError? = null,
    /** The files to pick from: those no other leads to. */
    val listed: List<ArtifactDocument> = documents.orEmpty().entryPoints(),
    /** The files opened one from another, the last the one shown; empty where the artifact opens. */
    val trail: List<String> = emptyList(),
) {
    /** The file shown: the one opened, or the only one to pick; null while they are listed. */
    val shown: ArtifactDocument? get() = if (trail.isEmpty()) listed.singleOrNull() else documents?.firstOrNull { it.path == trail.last() }
}

/** A run's artifact, read for the report a workflow wrote: GitHub's API can't give the run's summary itself. */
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

    /** Opens [path], from the list or from another page; a page opened before is gone back to. */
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

    /** Back to the page this one was opened from, or to the list. */
    fun selectBack() = _state.update { it.copy(trail = it.trail.dropLast(1)) }
}
