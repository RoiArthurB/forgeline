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
import fr.arthurbrugiere.forgeline.core.model.ForgeType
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
) {
    val canSend: Boolean get() = tag.isNotBlank() && !tag.any { it.isWhitespace() } && target.isNotBlank() && !isSending && published == null
}

@HiltViewModel(assistedFactory = NewReleaseViewModel.Factory::class)
class NewReleaseViewModel @AssistedInject constructor(
    @Assisted private val repo: RepoId,
    @Assisted target: String,
    private val repos: RepoRepository,
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(repo: RepoId, target: String): NewReleaseViewModel
    }

    private val _state = MutableStateFlow(NewReleaseUiState(repo, target = target))
    val state: StateFlow<NewReleaseUiState> = _state.asStateFlow()

    fun tagChanged(tag: String) = _state.update { it.copy(tag = tag.trim(), error = null) }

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
            when (val result = repos.createRelease(repo, draft)) {
                is ForgeResult.Success -> _state.update { it.copy(isSending = false, published = result.value) }
                is ForgeResult.Failure -> _state.update { it.copy(isSending = false, error = result.error) }
            }
        }
    }
}
