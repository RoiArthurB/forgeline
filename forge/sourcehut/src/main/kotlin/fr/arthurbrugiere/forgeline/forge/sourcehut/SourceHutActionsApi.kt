package fr.arthurbrugiere.forgeline.forge.sourcehut

import com.apollographql.apollo.api.Operation
import com.apollographql.apollo.api.Optional
import fr.arthurbrugiere.forgeline.core.forge.ActionsApi
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.forge.JobLogReader
import fr.arthurbrugiere.forgeline.core.forge.map
import fr.arthurbrugiere.forgeline.core.model.DispatchInput
import fr.arthurbrugiere.forgeline.core.model.ForgeUser
import fr.arthurbrugiere.forgeline.core.model.LogFormat
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.RunConclusion
import fr.arthurbrugiere.forgeline.core.model.RunJob
import fr.arthurbrugiere.forgeline.core.model.RunStatus
import fr.arthurbrugiere.forgeline.core.model.RunStep
import fr.arthurbrugiere.forgeline.core.model.Workflow
import fr.arthurbrugiere.forgeline.core.model.WorkflowRun
import fr.arthurbrugiere.forgeline.forge.common.forgeCall
import fr.arthurbrugiere.forgeline.forge.sourcehut.builds.CancelJobMutation
import fr.arthurbrugiere.forgeline.forge.sourcehut.builds.JobLogsQuery
import fr.arthurbrugiere.forgeline.forge.sourcehut.builds.JobQuery
import fr.arthurbrugiere.forgeline.forge.sourcehut.builds.OwnerJobsQuery
import fr.arthurbrugiere.forgeline.forge.sourcehut.builds.fragment.BuildJob
import fr.arthurbrugiere.forgeline.forge.sourcehut.builds.type.JobStatus
import fr.arthurbrugiere.forgeline.forge.sourcehut.builds.type.TaskStatus
import io.ktor.client.HttpClient
import java.io.OutputStream
import java.time.Instant

internal const val BUILDS_SRHT_QUERY = "https://builds.sr.ht/query"

class SourceHutActionsApi(private val httpClient: HttpClient) : ActionsApi {
    override val supportsRerun: Boolean = false

    override val logFormat: LogFormat = LogFormat.FORGEJO

    private suspend fun <D : Operation.Data> builds(token: String?, operation: Operation<D>) =
        httpClient.srht(token, operation, BUILDS_SRHT_QUERY)

    suspend fun runs(token: String?, id: RepoId): ForgeResult<List<WorkflowRun>> = forgeCall {
        val runs = mutableListOf<WorkflowRun>()
        var cursor: String? = null
        for (page in 1..MAX_PAGES) {
            val read = when (val result = builds(token, OwnerJobsQuery(id.owner.username, Optional.presentIfNotNull(cursor)))) {
                is ForgeResult.Failure -> return@forgeCall if (runs.isEmpty()) result else ForgeResult.Success(runs)
                is ForgeResult.Success -> result.value.userByName?.jobs ?: return@forgeCall notFound("builds of ${id.owner}")
            }
            runs += read.results.map { it.buildJob }.filter { it.isFor(id) }.map { it.toRun(id) }
            cursor = read.cursor
            if (cursor == null || runs.size >= MAX_RUNS) break
        }
        ForgeResult.Success(runs.take(MAX_RUNS))
    }

    private fun BuildJob.isFor(id: RepoId) = tags.firstOrNull()?.equals(id.name, ignoreCase = true) == true

    private suspend fun buildJob(token: String?, id: RepoId, runId: Long): ForgeResult<BuildJob> =
        builds(token, JobQuery(runId.toInt())).then { data ->
            data.job?.buildJob?.takeIf { it.isFor(id) }?.let { ForgeResult.Success(it) } ?: notFound("build job #$runId")
        }

    override suspend fun run(token: String?, id: RepoId, runId: Long): ForgeResult<WorkflowRun> = forgeCall { buildJob(token, id, runId).map { it.toRun(id) } }

    override suspend fun jobs(token: String?, id: RepoId, runId: Long): ForgeResult<List<RunJob>> = forgeCall { buildJob(token, id, runId).map { listOf(it.toJob()) } }

    override suspend fun job(token: String?, id: RepoId, runId: Long, jobId: Long): ForgeResult<RunJob> = forgeCall { buildJob(token, id, jobId).map { it.toJob() } }

    override suspend fun openJobLog(token: String?, id: RepoId, jobId: Long): ForgeResult<JobLogReader> = ForgeResult.Failure(ForgeError.Unsupported)

    override suspend fun downloadJobLog(token: String?, id: RepoId, jobId: Long, into: OutputStream): ForgeResult<Unit> = forgeCall {
        val job = when (val result = builds(token, JobLogsQuery(jobId.toInt()))) {
            is ForgeResult.Failure -> return@forgeCall result
            is ForgeResult.Success -> result.value.job ?: return@forgeCall notFound("build job #$jobId")
        }
        val parts = listOf(SETUP to job.log?.fullURL) + job.tasks.filter { it.status.ran }.map { it.name to it.log?.fullURL }
        for ((name, url) in parts) {
            into.write("$STEP_MARK$name\n".toByteArray())
            if (url == null) continue
            when (val text = httpClient.srhtContent(token, url)) {
                is ForgeResult.Failure -> if (name == SETUP) return@forgeCall text
                is ForgeResult.Success -> into.write(text.value.let { if (it.endsWith("\n") || it.isEmpty()) it else "$it\n" }.toByteArray())
            }
        }
        ForgeResult.Success(Unit)
    }

