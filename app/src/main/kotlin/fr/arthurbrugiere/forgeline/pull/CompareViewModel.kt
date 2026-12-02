package fr.arthurbrugiere.forgeline.pull

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import fr.arthurbrugiere.forgeline.core.data.pull.PullRequestRepository
import fr.arthurbrugiere.forgeline.core.data.repo.RepoRepository
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.Comparison
import fr.arthurbrugiere.forgeline.core.model.ForgeType
import fr.arthurbrugiere.forgeline.core.model.GitRefs
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.repo.Loadable
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

val ForgeType.comparesRefs: Boolean get() = this == ForgeType.GITHUB || this == ForgeType.GITLAB || speaksForgejo

data class CompareUiState(
    val repo: RepoId,
    val base: String? = null,
    val head: String? = null,
    val defaultBranch: String? = null,
    val refs: Loadable<GitRefs> = Loadable.Idle,
    val comparison: Loadable<Comparison> = Loadable.Idle,
) {
    val isSameRef: Boolean get() = base != null && base == head
}

@HiltViewModel(assistedFactory = CompareViewModel.Factory::class)
class CompareViewModel @AssistedInject constructor(
    @Assisted private val repo: RepoId,
    @Assisted("base") base: String?,
    @Assisted("head") head: String?,
    private val repos: RepoRepository,
    private val pulls: PullRequestRepository,
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(repo: RepoId, @Assisted("base") base: String?, @Assisted("head") head: String?): CompareViewModel
    }

    private val _state = MutableStateFlow(CompareUiState(repo, base = base, head = head))
    val state: StateFlow<CompareUiState> = _state.asStateFlow()

    private var comparing: Job? = null

    init {
        viewModelScope.launch {
            val defaultBranch = repos.observe(repo).first().details?.defaultBranch
            _state.update { it.copy(defaultBranch = defaultBranch, base = it.base ?: defaultBranch) }
            compare()
        }
    }

    fun loadRefs() {
        if (_state.value.refs is Loadable.Loaded || _state.value.refs is Loadable.Loading) return
        _state.update { it.copy(refs = Loadable.Loading) }
        viewModelScope.launch {
            when (val result = repos.refs(repo)) {
                is ForgeResult.Failure -> _state.update { it.copy(refs = Loadable.Failed(result.error)) }
                is ForgeResult.Success -> _state.update { it.copy(refs = Loadable.Loaded(result.value)) }
            }
        }
    }

    fun retryRefs() {
        _state.update { it.copy(refs = Loadable.Idle) }
        loadRefs()
    }

    fun baseChanged(ref: String) {
        _state.update { it.copy(base = ref) }
        compare()
    }

    fun headChanged(ref: String) {
        _state.update { it.copy(head = ref) }
        compare()
    }

    fun swap() {
        val current = _state.value
        if (current.base == null || current.head == null) return
        _state.update { it.copy(base = current.head, head = current.base) }
        compare()
    }

    fun compare() {
        comparing?.cancel()
        val current = _state.value
        val base = current.base
        val head = current.head
        if (base == null || head == null || base == head) {
            _state.update { it.copy(comparison = Loadable.Idle) }
            return
        }
        _state.update { it.copy(comparison = Loadable.Loading) }
        comparing = viewModelScope.launch {
            when (val result = pulls.compare(repo, base, head, fresh = true)) {
                is ForgeResult.Failure -> _state.update { it.copy(comparison = Loadable.Failed(result.error)) }
                is ForgeResult.Success -> _state.update { it.copy(comparison = Loadable.Loaded(result.value)) }
            }
        }
    }
}
