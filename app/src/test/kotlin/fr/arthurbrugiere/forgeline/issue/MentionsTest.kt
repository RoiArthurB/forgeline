package fr.arthurbrugiere.forgeline.issue

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.core.model.ForgeUser
import fr.arthurbrugiere.forgeline.core.model.IssueRef
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.ReviewState
import fr.arthurbrugiere.forgeline.core.model.TimelineItem
import fr.arthurbrugiere.forgeline.core.testing.comment
import fr.arthurbrugiere.forgeline.core.testing.issueDetails
import org.junit.Test

class MentionsTest {
    private fun typed(text: String) = typedMention(text, text.length)

    private fun user(login: String, name: String? = null) = ForgeUser(login, name, null)

    @Test
    fun an_at_sign_starting_a_word_is_a_mention_being_typed() {
        assertThat(typed("@")).isEqualTo(TypedMention(0, ""))
        assertThat(typed("Thanks @ad")).isEqualTo(TypedMention(7, "ad"))
        assertThat(typed("(@ada-l")).isEqualTo(TypedMention(1, "ada-l"))
        assertThat(typed("cc @alice.bsky")).isEqualTo(TypedMention(3, "alice.bsky"))
    }

    @Test
    fun an_address_a_finished_name_or_nothing_is_not() {
        assertThat(typed("me@example")).isNull()
        assertThat(typed("@ada ")).isNull()
        assertThat(typed("no mention")).isNull()
        assertThat(typedMention("", 0)).isNull()
        assertThat(TextFieldValue("@ada", TextRange(0, 4)).typedMention()).isNull()
    }

    @Test
    fun the_latest_people_to_write_come_first_then_the_author_and_assignees_without_oneself() {
        val ref = IssueRef(RepoId("octo", "repo"), 1)
        val issue = issueDetails(ref).copy(author = user("octocat"), assignees = listOf(user("bob"), user("Me")))
        val items = listOf(
            comment(1, "first", login = "ada"),
            TimelineItem.Review(2, user("carol"), ReviewState.APPROVED, null, null),
            comment(3, "again", login = "ADA"),
            comment(4, "mine", login = "me"),
        )

        val people = conversationPeople(issue, items, me = "me")

        assertThat(people.map { it.login }).containsExactly("ADA", "carol", "octocat", "bob").inOrder()
    }

    @Test
    fun names_starting_with_the_words_come_before_names_holding_them() {
        val people = listOf(user("bob", "Ada's friend"), user("adam"), user("hubot"), user("Adalovelace"))

        assertThat(people.mentionable("ada").map { it.login }).containsExactly("adam", "Adalovelace", "bob").inOrder()
        assertThat(people.mentionable("").map { it.login }).containsExactly("bob", "adam", "hubot", "Adalovelace").inOrder()
        assertThat(people.mentionable("zz")).isEmpty()
    }

    @Test
    fun picking_someone_writes_their_handle_and_a_space_where_one_is_needed() {
        val field = TextFieldValue("Thanks @ad, see", TextRange(10))

        val written = field.withMention(TypedMention(7, "ad"), "ada")

        assertThat(written.text).isEqualTo("Thanks @ada, see")
        assertThat(written.selection).isEqualTo(TextRange(11))
        assertThat(TextFieldValue("cc @si", TextRange(6)).withMention(TypedMention(3, "si"), "~sircmpwn").text).isEqualTo("cc ~sircmpwn ")
        assertThat(TextFieldValue("@a and", TextRange(2)).withMention(TypedMention(0, "a"), "ada").text).isEqualTo("@ada and")
    }

    @Test
    fun the_conversation_comes_before_the_forge_s_list_and_your_own_accounts_are_left_out() {
        val people = mentionCandidates(listOf(user("ada"), user("me")), listOf(user("Ada"), user("bob"), user("ME")), mine = setOf("me"))

        assertThat(people.map { it.login }).containsExactly("ada", "bob").inOrder()
    }

    @Test
    fun a_discussion_offers_its_latest_writers_then_its_author() {
        val summary = fr.arthurbrugiere.forgeline.core.testing.discussionSummary(1, "Ideas")
        val reply = fr.arthurbrugiere.forgeline.core.testing.discussionComment("r", "Same", login = "cy")
        val first = fr.arthurbrugiere.forgeline.core.testing.discussionComment("a", "Hi", login = "ada", replies = listOf(reply))
        val second = fr.arthurbrugiere.forgeline.core.testing.discussionComment("b", "Yo", login = "bob")
        val discussion = fr.arthurbrugiere.forgeline.core.model.Discussion(summary, "Body", listOf(first, second))

        assertThat(discussionPeople(discussion).map { it.login }).containsExactly("bob", "cy", "ada", "alice").inOrder()
        assertThat(discussionPeople(null)).isEmpty()
    }

    @Test
    fun the_forge_is_asked_once_per_repository_and_only_once_someone_types_at() = kotlinx.coroutines.test.runTest {
        val asked = mutableListOf<RepoId>()
        val people = MentionPeople { repo ->
            asked += repo
            fr.arthurbrugiere.forgeline.core.forge.ForgeResult.Success(listOf(user("ada")))
        }
        val typing = MentionTyping(backgroundScope, people, RepoId("octo", "repo"))
        assertThat(asked).isEmpty()

        typing.ask()
        typing.ask()
        testScheduler.advanceUntilIdle()

        assertThat(typing.forge.value.map { it.login }).containsExactly("ada")
        assertThat(people.of(RepoId("octo", "repo")).map { it.login }).containsExactly("ada")
        assertThat(asked).containsExactly(RepoId("octo", "repo"))
    }

    @Test
    fun a_forge_that_will_not_list_people_offers_none_and_is_asked_again_later() = kotlinx.coroutines.test.runTest {
        var calls = 0
        val people = MentionPeople {
            calls++
            fr.arthurbrugiere.forgeline.core.forge.ForgeResult.Failure(fr.arthurbrugiere.forgeline.core.forge.ForgeError.Unauthorized)
        }

        assertThat(people.of(RepoId("octo", "repo"))).isEmpty()
        assertThat(people.of(RepoId("octo", "repo"))).isEmpty()
        assertThat(calls).isEqualTo(2)
    }
}
