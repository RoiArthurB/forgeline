package fr.arthurbrugiere.forgeline.actions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import fr.arthurbrugiere.forgeline.core.data.actions.ActionsRepository
import fr.arthurbrugiere.forgeline.core.data.settings.UserSettingsRepository
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.ArtifactDocument
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.RunArtifact
import fr.arthurbrugiere.forgeline.core.model.RunJob
import fr.arthurbrugiere.forgeline.core.model.RunReport
import fr.arthurbrugiere.forgeline.core.model.RunStatus
import fr.arthurbrugiere.forgeline.core.model.WorkflowRun
import fr.arthurbrugiere.forgeline.core.model.namedAsReports
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class RunAction { RERUN_FAILED, RERUN_ALL, CANCEL, APPROVE }

data class RunActionResult(val action: RunAction, val error: ForgeError? = null)

data class RunUiState(
    val repo: RepoId,
    val runId: Long,
    val run: WorkflowRun? = null,
    val jobs: List<RunJob>? = null,
    val isRefreshing: Boolean = false,
    val error: ForgeError? = null,
    val pending: RunAction? = null,
    val result: RunActionResult? = null,
    val canRerun: Boolean = true,
    val canCancel: Boolean = true,
    val canApprove: Boolean = false,
    val jobsUnlisted: Boolean = false,
    val artifacts: List<RunArtifact>? = null,
    val reports: List<RunReport> = emptyList(),
) {
    val isFinished: Boolean get() = run?.status == RunStatus.COMPLETED
}

@HiltViewModel(assistedFactory = RunViewModel.Factory::class)
class RunViewModel @AssistedInject constructor(
    @Assisted private val repo: RepoId,
    @Assisted private val runId: Long,
    private val actions: ActionsRepository,
    private val settings: UserSettingsRepository,
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(repo: RepoId, runId: Long): RunViewModel
    }

    private val _state = MutableStateFlow(RunUiState(repo, runId, canRerun = actions.supportsRerun(repo), canCancel = actions.supportsCancel(repo), canApprove = actions.approvesRuns(repo)))
    val state: StateFlow<RunUiState> = _state.asStateFlow()

    init {
        refresh()
    }

    fun refresh() = load(showRefreshing = true)

    fun poll() = load(showRefreshing = false)

    fun perform(action: RunAction) {
        if (_state.value.pending != null) return
        _state.update { it.copy(pending = action) }
        viewModelScope.launch {
            val result = when (action) {
                RunAction.RERUN_FAILED -> actions.rerun(repo, runId, failedJobsOnly = true)
                RunAction.RERUN_ALL -> actions.rerun(repo, runId, failedJobsOnly = false)
                RunAction.CANCEL -> actions.cancel(repo, runId)
                RunAction.APPROVE -> actions.approve(repo, runId)
            }
            _state.update { it.copy(pending = null, result = RunActionResult(action, (result as? ForgeResult.Failure)?.error)) }
            if (result is ForgeResult.Success) {
                delay(SETTLE_MILLIS)
                poll()
            }
        }
    }

    fun resultShown() = _state.update { it.copy(result = null) }

    fun errorShown() = _state.update { it.copy(error = null) }

    private fun load(showRefreshing: Boolean) {
        if (showRefreshing) _state.update { it.copy(isRefreshing = true, error = null) }
        viewModelScope.launch {
            val run = async { actions.run(repo, runId) }
            val jobs = async { actions.jobs(repo, runId) }
            val artifacts = async { actions.artifacts(repo, runId) }
            val runResult = run.await()
            val jobsResult = jobs.await()
            val artifactsResult = artifacts.await()
            val unlisted = (jobsResult as? ForgeResult.Failure)?.error == ForgeError.Unsupported
            val jobsError = (jobsResult as? ForgeResult.Failure)?.error?.takeUnless { unlisted }
            _state.update { state ->
                state.copy(
                    run = (runResult as? ForgeResult.Success)?.value ?: state.run,
                    jobs = (jobsResult as? ForgeResult.Success)?.value ?: state.jobs,
                    artifacts = (artifactsResult as? ForgeResult.Success)?.value ?: state.artifacts ?: emptyList(),
                    jobsUnlisted = unlisted,
                    isRefreshing = false,
                    error = if (showRefreshing) (runResult as? ForgeResult.Failure)?.error ?: jobsError else state.error,
                )
            }
            readReports()
        }
    }

    private val read = mutableMapOf<Long, ArtifactDocument?>()

    private suspend fun readReports() {
        val state = _state.value
        val named = if (state.isFinished && settings.settings.first().showRunReports) state.artifacts.orEmpty().namedAsReports() else emptyList()
        coroutineScope {
            named.filter { it.id !in read }.map { artifact -> async { artifact to actions.artifactDocuments(repo, artifact) } }.awaitAll()
        }.forEach { (artifact, result) ->
            if (result is ForgeResult.Success) read[artifact.id] = result.value.singleOrNull()?.takeIf { it.isMarkdown }
        }
        _state.update { it.copy(reports = named.mapNotNull { artifact -> read[artifact.id]?.let { document -> RunReport(artifact, document) } }) }
    }

    companion object {
        const val SETTLE_MILLIS = 2_000L

        const val POLL_MILLIS = 10_000L
    }
}
