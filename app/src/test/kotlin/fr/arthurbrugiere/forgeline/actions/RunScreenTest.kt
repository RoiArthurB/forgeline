package fr.arthurbrugiere.forgeline.actions

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.PHONE
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.ForgeType
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.RunConclusion
import fr.arthurbrugiere.forgeline.core.model.RunJob
import fr.arthurbrugiere.forgeline.core.model.RunStatus
import fr.arthurbrugiere.forgeline.core.model.RunStep
import fr.arthurbrugiere.forgeline.core.testing.workflowRun
import fr.arthurbrugiere.forgeline.ui.assertEveryTargetIsAtLeast48dp
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class RunScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val events = mutableListOf<String>()
    private val repo = RepoId("octo", "repo")
    private val start = Instant.parse("2026-09-29T08:00:00Z")
    private val failedJob = RunJob(
        1, "test (1/2)", RunStatus.COMPLETED, RunConclusion.FAILURE, start, start.plusSeconds(361),
        listOf(RunStep(1, "Set up job", RunStatus.COMPLETED, RunConclusion.SUCCESS), RunStep(2, "Run the tests", RunStatus.COMPLETED, RunConclusion.FAILURE)),
    )
    private val passedJob = RunJob(2, "lint", RunStatus.COMPLETED, RunConclusion.SUCCESS, start, start.plusSeconds(42), emptyList())
    private val failedRun = RunUiState(repo, 7, run = workflowRun(7, conclusion = RunConclusion.FAILURE), jobs = listOf(failedJob, passedJob))

    private fun setContent(state: RunUiState, signedIn: Boolean = true) {
        composeRule.setContent {
            RunScreen(
                state = state,
                signedIn = signedIn,
                onBack = {},
                onRefresh = { events += "refresh" },
                onPerform = { events += "perform:$it" },
                onOpenJob = { events += "job:${it.id}" },
                onOpenArtifact = { events += "artifact:${it.name}" },
                onOpenUser = { events += "user:$it" },
                onOpenInBrowser = { events += "browser" },
                onResultShown = { events += "shown" },
                onErrorShown = {},
                nowMillis = start.plusSeconds(600).toEpochMilli(),
            )
        }
    }

    @Test
    fun a_failed_run_says_how_long_it_took_and_where_it_failed() {
        setContent(failedRun)

        composeRule.onNodeWithText("Fix the build").assertIsDisplayed()
        composeRule.onNodeWithText("Failed after 4m 30s").assertIsDisplayed()
        composeRule.onNodeWithText("2 jobs").assertIsDisplayed()
        composeRule.onNodeWithText("Failed after 6m 1s").assertIsDisplayed()
        composeRule.onNodeWithText("Failed at Run the tests").assertIsDisplayed()
        composeRule.onNodeWithText("Succeeded in 42s").assertIsDisplayed()
    }

    @Test
    fun a_failed_run_offers_to_rerun_its_failed_jobs_or_all() {
        setContent(failedRun)

        composeRule.onNodeWithText("Re-run failed jobs").performClick()
        composeRule.onNodeWithText("Re-run all jobs").performClick()

        assertThat(events).containsExactly("perform:RERUN_FAILED", "perform:RERUN_ALL").inOrder()
    }

    @Test
    fun a_running_run_can_be_cancelled() {
        setContent(failedRun.copy(run = workflowRun(7, status = RunStatus.IN_PROGRESS, conclusion = null)))

        composeRule.onNodeWithText("Running for 10m").assertIsDisplayed()
        composeRule.onNodeWithText("Cancel run").performClick()

        assertThat(events).containsExactly("perform:CANCEL")
    }

    @Test
    fun signed_out_there_is_nothing_to_press_but_jobs_open() {
        setContent(failedRun, signedIn = false)

        composeRule.onNodeWithText("Re-run failed jobs").assertDoesNotExist()
        composeRule.onNodeWithText("lint").performClick()

        assertThat(events).containsExactly("job:2")
    }

    @Test
    fun while_the_forge_answers_the_actions_wait() {
        setContent(failedRun.copy(pending = RunAction.RERUN_FAILED))

        composeRule.onNodeWithText("Asking GitHub…").assertIsDisplayed()
        composeRule.onNodeWithText("Re-run failed jobs").assertDoesNotExist()
    }

    @Test
    fun a_run_waiting_for_approval_can_be_approved_where_the_forge_allows_it() {
        setContent(failedRun.copy(run = workflowRun(7, conclusion = RunConclusion.ACTION_REQUIRED), jobs = emptyList(), canApprove = true))

        composeRule.onNodeWithText("Re-run failed jobs").assertDoesNotExist()
        composeRule.onNodeWithText("Approve and run").performClick()

        assertThat(events).containsExactly("perform:APPROVE")
    }

    @Test
    fun a_run_waiting_for_approval_offers_no_approval_where_the_forge_can_t() {
        setContent(failedRun.copy(run = workflowRun(7, conclusion = RunConclusion.ACTION_REQUIRED), jobs = emptyList(), canApprove = false))

        composeRule.onNodeWithText("Approve and run").assertDoesNotExist()
    }

    @Test
    fun signed_out_a_waiting_run_offers_no_approval() {
        setContent(failedRun.copy(run = workflowRun(7, conclusion = RunConclusion.ACTION_REQUIRED), jobs = emptyList(), canApprove = true), signedIn = false)

        composeRule.onNodeWithText("Approve and run").assertDoesNotExist()
    }

    @Test
    fun an_approved_run_says_it_starts() {
        setContent(failedRun.copy(run = workflowRun(7, conclusion = RunConclusion.ACTION_REQUIRED), result = RunActionResult(RunAction.APPROVE, null), canApprove = true))

        composeRule.waitUntil(5_000) { composeRule.onAllNodes(hasText("Approved: the run starts")).fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithText("Approved: the run starts").assertIsDisplayed()
    }

    @Test
    fun a_refusal_explains_itself() {
        setContent(failedRun.copy(result = RunActionResult(RunAction.RERUN_ALL, ForgeError.Http(403, "Must have admin rights"))))

        composeRule.waitUntil(5_000) { events.contains("shown") }
        assertThat(events).contains("shown")
    }

    @Test
    fun a_missing_run_offers_a_retry() {
        setContent(RunUiState(repo, 7, error = ForgeError.Http(404, "Not Found")))

        composeRule.onNodeWithText("Couldn't open this run").assertIsDisplayed()
        composeRule.onNodeWithText("Retry").performClick()

        assertThat(events).containsExactly("refresh")
    }

    @Test
    fun without_rerun_a_finished_run_offers_nothing_to_press() {
        setContent(failedRun.copy(canRerun = false))

        composeRule.onNodeWithText("Re-run failed jobs").assertDoesNotExist()
        composeRule.onNodeWithText("Re-run all jobs").assertDoesNotExist()
    }

    @Test
    fun without_rerun_a_running_run_can_still_be_cancelled() {
        setContent(failedRun.copy(run = workflowRun(7, status = RunStatus.IN_PROGRESS, conclusion = null), canRerun = false))

        composeRule.onNodeWithText("Cancel run").assertExists()
    }

    @Test
    fun jobs_a_server_cant_list_point_to_the_runs_page() {
        val selfHosted = RepoId("me", "tool", ForgeInstance(ForgeType.FORGEJO, "git.example.org"))
        setContent(RunUiState(selfHosted, 7, run = workflowRun(7), jobsUnlisted = true, canRerun = false))

        composeRule.onNodeWithText("Jobs aren't listed here").assertIsDisplayed()
        composeRule.onNodeWithText("Open on git.example.org").performClick()

        assertThat(events).contains("browser")
    }

    @Test
    @Config(qualifiers = "w411dp-h2400dp-xhdpi")
    fun every_target_is_48dp_at_least() {
        setContent(failedRun)
        composeRule.assertEveryTargetIsAtLeast48dp()
    }

    @Test
    fun the_jobs_heading_and_the_job_tiles_share_one_left_edge() {
        setContent(failedRun)

        val heading = composeRule.onNodeWithText("2 jobs").fetchSemanticsNode().boundsInRoot.left
        val tiles = composeRule.onAllNodesWithTag(JOB_STATUS_TAG, useUnmergedTree = true).fetchSemanticsNodes().map { it.boundsInRoot.left }

        assertThat(tiles).isNotEmpty()
        tiles.forEach { assertThat(it).isWithin(0.5f).of(heading) }
    }

    private val runningJob = RunJob(3, "tests", RunStatus.IN_PROGRESS, null, start, null, emptyList())
    private val runningRun = RunUiState(repo, 8, run = workflowRun(8, conclusion = null), jobs = listOf(runningJob))

    private fun hasSpinner() = composeRule.onAllNodes(
        androidx.compose.ui.test.SemanticsMatcher.expectValue(
            androidx.compose.ui.semantics.SemanticsProperties.ProgressBarRangeInfo,
            androidx.compose.ui.semantics.ProgressBarRangeInfo.Indeterminate,
        ),
        useUnmergedTree = true,
    ).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun a_running_job_spins_while_animations_play() {
        setContent(runningRun)

        assertThat(hasSpinner()).isTrue()
    }

    @Test
    fun with_the_phone_s_animations_off_a_running_job_shows_a_still_glyph_not_a_frozen_arc() {
        val resolver = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>().contentResolver
        android.provider.Settings.Global.putFloat(resolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        try {
            setContent(runningRun)

            assertThat(hasSpinner()).isFalse()
            composeRule.onNodeWithText("tests").assertExists()
        } finally {
            android.provider.Settings.Global.putFloat(resolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        }
    }

    @Test
    fun a_run_s_artifacts_list_after_its_jobs_and_open_unless_expired() {
        val artifacts = listOf(
            fr.arthurbrugiere.forgeline.core.model.RunArtifact(1, "report", 1_154_768, expired = false),
            fr.arthurbrugiere.forgeline.core.model.RunArtifact(2, "logs-traffic-r4", 5_428_234, expired = true),
        )
        setContent(RunUiState(repo, 7, run = workflowRun(7), jobs = emptyList(), artifacts = artifacts))

        composeRule.onNode(hasScrollAction() and !SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText)).performScrollToNode(hasText("2 artifacts"))
        composeRule.onNodeWithText("2 artifacts").assertIsDisplayed()
        composeRule.onNodeWithText("1.1 MB", substring = true).assertExists()
        composeRule.onNodeWithText("Expired", substring = true).assertExists()
        composeRule.onNodeWithText("report").performClick()
        composeRule.onNodeWithText("logs-traffic-r4").performClick()

        assertThat(events).containsExactly("artifact:report")
    }

    @Test
    fun a_run_without_artifacts_shows_no_such_section() {
        setContent(RunUiState(repo, 7, run = workflowRun(7), jobs = emptyList(), artifacts = emptyList()))

        composeRule.onNodeWithText("artifacts", substring = true).assertDoesNotExist()
    }

    @Test
    fun a_run_s_report_reads_between_its_jobs_and_its_artifacts() {
        val artifact = fr.arthurbrugiere.forgeline.core.model.RunArtifact(2, "trending-report", 700, expired = false)
        val document = fr.arthurbrugiere.forgeline.core.model.ArtifactDocument("report.md", "# Trending\n\nEvery forge was measured.")
        setContent(failedRun.copy(artifacts = listOf(artifact), reports = listOf(fr.arthurbrugiere.forgeline.core.model.RunReport(artifact, document))))

        composeRule.onNode(hasScrollAction() and !SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText)).performScrollToNode(hasText("1 report"))
        composeRule.waitUntil(5_000) { composeRule.onAllNodes(hasText("Every forge was measured.")).fetchSemanticsNodes().isNotEmpty() }
        val report = composeRule.onNodeWithText("Every forge was measured.").fetchSemanticsNode().positionInRoot.y
        assertThat(report).isGreaterThan(composeRule.onNodeWithText("lint").fetchSemanticsNode().positionInRoot.y)
        composeRule.onNode(hasScrollAction() and !SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText)).performScrollToNode(hasText("trending-report"))
        composeRule.onNodeWithText("trending-report").performClick()

        assertThat(events).containsExactly("artifact:trending-report")
    }
}
