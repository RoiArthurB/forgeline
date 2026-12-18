package fr.arthurbrugiere.forgeline.file

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import coil3.asImage
import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.PHONE
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.markdown.ReadmeContext
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.repo.Loadable
import fr.arthurbrugiere.forgeline.ui.PICTURE_TAG
import fr.arthurbrugiere.forgeline.ui.assertEveryTargetIsAtLeast48dp
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class FileScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val events = mutableListOf<String>()

    private fun state(path: String, content: Loadable<FileContent>) = FileUiState(
        target = FileTarget(RepoId("octo", "repo"), path, "main"),
        content = content,
        webUrl = "https://github.com/octo/repo/blob/main/$path",
        readmeContext = ReadmeContext("https://raw.example/", "https://blob.example/", "docs/"),
    )

    private val notebookJson = "{\"cells\":[]}"

    private val iris = Notebook(
        "python",
        listOf(
            NotebookCell.Markdown("# Iris study"),
            NotebookCell.Code(
                "import pandas as pd",
                7,
                listOf(
                    NotebookOutput.Text("loaded 150 rows"),
                    NotebookOutput.Text("ZeroDivisionError: division by zero", isError = true),
                    NotebookOutput.Markdown("**done**"),
                    NotebookOutput.Picture("image/png", "iVBORw0KGgo="),
                ),
            ),
            NotebookCell.Code("x = 1", null, emptyList()),
            NotebookCell.Raw("raw words"),
        ),
    )

    @Test
    fun a_notebook_shows_its_cells_rendered_and_its_json_a_tap_away() {
        setContent(state("analysis/iris.ipynb", Loadable.Loaded(FileContent.Text(notebookJson))).copy(notebook = iris))

        composeRule.onNodeWithTag(NOTEBOOK_TAG).assertIsDisplayed()
        composeRule.waitUntil(5_000) { composeRule.onAllNodesWithText("Iris study").fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithText("Iris study").assertIsDisplayed()
        composeRule.onNodeWithText("In [7]").assertIsDisplayed()
        composeRule.onNodeWithText("import pandas as pd").assertIsDisplayed()
        composeRule.onNodeWithText("loaded 150 rows").assertIsDisplayed()
        composeRule.onNodeWithText("ZeroDivisionError: division by zero").assertExists()
        composeRule.onNodeWithTag(NOTEBOOK_TAG).performScrollToNode(hasText("raw words"))
        composeRule.onNodeWithText("In [ ] not run").assertExists()
        composeRule.onNodeWithText("raw words").assertIsDisplayed()

        composeRule.onNodeWithText("Show JSON").performClick()
        assertThat(events).contains("source")
    }

    @Test
    fun a_markdown_file_offers_its_source() {
        val markdown = "# Guide\n\n| a | b |\n| - | - |\n| 1 | 2 |\n"
        setContent(state("docs/GUIDE.md", Loadable.Loaded(FileContent.Text(markdown))))
        composeRule.onNodeWithText("Show source").performClick()
        assertThat(events).contains("source")
    }

    @Test
    fun a_markdown_file_s_source_reads_as_written() {
        setContent(state("docs/GUIDE.md", Loadable.Loaded(FileContent.Text("# Guide\n\n| a | b |\n"))).copy(showSource = true))

        composeRule.onNodeWithText("# Guide", substring = true).assertExists()
        composeRule.onNodeWithText("| a | b |", substring = true).assertExists()
        composeRule.onNodeWithText("Show rendered").assertIsDisplayed()
    }

    @Test
    fun find_counts_matches_and_steps_between_them() {
        setContent(state("src/main.kt", Loadable.Loaded(FileContent.Text("val apple = 1\nval pear = 2\nprintln(apple + Apple)\n"))))

        composeRule.onNodeWithContentDescription("Find in file").performClick()
        composeRule.onNode(hasSetTextAction()).performTextInput("apple")
        composeRule.onNodeWithTag(FIND_COUNT_TAG).assertTextEquals("1 of 3")
        composeRule.onNodeWithContentDescription("Next match").performClick()
        composeRule.onNodeWithTag(FIND_COUNT_TAG).assertTextEquals("2 of 3")
        composeRule.onNodeWithContentDescription("Previous match").performClick()
        composeRule.onNodeWithContentDescription("Previous match").performClick()
        composeRule.onNodeWithTag(FIND_COUNT_TAG).assertTextEquals("3 of 3")

        composeRule.onNode(hasSetTextAction()).performTextReplacement("kiwi")
        composeRule.onNodeWithTag(FIND_COUNT_TAG).assertTextEquals("No match")
        composeRule.onNodeWithContentDescription("Close find").performClick()
        composeRule.onNodeWithTag(FIND_FIELD_TAG).assertDoesNotExist()
    }

    @Test
    fun finding_in_a_markdown_file_searches_its_source() {
        setContent(state("README.md", Loadable.Loaded(FileContent.Text("# Title\n\nSome **bold** words.\n"))))

        composeRule.onNodeWithContentDescription("Find in file").performClick()
        composeRule.onNode(hasSetTextAction()).performTextInput("**bold**")

        composeRule.onNodeWithTag(FIND_COUNT_TAG).assertTextEquals("1 of 1")
        composeRule.onNodeWithText("Some **bold** words.", substring = true).assertExists()
    }

    @Test
    fun a_match_is_marked_on_the_line_shown_even_after_an_old_mac_line_ending() {
        setContent(state("legacy.txt", Loadable.Loaded(FileContent.Text("x\ry\nlong long line\nzz"))))

        composeRule.onNodeWithContentDescription("Find in file").performClick()
        composeRule.onNode(hasSetTextAction()).performTextInput("long")
        composeRule.waitForIdle()

        fun marks(text: String) = composeRule.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode()
            .config[androidx.compose.ui.semantics.SemanticsProperties.Text].single().spanStyles
            .filter { it.item.background != androidx.compose.ui.graphics.Color.Unspecified }
            .map { it.start until it.end }
        composeRule.onNodeWithTag(FIND_COUNT_TAG).assertTextEquals("1 of 2")
        assertThat(marks("long long line")).containsExactly(0 until 4, 5 until 9)
        assertThat(marks("zz")).isEmpty()
    }

    @Test
    fun matches_are_found_on_every_line_whatever_their_case() {
        val found = findMatches(listOf("Apple apple", "pear", "APPLE"), "apple")

        assertThat(found).containsExactly(FindMatch(0, 0..4), FindMatch(0, 6..10), FindMatch(2, 0..4)).inOrder()
        assertThat(findMatches(listOf("aaa"), "aa")).containsExactly(FindMatch(0, 0..1))
        assertThat(findMatches(listOf("text"), "")).isEmpty()
    }

    @Test
    fun asked_for_its_json_a_notebook_shows_the_file_as_code() {
        setContent(state("analysis/iris.ipynb", Loadable.Loaded(FileContent.Text(notebookJson))).copy(notebook = iris, showSource = true))

        composeRule.onNodeWithTag(NOTEBOOK_TAG).assertDoesNotExist()
        composeRule.onNodeWithText(notebookJson, substring = true).assertExists()
        composeRule.onNodeWithText("Show notebook").performClick()
        assertThat(events).contains("source")
    }

    @Test
    fun a_link_to_lines_of_a_notebook_opens_its_json_on_them() {
        setContent(state("analysis/iris.ipynb", Loadable.Loaded(FileContent.Text(notebookJson))).copy(notebook = iris), lines = 1..1)

        composeRule.onNodeWithTag(NOTEBOOK_TAG).assertDoesNotExist()
        composeRule.onNodeWithText("Show JSON").assertDoesNotExist()
    }

    private fun setContent(state: FileUiState, lines: IntRange? = null, onOpenRepo: (() -> Unit)? = null) {
        composeRule.setContent {
            FileScreen(
                state = state,
                onBack = { events += "back" },
                onRetry = { events += "retry" },
                onOpenInBrowser = { events += "browser:$it" },
                onLinkClick = { events += "link:$it" },
                onCopy = { events += "copy:${it.length}" },
                onOpenHistory = { events += "history" },
                onOpenBlame = { events += "blame" },
                onEdit = { events += "edit" },
                onToggleSource = { events += "source" },
                lines = lines,
                onOpenRepo = onOpenRepo,
            )
        }
    }

    @Test
    fun a_file_leads_on_to_its_repository() {
        setContent(state("src/Main.kt", Loadable.Loaded(FileContent.Text("fun main() {}\n"))), onOpenRepo = { events += "repo" })

        composeRule.onNodeWithText("octo/repo").performClick()

        assertThat(events).containsExactly("repo")
    }

    @Test
    fun a_file_someone_may_push_to_can_be_edited() {
        setContent(state("src/Main.kt", Loadable.Loaded(FileContent.Text("fun main() {}\n"))).copy(canEdit = true))

        composeRule.onNode(hasContentDescription("Edit file")).performClick()

        assertThat(events).containsExactly("edit")
    }

    @Test
    fun editing_is_not_offered_without_the_rights_nor_for_a_file_that_is_not_text() {
        setContent(state("logo.bin", Loadable.Loaded(FileContent.Binary)).copy(canEdit = true))
        composeRule.onNode(hasContentDescription("Edit file")).assertDoesNotExist()
    }

    @Test
    fun editing_is_not_offered_to_someone_who_may_not_push() {
        setContent(state("src/Main.kt", Loadable.Loaded(FileContent.Text("fun main() {}\n"))))
        composeRule.onNode(hasContentDescription("Edit file")).assertDoesNotExist()
    }

    @Test
    fun a_file_leads_to_its_history_and_where_the_forge_can_tell_to_its_blame() {
        setContent(state("src/Main.kt", Loadable.Loaded(FileContent.Text("fun main() {}\n"))).copy(canBlame = true))

        composeRule.onNodeWithText("History").performClick()
        composeRule.onNodeWithText("Blame").performClick()

        assertThat(events).containsExactly("history", "blame").inOrder()
    }

    @Test
    fun blame_is_not_offered_where_the_forge_has_none_nor_for_a_file_that_is_not_text() {
        setContent(state("src/Main.kt", Loadable.Loaded(FileContent.Text("fun main() {}\n"))))
        composeRule.onNodeWithText("History").assertExists()
        composeRule.onNodeWithText("Blame").assertDoesNotExist()
    }

    @Test
    fun a_file_on_a_forge_without_a_history_offers_none() {
        setContent(state("src/Main.kt", Loadable.Loaded(FileContent.Text("fun main() {}\n"))).copy(hasHistory = false))

        composeRule.onNodeWithText("History").assertDoesNotExist()
    }

    @Test
    fun a_file_that_is_not_text_has_a_history_and_no_blame() {
        setContent(state("logo.bin", Loadable.Loaded(FileContent.Binary)).copy(canBlame = true))

        composeRule.onNodeWithText("History").assertExists()
        composeRule.onNodeWithText("Blame").assertDoesNotExist()
    }

    @Test
    fun shows_code_with_line_numbers_then_highlights_it() {
        setContent(state("src/Main.kt", Loadable.Loaded(FileContent.Text("fun main() {\n    println(1)\n}\n"))))

        composeRule.onNodeWithText("fun main() {").assertIsDisplayed()
        composeRule.onNodeWithText("3").assertIsDisplayed()
        composeRule.waitUntil(5_000) { composeRule.onAllNodes(hasTestTag(CODE_HIGHLIGHTED_TAG)).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun a_link_to_lines_opens_the_file_on_them_marked() {
        val text = (1..400).joinToString("\n") { "val line$it = $it" }
        setContent(state("src/Main.kt", Loadable.Loaded(FileContent.Text(text))), lines = 300..302)

        composeRule.onNodeWithText("val line300 = 300").assertIsDisplayed()
        assertThat(composeRule.onAllNodesWithText("val line1 = 1").fetchSemanticsNodes()).isEmpty()
        assertThat(composeRule.onAllNodesWithTag(CODE_LINKED_LINE_TAG).fetchSemanticsNodes()).hasSize(3)
    }

    @Test
    fun a_link_past_the_last_line_opens_the_file_on_its_end() {
        setContent(state("src/Main.kt", Loadable.Loaded(FileContent.Text("fun main() {\n    println(1)\n}\n"))), lines = 90..95)

        composeRule.onNodeWithText("}").assertIsDisplayed()
        assertThat(composeRule.onAllNodesWithTag(CODE_LINKED_LINE_TAG).fetchSemanticsNodes()).isEmpty()
    }

    @Test
    fun a_link_to_lines_of_a_markdown_file_shows_its_source() {
        setContent(state("docs/GUIDE.md", Loadable.Loaded(FileContent.Text("# Guide\n\nSee [setup](setup.md)."))), lines = 3..3)

        composeRule.onNodeWithText("See [setup](setup.md).").assertIsDisplayed()
        assertThat(composeRule.onAllNodesWithTag(CODE_LINKED_LINE_TAG).fetchSemanticsNodes()).hasSize(1)
    }

    @Test
    fun markdown_files_render_as_documents() {
        setContent(state("docs/GUIDE.md", Loadable.Loaded(FileContent.Text("# Guide\n\nSee [setup](setup.md)."))))

        composeRule.waitUntil(5_000) { composeRule.onAllNodes(hasText("Guide")).fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithText("setup", substring = true).performClick()

        assertThat(events).containsExactly("link:https://blob.example/docs/setup.md")
    }

    @Test
    fun a_markdown_file_s_link_to_one_of_its_sections_scrolls_there_instead_of_leaving() {
        setContent(state("docs/GUIDE.md", Loadable.Loaded(FileContent.Text("[Read the fixes](#troubleshooting)\n\n" + (1..60).joinToString("\n\n") { "Paragraph $it" } + "\n\n## Troubleshooting\n\nRestart it."))))
        composeRule.waitUntil(5_000) { composeRule.onAllNodes(androidx.compose.ui.test.hasText("Troubleshooting")).fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithText("Troubleshooting").assertIsNotDisplayed()
        composeRule.onNodeWithText("Read the fixes", substring = true).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Troubleshooting").assertIsDisplayed()
        assertThat(events.filter { it.startsWith("link:") }).isEmpty()
    }

    @Test
    fun binary_files_offer_the_web_instead() {
        setContent(state("logo.png", Loadable.Loaded(FileContent.Binary)))

        composeRule.onNodeWithText("Binary file").assertIsDisplayed()
        composeRule.onNodeWithText("Open on GitHub").performClick()

        assertThat(events).containsExactly("browser:https://github.com/octo/repo/blob/main/logo.png")
    }

    @Test
    fun too_large_files_say_so() {
        setContent(state("big.json", Loadable.Failed(ForgeError.Http(413, "File too large to preview"))))

        composeRule.onNodeWithText("Too large to preview").assertIsDisplayed()
    }

    @Test
    fun other_failures_can_be_retried() {
        setContent(state("a.kt", Loadable.Failed(ForgeError.Network)))

        composeRule.onNodeWithText("Retry").performClick()

        assertThat(events).containsExactly("retry")
    }

    @Test
    fun text_files_can_be_copied() {
        setContent(state("a.kt", Loadable.Loaded(FileContent.Text("hello"))))

        composeRule.onNode(hasContentDescription("Copy file")).performClick()

        assertThat(events).containsExactly("copy:5")
    }

    @OptIn(coil3.annotation.DelicateCoilApi::class)
    private fun withPictures(loads: Boolean, block: () -> Unit) {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val answer = coil3.intercept.Interceptor { chain ->
            if (loads) {
                coil3.request.SuccessResult(android.graphics.Bitmap.createBitmap(40, 30, android.graphics.Bitmap.Config.ARGB_8888).asImage(), chain.request, coil3.decode.DataSource.NETWORK)
            } else {
                coil3.request.ErrorResult(null, chain.request, IllegalStateException("404"))
            }
        }
        coil3.SingletonImageLoader.setUnsafe(coil3.ImageLoader.Builder(context).components { add(answer) }.build())
        try {
            block()
        } finally {
            coil3.SingletonImageLoader.reset()
        }
    }

    private val picture = state("docs/logo.png", Loadable.Loaded(FileContent.Picture("https://raw.example/docs/logo.png")))

    private fun zoom() = composeRule.onNodeWithTag(PICTURE_TAG).fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.StateDescription]

    @Test
    fun a_picture_is_shown_and_a_double_tap_brings_it_closer_then_back() = withPictures(loads = true) {
        setContent(picture)
        composeRule.waitUntil(5_000) { composeRule.onAllNodesWithTag(PICTURE_TAG).fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithText("Binary file").assertDoesNotExist()
        assertThat(zoom()).isEqualTo("Shown at 100%")

        composeRule.onNodeWithTag(PICTURE_TAG).performTouchInput { doubleClick() }
        composeRule.waitForIdle()
        assertThat(zoom()).isEqualTo("Shown at 250%")

        composeRule.onNodeWithTag(PICTURE_TAG).performTouchInput { doubleClick() }
        composeRule.waitForIdle()
        assertThat(zoom()).isEqualTo("Shown at 100%")
    }

    @Test
    fun two_fingers_bring_a_picture_closer_up_to_a_limit_and_never_smaller_than_whole() = withPictures(loads = true) {
        setContent(picture)
        composeRule.waitUntil(5_000) { composeRule.onAllNodesWithTag(PICTURE_TAG).fetchSemanticsNodes().isNotEmpty() }

        composeRule.onNodeWithTag(PICTURE_TAG).performTouchInput { pinch(center - Offset(20f, 0f), center - Offset(400f, 0f), center + Offset(20f, 0f), center + Offset(400f, 0f)) }
        composeRule.waitForIdle()
        assertThat(zoom()).isEqualTo("Shown at 600%")

        composeRule.onNodeWithTag(PICTURE_TAG).performTouchInput { pinch(center - Offset(400f, 0f), center - Offset(5f, 0f), center + Offset(400f, 0f), center + Offset(5f, 0f)) }
        composeRule.waitForIdle()
        assertThat(zoom()).isEqualTo("Shown at 100%")
    }

    @Test
    fun a_picture_names_the_file_to_screen_readers_and_is_not_offered_to_copy() = withPictures(loads = true) {
        setContent(picture)

        composeRule.waitUntil(5_000) { composeRule.onAllNodes(hasContentDescription("logo.png")).fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNode(hasContentDescription("Copy file contents")).assertDoesNotExist()
    }

    @Test
    fun a_picture_that_can_t_be_loaded_says_so_and_offers_the_forge() = withPictures(loads = false) {
        setContent(picture)

        composeRule.waitUntil(5_000) { composeRule.onAllNodesWithText("Couldn't load the picture").fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithText("Open on GitHub").performClick()

        assertThat(events).containsExactly("browser:https://github.com/octo/repo/blob/main/docs/logo.png")
    }

    @Test
    fun a_file_is_shared_by_its_page_under_its_name() {
        setContent(state("src/Main.kt", Loadable.Loaded(FileContent.Text("fun main() {}"))))

        composeRule.onNode(androidx.compose.ui.test.hasContentDescription("Share link")).performClick()

        com.google.common.truth.Truth.assertThat(fr.arthurbrugiere.forgeline.ui.sharedLink()).isEqualTo("https://github.com/octo/repo/blob/main/src/Main.kt" to "Main.kt")
    }

    @Test
    @Config(qualifiers = "w411dp-h2400dp-xhdpi")
    fun every_target_is_48dp_at_least() {
        setContent(state("src/Main.kt", Loadable.Loaded(FileContent.Text("fun main() {\n    println(1)\n}\n"))).copy(canBlame = true))
        composeRule.assertEveryTargetIsAtLeast48dp()
    }
}
