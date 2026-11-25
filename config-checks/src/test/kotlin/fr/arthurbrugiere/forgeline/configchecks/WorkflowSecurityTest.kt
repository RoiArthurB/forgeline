package fr.arthurbrugiere.forgeline.configchecks

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

/** What every workflow keeps to, as some hold the signing key and tokens that can write. */
class WorkflowSecurityTest {
    private val workflows = Repo.sources(Regex("""^\.github/workflows/[^/]+\.ya?ml$""")).toList()

    @Test
    fun every_action_is_pinned_to_a_commit() {
        // A tag can be moved by whoever owns the action: the release job would then run new code beside the signing
        // key. A commit can't; the comment names its version, for Dependabot and for people.
        val pinned = Regex("""uses: [\w.-]+/[\w./-]+@[0-9a-f]{40} # v\d+(\.\d+)*$""")
        for (workflow in workflows) {
            workflow.readLines().filter { it.trim().removePrefix("- ").startsWith("uses:") }.forEach { line ->
                assertWithMessage("${workflow.name}: $line").that(pinned.containsMatchIn(line)).isTrue()
            }
        }
        assertWithMessage("workflows found").that(workflows).isNotEmpty()
    }

    @Test
    fun no_script_has_what_someone_typed_pasted_into_it() {
        // Regression: specs.yml ran `fetch.py ${{ inputs.sources }}`, so the input was run as shell. Inputs and the
        // event's fields reach a script through the environment, where they are only words.
        val pasted = Regex("""\$\{\{\s*(inputs\.|github\.event\.|github\.head_ref)""")
        for (workflow in workflows) {
            scripts(workflow.readLines()).forEach { script ->
                assertWithMessage("${workflow.name}:\n$script").that(pasted.containsMatchIn(script)).isFalse()
            }
        }
    }

    /** Each `run:` step's script: its line and every line indented deeper below it. */
    private fun scripts(lines: List<String>): List<String> {
        val run = Regex("""^(\s*)(- )?run:(.*)$""")
        return lines.mapIndexedNotNull { index, line ->
            val match = run.find(line) ?: return@mapIndexedNotNull null
            val indent = match.groupValues[1].length + match.groupValues[2].length
            val body = lines.drop(index + 1).takeWhile { it.isBlank() || it.indexOfFirst { c -> !c.isWhitespace() } > indent }
            (listOf(match.groupValues[3]) + body).joinToString("\n")
        }
    }
}
