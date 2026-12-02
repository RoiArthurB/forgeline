package fr.arthurbrugiere.forgeline.pull

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.PHONE
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.model.Comparison
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.testing.changedFile
import fr.arthurbrugiere.forgeline.core.testing.commit
import fr.arthurbrugiere.forgeline.repo.Loadable
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class CompareScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val events = mutableListOf<String>()
    private val tools = RepoId("octo", "tools")
    private val ahead = Comparison(listOf(commit("b2", "Retry uploads"), commit("a1", "Log failures")), listOf(changedFile("a.kt"), changedFile("b.kt")), aheadBy = 2, behindBy = 3)

    private fun setContent(state: CompareUiState) {
        composeRule.setContent {
            CompareScreen(
                state = state,
                onBack = { events += "back" },
                onLoadRefs = { events += "refs" },
                onRetryRefs = { events += "retry-refs" },
                onBaseChange = { events += "base:$it" },
                onHeadChange = { events += "head:$it" },
                onSwap = { events += "swap" },
                onRetry = { events += "retry" },
                onOpenCommit = { events += "commit:$it" },
                onOpenFiles = { base, head -> events += "files:$base...$head" },
                onOpenInBrowser = { events += "browser:$it" },
                nowMillis = 0,
            )
        }
    }

    @Test
    fun a_comparison_says_how_far_apart_the_refs_are_and_lists_the_commits() {
        setContent(CompareUiState(tools, base = "main", head = "fix/retry", comparison = Loadable.Loaded(ahead)))

        composeRule.onNodeWithText("fix/retry is 2 commits ahead of main and 3 commits behind it").assertExists()
        composeRule.onNodeWithText("Retry uploads").performClick()
        composeRule.onNodeWithText("2 files changed").performClick()

        assertThat(events).containsExactly("commit:b2", "files:main...fix/retry").inOrder()
    }

    @Test
    fun nothing_ahead_says_so() {
        setContent(CompareUiState(tools, base = "main", head = "old", comparison = Loadable.Loaded(Comparison(emptyList(), emptyList(), aheadBy = 0, behindBy = 4))))

        composeRule.onNodeWithText("old has no commit that main lacks.").assertExists()
        composeRule.onNodeWithText("0 files changed").assertDoesNotExist()
    }

    @Test
    fun a_forge_without_a_diff_api_sends_the_files_to_its_website() {
        val codeberg = RepoId("forgejo", "forgejo", ForgeInstance.Codeberg)
        setContent(CompareUiState(codeberg, base = "v1.0", head = "forgejo", comparison = Loadable.Loaded(ahead.copy(files = null))))

        composeRule.onNodeWithText("Files changed, on Codeberg").performClick()

        assertThat(events).containsExactly("browser:https://codeberg.org/forgejo/forgejo/compare/v1.0...forgejo")
    }

    @Test
    fun the_two_refs_open_their_pickers_and_swap() {
        setContent(CompareUiState(tools, base = "main", head = "fix/retry", comparison = Loadable.Loaded(ahead)))

        composeRule.onNode(hasContentDescription("Swap the two")).performClick()

        assertThat(events).containsExactly("swap")
    }

    @Test
    fun without_a_ref_to_compare_with_it_asks_for_one() {
        setContent(CompareUiState(tools, base = "main"))

        composeRule.onNodeWithText("Pick a branch or tag to compare with main.").assertExists()
        composeRule.onNode(hasContentDescription("Swap the two")).assertDoesNotExist()
    }

    @Test
    fun a_failed_comparison_can_be_asked_again() {
        setContent(CompareUiState(tools, base = "main", head = "fix/retry", comparison = Loadable.Failed(ForgeError.Network)))

        composeRule.onNodeWithText("Retry").performClick()

        assertThat(events).containsExactly("retry")
    }
}
