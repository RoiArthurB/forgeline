package fr.arthurbrugiere.forgeline.forge.sourcehut

import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.RunConclusion
import fr.arthurbrugiere.forgeline.core.model.RunStatus
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.ByteArrayOutputStream

class SourceHutActionsApiTest {
    private val scdoc = RepoId("~sircmpwn", "scdoc", ForgeInstance.SourceHut)

    private fun <T> ForgeResult<T>.value(): T = if (this is ForgeResult.Success) value else error("$this")

    private fun job(id: Int, status: String, tags: String, note: String? = null, tasks: String = "[]") =
        """{"__typename":"Job","id":$id,"created":"2026-11-26T21:13:23Z","updated":"2026-11-26T21:15:00Z","status":"$status",""" +
            """"note":${note?.let { "\"$it\"" } ?: "null"},"tags":$tags,"image":"alpine/edge","owner":{"__typename":"User","canonicalName":"~sircmpwn"},"tasks":$tasks}"""

    private fun task(id: Int, name: String, status: String) =
        """{"__typename":"Task","id":$id,"created":"2026-11-26T21:13:30Z","updated":"2026-11-26T21:14:00Z","name":"$name","status":"$status"}"""

    private fun page(jobs: List<String>, cursor: String?) =
        """{"data":{"userByName":{"jobs":{"results":[${jobs.joinToString(",")}],"cursor":${cursor?.let { "\"$it\"" } ?: "null"}}}}}"""

    @Test
    fun a_repository_s_builds_are_its_owner_s_jobs_tagged_with_its_name() = runTest {
        val fake = FakeSourceHut(
            listOf(
                "query OwnerJobs(" to { request ->
                    if (request.string("cursor") == null) {
                        page(
                            listOf(
                                job(11, "SUCCESS", """["scdoc","alpine"]""", note = "Fix the man page\\n\\n[abc1234][0] — [Drew][1]\\n\\n[0]: https://git.sr.ht/~sircmpwn/scdoc/commit/abc1234"),
                                job(12, "FAILED", """["hare"]"""),
                            ),
                            "next",
                        )
                    } else {
                        page(listOf(job(10, "TIMEOUT", """["SCDOC"]""", note = "[abc1234][0] — [Drew][1]\\n\\n[0]: https://git.sr.ht/x")), null)
                    }
                },
            ),
        )

        val runs = SourceHutActionsApi(fake.client).runs(TOKEN, scdoc).value()

        assertThat(runs.map { it.id }).containsExactly(11L, 10L).inOrder()
        assertThat(runs.first().title).isEqualTo("Fix the man page")
        assertThat(runs.first().workflowName).isEqualTo("alpine")
        assertThat(runs.first().webUrl).isEqualTo("https://builds.sr.ht/~sircmpwn/job/11")
        assertThat(runs.first().status to runs.first().conclusion).isEqualTo(RunStatus.COMPLETED to RunConclusion.SUCCESS)
        assertThat(runs.last().title).isEqualTo("abc1234 — Drew")
        assertThat(runs.last().workflowName).isEqualTo("alpine/edge")
        assertThat(runs.last().conclusion).isEqualTo(RunConclusion.TIMED_OUT)
        assertThat(fake.requests.map { it.host }.distinct()).containsExactly("builds.sr.ht")
        assertThat(fake.requests.map { it.string("owner") }.distinct()).containsExactly("sircmpwn")
    }

