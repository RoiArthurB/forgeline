package fr.arthurbrugiere.forgeline.configchecks

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * Each workflow keeps its report as Markdown in an artifact named for it: GitHub's API doesn't give a run's summary, so
 * Forgeline could open none of this project's runs, which only kept "github-pages" and HTML (2026-11-30).
 */
class RunReportsTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun report(vararg args: String): String {
        val process = ProcessBuilder("python3", Repo.file("tools/reports/report.py").path, *args).directory(folder.root).redirectErrorStream(true)
            .apply { environment().remove("GITHUB_STEP_SUMMARY") }.start()
        val output = process.inputStream.bufferedReader().readText()
        assertWithMessage(output).that(process.waitFor()).isEqualTo(0)
        return File(folder.root, "report.md").readText()
    }

    private fun file(path: String, text: String) = File(folder.root, path).apply { parentFile.mkdirs() }.writeText(text)

    private fun trending(vararg outcomes: String, published: String = "success"): String {
        file("outcomes.txt", outcomes.joinToString("\n"))
        return report("trending", "report.md", "outcomes.txt", "site", published)
    }

    private fun data(forge: String, day: LocalDate) {
        file("site/$forge/trending.json", """{"generatedAt":"${day}T10:36:52.5Z","daily":[{"owner":"o","name":"a_b|c","stars":7,"periodStars":2}]}""")
        file("site/$forge/state.json", """{"days":[1,2],"repos":{"o/a":1}}""")
    }

    private val today = LocalDate.now(ZoneOffset.UTC)

    @Test
    fun a_forge_showing_old_data_is_marked_with_its_age() {
        // Regression: gitea.com's 429s kept its old data published on 4 of 5 days, in runs that were green (2026-11-29).
        data("codeberg", today)
        data("gitlab", today)
        data("gitea", today.minusDays(3))

        val report = trending("codeberg measured", "gitlab measured", "gitea old")

        assertThat(report).contains("> **Old data:** Gitea, last measured ${today.minusDays(3)} (3 days old).")
        assertThat(report).contains("| Gitea | **OLD DATA**: couldn't be measured | ${today.minusDays(3)} (3 days old) | 1 | 2 |")
        assertThat(report).contains("| Codeberg | Measured now | $today (today) | 1 | 2 |")
        assertThat(report).contains("""| o/a\_b\|c | 7 | 2 |""")
    }

    @Test
    fun only_a_run_that_measured_every_forge_says_so() {
        for (forge in listOf("codeberg", "gitlab", "gitea")) data(forge, today)

        assertThat(trending("codeberg measured", "gitlab measured", "gitea measured")).contains("Every forge was measured.")
        assertThat(trending("codeberg republished", "gitlab republished", "gitea republished")).contains("Republished, without measuring.")
        val stopped = trending("codeberg measured", published = "skipped")
        assertThat(stopped).contains("**Nothing was published**")
        assertThat(stopped).contains("**Not reached:** GitLab, Gitea")
        assertThat(stopped).doesNotContain("Every forge was measured.")
        assertThat(trending("codeberg old", "gitlab old", "gitea missing", published = "skipped")).doesNotContain("again.")
    }

    @Test
    fun a_failed_test_is_named_with_why() {
        file(
            "forge/github/build/test-results/liveTest/TEST-a.xml",
            """<testsuite><testcase name="it_reads" classname="x.y.LiveTest" time="1.5"><failure message="m">HTTP 403 ```</failure></testcase>
               <testcase name="b" classname="x.y.LiveTest" time="0"><skipped/></testcase></testsuite>""",
        )

        val report = report("tests", "Live", "report.md", "--step", "Live tests=failure", ".")

        assertThat(report).contains("**1 of 2 tests failed**, 1 skipped.")
        assertThat(report).contains("| forge/github | 2 | 1 | 1 | 1.5 s |")
        assertThat(report).contains("### LiveTest: it\\_reads")
        assertThat(report).contains("~~~\nHTTP 403 ```\n~~~")
    }

    @Test
    fun a_run_that_failed_without_a_failed_test_never_reads_as_passed() {
        assertThat(report("tests", "CI", "report.md", "--step", "Format=failure", ".")).contains("**No test results.**")
        file("core/build/test-results/test/TEST-a.xml", """<testsuite><testcase name="a" classname="A" time="0"/></testsuite>""")
        assertThat(report("tests", "CI", "report.md", "--step", "Format=failure", "--step", "Tests=", ".")).contains("**The run failed**")
        file("core/build/test-results/test/TEST-b.xml", "<testsuite><testcase")
        assertThat(report("tests", "CI", "report.md", ".")).contains("1 result files couldn't be read")
    }

    @Test
    fun each_workflow_keeps_its_report_under_its_own_name() {
        val names = mapOf("ci" to "test-report", "live" to "live-report", "trending" to "trending-report", "performance" to "benchmark-report")
        for ((workflow, name) in names) {
            assertWithMessage(workflow).that(Repo.text(".github/workflows/$workflow.yml")).containsMatch("""name: $name\n\s+path: report\.md""")
        }
        assertThat(Repo.text(".github/workflows/ci.yml")).containsMatch("""name: emulator-report-.*\n\s+path: report\.md""")
    }

    @Test
    fun the_trending_job_says_how_each_forge_went() {
        val workflow = Repo.text(".github/workflows/trending.yml")
        val measure = workflow.substringAfter("- name: Measure").substringBefore("- name: Name the latest release")
        for (outcome in listOf("measured", "old", "missing", "republished")) {
            assertThat(measure).contains("""echo "${'$'}forge $outcome" >> "${'$'}outcomes"""")
        }
        // The loop's own $status is the last HTTP answer: the file of outcomes must not share its name.
        assertThat(measure).doesNotContain(">> \"\$status\"")
        assertThat(workflow.indexOf("report.py trending")).isGreaterThan(workflow.indexOf("id: deploy"))
    }
}
