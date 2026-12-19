package fr.arthurbrugiere.forgeline.configchecks

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

class BenchmarksTest {
    private val dir = "baselineprofile/src/main/kotlin/fr/arthurbrugiere/forgeline/baselineprofile"

    @Test
    fun every_benchmark_opens_the_app_past_the_tour_a_first_launch_starts_with() {
        val launching = Repo.sources(Regex("""^baselineprofile/src/.*\.kt$"""))
            .filter { "startActivityAndWait()" in it.readText() }
            .map { it.name }
            .toList()

        assertWithMessage("files launching the app by themselves").that(launching).containsExactly("Journeys.kt")
        val sharedOpenings = mapOf("StartupBenchmark" to Regex("""private fun coldStart"""), "ScreenBenchmark" to Regex("""private fun measure"""))
        for (file in listOf("BaselineProfileGenerator", "ScrollBenchmark", "StartupBenchmark", "ScreenBenchmark")) {
            val text = Repo.text("$dir/$file.kt")
            val openings = sharedOpenings[file] ?: Regex("""@Test|@Before""")
            assertWithMessage("openings in %s", file).that(Regex("""openPastTour\(\)""").findAll(text).count()).isEqualTo(openings.findAll(text).count())
        }
    }

    @Test
    fun what_the_journeys_look_for_by_name_is_what_the_app_calls_it() {
        val strings = Regex("""<string [^>]*>([^<]*)</string>""").findAll(Repo.text("app/src/main/res/values/strings.xml")).map { it.groupValues[1] }.toSet()
        val lookedFor = Regex("""(?:By\.desc|By\.text|openTab|visit)\("([^"$]+)"""").findAll(Repo.text("$dir/Journeys.kt")).map { it.groupValues[1] }.toSet()

        assertWithMessage("names looked for").that(lookedFor).containsAtLeast("Skip", "Inbox", "Feed", "Trending", "You")
        assertWithMessage("names the app has").that(strings).containsAtLeastElementsIn(lookedFor)
    }

    @Test
    fun the_benchmarks_run_by_hand_before_a_release_rather_than_every_week() {
        val workflow = Repo.text(".github/workflows/performance.yml")

        assertWithMessage("started by hand").that(workflow).contains("workflow_dispatch:")
        assertWithMessage("on a schedule").that(workflow).doesNotContain("schedule:")
        assertWithMessage("in the release steps").that(Repo.text("docs/RELEASING.md")).contains("performance.yml")
    }
}
