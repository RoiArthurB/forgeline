package fr.arthurbrugiere.forgeline.core.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class EmojiTest {
    @Test
    fun a_shortcode_becomes_its_emoji() {
        assertThat("Shipped :tada: and :+1:".withEmoji()).isEqualTo("Shipped 🎉 and 👍")
        assertThat(":zap: Fast".withEmoji()).isEqualTo("⚡ Fast")
        assertThat(Emoji.of(":house:")).isEqualTo("🏠")
        assertThat(Emoji.of("rocket")).isEqualTo("🚀")
    }

    @Test
    fun what_only_looks_like_a_shortcode_is_left_alone() {
        assertThat("Meet at 12:30:45".withEmoji()).isEqualTo("Meet at 12:30:45")
        assertThat("See https://example.org:8080:tada:".withEmoji()).isEqualTo("See https://example.org:8080:tada:")
        assertThat("std::vector::size".withEmoji()).isEqualTo("std::vector::size")
        assertThat(":not_an_emoji_at_all: :octocat:".withEmoji()).isEqualTo(":not_an_emoji_at_all: :octocat:")
        assertThat("a:tada:b".withEmoji()).isEqualTo("a:tada:b")
    }

    @Test
    fun warming_reads_the_whole_table_ahead_of_its_first_use() {
        assertThat(Emoji.warm()).isGreaterThan(1800)
    }

    @Test
    fun shortcodes_next_to_each_other_both_change() {
        assertThat(":tada::rocket:".withEmoji()).isEqualTo("🎉🚀")
    }
}
