package fr.arthurbrugiere.forgeline.owner

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import fr.arthurbrugiere.forgeline.core.data.user.MemberChange
import fr.arthurbrugiere.forgeline.core.data.user.OwnerSettingsRepository
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.OrgMembers
import fr.arthurbrugiere.forgeline.core.model.Owner
import fr.arthurbrugiere.forgeline.core.model.OwnerSettings
import fr.arthurbrugiere.forgeline.core.model.OwnerSettingsChange
import fr.arthurbrugiere.forgeline.core.model.RepoDeletion
import fr.arthurbrugiere.forgeline.core.model.UserSummary
import fr.arthurbrugiere.forgeline.core.model.with
import fr.arthurbrugiere.forgeline.repo.Loadable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class OwnerApplied(val id: Int, val change: OwnerSettingsChange, val undo: OwnerSettingsChange? = null)

data class OwnerSettingsUiState(
    val forge: ForgeInstance,
    val login: String,
    val owner: Owner,
    val settings: OwnerSettings? = null,
    val isRefreshing: Boolean = false,
    val error: ForgeError? = null,
    val saving: OwnerSettingsChange? = null,
    val refused: ForgeError? = null,
    val saved: Int = 0,
    val applied: OwnerApplied? = null,
    val blocksSupported: Boolean = false,
    val blocked: Loadable<List<UserSummary>> = Loadable.Idle,
    val membersSupported: Boolean = false,
    val members: Loadable<OrgMembers> = Loadable.Idle,
    val membersWorking: Boolean = false,
    val avatarSupported: Boolean = false,
    val avatarRemovable: Boolean = false,
    val pictureWorking: Boolean = false,
    val pictureChanged: Int = 0,
    val renames: Boolean = false,
    val deletes: Boolean = false,
    val working: Boolean = false,
    val renamedTo: String? = null,
    val deleted: RepoDeletion? = null,
)

