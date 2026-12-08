package fr.arthurbrugiere.forgeline.issue

import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.test.junit4.v2.createComposeRule
import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.PHONE
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.Account
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.ForgeUser
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.session.SessionState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class MentionSourceTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val repo = RepoId("octo", "repo")
    private val everyone = listOf(ForgeUser("Me", null, null), ForgeUser("bob", null, null), ForgeUser("work-me", null, null))
    private val people = MentionPeople { ForgeResult.Success(everyone) }

    private fun account(login: String, forge: ForgeInstance = ForgeInstance.GitHub) = Account(Account.idFor(forge, login), forge, ForgeUser(login, null, null))

    private fun suggested(session: SessionState): List<String> {
        var source: MentionSource? = null
        composeRule.setContent {
            val scope = rememberCoroutineScope()
            val typing = remember { MentionTyping(scope, people, repo) }
            source = rememberMentionSource(typing, session, repo.forge)
        }
        composeRule.runOnIdle { source!!.ask() }
        composeRule.waitUntil(5_000) { source!!.people.isNotEmpty() }
        return source!!.people.map { it.login }
    }

    @Test
    fun the_people_a_screen_suggests_leave_out_every_account_signed_in_on_that_forge() {
        val me = account("me")
        val session = SessionState.SignedIn(me, listOf(me, account("work-me"), account("bob", ForgeInstance.Codeberg)))

        assertThat(suggested(session)).containsExactly("bob")
    }

    @Test
    fun signed_out_everyone_is_suggested() {
        assertThat(suggested(SessionState.SignedOut)).containsExactly("Me", "bob", "work-me").inOrder()
    }
}
