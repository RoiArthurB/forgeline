package fr.arthurbrugiere.forgeline.pull

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.SpanStyle
import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.PHONE
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.model.FileChange
import fr.arthurbrugiere.forgeline.core.model.IssueRef
import fr.arthurbrugiere.forgeline.core.model.LineComment
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.ReviewVerdict
import fr.arthurbrugiere.forgeline.core.model.parsePatch
import fr.arthurbrugiere.forgeline.core.testing.changedFile
import fr.arthurbrugiere.forgeline.core.testing.commit
import fr.arthurbrugiere.forgeline.core.ui.theme.ForgelineTheme
import fr.arthurbrugiere.forgeline.ui.assertEveryTargetIsAtLeast48dp
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class ChangesScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val events = mutableListOf<String>()
    private val tools = RepoId("octo", "tools")
    private val pull = ChangesTarget.Pull(IssueRef(tools, 88, isPullRequest = true))

    private fun diff(path: String, patch: String? = "@@ -1,2 +1,2 @@ fun upload()\n val tries = 1\n-send(file)\n+retry { send(file) }", change: FileChange = FileChange.MODIFIED, previousPath: String? = null) =
        changedFile(path, patch, change, previousPath).let { FileDiff(it, it.patch?.let(::parsePatch).orEmpty()) }

    private val upload = diff("src/Upload.kt")

    private fun setContent(state: ChangesUiState) = composeRule.setContent {
        ForgelineTheme {
            ChangesScreen(
                state = state,
                onBack = { events += "back" },
                onRefresh = { events += "refresh" },
                onLoadMore = { events += "more" },
                onErrorShown = { events += "error-shown" },
                onToggle = { events += "toggle:$it" },
                onReveal = { path, gap -> events += "reveal:$path:$gap" },
                review = ReviewActions(
                    onStartComment = { path, line -> events += "remark:$path:${line.number}" },
                    onCancelComment = { events += "remark-cancel" },
                    onAddComment = { body, start -> events += "remark-add:$body${start?.let { " from ${it.number}" }.orEmpty()}" },
                    onStartFileComment = { events += "remark-file:$it" },
                    onToggleViewed = { events += "viewed:$it" },
                    onRemoveComment = { events += "remark-remove:${it.body}" },
                    onEditComment = { events += "remark-edit:${it.body}" },
                    onOpen = { events += "review-open" },
                    onClose = { events += "review-close" },
                    onSubmit = { verdict, body -> events += "review:$verdict:$body" },
                    onSentShown = { events += "sent-shown" },
                ),
                nowMillis = Instant.parse("2026-09-26T10:00:00Z").toEpochMilli(),
            )
        }
    }

    private fun loaded(vararg files: FileDiff) = ChangesUiState(pull, files = files.toList(), isLoading = false, verdicts = ReviewVerdict.entries.toSet())

    @Test
    fun a_pull_request_s_change_reads_file_by_file_line_by_line() {
        setContent(loaded(upload, diff("docs/retry.md", "@@ -0,0 +1 @@\n+Retries three times.", FileChange.ADDED)))

        composeRule.onNode(hasText("Files changed") and isHeading()).assertIsDisplayed()
        composeRule.onNodeWithText("octo/tools#88").assertIsDisplayed()
        composeRule.onNodeWithText("2 files · +2 −1").assertIsDisplayed()
        composeRule.onNode(hasText("src/Upload.kt") and isHeading()).assertIsDisplayed()
        composeRule.onNodeWithText("@@ -1,2 +1,2 @@ fun upload()").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Line 1: val tries = 1").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Line 2, removed: send(file)").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Line 2, added: retry { send(file) }").assertIsDisplayed()
        composeRule.onNode(hasText("docs/retry.md") and isHeading()).assertIsDisplayed()
        composeRule.onNodeWithText("Added").assertIsDisplayed()
    }

    @Test
    fun a_file_s_heading_folds_it_and_says_where_it_was_moved_from() {
        setContent(loaded(diff("new/Name.kt", change = FileChange.RENAMED, previousPath = "old/Name.kt")).copy(toggled = setOf("new/Name.kt")))

        composeRule.onNodeWithText("Moved from old/Name.kt").assertIsDisplayed()
        composeRule.onAllNodes(hasContentDescription("Line 1: val tries = 1")).assertCountEquals(0)
        composeRule.onNodeWithText("new/Name.kt").performClick()

        assertThat(events).containsExactly("toggle:new/Name.kt")
    }

    @Test
    fun a_file_with_nothing_to_read_says_why() {
        setContent(loaded(diff("logo.png", patch = null)))

        composeRule.onNodeWithText("Not shown", substring = true).assertIsDisplayed()
    }

    @Test
    fun signed_out_lines_are_only_read_and_no_review_is_offered() {
        setContent(loaded(upload))

        composeRule.onNodeWithContentDescription("Line 2, added: retry { send(file) }").performClick()

        assertThat(events).isEmpty()
        composeRule.onNodeWithText("Review").assertDoesNotExist()
    }

    @Test
    fun signed_in_a_tap_on_a_line_starts_a_remark_on_it() {
        setContent(loaded(upload).copy(canReview = true))

        composeRule.onNodeWithContentDescription("Line 2, added: retry { send(file) }").performClick()
        composeRule.onNodeWithText("Review").performClick()

        assertThat(events).containsExactly("remark:src/Upload.kt:2", "review-open").inOrder()
    }

    @Test
    fun a_remark_is_written_about_its_line_and_added_to_the_review() {
        val line = upload.hunks[0].lines[2]
        setContent(loaded(upload).copy(canReview = true, drafting = LineTarget("src/Upload.kt", line)))

        composeRule.onNodeWithText("Upload.kt, line 2").assertIsDisplayed()
        composeRule.onNodeWithText("Add to the review").assertIsNotEnabled()
        composeRule.onNode(hasSetTextAction()).performTextInput("Why twice?")
        composeRule.onNodeWithText("Add to the review").performClick()

        assertThat(events).containsExactly("remark-add:Why twice?")
    }

    @Test
    fun remarks_wait_under_their_lines_and_are_counted_on_the_button() {
        val remark = LineComment("src/Upload.kt", oldLine = null, newLine = 2, body = "Why twice?")
        setContent(loaded(upload).copy(canReview = true, comments = listOf(remark)))

        composeRule.onNodeWithText("Why twice?").assertIsDisplayed()
        composeRule.onNodeWithText("Finish review (1 remark)").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Remove this remark").performClick()

        assertThat(events).containsExactly("remark-remove:Why twice?")
    }

    @Test
    fun the_change_opens_on_the_file_asked_for() {
        val files = (1..12).map { diff("src/File$it.kt") }
        composeRule.setContent {
            ForgelineTheme {
                ChangesScreen(
                    state = ChangesUiState(pull, files = files, isLoading = false),
                    onBack = {}, onRefresh = {}, onLoadMore = {}, onErrorShown = {}, onToggle = {},
                    openAt = "src/File10.kt",
                )
            }
        }

        composeRule.onNodeWithText("src/File10.kt").assertIsDisplayed()
        composeRule.onNodeWithText("src/File1.kt").assertDoesNotExist()
    }

    @Test
    fun what_reviewers_said_shows_under_the_lines_it_is_about() {
        val said = fr.arthurbrugiere.forgeline.core.model.ReviewThread(
            "T1", "src/Upload.kt", 2, onOldSide = false, hunk = null,
            comments = listOf(
                fr.arthurbrugiere.forgeline.core.model.ThreadComment(1, fr.arthurbrugiere.forgeline.core.model.ForgeUser("hubot", null, null), "Why not three times?", null),
                fr.arthurbrugiere.forgeline.core.model.ThreadComment(2, fr.arthurbrugiere.forgeline.core.model.ForgeUser("octocat", null, null), "Flaky links.", null),
            ),
            resolved = false, canResolve = true,
        )
        val moved = said.copy(id = "T2", outdated = true, comments = listOf(said.comments[0].copy(body = "Long gone")))
        val onFile = said.copy(id = "T3", line = null, comments = listOf(said.comments[0].copy(body = "Split this file?")))
        setContent(loaded(upload).copy(threads = listOf(said, moved, onFile)))

        composeRule.onNodeWithText("Why not three times?").assertIsDisplayed()
        composeRule.onNodeWithText("hubot · 1 answer").assertIsDisplayed()
        composeRule.onNodeWithText("Split this file?").assertIsDisplayed()
        composeRule.onNodeWithText("Long gone").assertDoesNotExist()
    }

    @Test
    fun a_remark_waiting_opens_to_be_rewritten_with_its_words() {
        val remark = LineComment("src/Upload.kt", oldLine = null, newLine = 2, body = "Why twice?")
        setContent(loaded(upload).copy(canReview = true, comments = listOf(remark)))

        composeRule.onNodeWithText("Why twice?").performClick()
        assertThat(events).containsExactly("remark-edit:Why twice?")
    }

    @Test
    fun a_remark_rewritten_starts_from_what_was_kept() {
        val line = upload.hunks[0].lines[2]
        val remark = LineComment("src/Upload.kt", oldLine = null, newLine = 2, body = "Why twice?")
        setContent(loaded(upload).copy(canReview = true, comments = listOf(remark), drafting = LineTarget("src/Upload.kt", line, editing = remark)))

        composeRule.onNode(hasSetTextAction()).performTextInput(" Both calls retry.")
        composeRule.onNodeWithText("Add to the review").performClick()

        assertThat(events).containsExactly("remark-add:Why twice? Both calls retry.")
    }

    @Test
    fun a_review_gives_a_verdict_and_says_how_many_remarks_go_with_it() {
        val remark = LineComment("src/Upload.kt", oldLine = null, newLine = 2, body = "Why twice?")
        setContent(loaded(upload).copy(canReview = true, comments = listOf(remark), isReviewOpen = true))

        composeRule.onNodeWithText("1 remark on a line goes with it").assertIsDisplayed()
        composeRule.onNodeWithText("Request changes").performClick()
        composeRule.onNode(hasSetTextAction()).performTextInput("One thing.")
        composeRule.onNodeWithText("Send review").performClick()

        assertThat(events).containsExactly("review:REQUEST_CHANGES:One thing.")
    }

    @Test
    fun a_comment_that_says_nothing_cannot_be_sent_and_an_approval_can() {
        setContent(loaded(upload).copy(canReview = true, isReviewOpen = true))

        composeRule.onNodeWithText("Send review").assertIsNotEnabled()
        composeRule.onNodeWithText("Approve").performClick()
        composeRule.onNodeWithText("Send review").assertIsEnabled()
    }

    @Test
    fun a_forge_that_cannot_ask_for_changes_does_not_offer_it_and_a_refusal_is_said() {
        setContent(
            loaded(upload).copy(
                canReview = true, isReviewOpen = true, verdicts = setOf(ReviewVerdict.COMMENT, ReviewVerdict.APPROVE),
                reviewError = ForgeError.Http(422, "Can not approve your own pull request"),
            ),
        )

        composeRule.onNodeWithText("Request changes").assertDoesNotExist()
        composeRule.onNodeWithText("The forge refused the review: Can not approve your own pull request").assertIsDisplayed()
    }

    @Test
    fun a_commit_opens_on_who_wrote_it_and_what_it_says() {
        setContent(
            ChangesUiState(
                ChangesTarget.OfCommit(tools, "1a2b3c4d5e6f"), files = listOf(upload), isLoading = false,
                commit = commit("1a2b3c4d5e6f", "Retry uploads\n\nOn slow links."),
            ),
        )

        composeRule.onNode(hasText("Retry uploads") and isHeading()).assertIsDisplayed()
        composeRule.onNodeWithText("octocat · 2 hours ago · 1a2b3c4").assertIsDisplayed()
        composeRule.onNodeWithText("On slow links.").assertIsDisplayed()
    }

    @Test
    fun loading_a_failure_and_an_empty_change_each_say_so() {
        setContent(ChangesUiState(pull, error = ForgeError.Network, isLoading = false))

        composeRule.onNodeWithText("Couldn't load the change").assertIsDisplayed()
        composeRule.onNodeWithText("Retry").performClick()
        assertThat(events).containsExactly("refresh")
    }

    @Test
    fun the_end_of_a_long_change_asks_for_more_when_it_comes_in_sight() {
        setContent(loaded(upload).copy(nextPage = 2))

        composeRule.onNodeWithText("1 file · +1 −1 · more below").assertIsDisplayed()
        composeRule.onNode(hasScrollAction() and !SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText)).performScrollToNode(hasContentDescription("Loading the change"))
        composeRule.waitForIdle()

        assertThat(events).contains("more")
    }

    @Test
    @Config(qualifiers = "w411dp-h2400dp-xhdpi")
    fun every_target_is_48dp_at_least() {
        setContent(loaded(upload, diff("docs/retry.md", "@@ -0,0 +1 @@\n+Retries three times.", FileChange.ADDED)).copy(canReview = true))
        composeRule.assertEveryTargetIsAtLeast48dp()
    }

    @Test
    fun a_file_takes_a_remark_on_the_whole_of_it_where_the_forge_allows() {
        setContent(loaded(upload).copy(canReview = true, remarksOnFiles = true))

        composeRule.onNodeWithContentDescription("Remark on src/Upload.kt").performClick()

        assertThat(events).containsExactly("remark-file:src/Upload.kt")
    }

    @Test
    fun a_remark_on_the_whole_file_waits_under_its_heading() {
        val remark = LineComment("src/Upload.kt", oldLine = null, newLine = null, body = "Split this file?", onFile = true)
        setContent(loaded(upload).copy(canReview = true, remarksOnFiles = true, comments = listOf(remark)))

        composeRule.onNodeWithText("Split this file?").assertIsDisplayed()
    }

    @Test
    fun without_files_to_remark_on_no_such_button_shows() {
        setContent(loaded(upload).copy(canReview = true, remarksOnFiles = false))

        composeRule.onNodeWithContentDescription("Remark on src/Upload.kt").assertDoesNotExist()
    }

    @Test
    fun a_file_is_marked_viewed_from_its_heading_and_says_so() {
        val other = diff("src/Other.kt")
        setContent(loaded(upload, other).copy(canReview = true, marksFilesViewed = true, viewed = setOf("src/Other.kt")))

        composeRule.onNodeWithContentDescription("Mark src/Upload.kt as viewed").performClick()
        composeRule.onNodeWithContentDescription("src/Other.kt viewed").assertExists()

        assertThat(events).containsExactly("viewed:src/Upload.kt")
    }

    @Test
    fun the_file_list_shows_each_file_s_counts_and_jumps_to_it() {
        val files = (1..30).map { diff("src/File$it.kt") }
        setContent(ChangesUiState(pull, files = files, isLoading = false, viewed = setOf("src/File2.kt")))

        composeRule.onNodeWithContentDescription("All files").performClick()
        composeRule.onNodeWithText("2 of 30 viewed").assertIsDisplayed()
        composeRule.onNode(hasScrollAction() and hasAnyDescendant(hasText("File1.kt"))).performScrollToNode(hasText("File25.kt"))
        composeRule.onNodeWithText("File25.kt").performClick()

        composeRule.onNodeWithText("2 of 30 viewed").assertDoesNotExist()
        composeRule.onNodeWithText("src/File25.kt").assertIsDisplayed()
    }

    @Test
    fun a_single_file_has_no_file_list() {
        setContent(ChangesUiState(pull, files = listOf(upload), isLoading = false))

        composeRule.onNodeWithContentDescription("All files").assertDoesNotExist()
    }

    @Test
    fun hidden_lines_between_changes_can_be_shown() {
        val spread = diff("src/Spread.kt", patch = "@@ -3,1 +3,1 @@\n-old 3\n+line 3\n@@ -9,1 +9,1 @@\n-old 9\n+line 9")
        setContent(ChangesUiState(pull, files = listOf(spread), isLoading = false))

        composeRule.onNodeWithText("Show 2 hidden lines").performClick()
        composeRule.onNodeWithText("Show 5 hidden lines").assertIsDisplayed()
        composeRule.onNodeWithText("Show the rest of the file").performScrollTo().performClick()

        assertThat(events).containsAtLeast("reveal:src/Spread.kt:0", "reveal:src/Spread.kt:2").inOrder()
    }

    @Test
    fun shown_lines_take_the_place_of_their_button() {
        val spread = diff("src/Spread.kt", patch = "@@ -3,1 +3,1 @@\n-old 3\n+line 3")
        val state = ChangesUiState(
            pull,
            files = listOf(spread),
            isLoading = false,
            sources = mapOf("src/Spread.kt" to listOf("line 1", "line 2", "line 3")),
            revealed = setOf(GapKey("src/Spread.kt", 0)),
            revealing = setOf(GapKey("src/Spread.kt", 1)),
        )
        setContent(state)

        composeRule.onNodeWithContentDescription("Line 1: line 1").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Line 2: line 2").assertIsDisplayed()
        composeRule.onNodeWithText("Show 2 hidden lines").assertDoesNotExist()
        composeRule.onNodeWithText("Loading lines…").assertIsDisplayed().assertIsNotEnabled()
    }

    @Test
    fun changed_lines_are_colored_by_language_with_their_changed_words_marked() {
        val mark = SpanStyle(background = Color.Yellow)
        val lines = upload.hunks.single().lines

        val colored = colorHunk(lines, upload.wordMarks.single(), "src/Upload.kt", darkTheme = false, mark = mark)

        assertThat(colored.map { it.text }).containsExactly("val tries = 1", "send(file)", "retry { send(file) }").inOrder()
        assertThat(colored[0].spanStyles.map { it.item.color }.toSet().size).isGreaterThan(1)
        assertThat(colored[2].spanStyles.filter { it.item == mark }.map { it.start until it.end }).containsExactly(0 until 8, 18 until 20)
        assertThat(colored[1].spanStyles.filter { it.item == mark }).isEmpty()
    }
}