    @Test
    fun a_build_is_one_job_whose_steps_are_its_setup_and_tasks() = runTest {
        val fake = FakeSourceHut(
            listOf(
                "query Job(" to { _ ->
                    """{"data":{"job":${job(11, "RUNNING", """["scdoc"]""", tasks = "[${task(1, "build", "SUCCESS")},${task(2, "test", "RUNNING")},${task(3, "deploy", "PENDING")}]")}}}"""
                },
            ),
        )
        val api = SourceHutActionsApi(fake.client)

        val jobs = api.jobs(TOKEN, scdoc, 11).value()
        val job = jobs.single()

        assertThat(job.id).isEqualTo(11L)
        assertThat(job.status).isEqualTo(RunStatus.IN_PROGRESS)
        assertThat(job.steps.map { it.name }).containsExactly("Set up job", "build", "test", "deploy").inOrder()
        assertThat(job.steps.map { it.conclusion }).containsExactly(null, RunConclusion.SUCCESS, null, null).inOrder()
        assertThat(job.steps.map { it.startedAt != null }).containsExactly(true, true, true, false).inOrder()
        assertThat(api.job(TOKEN, scdoc, 11, 11).value()).isEqualTo(job)
        assertThat(api.run(TOKEN, scdoc, 11).value().status).isEqualTo(RunStatus.IN_PROGRESS)
    }

    @Test
    fun a_job_of_another_repository_is_not_found_here() = runTest {
        val fake = FakeSourceHut(listOf("query Job(" to { _ -> """{"data":{"job":${job(12, "FAILED", """["hare"]""")}}}""" }))

        val run = SourceHutActionsApi(fake.client).run(TOKEN, scdoc, 12)

        assertThat((run as ForgeResult.Failure).error).isInstanceOf(ForgeError.Http::class.java)
    }

    @Test
    fun a_log_is_the_setup_then_each_task_that_ran_under_its_name() = runTest {
        val logs = """{"__typename":"Log","fullURL":"https://logs.sr.ht/~sircmpwn/11/log"}"""
        val fake = FakeSourceHut(
            listOf(
                "query JobLogs(" to { _ ->
                    """{"data":{"job":{"log":$logs,"tasks":[""" +
                        """{"name":"build","status":"SUCCESS","log":{"__typename":"Log","fullURL":"https://logs.sr.ht/~sircmpwn/11/build/log"}},""" +
                        """{"name":"deploy","status":"SKIPPED","log":{"__typename":"Log","fullURL":"https://logs.sr.ht/~sircmpwn/11/deploy/log"}}]}}}"""
                },
            ),
            blobs = mapOf(
                "https://logs.sr.ht/~sircmpwn/11/log" to "[#11] Booting image alpine/edge\n",
                "https://logs.sr.ht/~sircmpwn/11/build/log" to "+ make\ncc -o scdoc",
            ),
        )
        val out = ByteArrayOutputStream()

        SourceHutActionsApi(fake.client).downloadJobLog(TOKEN, scdoc, 11, out).value()

        assertThat(out.toString(Charsets.UTF_8)).isEqualTo("⭐ Run Set up job\n[#11] Booting image alpine/edge\n⭐ Run build\n+ make\ncc -o scdoc\n")
        assertThat(fake.tokens.distinct()).containsExactly("Bearer $TOKEN")
    }

    @Test
    fun cancelling_a_build_names_its_job() = runTest {
        val fake = FakeSourceHut(listOf("mutation CancelJob(" to { _ -> """{"data":{"cancel":{"id":11}}}""" }))
        val api = SourceHutActionsApi(fake.client)

        assertThat(api.cancel(TOKEN, scdoc, 11)).isEqualTo(ForgeResult.Success(Unit))
        assertThat(fake.requests.single().string("id")).isEqualTo("11")
        assertThat(api.supportsRerun).isFalse()
    }

    @Test
    fun nothing_is_asked_without_a_token() = runTest {
        val fake = FakeSourceHut(emptyList())

        assertThat(SourceHutActionsApi(fake.client).runs(null, scdoc)).isEqualTo(ForgeResult.Failure(ForgeError.Unauthorized))
        assertThat(fake.requests).isEmpty()
    }

    @Test
    fun a_note_s_title_drops_link_references() {
        assertThat(SourceHutActionsApi.noteTitle("[Fix](https://x) the [bug][0]\n\n[0]: https://y")).isEqualTo("Fix the bug")
        assertThat(SourceHutActionsApi.noteTitle("[0]: https://y")).isNull()
        assertThat(SourceHutActionsApi.noteTitle(null)).isNull()
    }
}
