package fr.arthurbrugiere.forgeline.configchecks

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

class WorkflowSecurityTest {
    private val workflows = Repo.sources(Regex("""^\.github/workflows/[^/]+\.ya?ml$""")).toList()

    @Test
    fun every_action_is_pinned_to_a_commit() {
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
        val pasted = Regex("""\$\{\{\s*(inputs\.|github\.event\.|github\.head_ref)""")
        for (workflow in workflows) {
            scripts(workflow.readLines()).forEach { script ->
                assertWithMessage("${workflow.name}:\n$script").that(pasted.containsMatchIn(script)).isFalse()
            }
        }
    }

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
