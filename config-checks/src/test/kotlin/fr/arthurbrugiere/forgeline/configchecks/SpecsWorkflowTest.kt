package fr.arthurbrugiere.forgeline.configchecks

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SpecsWorkflowTest {
    private val workflow = Repo.text(".github/workflows/specs.yml")

    @Test
    fun a_pushed_tag_never_runs_it() {
        val push = workflow.substringAfter("  push:").substringBefore("\npermissions:")
        assertThat(push).containsMatch("""branches:\s*\["\*\*"]""")
        assertThat(push).doesNotContain("tags:")
    }
}
