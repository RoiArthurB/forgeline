package fr.arthurbrugiere.forgeline

import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.core.model.Emoji
import fr.arthurbrugiere.forgeline.core.model.KnownForges
import org.junit.Test

class StartupWarmUpsTest {
    @Test
    fun the_emoji_table_and_the_kept_forges_are_read_as_the_app_starts() {
        assertThat(startupWarmUps).containsExactly(KnownForges::readKept, Emoji::warm)
    }
}
