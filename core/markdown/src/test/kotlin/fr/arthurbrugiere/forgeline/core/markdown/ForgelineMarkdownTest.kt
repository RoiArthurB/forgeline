package fr.arthurbrugiere.forgeline.core.markdown

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.foundation.layout.width
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.core.ui.theme.ForgelineTheme
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ForgelineMarkdownTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun renders_markdown_and_routes_link_taps_to_the_app() {
        val clicked = mutableListOf<String>()
        val state = parseForgeMarkdown("# Forgeline\n\nRead the [guide](https://example.com/guide).\n\n```kotlin\nval x = 1\n```")
        composeRule.setContent {
            ForgelineTheme { ForgelineMarkdown(state, onLinkClick = { clicked += it }) }
        }

        composeRule.onNodeWithText("Forgeline").assertIsDisplayed()
        composeRule.onNodeWithText("val x = 1", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("guide", substring = true).performClick()

        assertThat(clicked).containsExactly("https://example.com/guide")
    }

    @Test
    fun a_long_table_cell_wraps_onto_more_lines_instead_of_being_cut() {
        val long = "This option keeps every downloaded artifact on disk until the next full cleanup runs"
        val state = parseForgeMarkdown("| Option | What it does |\n| --- | --- |\n| `keep` | $long |\n")
        composeRule.setContent {
            ForgelineTheme {
                androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.width(320.dp)) {
                    ForgelineMarkdown(state, onLinkClick = {})
                }
            }
        }
        val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        composeRule.onNodeWithText(long, substring = true)
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult) { it(layouts) }

        val layout = layouts.single()
        assertThat(layout.lineCount).isGreaterThan(1)
        assertThat(layout.isLineEllipsized(layout.lineCount - 1)).isFalse()
        assertThat(layout.hasVisualOverflow).isFalse()
        composeRule.onNodeWithTag(MARKDOWN_TABLE_TAG).assertIsDisplayed()
    }

    @Test
    fun a_table_column_takes_the_room_its_words_need_up_to_a_cap() {
        assertThat(tableColumnWidths(intArrayOf(50, 900), intArrayOf(40, 120), cap = 280, available = 600).toList()).isEqualTo(listOf(50, 550))
        assertThat(tableColumnWidths(intArrayOf(50, 900), intArrayOf(40, 120), cap = 280, available = 1000).toList()).isEqualTo(listOf(52, 948))
        assertThat(tableColumnWidths(intArrayOf(50, 100), intArrayOf(10, 10), cap = 280, available = 600).toList()).isEqualTo(listOf(200, 400))
        assertThat(tableColumnWidths(intArrayOf(500, 900), intArrayOf(40, 120), cap = 280, available = 400).toList()).isEqualTo(listOf(280, 280))
        assertThat(tableColumnWidths(intArrayOf(500, 900), intArrayOf(40, 360), cap = 280, available = 400).toList()).isEqualTo(listOf(280, 360))
    }

    @Test
    fun headings_use_material_headline_sizes_not_display_sizes() {
        var headlineMedium = 0f
        composeRule.setContent {
            ForgelineTheme {
                headlineMedium = androidx.compose.material3.MaterialTheme.typography.headlineMedium.fontSize.value
                ForgelineMarkdown(parseForgeMarkdown("# Big title"), onLinkClick = {})
            }
        }
        val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        composeRule.onNodeWithText("Big title")
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult) { it(layouts) }

        assertThat(layouts.single().layoutInput.style.fontSize.value).isAtMost(headlineMedium)
    }

    @OptIn(coil3.annotation.DelicateCoilApi::class)
    @Test
    fun pictures_that_do_not_load_leave_no_tall_gap() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val failEverything = coil3.intercept.Interceptor { chain ->
            coil3.request.ErrorResult(null, chain.request, IllegalStateException("no decoder"))
        }
        coil3.SingletonImageLoader.setUnsafe(coil3.ImageLoader.Builder(context).components { add(failEverything) }.build())
        try {
            val badges = (1..7).joinToString("\n") { "[![badge $it](https://badges.example/$it.svg)](https://example.com/$it)" }
            composeRule.setContent {
                ForgelineTheme { ForgelineMarkdown(parseForgeMarkdown("# Title\n$badges\n\nBody"), onLinkClick = {}) }
            }
            composeRule.waitForIdle()

            val title = composeRule.onNodeWithText("Title").fetchSemanticsNode().boundsInRoot
            val body = composeRule.onNodeWithText("Body").fetchSemanticsNode().boundsInRoot
            val gap = with(composeRule.density) { (body.top - title.bottom).toDp() }
            assertThat(gap.value).isLessThan(120f)
        } finally {
            coil3.SingletonImageLoader.reset()
        }
    }

    @OptIn(coil3.annotation.DelicateCoilApi::class)
    @Test
    fun pictures_from_other_sites_are_not_asked_for_when_kept_to_the_forges() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val asked = java.util.concurrent.CopyOnWriteArrayList<String>()
        val record = coil3.intercept.Interceptor { chain ->
            asked += chain.request.data.toString()
            coil3.request.ErrorResult(null, chain.request, IllegalStateException("not loaded in tests"))
        }
        coil3.SingletonImageLoader.setUnsafe(coil3.ImageLoader.Builder(context).components { add(record) }.build())
        try {
            val text = "# Title\n\n![Build status](https://tracker.example/badge.svg)\n\n" +
                "Built with ![logo](https://tracker.example/logo.png) and more.\n\n" +
                "![Screenshot](https://raw.githubusercontent.com/me/app/main/shot.png)\n\nBody"
            composeRule.setContent {
                ForgelineTheme {
                    CompositionLocalProvider(LocalPictureAllowed provides { url -> "tracker.example" !in url }) {
                        ForgelineMarkdown(parseForgeMarkdown(text), onLinkClick = {})
                    }
                }
            }
            composeRule.waitForIdle()

            composeRule.onNodeWithText("Body").assertIsDisplayed()
            assertThat(asked.none { "tracker.example" in it }).isTrue()
            assertThat(asked).contains("https://raw.githubusercontent.com/me/app/main/shot.png")
        } finally {
            coil3.SingletonImageLoader.reset()
        }
    }

    private fun details(markdown: String) = composeRule.setContent {
        ForgelineTheme { ForgelineMarkdown(parseForgeMarkdown(ReadmePreprocessor.prepare(markdown, ReadmeContext("", ""), darkTheme = false)), onLinkClick = {}) }
    }

    @Test
    fun a_details_block_stays_folded_until_its_summary_is_tapped() {
        details("Intro\n\n<details><summary>Crash logs</summary>\n\nE/Forgeline: boom\n</details>\n\nAfter")

        composeRule.onNodeWithText("Intro").assertIsDisplayed()
        composeRule.onNodeWithText("After").assertIsDisplayed()
        composeRule.onNodeWithText("Crash logs").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Collapsed"))
        assertThat(composeRule.onAllNodesWithText("E/Forgeline: boom", substring = true).fetchSemanticsNodes()).isEmpty()

        composeRule.onNodeWithText("Crash logs").performClick()

        composeRule.onNodeWithText("E/Forgeline: boom", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Crash logs").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Expanded"))

        composeRule.onNodeWithText("Crash logs").performClick()

        assertThat(composeRule.onAllNodesWithText("E/Forgeline: boom", substring = true).fetchSemanticsNodes()).isEmpty()
    }

    @Test
    fun an_open_details_block_starts_unfolded_and_renders_its_markdown() {
        details("<details open><summary>Setup</summary>\n\nRun:\n\n```sh\n./gradlew build\n```\n</details>")

        composeRule.onNodeWithText("Run:").assertIsDisplayed()
        composeRule.onNodeWithText("./gradlew build", substring = true).assertIsDisplayed()
        assertThat(composeRule.onAllNodesWithText(DETAILS_LANGUAGE, substring = true).fetchSemanticsNodes()).isEmpty()
    }

    @Test
    fun a_details_block_without_a_summary_says_details_and_nests() {
        details("<details>\n\n<details><summary>Inner</summary>Deep</details>\n</details>")

        composeRule.onNodeWithText("Details").performClick()
        composeRule.onNodeWithText("Inner").performClick()

        composeRule.onNodeWithText("Deep").assertIsDisplayed()
        assertThat(composeRule.onAllNodesWithTag(MARKDOWN_DETAILS_TAG).fetchSemanticsNodes()).hasSize(2)
    }

    @Test
    fun a_code_block_copies_whole_from_its_button() {
        var clipboard: androidx.compose.ui.platform.Clipboard? = null
        composeRule.setContent {
            ForgelineTheme {
                clipboard = LocalClipboard.current
                CompositionLocalProvider(LocalCopyCodeLabel provides "Copy code") {
                    ForgelineMarkdown(parseForgeMarkdown("Run:\n\n```sh\n./gradlew build\n./gradlew test\n```"), onLinkClick = {}, selectable = true)
                }
            }
        }

        composeRule.onNodeWithTag(MARKDOWN_COPY_CODE_TAG).performClick()
        composeRule.waitForIdle()

        val copied = runBlocking { clipboard!!.getClipEntry() }?.clipData?.getItemAt(0)?.text?.toString()
        assertThat(copied).isEqualTo("./gradlew build\n./gradlew test")
    }

    @Test
    fun a_body_written_with_windows_line_endings_keeps_its_code_blocks() {
        val body = "Changes:\r\n - Add --vd-name\r\n\r\n```\r\n--display-id=0    (1080x2340)\r\n```\r\n\r\nThe new option:\r\n\r\n```bash\r\nscrcpy --new-display --vd-name=mydisplay\r\n```\r\n"
        val prepared = ReadmePreprocessor.prepare(body, ReadmeContext(rawBaseUrl = "", blobBaseUrl = ""), darkTheme = false)
        var clipboard: androidx.compose.ui.platform.Clipboard? = null
        composeRule.setContent {
            ForgelineTheme {
                clipboard = LocalClipboard.current
                CompositionLocalProvider(LocalCopyCodeLabel provides "Copy code") {
                    ForgelineMarkdown(parseForgeMarkdown(prepared), onLinkClick = {}, selectable = true)
                }
            }
        }

        val buttons = composeRule.onAllNodesWithTag(MARKDOWN_COPY_CODE_TAG)
        assertThat(buttons.fetchSemanticsNodes()).hasSize(2)
        buttons[1].performClick()
        composeRule.waitForIdle()

        val copied = runBlocking { clipboard!!.getClipEntry() }?.clipData?.getItemAt(0)?.text?.toString()
        assertThat(copied).isEqualTo("scrcpy --new-display --vd-name=mydisplay")
    }

    @Test
    fun without_a_label_code_blocks_have_no_copy_button() {
        composeRule.setContent {
            ForgelineTheme { ForgelineMarkdown(parseForgeMarkdown("```\nval x = 1\n```"), onLinkClick = {}) }
        }

        composeRule.onNodeWithText("val x = 1", substring = true).assertIsDisplayed()
        assertThat(composeRule.onAllNodesWithTag(MARKDOWN_COPY_CODE_TAG).fetchSemanticsNodes()).isEmpty()
    }

    @Test
    fun selectable_text_still_routes_link_taps_to_the_app() {
        val clicked = mutableListOf<String>()
        composeRule.setContent {
            ForgelineTheme { ForgelineMarkdown(parseForgeMarkdown("Read the [guide](https://example.com/guide)."), onLinkClick = { clicked += it }, selectable = true) }
        }

        composeRule.onNodeWithText("guide", substring = true).performClick()

        assertThat(clicked).containsExactly("https://example.com/guide")
    }

    private fun withPictures(text: String, opened: MutableList<String>?, selectable: Boolean = false) = composeRule.setContent {
        ForgelineTheme {
            if (opened == null) {
                ForgelineMarkdown(parseForgeMarkdown(text), onLinkClick = {}, selectable = selectable)
            } else {
                androidx.compose.runtime.CompositionLocalProvider(LocalOpenPicture provides { url, description -> opened += "$url|$description" }) {
                    ForgelineMarkdown(parseForgeMarkdown(text), onLinkClick = { opened += "link:$it" }, selectable = selectable)
                }
            }
        }
    }

    private fun pictures() = composeRule.onAllNodes(androidx.compose.ui.test.hasTestTag(MARKDOWN_PICTURE_TAG), useUnmergedTree = true)

    @Test
    fun a_picture_opens_larger_when_tapped() {
        val opened = mutableListOf<String>()
        withPictures("Before\n\n![The board](https://example.com/board.png)\n\nAfter", opened)
        composeRule.waitForIdle()

        pictures()[0].performClick()

        assertThat(opened.single()).startsWith("https://example.com/board.png|")
    }

    @Test
    fun a_picture_set_in_a_line_of_text_opens_too() {
        val opened = mutableListOf<String>()
        withPictures("See ![icon](https://example.com/icon.png) here", opened)
        composeRule.waitForIdle()

        pictures()[0].performClick()

        assertThat(opened).containsExactly("https://example.com/icon.png|null")
    }

    @Test
    fun a_picture_that_is_a_link_keeps_its_link() {
        val opened = mutableListOf<String>()
        withPictures("[![build](https://example.com/badge.svg)](https://example.com/ci)", opened)
        composeRule.waitForIdle()

        assertThat(pictures().fetchSemanticsNodes()).isEmpty()
    }

    @Test
    fun where_nothing_can_show_a_picture_larger_it_is_only_looked_at() {
        withPictures("![The board](https://example.com/board.png)", opened = null)
        composeRule.waitForIdle()

        assertThat(pictures().fetchSemanticsNodes()).isEmpty()
    }

    @Test
    fun a_readme_s_pictures_open_larger_in_selectable_text_too() {
        val opened = mutableListOf<String>()
        withPictures("Before\n\n![The board](https://example.com/board.png)\n\nSee ![icon](https://example.com/icon.png) here", opened, selectable = true)
        composeRule.waitForIdle()

        pictures()[0].performClick()
        pictures()[1].performClick()

        assertThat(opened.map { it.substringBefore('|') }).containsExactly("https://example.com/board.png", "https://example.com/icon.png").inOrder()
    }

    @Test
    fun a_logo_beside_a_row_of_badges_opens_while_the_badges_keep_their_links() {
        val opened = mutableListOf<String>()
        withPictures("![logo](https://example.com/logo.png)\n[![build](https://example.com/badge.svg)](https://example.com/ci)", opened, selectable = true)
        composeRule.waitForIdle()

        assertThat(pictures().fetchSemanticsNodes()).hasSize(1)
        pictures()[0].performClick()

        assertThat(opened).containsExactly("https://example.com/logo.png|null")
    }
}
