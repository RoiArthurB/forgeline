package fr.arthurbrugiere.forgeline.core.forge

import fr.arthurbrugiere.forgeline.core.model.ArtifactDocument
import fr.arthurbrugiere.forgeline.core.model.DispatchInput
import fr.arthurbrugiere.forgeline.core.model.LogFormat
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.RunArtifact
import fr.arthurbrugiere.forgeline.core.model.RunJob
import fr.arthurbrugiere.forgeline.core.model.Workflow
import fr.arthurbrugiere.forgeline.core.model.WorkflowRun
import java.io.OutputStream

interface ActionsApi {
    val supportsRerun: Boolean get() = true

    val supportsCancel: Boolean get() = true

    val approvesRuns: Boolean get() = false

    suspend fun run(token: String?, id: RepoId, runId: Long): ForgeResult<WorkflowRun>

    suspend fun jobs(token: String?, id: RepoId, runId: Long): ForgeResult<List<RunJob>>

    suspend fun job(token: String?, id: RepoId, runId: Long, jobId: Long): ForgeResult<RunJob>

    val logFormat: LogFormat

    suspend fun openJobLog(token: String?, id: RepoId, jobId: Long): ForgeResult<JobLogReader>

    suspend fun downloadJobLog(token: String?, id: RepoId, jobId: Long, into: OutputStream): ForgeResult<Unit>

    suspend fun artifacts(token: String?, id: RepoId, runId: Long): ForgeResult<List<RunArtifact>> = ForgeResult.Success(emptyList())

    suspend fun artifactDocuments(token: String?, id: RepoId, artifact: RunArtifact): ForgeResult<List<ArtifactDocument>> =
        ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun workflows(token: String?, id: RepoId): ForgeResult<List<Workflow>>

    suspend fun dispatchInputs(token: String?, id: RepoId, workflow: Workflow, ref: String): ForgeResult<List<DispatchInput>?>

    suspend fun dispatch(token: String, id: RepoId, workflow: Workflow, ref: String, inputs: Map<String, String>): ForgeResult<Unit>

    suspend fun rerun(token: String, id: RepoId, runId: Long, failedJobsOnly: Boolean): ForgeResult<Unit>

    suspend fun cancel(token: String, id: RepoId, runId: Long): ForgeResult<Unit>

    suspend fun approve(token: String, id: RepoId, runId: Long): ForgeResult<Unit> = ForgeResult.Failure(ForgeError.Unsupported)
}
