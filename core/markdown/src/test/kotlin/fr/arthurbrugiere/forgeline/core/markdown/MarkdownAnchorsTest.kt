package fr.arthurbrugiere.forgeline.core.markdown

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.core.ui.theme.ForgelineTheme
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.parser.MarkdownParser
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MarkdownAnchorsTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun headings_are_named_as_github_names_their_anchors() {
        assertThat(HeadingSlugs.slug("Getting Started")).isEqualTo("getting-started")
        assertThat(HeadingSlugs.slug("What's new in `v2.0`?")).isEqualTo("whats-new-in-v20")
        assertThat(HeadingSlugs.slug("Use [the CLI](docs/cli.md) _now_")).isEqualTo("use-the-cli-_now_")
        assertThat(HeadingSlugs.slug("🚀 Quick start")).isEqualTo("-quick-start")
        assertThat(HeadingSlugs.slug("Démarrage rapide")).isEqualTo("démarrage-rapide")
    }

    @Test
    fun a_repeated_heading_is_numbered_in_reading_order() {
        val markdown = "# Usage\n\ntext\n\n## Usage\n\nSetext\n------\n\n### Usage ###\n"
        val root = MarkdownParser(GFMFlavourDescriptor()).buildMarkdownTreeFromString(markdown)

        assertThat(HeadingSlugs.of(markdown, root).values.toList()).containsExactly("usage", "usage-1", "setext", "usage-2").inOrder()
    }

    @Test
    fun a_link_to_a_section_scrolls_to_it_instead_of_leaving() {
        val clicked = mutableListOf<String>()
        val filler = (1..60).joinToString("\n\n") { "Paragraph $it" }
        val state = parseForgeMarkdown("[Go to install](#install)\n\n$filler\n\n## Install\n\nRun it.\n\n[Website](https://example.com)")
        var scrolled = 0
        composeRule.setContent {
            ForgelineTheme {
                val scroll = rememberScrollState()
                scrolled = scroll.value
                val scroller = rememberMarkdownScroller(scroll)
                Column(Modifier.fillMaxSize().markdownViewport(scroller).verticalScroll(scroll)) {
                    CompositionLocalProvider(LocalMarkdownScroller provides scroller) {
                        ForgelineMarkdown(state, onLinkClick = { clicked += it })
                    }
                }
            }
        }

        composeRule.onNodeWithText("Go to install", substring = true).performClick()
        composeRule.waitForIdle()

        assertThat(clicked).isEmpty()
        assertThat(scrolled).isGreaterThan(0)
    }

    @Test
    fun a_section_link_written_as_github_writes_it_in_html_still_scrolls() = assertScrolls("#user-content-install")

    @Test
    fun a_section_link_in_capitals_still_scrolls() = assertScrolls("#Install")

    @Test
    fun a_section_link_with_encoded_letters_still_scrolls() = assertScrolls("#d%C3%A9marrage-rapide")

    @Test
    fun a_link_to_a_section_the_document_lacks_goes_to_the_app() {
        val clicked = mutableListOf<String>()
        render("[Go](#nowhere)\n\n## Install\n", clicked)

        composeRule.onNodeWithText("Go", substring = true).performClick()
        composeRule.waitForIdle()

        assertThat(clicked).containsExactly("#nowhere")
    }

    private fun assertScrolls(link: String) {
        val clicked = mutableListOf<String>()
        val filler = (1..60).joinToString("\n\n") { "Paragraph $it" }
        val scroll = render("[Go]($link)\n\n$filler\n\n## Install\n\nRun it.\n\n## Démarrage rapide\n\nLancez-le.", clicked)

        composeRule.onNodeWithText("Go", substring = true).performClick()
        composeRule.waitForIdle()

        assertThat(clicked).isEmpty()
        assertThat(scroll.value).isGreaterThan(0)
    }

    private fun render(markdown: String, clicked: MutableList<String>): ScrollState {
        val state = parseForgeMarkdown(markdown)
        val scroll = ScrollState(0)
        composeRule.setContent {
            ForgelineTheme {
                val scroller = rememberMarkdownScroller(scroll)
                Column(Modifier.fillMaxSize().markdownViewport(scroller).verticalScroll(scroll)) {
                    CompositionLocalProvider(LocalMarkdownScroller provides scroller) {
                        ForgelineMarkdown(state, onLinkClick = { clicked += it })
                    }
                }
            }
        }
        composeRule.waitForIdle()
        return scroll
    }

    @Test
    fun without_a_scroller_a_section_link_goes_to_the_app_as_before() {
        val clicked = mutableListOf<String>()
        composeRule.setContent {
            ForgelineTheme { ForgelineMarkdown(parseForgeMarkdown("[Jump](#install)\n\n## Install\n"), onLinkClick = { clicked += it }) }
        }

        composeRule.onNodeWithText("Jump", substring = true).performClick()

        assertThat(clicked).containsExactly("#install")
    }
}
