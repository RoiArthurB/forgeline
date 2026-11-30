package fr.arthurbrugiere.forgeline.configchecks

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

class CancellationTest {
    private val asksAForge = Regex("""\.body<|bodyAsText|bodyAsChannel|httpClient\.|[gG]itHubApi\(|gitHubOperation\(|forgejoApi\(|gitlabApi\(|\.await\(""")

    @Test
    fun nothing_that_waits_for_a_forge_is_run_where_its_cancellation_would_be_swallowed() {
        val swallowed = Repo.sources(Regex("""^(forge|core|app)/.*src/main/.*\.kt$""")).flatMap { file ->
            val text = file.readText()
            Regex("""runCatching \{""").findAll(text).filter { asksAForge.containsMatchIn(block(text, it.range.last)) }
                .map { "${file.name}:${text.substring(0, it.range.first).count { c -> c == '\n' } + 1}" }
        }.toList()

        assertWithMessage("runCatching catches CancellationException: use orNull, or forgeCall").that(swallowed).isEmpty()
    }

    private fun block(text: String, open: Int): String {
        var depth = 0
        for (i in open until text.length) {
            if (text[i] == '{') depth++
            if (text[i] == '}' && --depth == 0) return text.substring(open, i)
        }
        return ""
    }
}
