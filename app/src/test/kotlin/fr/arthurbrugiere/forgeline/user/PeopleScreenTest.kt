package fr.arthurbrugiere.forgeline.user

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.PHONE
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.model.Relation
import fr.arthurbrugiere.forgeline.core.model.UserSummary
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class PeopleScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val events = mutableListOf<String>()

    private fun setContent(state: PeopleUiState) = composeRule.setContent {
        PeopleScreen(state, onBack = { events += "back" }, onOpenUser = { events += "user:$it" }, onLoadMore = { events += "more" }, onRetry = { events += "retry" })
    }

    @Test
    fun each_follower_opens_their_profile() {
        setContent(PeopleUiState("octocat", Relation.FOLLOWERS, people = listOf(UserSummary("ada", null, isOrganization = false)), nextPage = null, isLoading = false))

        composeRule.onNodeWithText("Followers").assertIsDisplayed()
        composeRule.onNodeWithText("ada").performClick()

        assertThat(events).containsExactly("user:ada")
    }

    @Test
    fun an_empty_list_says_whom_it_is_about() {
        setContent(PeopleUiState("octocat", Relation.FOLLOWING, nextPage = null, isLoading = false))

        composeRule.onNodeWithText("octocat doesn't follow anyone yet.").assertIsDisplayed()
    }

    @Test
    fun a_failure_offers_to_try_again() {
        setContent(PeopleUiState("octocat", Relation.FOLLOWERS, isLoading = false, error = ForgeError.Network))

        composeRule.onNodeWithText("Retry").performClick()

        assertThat(events).containsExactly("retry")
    }
}
