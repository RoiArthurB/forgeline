package fr.arthurbrugiere.forgeline.release

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.PHONE
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.ui.theme.ForgelineTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class NewReleaseScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val events = mutableListOf<String>()
    private val repo = RepoId("octo", "repo")
    private val fresh = NewReleaseUiState(repo, target = "main")

    private fun setContent(state: NewReleaseUiState, signedIn: Boolean = true) {
        composeRule.setContent {
            ForgelineTheme {
                NewReleaseScreen(
                    state = state, signedIn = signedIn,
                    onTagChange = { events += "tag:$it" }, onTargetChange = { events += "target:$it" },
                    onNameChange = { events += "name:$it" }, onNotesChange = { events += "notes:$it" },
                    onPrereleaseChange = { events += "prerelease:$it" },
                    onSend = { events += "send" }, onSignIn = { events += "sign-in" }, onBack = { events += "back" },
                )
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun its_tag_name_and_notes_are_written_and_it_waits_for_a_tag() {
        setContent(fresh)
        composeRule.onNodeWithText("Publish release").performScrollTo().assertIsNotEnabled()

        composeRule.onAllNodes(hasSetTextAction())[0].performTextInput("v1.0.0")
        composeRule.onAllNodes(hasSetTextAction())[2].performTextInput("First")
        composeRule.onAllNodes(hasSetTextAction())[3].performTextInput("All new.")

        assertThat(events).containsAtLeast("tag:v1.0.0", "name:First", "notes:All new.").inOrder()
    }

    @Test
    fun it_comes_from_the_default_branch_and_says_when_that_matters() {
        setContent(fresh)

        composeRule.onNodeWithText("main").assertIsDisplayed()
        composeRule.onNodeWithText("Used only when the tag doesn't exist yet: it's made on this branch's latest commit.").assertIsDisplayed()
    }

    @Test
    fun with_a_tag_it_is_published_and_can_be_marked_a_pre_release() {
        setContent(fresh.copy(tag = "v1.0.0"))

        composeRule.onNodeWithText("Pre-release").performScrollTo().performClick()
        composeRule.onNodeWithText("Publish release").performScrollTo().assertIsEnabled().performClick()

        assertThat(events).containsExactly("prerelease:true", "send").inOrder()
    }

    @Test
    fun gitlab_offers_no_pre_release() {
        setContent(NewReleaseUiState(RepoId("octo", "repo", ForgeInstance.GitLab), target = "main"))

        assertThat(composeRule.onAllNodes(hasText("Pre-release")).fetchSemanticsNodes()).isEmpty()
    }

    @Test
    fun a_refusal_says_the_tag_may_already_be_released() {
        setContent(fresh.copy(tag = "v1.0.0", error = ForgeError.Http(422, "Validation Failed")))

        composeRule.onNodeWithText("GitHub refused it: the tag may already have a release, or your account can't publish here.").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun signed_out_it_asks_to_sign_in() {
        setContent(fresh, signedIn = false)

        composeRule.onNodeWithText("Sign in to GitHub to publish a release.").assertIsDisplayed()
        composeRule.onNodeWithText("Sign in").performClick()

        assertThat(events).containsExactly("sign-in")
    }
}
