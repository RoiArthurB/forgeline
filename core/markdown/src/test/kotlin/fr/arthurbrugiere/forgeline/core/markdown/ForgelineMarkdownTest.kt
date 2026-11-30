package fr.arthurbrugiere.forgeline.core.markdown

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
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
