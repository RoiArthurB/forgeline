package fr.arthurbrugiere.forgeline.configchecks

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

class LiveMessagesTest {
    private val fixedWords = Regex("""assertWithMessage\("[^"$]*"[,)]""")
    private val call = Regex("""assertWithMessage\(.*""")

    private fun templatesOfLiveText(text: String) = call.findAll(text).map { it.value }.filterNot { fixedWords.matchesAt(it, 0) }.toList()

    @Test
    fun what_a_forge_answered_is_never_the_template_of_a_message_where_a_percent_s_would_crash_the_check() {
        val offenders = Repo.sources(Regex("""^forge/.*/src/liveTest/.*\.kt$"""))
            .flatMap { file -> templatesOfLiveText(file.readText()).map { "${file.name}: $it" } }
            .toList()

        assertWithMessage("%s", "pass it as an argument").that(offenders).isEmpty()
    }

    @Test
    fun a_template_with_live_text_is_told_from_fixed_words_and_from_an_argument() {
        assertThat(templatesOfLiveText("""assertWithMessage("repo: ${'$'}repo").that(repo)""")).hasSize(1)
        assertThat(templatesOfLiveText("""assertWithMessage(policy).that(quota)""")).hasSize(1)
        assertThat(templatesOfLiveText("""assertWithMessage("a title").that(title)""")).isEmpty()
        assertThat(templatesOfLiveText("""assertWithMessage("%s", "repo: ${'$'}repo").that(repo)""")).isEmpty()
    }
}
