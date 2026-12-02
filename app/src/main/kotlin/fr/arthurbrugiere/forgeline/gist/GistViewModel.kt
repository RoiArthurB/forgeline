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
import fr.arthurbrugiere.forgeline.core.model.Gist
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class GistUiState(
    val id: String,
    val forge: ForgeInstance = ForgeInstance.GitHub,
    val gist: Gist? = null,
    val file: Int = 0,
    val isLoading: Boolean = true,
    val error: ForgeError? = null,
) {
    val webUrl: String get() = gist?.webUrl ?: "https://gist.github.com/$id"
}

@HiltViewModel(assistedFactory = GistViewModel.Factory::class)
class GistViewModel @AssistedInject constructor(
    @Assisted private val forge: ForgeInstance,
    @Assisted private val id: String,
    private val repository: UserRepository,
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(forge: ForgeInstance, id: String): GistViewModel
    }

    private val _state = MutableStateFlow(GistUiState(id, forge))
    val state: StateFlow<GistUiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        _state.update { it.copy(isLoading = true, error = null) }
        viewModelScope.launch {
            when (val result = repository.gist(forge, id)) {
                is ForgeResult.Success -> _state.update { it.copy(gist = result.value, isLoading = false, file = it.file.coerceIn(0, (result.value.files.size - 1).coerceAtLeast(0))) }
                is ForgeResult.Failure -> _state.update { it.copy(isLoading = false, error = result.error) }
            }
        }
    }

    fun selectFile(index: Int) = _state.update { state -> if (index in state.gist?.files.orEmpty().indices) state.copy(file = index) else state }
}