@HiltViewModel(assistedFactory = OwnerSettingsViewModel.Factory::class)
class OwnerSettingsViewModel @AssistedInject constructor(
    @Assisted private val forge: ForgeInstance,
    @Assisted private val login: String,
    @Assisted organization: Boolean,
    private val repository: OwnerSettingsRepository,
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(forge: ForgeInstance, login: String, organization: Boolean): OwnerSettingsViewModel
    }

    private val owner: Owner = if (organization) Owner.Organization(login) else Owner.Me

    private val _state = MutableStateFlow(
        OwnerSettingsUiState(
            forge, login, owner, blocksSupported = repository.blocksSupported(forge, owner),
            membersSupported = organization && repository.membersSupported(forge),
            renames = organization && repository.renamesOrganizations(forge),
            deletes = organization && repository.deletesOrganizations(forge),
            avatarSupported = repository.avatarSupported(forge, if (organization) Owner.Organization(login) else Owner.Me),
            avatarRemovable = repository.avatarRemovable(forge, if (organization) Owner.Organization(login) else Owner.Me),
        ),
    )
    val state: StateFlow<OwnerSettingsUiState> = _state.asStateFlow()

    private var serial = 0

    init {
        refresh()
    }

    fun refresh() {
        _state.update { it.copy(isRefreshing = true, error = null) }
        viewModelScope.launch {
            when (val result = repository.settings(forge, owner)) {
                is ForgeResult.Success -> _state.update { it.copy(settings = result.value, isRefreshing = false) }
                is ForgeResult.Failure -> _state.update { it.copy(isRefreshing = false, error = result.error) }
            }
        }
    }

    fun change(change: OwnerSettingsChange, undoable: Boolean = true) {
        val before = _state.value.settings ?: return
        if (_state.value.saving != null || before.with(change) == before) return
        _state.update { it.copy(settings = before.with(change), saving = change, refused = null, applied = null) }
        viewModelScope.launch {
            when (val result = repository.change(forge, owner, change)) {
                is ForgeResult.Success -> _state.update {
                    it.copy(
                        settings = result.value, saving = null, saved = it.saved + 1,
                        applied = OwnerApplied(++serial, change, undo = if (undoable) before.undoOf(change) else null),
                    )
                }
                is ForgeResult.Failure -> _state.update { it.copy(settings = before, saving = null, refused = result.error) }
            }
        }
    }

    fun undo() {
        val applied = _state.value.applied ?: return
        _state.update { it.copy(applied = null) }
        applied.undo?.let { change(it, undoable = false) }
    }

    fun appliedShown() = _state.update { it.copy(applied = null) }

    fun loadBlocked() {
        if (_state.value.blocked == Loadable.Loading || _state.value.blocked is Loadable.Loaded) return
        _state.update { it.copy(blocked = Loadable.Loading) }
        viewModelScope.launch {
            val blocked = when (val result = repository.blocked(forge, owner)) {
                is ForgeResult.Success -> Loadable.Loaded(result.value)
                is ForgeResult.Failure -> Loadable.Failed(result.error)
            }
            _state.update { it.copy(blocked = blocked) }
        }
    }

    fun setBlocked(person: String, blocked: Boolean) {
        val login = person.trim().removePrefix("@").ifEmpty { return }
        val before = (_state.value.blocked as? Loadable.Loaded)?.value.orEmpty()
        val after = if (blocked) before.filterNot { it.login.equals(login, ignoreCase = true) } + UserSummary(login, null, false, forge) else before.filterNot { it.login == login }
        _state.update { it.copy(blocked = Loadable.Loaded(after), refused = null) }
        viewModelScope.launch {
            when (val result = repository.setBlocked(forge, owner, login, blocked)) {
                is ForgeResult.Success -> _state.update { it.copy(saved = it.saved + 1) }
                is ForgeResult.Failure -> _state.update { it.copy(blocked = Loadable.Loaded(before), refused = result.error) }
            }
        }
    }

    fun loadMembers(force: Boolean = false) {
        val current = _state.value.members
        if (!force && (current == Loadable.Loading || current is Loadable.Loaded)) return
        if (current !is Loadable.Loaded) _state.update { it.copy(members = Loadable.Loading) }
        viewModelScope.launch {
            val members = when (val result = repository.members(forge, login)) {
                is ForgeResult.Success -> Loadable.Loaded(result.value)
                is ForgeResult.Failure -> if (current is Loadable.Loaded && force) current else Loadable.Failed(result.error)
            }
            _state.update { it.copy(members = members) }
        }
    }

    fun changeMembers(change: MemberChange) {
        if (_state.value.membersWorking) return
        _state.update { it.copy(membersWorking = true, refused = null) }
        viewModelScope.launch {
            val result = repository.changeMembers(forge, login, change)
            _state.update {
                it.copy(
                    membersWorking = false,
                    refused = (result as? ForgeResult.Failure)?.error,
                    saved = if (result is ForgeResult.Success) it.saved + 1 else it.saved,
                )
            }
            loadMembers(force = true)
        }
    }

    fun setAvatar(image: ByteArray?) {
        if (_state.value.pictureWorking) return
        _state.update { it.copy(pictureWorking = true, refused = null) }
        viewModelScope.launch {
            val result = repository.setAvatar(forge, owner, image)
            _state.update {
                when (result) {
                    is ForgeResult.Success -> it.copy(pictureWorking = false, pictureChanged = it.pictureChanged + 1)
                    is ForgeResult.Failure -> it.copy(pictureWorking = false, refused = result.error)
                }
            }
        }
    }

    fun rename(name: String) {
        if (_state.value.working || name.isBlank() || name.trim() == login) return
        _state.update { it.copy(working = true, refused = null) }
        viewModelScope.launch {
            when (val result = repository.renameOrganization(forge, login, name)) {
                is ForgeResult.Success -> _state.update { it.copy(working = false, renamedTo = result.value) }
                is ForgeResult.Failure -> _state.update { it.copy(working = false, refused = result.error) }
            }
        }
    }

    fun delete() {
        if (_state.value.working) return
        _state.update { it.copy(working = true, refused = null) }
        viewModelScope.launch {
            when (val result = repository.deleteOrganization(forge, login)) {
                is ForgeResult.Success -> _state.update { it.copy(working = false, deleted = result.value) }
                is ForgeResult.Failure -> _state.update { it.copy(working = false, refused = result.error) }
            }
        }
    }

    fun pictureUnreadable() = _state.update { it.copy(refused = ForgeError.Unreadable) }

    fun refusalShown() = _state.update { it.copy(refused = null) }

    fun errorShown() = _state.update { it.copy(error = null) }
}

internal fun OwnerSettings.undoOf(change: OwnerSettingsChange): OwnerSettingsChange? = when (change) {
    is OwnerSettingsChange.Switch -> switches[change.field]?.let { OwnerSettingsChange.Switch(change.field, it) }
    is OwnerSettingsChange.Choice -> choices[change.field]?.let { OwnerSettingsChange.Choice(change.field, it.value) }
    else -> null
}
