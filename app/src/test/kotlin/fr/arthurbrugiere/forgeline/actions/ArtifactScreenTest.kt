package fr.arthurbrugiere.forgeline.actions

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performFirstLinkClick
import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.PHONE
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.HtmlReport
import fr.arthurbrugiere.forgeline.core.model.ArtifactDocument
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.RunArtifact
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class ArtifactScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var dispatcher: androidx.activity.OnBackPressedDispatcher? = null
    private val events = mutableListOf<String>()
    private val repo = RepoId("RoiArthurB", "GAMA-GC-Benchmark")
    private val report = RunArtifact(12520640926, "report", 1_154_768, expired = false)
    private val loaded = ArtifactUiState(repo, 7, report, isLoading = false)

    private fun read(vararg documents: ArtifactDocument) = ArtifactUiState(repo, 7, report, documents.toList(), isLoading = false)

    private fun setContent(state: ArtifactUiState) {
        composeRule.setContent {
            dispatcher = androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
            ArtifactScreen(
                state = state,
                onBack = {},
                onRetry = { events += "retry" },
                onSelect = { events += "select:$it" },
                onSelectBack = { events += "back" },
                onSignIn = { events += "signin" },
                onOpenInBrowser = { events += "browser" },
                onLinkClick = { events += "link:$it" },
            )
        }
    }

    @Test
    fun a_report_reads_as_markdown_under_the_artifact_s_name() {
        // GAMA-GC-Benchmark's report, its first heading and a row of its first table.
        val markdown = "# GAMA garbage-collector benchmark\n\n| config | sim time |\n|---|---|\n| `serial` | x0.927 |\n"
        setContent(read(ArtifactDocument("report/report.md", markdown)))

        composeRule.onNodeWithText("report").assertIsDisplayed()
        // The Markdown is read off the main thread first.
        composeRule.waitUntil(5_000) { composeRule.onAllNodesWithText("GAMA garbage-collector benchmark").fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithText("GAMA garbage-collector benchmark").assertIsDisplayed()
        composeRule.onNodeWithText("report/report.md").assertIsDisplayed()
    }

    @Test
    fun several_files_are_listed_to_pick_from() {
        setContent(read(ArtifactDocument("README.md", "Read me"), ArtifactDocument("report/report.md", "# Report")))

        composeRule.onNodeWithText("report/report.md").performClick()

        assertThat(events).containsExactly("select:report/report.md")
    }

    @Test
    fun an_artifact_with_nothing_to_read_says_so_and_leads_to_the_forge() {
        setContent(read())

        composeRule.onNodeWithText("Nothing to read in it").assertIsDisplayed()
        composeRule.onNodeWithText("Open on GitHub").performClick()

        assertThat(events).containsExactly("browser")
    }

    @Test
    fun signed_out_it_asks_to_sign_in() {
        setContent(loaded.copy(error = ForgeError.Unauthorized))

        composeRule.onNodeWithText("GitHub hands artifacts to signed-in accounts only.", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Sign in").performClick()

        assertThat(events).containsExactly("signin")
    }

    @Test
    fun one_too_large_to_read_here_says_how_large() {
        setContent(loaded.copy(artifact = report.copy(sizeBytes = 80L * 1024 * 1024), error = ForgeError.Http(413, "Artifact too large to read")))

        composeRule.onNodeWithText("Too large to read here").assertIsDisplayed()
        composeRule.onNodeWithText("This artifact is 80 MB; Forgeline reads the ones up to 25 MB.").assertExists()
    }

    private val index = ArtifactDocument("tests/index.html", HtmlReport.markdownOf("<h1>All Results</h1><p><a href='LiveTest/index.html'>LiveTest</a> <a href='lost.html'>Lost</a> <a href='https://www.gradle.org'>Gradle</a></p>"))
    private val suite = ArtifactDocument("tests/LiveTest/index.html", HtmlReport.markdownOf("<p>it_reads &lt;init&gt; a*b*c list[0](x) R&amp;D</p>"))

    private fun awaitText(text: String) = composeRule.waitUntil(5_000) { composeRule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }

    private fun clickLink(text: String) {
        // As read, not the Markdown shown until it is.
        awaitText("LiveTest Lost Gradle")
        composeRule.onNodeWithText("LiveTest Lost Gradle").performFirstLinkClick { it.start == "LiveTest Lost Gradle".indexOf(text) }
    }

    @Test
    fun a_page_opens_the_artifact_s_other_pages_and_leaves_for_what_it_doesn_t_hold() {
        setContent(read(index, suite))

        clickLink("LiveTest")
        clickLink("Lost")
        clickLink("Gradle")

        assertThat(events).containsExactly("select:tests/LiveTest/index.html", "browser", "link:https://www.gradle.org").inOrder()
    }

    @Test
    fun a_page_s_words_read_as_they_are_written() {
        setContent(read(suite))

        awaitText("it_reads <init> a*b*c list[0](x) R&D")
    }

    @Test
    fun back_from_a_page_reached_from_another_goes_back_to_it() {
        setContent(read(index, suite).copy(trail = listOf(suite.path)))
        awaitText("it_reads")

        composeRule.runOnIdle { dispatcher!!.onBackPressed() }

        assertThat(events).containsExactly("back")
    }
}
