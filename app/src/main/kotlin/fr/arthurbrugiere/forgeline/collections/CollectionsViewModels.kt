package fr.arthurbrugiere.forgeline.collections

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import fr.arthurbrugiere.forgeline.core.data.account.AccountRepository
import fr.arthurbrugiere.forgeline.core.data.collections.CollectionsRepository
import fr.arthurbrugiere.forgeline.core.data.collections.ImportReport
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.Account
import fr.arthurbrugiere.forgeline.core.model.RepoCollection
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.RepoSummary
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException
import javax.inject.Inject

data class CollectionsUiState(
    val collections: List<RepoCollection>? = null,
    val importable: List<Account> = emptyList(),
    val importing: String? = null,
    val imported: ImportReport? = null,
    val importFailed: ForgeError? = null,
    val exported: Int? = null,
    val restored: ImportReport? = null,
    val fileFailed: CollectionsFileFailure? = null,
)

enum class CollectionsFileFailure { WRITE, READ }

@HiltViewModel
class CollectionsViewModel @Inject constructor(
    private val repository: CollectionsRepository,
    accounts: AccountRepository,
) : ViewModel() {
    private val progress = MutableStateFlow(CollectionsUiState())

    val state: StateFlow<CollectionsUiState> = combine(repository.observeAll(), accounts.accounts, progress) { collections, signedIn, progress ->
        progress.copy(collections = collections, importable = repository.importableAccounts(signedIn))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CollectionsUiState())

    private val _created = MutableSharedFlow<String>(extraBufferCapacity = 1)

    val created: SharedFlow<String> = _created

    fun create(name: String) {
        if (name.isBlank()) return
        viewModelScope.launch { _created.emit(repository.create(name)) }
    }

    fun import(account: Account) {
        if (progress.value.importing != null) return
        progress.update { it.copy(importing = account.id, imported = null, importFailed = null) }
        viewModelScope.launch {
            when (val result = repository.import(account)) {
                is ForgeResult.Success -> progress.update { it.copy(importing = null, imported = result.value) }
                is ForgeResult.Failure -> progress.update { it.copy(importing = null, importFailed = result.error) }
            }
        }
    }

    fun exportTo(write: suspend (String) -> Unit) {
        viewModelScope.launch {
            val text = repository.export()
            val count = repository.observeAll().first().size
            val written = try {
                write(text)
                true
            } catch (_: IOException) {
                false
            } catch (_: SecurityException) {
                false
            }
            progress.update { if (written) it.copy(exported = count) else it.copy(fileFailed = CollectionsFileFailure.WRITE) }
        }
    }

    fun restoreFrom(read: suspend () -> String) {
        viewModelScope.launch {
            val text = try {
                read()
            } catch (_: IOException) {
                null
            } catch (_: SecurityException) {
                null
            }
            val report = text?.let { repository.restore(it) }
            progress.update { if (report != null) it.copy(restored = report) else it.copy(fileFailed = CollectionsFileFailure.READ) }
        }
    }

    fun importShown() = progress.update { it.copy(imported = null, importFailed = null, exported = null, restored = null, fileFailed = null) }
}

data class CollectionUiState(
    val id: String,
    val name: String? = null,
    val repos: List<RepoSummary>? = null,
)

@HiltViewModel(assistedFactory = CollectionViewModel.Factory::class)
class CollectionViewModel @AssistedInject constructor(
    @Assisted private val id: String,
    private val repository: CollectionsRepository,
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(id: String): CollectionViewModel
    }

    val state: StateFlow<CollectionUiState> = combine(repository.observeName(id), repository.observeRepos(id)) { name, repos ->
        CollectionUiState(id, name, repos)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CollectionUiState(id))

    fun rename(name: String) {
        if (name.isBlank()) return
        viewModelScope.launch { repository.rename(id, name) }
    }

    fun remove(repo: RepoId) {
        viewModelScope.launch { repository.remove(id, repo) }
    }

    fun restore(repo: RepoSummary) {
        viewModelScope.launch { repository.add(id, repo) }
    }

    fun delete() {
        viewModelScope.launch { repository.delete(id) }
    }
}

data class CollectionPickerUiState(
    val collections: List<RepoCollection> = emptyList(),
    val holding: Set<String> = emptySet(),
)

@HiltViewModel(assistedFactory = CollectionPickerViewModel.Factory::class)
class CollectionPickerViewModel @AssistedInject constructor(
    @Assisted private val repo: RepoId,
    private val repository: CollectionsRepository,
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(repo: RepoId): CollectionPickerViewModel
    }

    val state: StateFlow<CollectionPickerUiState> = combine(repository.observeAll(), repository.observeHolding(repo)) { all, holding ->
        CollectionPickerUiState(all, holding)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CollectionPickerUiState())

    fun toggle(id: String, summary: RepoSummary) {
        viewModelScope.launch {
            if (id in state.value.holding) repository.remove(id, repo) else repository.add(id, summary)
        }
    }

    fun createWith(name: String, summary: RepoSummary) {
        if (name.isBlank()) return
        viewModelScope.launch { repository.add(repository.create(name), summary) }
    }
}
