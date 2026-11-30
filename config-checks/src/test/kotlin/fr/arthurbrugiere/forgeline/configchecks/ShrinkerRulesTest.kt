package fr.arthurbrugiere.forgeline.configchecks

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ShrinkerRulesTest {
    @Test
    fun r8_keeps_the_native_regexes_code_blocks_are_highlighted_with() {
        assertThat(Repo.text("core/markdown/consumer-rules.pro"))
            .contains("-keep class org.eclipse.tm4e.core.internal.oniguruma.impl.onig.** { *; }")
    }
}
