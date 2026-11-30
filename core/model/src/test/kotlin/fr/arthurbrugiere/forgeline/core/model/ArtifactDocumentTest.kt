package fr.arthurbrugiere.forgeline.core.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ArtifactDocumentTest {
    private fun page(path: String, words: String = "") = ArtifactDocument(path, words)

    @Test
    fun a_report_s_pages_are_reached_from_its_index_which_alone_is_listed() {
        // As Forgeline's live-test-report holds them (2026-11-29).
        val github = page("github/liveTest/index.html", "[Contract](Contract/index.html)")
        val contract = page("github/liveTest/Contract/index.html", "[all](../index.html) [it reads](it_reads.html#tab)")
        val case = page("github/liveTest/Contract/it_reads.html", "[all](../index.html)")
        val gitlab = page("gitlab/liveTest/index.html")

        assertThat(listOf(github, gitlab, contract, case).entryPoints()).containsExactly(github, gitlab).inOrder()
    }

    @Test
    fun a_page_nothing_leads_to_is_listed_and_so_is_every_markdown_file() {
        val about = page("about.html", "[home](index.html)")
        val index = page("index.html", "[notes](notes.md) [about](about.html)")
        val coverage = page("coverage/index.html")
        val notes = page("notes.md")

        assertThat(listOf(about, index, notes, coverage).entryPoints()).containsExactly(index, notes, coverage).inOrder()
    }

    @Test
    fun a_link_that_only_reads_as_one_leads_nowhere() {
        val index = page("index.html", """\[a\]\(b.html) and \](b.html) [away](https://example.org/b.html)""")
        val b = page("b.html")

        assertThat(listOf(b, index).entryPoints()).containsExactly(b, index).inOrder()
    }

    @Test
    fun a_link_s_path_finds_its_page_whatever_is_written_after_it() {
        val index = page("docs/index.html")
        val named = page("docs/a b+c.html")
        val documents = listOf(index, named)

        assertThat(documents.leadingTo("docs/")).isEqualTo(index)
        assertThat(documents.leadingTo("docs/index.html#top")).isEqualTo(index)
        assertThat(documents.leadingTo("docs/a%20b+c.html?x=1")).isEqualTo(named)
        assertThat(documents.leadingTo("docs/100%.html")).isNull()
        assertThat(documents.leadingTo("docs/lost.html")).isNull()
    }

    private fun artifact(id: Long, name: String, sizeBytes: Long = 700, expired: Boolean = false) = RunArtifact(id, name, sizeBytes, expired)

    @Test
    fun what_reads_with_its_run_is_named_a_report_and_small() {
        val named = listOf(artifact(1, "trending-report"), artifact(2, "emulator-report-34"), artifact(3, "Test_Summary"), artifact(4, "report"))
        val others = listOf(
            artifact(5, "github-pages"), artifact(6, "check-reports"), artifact(7, "reporter-logs"),
            artifact(8, "full-report", MAX_REPORT_BYTES + 1), artifact(9, "old-report", expired = true),
        )

        assertThat((named + others).namedAsReports()).containsExactlyElementsIn(named)
        assertThat((1L..50L).map { artifact(it, "report-$it") }.namedAsReports()).hasSize(MAX_REPORTS)
    }

    @Test
    fun of_a_run_s_attempts_the_latest_report_reads() {
        assertThat(listOf(artifact(1, "test-report"), artifact(9, "test-report")).namedAsReports().map { it.id }).containsExactly(9L)
        // A latest one that can't be read doesn't bring an earlier attempt's back.
        assertThat(listOf(artifact(1, "test-report"), artifact(9, "test-report", expired = true)).namedAsReports()).isEmpty()
    }
}
