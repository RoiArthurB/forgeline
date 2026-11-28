package fr.arthurbrugiere.forgeline.configchecks

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** The nightly job that checks the real forges still answer as the clients assume. */
class LiveWorkflowTest {
    private val workflow = Repo.text(".github/workflows/live.yml")

    @Test
    fun the_checks_skipped_while_a_forge_was_away_show_as_warnings() {
        // Regression: Codeberg answered GitHub's runners 503 around midday UTC each night from 2026-11-23, and the job
        // failed as if its API had changed. Those checks are now skipped; the job has to say which, or a forge away for
        // good would go unchecked unseen.
        val rule = Repo.text("forge/forgejo/src/liveTest/kotlin/fr/arthurbrugiere/forgeline/forge/forgejo/LiveHttp.kt")
        val prefix = Regex("""const val UNAVAILABLE = "([^"]+)"""").find(rule)!!.groupValues[1]

        val step = workflow.substringAfter("- name: List the checks a forge was away for").substringBefore("\n      - ")
        assertThat(step).contains("if: always()")
        assertThat(step).contains("""prefix = "$prefix"""")
        assertThat(step).contains("forge/*/build/test-results/liveTest/*.xml")
        assertThat(step).contains("::warning")
    }
}
