package fr.arthurbrugiere.forgeline.configchecks

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

class TrendingWorkflowTest {
    private val workflow = Repo.text(".github/workflows/trending.yml")

    @Test
    fun only_a_missing_history_starts_afresh() {
        assertThat(workflow).contains("404)")
        assertThat(workflow).containsMatch("""\*\)[^\n]*exit 1""")
    }

    @Test
    fun runs_never_overlap() {
        assertThat(workflow).containsMatch("""cancel-in-progress:\s*false""")
    }

    @Test
    fun one_forge_failing_keeps_its_history_in_the_deployment() {
        assertThat(workflow).contains("""cp "previous-${'$'}forge.json" "site/${'$'}forge/state.json"""")
        assertThat(workflow).contains("""[ "${'$'}measured" -gt 0 ]""")
    }

    @Test
    fun the_app_reads_the_file_the_job_publishes() {
        val url = Regex("""forgeline\.codebergTrendingUrl=(\S+)""").find(Repo.text("gradle.properties"))!!.groupValues[1]
        assertThat(url).startsWith("https://")
        assertThat(url).endsWith("/codeberg/trending.json")
        assertThat(workflow).contains("for forge in codeberg gitlab gitea")
        assertThat(workflow).contains("site/${'$'}forge")
        assertThat(workflow).containsMatch("""path:\s*site""")
        assertThat(workflow).contains("${'$'}base/state.json")
    }

    @Test
    fun every_forge_the_job_measures_has_its_address_in_the_app() {
        for (forge in Regex("""for forge in ([a-z ]+); do""").find(workflow)!!.groupValues[1].split(' ')) {
            val url = Regex("""forgeline\.${forge}TrendingUrl=(\S+)""").find(Repo.text("gradle.properties"))?.groupValues?.get(1)
            assertWithMessage(forge).that(url).endsWith("/$forge/trending.json")
        }
    }

    @Test
    fun landing_page_lives_in_site_and_deploys_without_losing_trending_history() {
        val index = Repo.text("site/index.html")
        assertThat(index).contains("Forgeline")
        assertThat(workflow).contains("site/**")
        assertThat(workflow).contains("""REPUBLISH: ${'$'}{{ github.event_name == 'push' || inputs.republish == true }}""")
        assertThat(workflow).contains("""if [ "${'$'}REPUBLISH" = "true" ]; then""")
    }

    @Test
    fun landing_page_names_the_latest_release() {
        assertThat(Regex("""data-version>v[^<]+<""").findAll(Repo.text("site/index.html")).count()).isAtLeast(1)
        val stamp = workflow.indexOf("gh release view")
        assertThat(stamp).isAtLeast(0)
        assertThat(stamp).isLessThan(workflow.indexOf("upload-pages-artifact"))
        assertThat(workflow).contains("data-version")
    }

    @Test
    fun a_forge_left_unmeasured_fails_the_run_after_the_others_are_published() {
        val fresh = workflow.substringAfter("\n  fresh:")
        assertThat(fresh).contains("needs: measure")
        assertThat(fresh).contains("UNMEASURED: ${'$'}{{ needs.measure.outputs.unmeasured }}")
        assertThat(fresh).contains("exit 1")
        assertThat(workflow).contains("unmeasured: ${'$'}{{ steps.measure.outputs.unmeasured }}")
        assertThat(workflow.substringBefore("\n  fresh:")).contains("deploy-pages")
    }

    @Test
    fun a_deploy_that_finds_no_uploaded_site_tries_again_after_a_wait() {
        val first = workflow.substringAfter("- id: deploy\n").substringBefore("- ")
        assertThat(first).contains("continue-on-error: true")
        val again = workflow.substringAfter("- id: deploy-again\n").substringBefore("- ")
        assertThat(again).contains("if: steps.deploy.outcome == 'failure'")
        assertThat(again).contains("deploy-pages")
        assertThat(workflow.substring(workflow.indexOf("- id: deploy\n"), workflow.indexOf("- id: deploy-again"))).containsMatch("""sleep \d+""")
        assertThat(workflow).contains("steps.deploy.outputs.page_url || steps.deploy-again.outputs.page_url")
        assertThat(workflow).contains("steps.deploy.outcome == 'success' && 'success' || steps.deploy-again.outcome")
    }
}
