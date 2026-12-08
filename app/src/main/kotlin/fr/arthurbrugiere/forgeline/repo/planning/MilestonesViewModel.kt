package fr.arthurbrugiere.forgeline.repo.planning

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import fr.arthurbrugiere.forgeline.core.data.issue.PlanningRepository
import fr.arthurbrugiere.forgeline.core.data.repo.RepoRepository
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.IssueQuery
import fr.arthurbrugiere.forgeline.core.model.IssueSummary
import fr.arthurbrugiere.forgeline.core.model.MilestoneDetails
import fr.arthurbrugiere.forgeline.core.model.MilestoneDraft
import fr.arthurbrugiere.forgeline.core.model.MilestoneState
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.repo.Loadable
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MilestonesUiState(
    val repo: RepoId,
    val showing: MilestoneState = MilestoneState.OPEN,
    val milestones: Loadable<List<MilestoneDetails>> = Loadable.Loading,
    val mayEdit: Boolean = false,
    val working: Boolean = false,
    val refused: ForgeError? = null,
    val done: Int = 0,
)

@HiltViewModel(assistedFactory = MilestonesViewModel.Factory::class)
class MilestonesViewModel @AssistedInject constructor(
    @Assisted private val repo: RepoId,
    private val planning: PlanningRepository,
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(repo: RepoId): MilestonesViewModel
    }

    private val _state = MutableStateFlow(MilestonesUiState(repo))
    val state: StateFlow<MilestonesUiState> = _state.asStateFlow()

    private var loading: Job? = null

    init {
        refresh()
        viewModelScope.launch {
            val may = planning.mayManage(repo)
            _state.update { it.copy(mayEdit = may) }
        }
    }

    fun show(state: MilestoneState) {
        if (state == _state.value.showing) return
        _state.update { it.copy(showing = state, milestones = Loadable.Loading) }
        refresh()
    }

    fun refresh() {
        val showing = _state.value.showing
        loading?.cancel()
        loading = viewModelScope.launch {
            val milestones = when (val result = planning.milestones(repo, showing)) {
                is ForgeResult.Success -> Loadable.Loaded(result.value)
                is ForgeResult.Failure -> Loadable.Failed(result.error)
            }
            _state.update { if (it.showing == showing) it.copy(milestones = milestones) else it }
        }
    }

    fun create(draft: MilestoneDraft) {
        if (_state.value.working || !draft.isValid) return
        _state.update { it.copy(working = true, refused = null) }
        viewModelScope.launch {
            when (val result = planning.createMilestone(repo, draft)) {
                is ForgeResult.Success -> _state.update { current ->
                    val shown = (current.milestones as? Loadable.Loaded)?.value
                    val milestones = if (current.showing == MilestoneState.OPEN && shown != null) Loadable.Loaded(shown + result.value) else current.milestones
                    current.copy(milestones = milestones, working = false, done = current.done + 1)
                }
                is ForgeResult.Failure -> _state.update { it.copy(working = false, refused = result.error) }
            }
        }
    }

    fun refusalShown() = _state.update { it.copy(refused = null) }
}

data class MilestoneUiState(
    val repo: RepoId,
    val milestone: Loadable<MilestoneDetails> = Loadable.Loading,
    val open: Boolean = true,
    val issues: Loadable<List<IssueSummary>> = Loadable.Idle,
    val page: Int = 1,
    val hasMore: Boolean = false,
    val loadingMore: Boolean = false,
    val mayEdit: Boolean = false,
    val working: Boolean = false,
    val refused: ForgeError? = null,
    val done: Int = 0,
    val deleted: Boolean = false,
)

