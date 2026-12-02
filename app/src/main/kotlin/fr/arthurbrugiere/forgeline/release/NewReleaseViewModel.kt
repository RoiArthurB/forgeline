package fr.arthurbrugiere.forgeline.release

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import fr.arthurbrugiere.forgeline.core.data.repo.RepoRepository
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.forge.map
import fr.arthurbrugiere.forgeline.core.model.ForgeType
import fr.arthurbrugiere.forgeline.core.model.Release
import fr.arthurbrugiere.forgeline.core.model.ReleaseDraft
import fr.arthurbrugiere.forgeline.core.model.RepoId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

val ForgeType.publishesReleases: Boolean get() = this == ForgeType.GITHUB || this == ForgeType.GITLAB || this == ForgeType.FORGEJO

val ForgeType.marksPrereleases: Boolean get() = this == ForgeType.GITHUB || this == ForgeType.FORGEJO

data class NewReleaseUiState(
    val repo: RepoId,
    val tag: String = "",
    val target: String = "",
    val name: String = "",
    val notes: String = "",
    val isPrerelease: Boolean = false,
    val isSending: Boolean = false,
    val error: ForgeError? = null,
    val published: String? = null,
    val editing: String? = null,
    val isLoading: Boolean = false,
    val loadError: ForgeError? = null,
    val isDeleting: Boolean = false,
    val deleted: Boolean = false,
) {
    val isEditing: Boolean get() = editing != null

    val canSend: Boolean
        get() = tag.isNotBlank() && !tag.any { it.isWhitespace() } && (isEditing || target.isNotBlank()) &&
            !isSending && !isDeleting && !isLoading && loadError == null && published == null && !deleted
}

@HiltViewModel(assistedFactory = NewReleaseViewModel.Factory::class)
class NewReleaseViewModel @AssistedInject constructor(
    @Assisted private val repo: RepoId,
    @Assisted("target") target: String,
    @Assisted("editing") private val editing: String?,
    private val repos: RepoRepository,
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(repo: RepoId, @Assisted("target") target: String, @Assisted("editing") editing: String?): NewReleaseViewModel
    }

    private val _state = MutableStateFlow(NewReleaseUiState(repo, tag = editing.orEmpty(), target = target, editing = editing))
    val state: StateFlow<NewReleaseUiState> = _state.asStateFlow()

    init {
        if (editing != null) {
            val known = repos.cachedRelease(repo, editing)
            if (known != null) fill(known) else readRelease()
        }
    }

    fun readRelease() {
        val tag = editing ?: return
        _state.update { it.copy(isLoading = true, loadError = null) }
        viewModelScope.launch {
            when (val result = repos.release(repo, tag)) {
                is ForgeResult.Success -> fill(result.value)
                is ForgeResult.Failure -> _state.update { it.copy(isLoading = false, loadError = result.error) }
            }
        }
    }

    private fun fill(release: Release) = _state.update {
        it.copy(name = release.name.orEmpty(), notes = release.body.orEmpty(), isPrerelease = release.isPrerelease, isLoading = false, loadError = null)
    }

    fun tagChanged(tag: String) = _state.update { if (it.isEditing) it else it.copy(tag = tag.trim(), error = null) }

    fun targetChanged(target: String) = _state.update { it.copy(target = target.trim(), error = null) }

    fun nameChanged(name: String) = _state.update { it.copy(name = name, error = null) }

    fun notesChanged(notes: String) = _state.update { it.copy(notes = notes, error = null) }

    fun prereleaseChanged(prerelease: Boolean) = _state.update { it.copy(isPrerelease = prerelease && repo.forge.type.marksPrereleases) }

    fun send() {
        val state = _state.value
        if (!state.canSend) return
        _state.update { it.copy(isSending = true, error = null) }
        viewModelScope.launch {
            val draft = ReleaseDraft(state.tag, state.target, state.name.trim(), state.notes.trim(), state.isPrerelease)
            val result = if (state.isEditing) repos.updateRelease(repo, draft).map { state.tag } else repos.createRelease(repo, draft)
            when (result) {
                is ForgeResult.Success -> _state.update { it.copy(isSending = false, published = result.value) }
                is ForgeResult.Failure -> _state.update { it.copy(isSending = false, error = result.error) }
            }
        }
    }

    fun delete() {
        val state = _state.value
        val tag = state.editing ?: return
        if (state.isSending || state.isDeleting || state.deleted) return
        _state.update { it.copy(isDeleting = true, error = null) }
        viewModelScope.launch {
            when (val result = repos.deleteRelease(repo, tag)) {
                is ForgeResult.Success -> _state.update { it.copy(isDeleting = false, deleted = true) }
                is ForgeResult.Failure -> _state.update { it.copy(isDeleting = false, error = result.error) }
            }
        }
    }
}
