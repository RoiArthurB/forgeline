package fr.arthurbrugiere.forgeline.core.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class DiffContextTest {
    private val patch = """
        @@ -3,3 +3,3 @@ fun main() {
         val a = 1
        -val b = 2
        +val b = 3
         print(a)
        @@ -10,2 +10,3 @@
         one
        +two
         three
    """.trimIndent()

    @Test
    fun hidden_lines_between_hunks_and_after_the_last_one_are_gaps() {
        val gaps = diffGaps(parsePatch(patch), FileChange.MODIFIED)

        assertThat(gaps).containsExactly(DiffGap(1, 1, 2), DiffGap(6, 6, 4), DiffGap(12, 13, null)).inOrder()
    }

    @Test
    fun an_added_file_has_no_tail_to_reveal() {
        val gaps = diffGaps(parsePatch("@@ -0,0 +1,2 @@\n+a\n+b"), FileChange.ADDED)

        assertThat(gaps).containsExactly(null, null)
    }

    @Test
    fun a_file_without_hunks_has_no_gaps() {
        assertThat(diffGaps(emptyList(), FileChange.MODIFIED)).isEmpty()
    }

    @Test
    fun a_gap_reads_its_lines_from_the_file_with_both_numbers() {
        val source = (1..15).map { "line $it" }

        assertThat(DiffGap(6, 6, 4).lines(source)).containsExactly(
            DiffLine(DiffLineKind.CONTEXT, "line 6", 6, 6),
            DiffLine(DiffLineKind.CONTEXT, "line 7", 7, 7),
            DiffLine(DiffLineKind.CONTEXT, "line 8", 8, 8),
            DiffLine(DiffLineKind.CONTEXT, "line 9", 9, 9),
        ).inOrder()
        assertThat(DiffGap(12, 13, null).lines(source).map { it.text }).containsExactly("line 13", "line 14", "line 15").inOrder()
        assertThat(DiffGap(12, 40, null).lines(source)).isEmpty()
    }

    @Test
    fun a_changed_line_marks_only_the_words_that_changed() {
        val lines = parsePatch(patch).first().lines

        val marks = wordChanges(lines)

        assertThat(marks).containsExactly(1, listOf(8..8), 2, listOf(8..8))
    }

    @Test
    fun a_rewritten_line_gets_no_word_marks() {
        val lines = listOf(DiffLine(DiffLineKind.REMOVED, "alpha", 1, null), DiffLine(DiffLineKind.ADDED, "beta", null, 1))

        assertThat(wordChanges(lines)).isEmpty()
    }

    @Test
    fun removed_and_added_runs_pair_line_by_line() {
        val lines = listOf(
            DiffLine(DiffLineKind.REMOVED, "call(a, b)", 1, null),
            DiffLine(DiffLineKind.REMOVED, "return x", 2, null),
            DiffLine(DiffLineKind.ADDED, "call(a, c)", null, 1),
            DiffLine(DiffLineKind.ADDED, "return y", null, 2),
            DiffLine(DiffLineKind.ADDED, "extra", null, 3),
        )

        val marks = wordChanges(lines)

        assertThat(marks).containsExactly(0, listOf(8..8), 1, listOf(7..7), 2, listOf(8..8), 3, listOf(7..7))
    }
}
