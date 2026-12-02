package fr.arthurbrugiere.forgeline.gist

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.PHONE
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.model.Gist
import fr.arthurbrugiere.forgeline.core.model.GistFile
import fr.arthurbrugiere.forgeline.core.testing.gistSummary
import fr.arthurbrugiere.forgeline.core.ui.theme.ForgelineTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class GistScreensTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val events = mutableListOf<String>()

    private fun list(state: GistsUiState) {
        composeRule.setContent {
            ForgelineTheme {
                GistsScreen(
                    state, onBack = { events += "back" }, onOpenGist = { events += "gist:$it" }, onLoadMore = { events += "more" }, onRetry = { events += "retry" },
                    nowMillis = Instant.parse("2026-12-01T08:00:00Z").toEpochMilli(),
                )
            }
        }
        composeRule.waitForIdle()
    }

    private fun page(state: GistUiState) {
        composeRule.setContent {
            ForgelineTheme {
                GistScreen(
                    state, onBack = { events += "back" }, onRetry = { events += "retry" }, onSelectFile = { events += "file:$it" },
                    onOpenUser = { events += "user:$it" }, onOpenInBrowser = { events += "browser:$it" }, onLinkClick = { events += "link:$it" },
                )
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun a_gist_shows_its_description_and_files_and_opens() {
        list(GistsUiState("octocat", gists = listOf(gistSummary("a1", description = "Handy shell tricks", files = listOf("tricks.sh", "more.sh"))), nextPage = null, isLoading = false))

        composeRule.onNodeWithText("Gists").assertIsDisplayed()
        composeRule.onNodeWithText("tricks.sh · 1 more file · Kotlin", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Handy shell tricks").performClick()

        assertThat(events).containsExactly("gist:a1")
    }

    @Test
    fun someone_without_gists_is_said_to_have_none() {
        list(GistsUiState("octocat", nextPage = null, isLoading = false))

        composeRule.onNodeWithText("octocat hasn't shared any gist.").assertIsDisplayed()
    }

    @Test
    fun gists_that_couldn_t_load_are_offered_again() {
        list(GistsUiState("octocat", isLoading = false, error = ForgeError.Network))

        composeRule.onNodeWithText("Retry").performClick()

        assertThat(events).contains("retry")
    }

    private val twoFiles = Gist(
        gistSummary("a1", description = "Two files", files = listOf("a.kt", "notes.md")),
        listOf(GistFile("a.kt", "Kotlin", "val answer = 42", false, null), GistFile("notes.md", "Markdown", "# Notes", false, null)),
        "https://gist.github.com/octocat/a1",
    )

    @Test
    fun a_gist_s_code_shows_and_its_owner_opens() {
        page(GistUiState("a1", gist = twoFiles, isLoading = false))

        composeRule.onNodeWithText("Two files").assertIsDisplayed()
        composeRule.onNodeWithText("val answer = 42").assertIsDisplayed()
        composeRule.onNodeWithText("@octocat").performClick()

        assertThat(events).containsExactly("user:octocat")
    }

    @Test
    fun a_markdown_file_is_rendered() {
        page(GistUiState("a1", gist = twoFiles, file = 1, isLoading = false))

        composeRule.waitUntil(5_000) { composeRule.onAllNodes(androidx.compose.ui.test.hasText("Notes")).fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithText("# Notes").assertDoesNotExist()
    }

    @Test
    fun a_file_too_large_to_send_whole_opens_raw() {
        val big = twoFiles.copy(files = listOf(GistFile("big.log", null, "start", true, "https://gist.githubusercontent.com/raw/big.log")))
        page(GistUiState("a1", gist = big, isLoading = false))

        composeRule.onNodeWithText("Open raw file").performClick()

        assertThat(events).containsExactly("browser:https://gist.githubusercontent.com/raw/big.log")
    }

    @Test
    fun a_gist_that_couldn_t_load_is_offered_again() {
        page(GistUiState("a1", isLoading = false, error = ForgeError.Network))

        composeRule.onNodeWithText("Retry").performClick()

        assertThat(events).containsExactly("retry")
    }
}