    override suspend fun workflows(token: String?, id: RepoId): ForgeResult<List<Workflow>> = ForgeResult.Success(emptyList())

    override suspend fun dispatchInputs(token: String?, id: RepoId, workflow: Workflow, ref: String): ForgeResult<List<DispatchInput>?> =
        ForgeResult.Failure(ForgeError.Unsupported)

    override suspend fun dispatch(token: String, id: RepoId, workflow: Workflow, ref: String, inputs: Map<String, String>): ForgeResult<Unit> =
        ForgeResult.Failure(ForgeError.Unsupported)

    override suspend fun rerun(token: String, id: RepoId, runId: Long, failedJobsOnly: Boolean): ForgeResult<Unit> = ForgeResult.Failure(ForgeError.Unsupported)

    override suspend fun cancel(token: String, id: RepoId, runId: Long): ForgeResult<Unit> = forgeCall {
        builds(token, CancelJobMutation(runId.toInt())).map { }
    }

    private fun BuildJob.toRun(id: RepoId): WorkflowRun {
        val (status, conclusion) = status.outcome
        return WorkflowRun(
            id = this.id.toLong(),
            workflowName = tags.getOrNull(1) ?: image,
            title = noteTitle(note) ?: "#${this.id}",
            status = status,
            conclusion = conclusion,
            branch = null,
            event = "submit",
            runNumber = this.id,
            createdAt = instant(created) ?: Instant.EPOCH,
            actor = ForgeUser(owner.canonicalName, null, null),
            updatedAt = instant(updated),
            webUrl = "https://builds.sr.ht/${owner.canonicalName}/job/${this.id}",
        )
    }

    private fun BuildJob.toJob(): RunJob {
        val (status, conclusion) = status.outcome
        val started = instant(created).takeIf { this.status != JobStatus.PENDING && this.status != JobStatus.QUEUED }
        val setup = RunStep(1, SETUP, status, conclusion, startedAt = started, completedAt = instant(updated).takeIf { status == RunStatus.COMPLETED })
        val steps = tasks.mapIndexed { index, task ->
            val (taskStatus, taskConclusion) = task.status.outcome
            RunStep(
                number = index + 2,
                name = task.name,
                status = taskStatus,
                conclusion = taskConclusion,
                startedAt = instant(task.created).takeIf { task.status.ran },
                completedAt = instant(task.updated).takeIf { taskStatus == RunStatus.COMPLETED && task.status.ran },
            )
        }
        return RunJob(
            id = id.toLong(),
            name = tags.getOrNull(1) ?: image,
            status = status,
            conclusion = conclusion,
            startedAt = started,
            completedAt = instant(updated).takeIf { status == RunStatus.COMPLETED },
            steps = listOf(setup) + steps,
        )
    }

    companion object {
        const val MAX_PAGES = 3
        const val MAX_RUNS = 30
        const val SETUP = "Set up job"
        const val STEP_MARK = "⭐ Run "

        private val referenceDefinition = Regex("""^\[[^\]]+]:\s""")
        private val referenceLink = Regex("""\[([^\]]*)]\[[^\]]*]""")
        private val inlineLink = Regex("""\[([^\]]*)]\([^)]*\)""")

        internal fun noteTitle(note: String?): String? = note?.lineSequence()
            ?.map { it.trim() }
            ?.firstOrNull { it.isNotEmpty() && !referenceDefinition.containsMatchIn(it) }
            ?.let { inlineLink.replace(referenceLink.replace(it, "$1"), "$1").trim() }
            ?.takeIf { it.isNotEmpty() }
    }
}

private val JobStatus.outcome: Pair<RunStatus, RunConclusion?>
    get() = when (this) {
        JobStatus.PENDING, JobStatus.QUEUED -> RunStatus.QUEUED to null
        JobStatus.RUNNING -> RunStatus.IN_PROGRESS to null
        JobStatus.SUCCESS -> RunStatus.COMPLETED to RunConclusion.SUCCESS
        JobStatus.FAILED -> RunStatus.COMPLETED to RunConclusion.FAILURE
        JobStatus.TIMEOUT -> RunStatus.COMPLETED to RunConclusion.TIMED_OUT
        JobStatus.CANCELLED -> RunStatus.COMPLETED to RunConclusion.CANCELLED
        else -> RunStatus.OTHER to null
    }

private val TaskStatus.outcome: Pair<RunStatus, RunConclusion?>
    get() = when (this) {
        TaskStatus.PENDING -> RunStatus.QUEUED to null
        TaskStatus.RUNNING -> RunStatus.IN_PROGRESS to null
        TaskStatus.SUCCESS -> RunStatus.COMPLETED to RunConclusion.SUCCESS
        TaskStatus.FAILED -> RunStatus.COMPLETED to RunConclusion.FAILURE
        TaskStatus.SKIPPED -> RunStatus.COMPLETED to RunConclusion.SKIPPED
        else -> RunStatus.OTHER to null
    }

private val TaskStatus.ran: Boolean get() = this == TaskStatus.RUNNING || this == TaskStatus.SUCCESS || this == TaskStatus.FAILED
