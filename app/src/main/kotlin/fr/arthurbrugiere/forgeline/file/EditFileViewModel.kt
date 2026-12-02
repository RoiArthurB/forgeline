package fr.arthurbrugiere.forgeline.file

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import fr.arthurbrugiere.forgeline.core.data.repo.RepoRepository
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.FileChange
import fr.arthurbrugiere.forgeline.core.model.ForgeType
import fr.arthurbrugiere.forgeline.repo.Loadable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

val ForgeType.editsFiles: Boolean get() = this == ForgeType.GITHUB || this == ForgeType.GITLAB || speaksForgejo

data class EditFileUiState(
    val target: FileTarget,
    val original: Loadable<String> = Loadable.Loading,
    val text: String = "",
    val message: String = "",
    val toNewBranch: Boolean = false,
    val newBranch: String = suggestedBranch(target.name),
    val isSending: Boolean = false,
    val error: ForgeError? = null,
    val committed: FileChange? = null,
) {
    val defaultMessage: String get() = "Update ${target.name}"

    val isChanged: Boolean get() = (original as? Loadable.Loaded)?.value?.let { it != text } == true

    val branchIsValid: Boolean get() = !toNewBranch || (newBranch.isValidBranch() && newBranch != target.ref)

    val canSend: Boolean get() = isChanged && !isSending && branchIsValid
}

@HiltViewModel(assistedFactory = EditFileViewModel.Factory::class)
class EditFileViewModel @AssistedInject constructor(
    @Assisted private val target: FileTarget,
    private val repos: RepoRepository,
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(target: FileTarget): EditFileViewModel
    }

    private val _state = MutableStateFlow(EditFileUiState(target))
    val state: StateFlow<EditFileUiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        _state.update { it.copy(original = Loadable.Loading) }
        viewModelScope.launch {
            when (val result = repos.fileText(target.id, target.path, target.ref)) {
                is ForgeResult.Failure -> _state.update { it.copy(original = Loadable.Failed(result.error)) }
                is ForgeResult.Success -> _state.update { it.copy(original = Loadable.Loaded(result.value), text = result.value) }
            }
        }
    }

    fun textChanged(text: String) = _state.update { it.copy(text = text) }

    fun messageChanged(message: String) = _state.update { it.copy(message = message) }

    fun newBranchChosen(toNewBranch: Boolean) = _state.update { it.copy(toNewBranch = toNewBranch, error = null) }

    fun newBranchChanged(branch: String) = _state.update { it.copy(newBranch = branch.replace(' ', '-'), error = null) }

    fun send() {
        val current = _state.value
        if (!current.canSend) return
        val change = FileChange(
            path = target.path,
            branch = if (current.toNewBranch) current.newBranch.trim() else target.ref,
            text = current.text,
            message = current.message.trim().ifEmpty { current.defaultMessage },
            fromBranch = target.ref.takeIf { current.toNewBranch },
        )
        _state.update { it.copy(isSending = true, error = null) }
        viewModelScope.launch {
            when (val result = repos.commitFile(target.id, change)) {
                is ForgeResult.Failure -> _state.update { it.copy(isSending = false, error = result.error) }
                is ForgeResult.Success -> _state.update { it.copy(isSending = false, committed = change) }
            }
        }
    }
}

internal fun suggestedBranch(name: String): String =
    "edit-" + name.substringBeforeLast('.').lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifEmpty { "file" }

private val forbiddenInBranch = Regex("""[\s~^:?*\[\\]|\.\.|@\{|//""")

internal fun String.isValidBranch(): Boolean {
    val name = trim()
    return name.isNotEmpty() && !forbiddenInBranch.containsMatchIn(name) && !name.startsWith('/') && !name.endsWith('/') &&
        !name.startsWith('-') && !name.endsWith('.') && !name.endsWith(".lock") && name != "@"
}
