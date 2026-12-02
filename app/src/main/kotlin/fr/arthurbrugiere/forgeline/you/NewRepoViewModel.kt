package fr.arthurbrugiere.forgeline.you

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import fr.arthurbrugiere.forgeline.core.data.star.StarRepository
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.NewRepo
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.RepoLicense
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class NewRepoUiState(
    val forge: ForgeInstance? = null,
    val name: String = "",
    val description: String = "",
    val isPrivate: Boolean = false,
    val withReadme: Boolean = true,
    val license: RepoLicense? = null,
    val isSending: Boolean = false,
    val error: ForgeError? = null,
    val created: RepoId? = null,
) {
    val nameIsValid: Boolean get() = isValidRepoName(name.trim())

    val nameIsWrong: Boolean get() = name.isNotBlank() && !nameIsValid

    val offersLicenses: Boolean get() = forge?.type?.offersLicenses == true

    val canSend: Boolean get() = forge != null && nameIsValid && !isSending && created == null
}

fun isValidRepoName(name: String): Boolean = name.isNotEmpty() && name.length <= 100 && name != "." && name != ".." && name.all { (it.isLetterOrDigit() && it.code < 128) || it in "._-" }

@HiltViewModel
class NewRepoViewModel @Inject constructor(private val stars: StarRepository) : ViewModel() {
    private val _state = MutableStateFlow(NewRepoUiState())
    val state: StateFlow<NewRepoUiState> = _state.asStateFlow()

    fun offer(forges: List<ForgeInstance>) = _state.update { state ->
        if (state.forge in forges) state else state.copy(forge = forges.firstOrNull(), license = state.license.takeIf { forges.firstOrNull()?.type?.offersLicenses == true })
    }

    fun forgeChanged(forge: ForgeInstance) = edit { it.copy(forge = forge, license = it.license.takeIf { forge.type.offersLicenses }) }

    fun nameChanged(text: String) = edit { it.copy(name = text) }

    fun descriptionChanged(text: String) = edit { it.copy(description = text) }

    fun privateChanged(isPrivate: Boolean) = edit { it.copy(isPrivate = isPrivate) }

    fun readmeChanged(withReadme: Boolean) = edit { it.copy(withReadme = withReadme) }

    fun licenseChanged(license: RepoLicense?) = edit { it.copy(license = license.takeIf { _ -> it.offersLicenses }) }

    private fun edit(change: (NewRepoUiState) -> NewRepoUiState) = _state.update { if (it.isSending) it else change(it).copy(error = null) }

    fun send() {
        val state = _state.value
        val forge = state.forge ?: return
        if (!state.canSend) return
        _state.update { it.copy(isSending = true, error = null) }
        viewModelScope.launch {
            val repo = NewRepo(state.name.trim(), state.description.trim(), state.isPrivate, state.withReadme, state.license)
            when (val result = stars.createRepo(forge, repo)) {
                is ForgeResult.Failure -> _state.update { it.copy(isSending = false, error = result.error) }
                is ForgeResult.Success -> _state.update { it.copy(isSending = false, created = result.value) }
            }
        }
    }
}
