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

enum class RunAction { RERUN_FAILED, RERUN_ALL, CANCEL }

/** The outcome of a [RunAction], shown once. */
data class RunActionResult(val action: RunAction, val error: ForgeError? = null)

data class RunUiState(
    val repo: RepoId,
    val runId: Long,
    val run: WorkflowRun? = null,
    val jobs: List<RunJob>? = null,
    val isRefreshing: Boolean = false,
    val error: ForgeError? = null,
    /** The action waiting for the forge's answer. */
    val pending: RunAction? = null,
    val result: RunActionResult? = null,
    /** Whether the forge can start the run again (Forgejo's API can't). */
    val canRerun: Boolean = true,
    /** Whether the forge can stop the run while it goes (Gitea's API can't). */
    val canCancel: Boolean = true,
    /** The server can't list the run's jobs (older Forgejo): they're only on the run's page. */
    val jobsUnlisted: Boolean = false,
    /** The files the run kept; null until asked, empty where there are none or the forge can't list them. */
    val artifacts: List<RunArtifact>? = null,
    /** The reports it kept, read once it is done. */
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

    private val _state = MutableStateFlow(RunUiState(repo, runId, canRerun = actions.supportsRerun(repo), canCancel = actions.supportsCancel(repo)))
    val state: StateFlow<RunUiState> = _state.asStateFlow()

    init {
        refresh()
    }

    fun refresh() = load(showRefreshing = true)

    /** A quiet refresh while the run is going: no indicator, and a failure keeps what is shown. */
    fun poll() = load(showRefreshing = false)

    fun perform(action: RunAction) {
        if (_state.value.pending != null) return
        _state.update { it.copy(pending = action) }
        viewModelScope.launch {
            val result = when (action) {
                RunAction.RERUN_FAILED -> actions.rerun(repo, runId, failedJobsOnly = true)
                RunAction.RERUN_ALL -> actions.rerun(repo, runId, failedJobsOnly = false)
                RunAction.CANCEL -> actions.cancel(repo, runId)
            }
            _state.update { it.copy(pending = null, result = RunActionResult(action, (result as? ForgeResult.Failure)?.error)) }
            if (result is ForgeResult.Success) {
                // The forge takes a moment to queue the new attempt or stop the jobs.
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
                    // The artifacts come with the run: without them it still reads.
                    artifacts = (artifactsResult as? ForgeResult.Success)?.value ?: state.artifacts ?: emptyList(),
                    jobsUnlisted = unlisted,
                    isRefreshing = false,
                    // A server that can't list jobs isn't failing.
                    error = if (showRefreshing) (runResult as? ForgeResult.Failure)?.error ?: jobsError else state.error,
                )
            }
            readReports()
        }
    }

    /** What each report artifact holds to show, by its id: null where it isn't one Markdown file. */
    private val read = mutableMapOf<Long, ArtifactDocument?>()

    /**
     * Reads the reports a finished run kept, once each: GitHub's API doesn't give the run's summary. One that can't be
     * read (signed out, GitHub hands none over) is only left among the artifacts.
     */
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

        /** How often a run that isn't finished is checked while on screen. */
        const val POLL_MILLIS = 10_000L
    }
}
