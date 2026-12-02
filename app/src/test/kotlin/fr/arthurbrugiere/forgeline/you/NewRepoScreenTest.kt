package fr.arthurbrugiere.forgeline.you

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.PHONE
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class NewRepoScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val events = mutableListOf<String>()

    private fun setContent(state: NewRepoUiState, forges: List<ForgeInstance> = listOfNotNull(state.forge)) = composeRule.setContent {
        NewRepoScreen(
            state = state,
            forges = forges,
            onNameChange = { events += "name:$it" },
            onSend = { events += "send" },
            onSignIn = { events += "sign-in" },
            onBack = {},
            onPrivateChange = { events += "private:$it" },
            onReadmeChange = { events += "readme:$it" },
        )
    }

    @Test
    fun a_name_is_typed_and_the_repository_created() {
        var state by mutableStateOf(NewRepoUiState(forge = ForgeInstance.GitHub))
        composeRule.setContent {
            NewRepoScreen(
                state = state,
                forges = listOf(ForgeInstance.GitHub),
                onNameChange = { state = state.copy(name = it) },
                onSend = { events += "send" },
                onSignIn = {},
                onBack = {},
            )
        }
        composeRule.onNodeWithText("Create repository").assertIsNotEnabled()

        composeRule.onAllNodes(hasSetTextAction())[0].performTextInput("notes")
        composeRule.onNodeWithText("Create repository").assertIsEnabled().performClick()

        assertThat(events).containsExactly("send")
    }

    @Test
    fun visibility_and_readme_are_chosen_on_the_screen() {
        setContent(NewRepoUiState(forge = ForgeInstance.GitHub))

        composeRule.onNodeWithText("Private").performClick()
        composeRule.onNodeWithText("Start with a README").performClick()

        assertThat(events).containsExactly("private:true", "readme:false").inOrder()
    }

    @Test
    fun a_wrong_name_says_what_is_allowed() {
        setContent(NewRepoUiState(forge = ForgeInstance.GitHub, name = "two words"))

        composeRule.onNodeWithText("Use only letters, digits, dots, dashes and underscores.").assertIsDisplayed()
    }

    @Test
    fun the_license_is_offered_where_the_forge_takes_one() {
        setContent(NewRepoUiState(forge = ForgeInstance.GitLab), forges = listOf(ForgeInstance.GitHub, ForgeInstance.GitLab))

        composeRule.onNodeWithText("Create on").assertIsDisplayed()
        composeRule.onNodeWithText("No license").assertDoesNotExist()
    }

    @Test
    fun a_name_already_used_is_explained() {
        setContent(NewRepoUiState(forge = ForgeInstance.GitHub, name = "notes", error = ForgeError.Http(422, "exists")))

        composeRule.onNodeWithText("GitHub refused this name. You may already have a repository called that.").assertIsDisplayed()
    }

    @Test
    fun without_an_account_that_can_create_it_asks_to_sign_in() {
        setContent(NewRepoUiState(), forges = emptyList())

        composeRule.onNodeWithText("Sign in").performClick()

        assertThat(events).containsExactly("sign-in")
    }
}
