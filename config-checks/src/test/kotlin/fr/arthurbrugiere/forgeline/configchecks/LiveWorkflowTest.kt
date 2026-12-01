package fr.arthurbrugiere.forgeline.configchecks

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

class LiveWorkflowTest {
    private val workflow = Repo.text(".github/workflows/live.yml")
    private val checks = Repo.text("forge/github/src/liveTest/kotlin/fr/arthurbrugiere/forgeline/forge/github/GitHubLiveContractTest.kt")

    @Test
    fun the_checks_needing_an_account_are_given_a_person_s_token_never_the_workflow_s_own() {
        assertThat(workflow).contains("LIVE_TEST_PAT: \${{ secrets.LIVE_TEST_PAT }}\n")
    }

    @Test
    fun public_reads_use_the_workflow_s_own_token_rather_than_the_quota_every_runner_shares() {
        assertThat(workflow).contains("GITHUB_READ_TOKEN: \${{ github.token }}\n")
        assertThat(Repo.text("forge/github/build.gradle.kts")).contains("environment(\"GITHUB_READ_TOKEN\"")
        assertThat(checks).contains("pat.ifBlank { System.getenv(\"GITHUB_READ_TOKEN\").orEmpty() }.ifBlank { null }")
        assertThat(Regex("""pat\.ifBlank""").findAll(checks).count()).isEqualTo(1)
    }

    @Test
    fun the_token_public_reads_use_never_stands_in_for_an_account() {
        assertThat(Regex("""assume\w*\([^\n]*publicToken""").containsMatchIn(checks)).isFalse()
    }

    @Test
    fun what_github_only_gives_a_token_that_can_write_everywhere_is_read_with_the_run_s_own() {
        assertThat(workflow).contains("permissions:\n  contents: read\n  actions: read\n\n")
        assertThat(Regex(""": write""").containsMatchIn(workflow)).isFalse()
        assertThat(checks).contains("System.getenv(\"GITHUB_READ_TOKEN\").orEmpty().ifBlank { pat }")
        for (call in listOf("issueTemplates", "artifacts", "artifactDocuments", "openJobLog")) {
            val tokens = Regex("""\.$call\((\w+)""").findAll(checks).map { it.groupValues[1] }.toSet()
            assertWithMessage("%s", call).that(tokens).containsExactly("runToken")
        }
    }
}