@HiltViewModel(assistedFactory = MilestoneViewModel.Factory::class)
class MilestoneViewModel @AssistedInject constructor(
    @Assisted private val repo: RepoId,
    @Assisted private val id: Long,
    @Assisted private val closed: Boolean,
    private val planning: PlanningRepository,
    private val repos: RepoRepository,
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(repo: RepoId, id: Long, closed: Boolean): MilestoneViewModel
    }

    private val _state = MutableStateFlow(MilestoneUiState(repo))
    val state: StateFlow<MilestoneUiState> = _state.asStateFlow()

    private var listing: Job? = null

    init {
        refresh()
        viewModelScope.launch {
            val may = planning.mayManage(repo)
            _state.update { it.copy(mayEdit = may) }
        }
    }

    fun refresh() {
        _state.update { it.copy(milestone = (it.milestone as? Loadable.Loaded) ?: Loadable.Loading) }
        viewModelScope.launch {
            val first = if (closed) MilestoneState.CLOSED else MilestoneState.OPEN
            var failure: ForgeError? = null
            var found: MilestoneDetails? = null
            for (state in listOf(first, if (closed) MilestoneState.OPEN else MilestoneState.CLOSED)) {
                when (val result = planning.milestones(repo, state)) {
                    is ForgeResult.Success -> found = result.value.firstOrNull { it.id == id }
                    is ForgeResult.Failure -> failure = failure ?: result.error
                }
                if (found != null) break
            }
            val milestone = found
            if (milestone == null) {
                _state.update { it.copy(milestone = Loadable.Failed(failure ?: ForgeError.Http(404, null))) }
            } else {
                _state.update { it.copy(milestone = Loadable.Loaded(milestone)) }
                loadIssues(milestone, reset = true)
            }
        }
    }

    fun showOpen(open: Boolean) {
        if (open == _state.value.open) return
        _state.update { it.copy(open = open) }
        current()?.let { loadIssues(it, reset = true) }
    }

    fun loadMore() {
        val state = _state.value
        if (!state.hasMore || state.loadingMore) return
        current()?.let { loadIssues(it, reset = false) }
    }

    private fun current(): MilestoneDetails? = (_state.value.milestone as? Loadable.Loaded)?.value

    private fun loadIssues(milestone: MilestoneDetails, reset: Boolean) {
        val open = _state.value.open
        val page = if (reset) 1 else _state.value.page + 1
        if (reset) listing?.cancel()
        _state.update { if (reset) it.copy(issues = Loadable.Loading, page = 1, hasMore = false, loadingMore = false) else it.copy(loadingMore = true) }
        listing = viewModelScope.launch {
            val result = repos.issues(repo, IssueQuery(open = open, page = page, milestone = milestone.title))
            _state.update { current ->
                if (current.open != open) return@update current
                when (result) {
                    is ForgeResult.Success -> {
                        val before = if (reset) emptyList() else (current.issues as? Loadable.Loaded)?.value.orEmpty()
                        current.copy(
                            issues = Loadable.Loaded(before + result.value.filterNot { issue -> before.any { it.number == issue.number } }),
                            page = page,
                            hasMore = result.value.size >= IssueQuery.PAGE_SIZE,
                            loadingMore = false,
                        )
                    }
                    is ForgeResult.Failure -> if (reset) current.copy(issues = Loadable.Failed(result.error)) else current.copy(loadingMore = false, hasMore = false)
                }
            }
        }
    }

    fun edit(draft: MilestoneDraft) {
        val milestone = current() ?: return
        if (!draft.isValid) return
        change({ planning.updateMilestone(repo, milestone, draft) }) { changed -> if (changed.title != milestone.title) loadIssues(changed, reset = true) }
    }

    fun setState(state: MilestoneState) {
        val milestone = current() ?: return
        if (milestone.state == state) return
        change({ planning.setMilestoneState(repo, milestone, state) })
    }

    private fun change(call: suspend () -> ForgeResult<MilestoneDetails>, then: (MilestoneDetails) -> Unit = {}) {
        if (_state.value.working) return
        _state.update { it.copy(working = true, refused = null) }
        viewModelScope.launch {
            when (val result = call()) {
                is ForgeResult.Success -> {
                    _state.update { it.copy(milestone = Loadable.Loaded(result.value), working = false, done = it.done + 1) }
                    then(result.value)
                }
                is ForgeResult.Failure -> _state.update { it.copy(working = false, refused = result.error) }
            }
        }
    }

    fun delete() {
        val milestone = current() ?: return
        if (_state.value.working) return
        _state.update { it.copy(working = true, refused = null) }
        viewModelScope.launch {
            when (val result = planning.deleteMilestone(repo, milestone)) {
                is ForgeResult.Success -> _state.update { it.copy(working = false, deleted = true, done = it.done + 1) }
                is ForgeResult.Failure -> _state.update { it.copy(working = false, refused = result.error) }
            }
        }
    }

    fun refusalShown() = _state.update { it.copy(refused = null) }
}
