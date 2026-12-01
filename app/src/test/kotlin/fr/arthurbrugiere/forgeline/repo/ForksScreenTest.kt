package fr.arthurbrugiere.forgeline.repo

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.PHONE
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.RepoSummary
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class ForksScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val events = mutableListOf<String>()
    private val repo = RepoId("octo", "repo")

    private fun setContent(state: ForksUiState) = composeRule.setContent {
        ForksScreen(state, onBack = {}, onOpenRepo = { events += "repo:${it.fullName}" }, onLoadMore = {}, onRetry = { events += "retry" })
    }

    @Test
    fun each_fork_opens_its_repository() {
        setContent(ForksUiState(repo, forks = listOf(RepoSummary(RepoId("ana", "repo"), "A kept-alive fork", null, 12, 0, true, null)), nextPage = null, isLoading = false))

        composeRule.onNodeWithText("Forks").assertIsDisplayed()
        composeRule.onNodeWithText("ana/repo", substring = true).performClick()

        assertThat(events).containsExactly("repo:ana/repo")
    }

    @Test
    fun no_fork_says_so() {
        setContent(ForksUiState(repo, nextPage = null, isLoading = false))

        composeRule.onNodeWithText("No one has forked octo/repo yet.").assertIsDisplayed()
    }
}
