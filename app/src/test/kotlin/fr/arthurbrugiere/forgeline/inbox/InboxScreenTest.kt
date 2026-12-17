package fr.arthurbrugiere.forgeline.inbox

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.text.TextLayoutResult
import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.PHONE
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.model.Account
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.ForgeUser
import fr.arthurbrugiere.forgeline.core.model.Hint
import fr.arthurbrugiere.forgeline.core.model.InboxAction
import fr.arthurbrugiere.forgeline.core.model.NotificationReason
import fr.arthurbrugiere.forgeline.core.model.NotificationThread
import fr.arthurbrugiere.forgeline.core.model.SubjectState
import fr.arthurbrugiere.forgeline.core.model.SubjectType
import fr.arthurbrugiere.forgeline.core.testing.notificationThread
import fr.arthurbrugiere.forgeline.ui.assertEveryTargetIsAtLeast48dp
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class InboxScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val events = mutableListOf<String>()
    private val mention = notificationThread("42", repo = "acme/rocket", title = "Launch fails on cold start", reason = NotificationReason.MENTION)
    private val review = notificationThread("43", repo = "acme/rocket", title = "Add retry", reason = NotificationReason.REVIEW_REQUESTED)
    private val release = notificationThread("9", repo = "octo/tools", title = "v2.0.0", reason = NotificationReason.SUBSCRIBED, number = null)

    private var userSettings = fr.arthurbrugiere.forgeline.core.model.UserSettings()

    private fun setContent(state: InboxUiState, prompt: NotificationPrompt? = null) {
        composeRule.setContent {
            androidx.compose.runtime.CompositionLocalProvider(fr.arthurbrugiere.forgeline.ui.LocalUserSettings provides userSettings) {
                InboxScreen(
                    state = state,
                    onSelectFilter = { events += "filter:$it" },
                    onRefresh = { events += "refresh" },
                    onOpen = { events += "open:${it.id}" },
                    onMarkRead = { events += "read:${it.id}" },
                    onMarkUnread = { events += "unread:${it.id}" },
                    onMarkDone = { events += "done:${it.id}" },
                    onUnsubscribe = { events += "unsubscribe:${it.id}" },
                    onErrorShown = {},
                    onActionFailureShown = {},
                    notificationPrompt = prompt,
                    onAllowNotifications = { events += "allow" },
                    onUndo = { events += "undo:${it.key.substringAfter('|')}:${it.action}" },
                    onToggleSelected = { events += "pick:${it.id}" },
                    onSetSelected = { keys -> events += "picked:" + keys.map { it.substringAfter('|') }.sorted().joinToString(",") },
                    onSelectAll = { events += "pick-all" },
                    onClearSelection = { events += "pick-none" },
                    onActOnSelected = { events += "selected:$it" },
                    onMarkAllDone = { threads -> events += "all-done:" + threads.joinToString(",") { it.id } },
                    onMarkFinishedDone = { events += "finished-done" },
                    onDismissHint = { events += "hint:$it" },
                    nowMillis = java.time.Instant.parse("2026-09-27T10:00:00Z").toEpochMilli(),
                )
            }
        }
    }

    private val grouped = InboxUiState(
        groups = listOf(SectionGroup(InboxSection.NEEDS_YOU, listOf(mention, review)), SectionGroup(InboxSection.OTHERS, listOf(release))),
        syncedAtMillis = 1,
    )

    @Test
    fun what_needs_you_comes_first_led_by_why() {
        setContent(grouped)

        composeRule.onNodeWithText("Needs you").assertIsDisplayed()
        composeRule.onNodeWithText("Mentioned · acme/\u2060rocket #42", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Review requested", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Launch fails on cold start").assertIsDisplayed()
        composeRule.onAllNodes(hasText("1 hr. ago")).assertCountEquals(3)
    }

    @Test
    fun a_section_s_count_says_it_counts_what_is_unread() {
        val read = notificationThread("10", repo = "octo/tools", title = "Old news", reason = NotificationReason.SUBSCRIBED).copy(unread = false)
        setContent(grouped.copy(groups = grouped.groups.map { if (it.section == InboxSection.OTHERS) it.copy(threads = it.threads + read) else it }))

        composeRule.onNode(hasText("Everything else") and hasContentDescription("1 unread")).assertIsDisplayed()
        composeRule.onNode(hasText("Needs you") and hasContentDescription("2 unread")).assertIsDisplayed()
    }

    @Test
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun a_long_repository_that_needs_you_drops_its_owner_and_keeps_its_number() {
        val long = notificationThread("3988", repo = "gama-platform-community/gama-headless", title = "Fix socket binding", reason = NotificationReason.REVIEW_REQUESTED)
        setContent(grouped.copy(groups = listOf(SectionGroup(InboxSection.NEEDS_YOU, listOf(long)))))

        val shown = composeRule.onNodeWithText("Review requested", substring = true, useUnmergedTree = true).fetchSemanticsNode()
        val layouts = mutableListOf<TextLayoutResult>()
        shown.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
        assertThat(layouts.single().layoutInput.text.text).isEqualTo("Review requested · gama-headless #3988")
        assertThat(layouts.single().hasVisualOverflow).isFalse()
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp-xhdpi", fontScale = 2f)
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun with_large_fonts_a_repository_that_would_break_mid_word_drops_its_owner() {
        val assigned = notificationThread("108", repo = "gitlab-org/gitlab-runner", title = "Honour custom CA bundle", reason = NotificationReason.ASSIGN)
        setContent(grouped.copy(groups = listOf(SectionGroup(InboxSection.NEEDS_YOU, listOf(assigned)))))

        composeRule.onNodeWithText("Assigned · gitlab-runner #108", substring = true, useUnmergedTree = true).assertExists()
    }

    @Test
    @Config(qualifiers = PHONE, fontScale = 2f)
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun with_large_fonts_a_title_is_never_cut() {
        val title = "Fix headless socket binding on container startup when the port is taken"
        val long = notificationThread("3988", repo = "gama-platform/gama", title = title, reason = NotificationReason.REVIEW_REQUESTED)
        setContent(grouped.copy(groups = listOf(SectionGroup(InboxSection.NEEDS_YOU, listOf(long)))))

        val node = composeRule.onNodeWithText(title, useUnmergedTree = true).fetchSemanticsNode()
        val layouts = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
        assertThat(layouts.single().lineCount).isGreaterThan(2)
        assertThat(layouts.single().hasVisualOverflow).isFalse()
    }

    @Test
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun an_owner_heading_is_quieter_than_its_repositories() {
        val one = notificationThread("1", repo = "octo/tools", reason = NotificationReason.SUBSCRIBED)
        val two = notificationThread("2", repo = "octo/docs", reason = NotificationReason.SUBSCRIBED)
        setContent(grouped.copy(groups = listOf(SectionGroup(InboxSection.OTHERS, listOf(one, two)))))

        fun darkest(text: String): Float {
            val pixels = composeRule.onNodeWithText(text, useUnmergedTree = true).captureToImage().toPixelMap()
            var low = 1f
            for (x in 0 until pixels.width) for (y in 0 until pixels.height) low = minOf(low, pixels[x, y].luminance())
            return low
        }
        assertThat(darkest("octo")).isGreaterThan(darkest("tools") + 0.05f)
    }

    @Test
    fun everything_else_is_led_by_what_it_is() {
        setContent(grouped)

        composeRule.onNodeWithText("Everything else").assertIsDisplayed()
        composeRule.onNodeWithText("Issue", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("octo/\u2060tools").assertIsDisplayed()
        composeRule.onNodeWithText("Watching", substring = true).assertIsDisplayed()
    }

    @Test
    fun a_discussion_says_whether_it_is_open_answered_or_closed() {
        val discussion = { id: String, state: SubjectState -> notificationThread(id, repo = "octo/tools", type = SubjectType.DISCUSSION, reason = NotificationReason.SUBSCRIBED).copy(state = state) }
        setContent(grouped.copy(groups = listOf(SectionGroup(InboxSection.OTHERS, listOf(discussion("6", SubjectState.OPEN), discussion("7", SubjectState.ANSWERED), discussion("8", SubjectState.CLOSED))))))

        composeRule.onNodeWithText("Open discussion", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Answered discussion", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Closed discussion", substring = true).assertIsDisplayed()
    }

    @Test
    fun everything_else_says_where_a_pull_request_or_issue_stands() {
        val merged = notificationThread("7", repo = "octo/tools", type = SubjectType.PULL_REQUEST, reason = NotificationReason.SUBSCRIBED)
            .copy(state = SubjectState.MERGED)
        val open = notificationThread("8", repo = "octo/tools", type = SubjectType.PULL_REQUEST, reason = NotificationReason.SUBSCRIBED)
            .copy(state = SubjectState.OPEN)
        val closed = notificationThread("9", repo = "octo/tools", type = SubjectType.ISSUE, reason = NotificationReason.SUBSCRIBED)
            .copy(state = SubjectState.CLOSED)
        setContent(grouped.copy(groups = listOf(SectionGroup(InboxSection.OTHERS, listOf(merged, open, closed)))))

        composeRule.onNodeWithText("Merged pull request", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Open pull request", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Closed issue", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Pull request").assertDoesNotExist()
    }

    @Test
    fun what_is_over_is_counted_and_done_in_one_tap() {
        val merged = notificationThread("7", repo = "octo/tools", type = SubjectType.PULL_REQUEST, reason = NotificationReason.SUBSCRIBED).copy(state = SubjectState.MERGED)
        val open = notificationThread("8", repo = "octo/tools", type = SubjectType.PULL_REQUEST, reason = NotificationReason.SUBSCRIBED).copy(state = SubjectState.OPEN)
        val closed = notificationThread("9", repo = "octo/tools", type = SubjectType.ISSUE, reason = NotificationReason.SUBSCRIBED).copy(state = SubjectState.CLOSED)
        setContent(grouped.copy(groups = listOf(SectionGroup(InboxSection.OTHERS, listOf(merged, open, closed)))))

        val action = composeRule.onNode(hasContentDescription("Mark 2 closed or merged as done"))
        action.assertIsDisplayed()
        composeRule.assertEveryTargetIsAtLeast48dp()
        val heading = composeRule.onNode(hasText("Everything else")).fetchSemanticsNode().boundsInRoot
        val bounds = action.fetchSemanticsNode().boundsInRoot
        assertThat(bounds.center.y).isWithin(2f).of(heading.center.y)
        action.performClick()

        assertThat(events).containsExactly("finished-done")
    }

    @Test
    fun what_is_over_sits_in_needs_you_s_heading_when_nothing_else_is_listed() {
        val merged = notificationThread("7", repo = "octo/tools", reason = NotificationReason.REVIEW_REQUESTED).copy(state = SubjectState.MERGED)
        setContent(grouped.copy(groups = listOf(SectionGroup(InboxSection.NEEDS_YOU, listOf(merged)))))

        composeRule.onNode(hasContentDescription("Mark 1 closed or merged as done")).performClick()

        assertThat(events).containsExactly("finished-done")
    }

    @Test
    @Config(qualifiers = PHONE, fontScale = 2f)
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun with_large_fonts_what_is_over_goes_under_its_heading_instead_of_squeezing_it() {
        val merged = notificationThread("7", repo = "octo/tools", reason = NotificationReason.SUBSCRIBED).copy(state = SubjectState.MERGED)
        setContent(grouped.copy(groups = listOf(SectionGroup(InboxSection.OTHERS, listOf(merged)))))

        val heading = composeRule.onNode(hasText("Everything else")).fetchSemanticsNode().boundsInRoot
        val action = composeRule.onNode(hasContentDescription("Mark 1 closed or merged as done")).fetchSemanticsNode().boundsInRoot
        assertThat(action.top).isAtLeast(heading.bottom - 1f)
        assertThat(action.left).isLessThan(heading.right)
    }

    @Test
    fun nothing_over_says_nothing() {
        setContent(grouped)
        composeRule.onNode(hasContentDescription("closed or merged", substring = true)).assertDoesNotExist()
    }

    @Test
    fun threads_being_picked_leave_what_is_over_for_later() {
        val merged = notificationThread("7", repo = "octo/tools", reason = NotificationReason.SUBSCRIBED).copy(state = SubjectState.MERGED)
        setContent(grouped.copy(groups = listOf(SectionGroup(InboxSection.OTHERS, listOf(merged))), selected = setOf(merged.key)))
        composeRule.onNode(hasContentDescription("closed or merged", substring = true)).assertDoesNotExist()
    }

    @Test
    fun a_held_action_offers_undo() {
        setContent(grouped.copy(undo = PendingUndo(notificationThread("42").key, InboxAction.DONE, serial = 1)))

        composeRule.onNodeWithText("Marked as done").assertIsDisplayed()
        composeRule.onNodeWithText("Undo").performClick()
        composeRule.waitForIdle()

        assertThat(events).containsExactly("undo:42:DONE")
    }

    @Test
    fun a_refused_action_names_the_thread_and_offers_retry() {
        var retried = 0
        composeRule.setContent {
            InboxScreen(
                state = grouped.copy(actionFailed = FailedActions(mapOf(mention.key to InboxAction.DONE), mention.title)),
                onSelectFilter = {}, onRefresh = {}, onOpen = {}, onMarkRead = {}, onMarkDone = {}, onUnsubscribe = {},
                onErrorShown = {}, onActionFailureShown = {}, onRetryFailed = { retried++ },
                nowMillis = java.time.Instant.parse("2026-09-27T10:00:00Z").toEpochMilli(),
            )
        }

        composeRule.onNodeWithText("Couldn't update “Launch fails on cold start”.").assertIsDisplayed()
        composeRule.onNodeWithText("Retry").performClick()
        composeRule.waitForIdle()

        assertThat(retried).isEqualTo(1)
    }

    @Test
    fun refused_actions_on_several_threads_are_counted() {
        setContent(grouped.copy(actionFailed = FailedActions(mapOf(mention.key to InboxAction.DONE, review.key to InboxAction.DONE), null)))

        composeRule.onNodeWithText("Couldn't update 2 notifications.").assertIsDisplayed()
    }

    @Test
    fun unsubscribing_from_several_says_how_many() {
        setContent(grouped.copy(undo = PendingUndo(mention.key, InboxAction.UNSUBSCRIBE, serial = 1, others = listOf(review.key))))

        composeRule.onNodeWithText("Unsubscribed from 2").assertIsDisplayed()
    }

    @Test
    fun a_swiped_away_thread_comes_back_in_place_on_undo() {
        var state by mutableStateOf(grouped)
        composeRule.setContent {
            InboxScreen(
                state = state, onSelectFilter = {}, onRefresh = {}, onOpen = {}, onMarkRead = {},
                onMarkDone = { done ->
                    state = state.copy(
                        groups = state.groups.map { g -> g.copy(threads = g.threads - done) },
                        undo = PendingUndo(done.id, InboxAction.DONE, serial = 1),
                    )
                },
                onUnsubscribe = {}, onErrorShown = {}, onActionFailureShown = {},
                onUndo = { events += "undo"; state = grouped },
            )
        }

        composeRule.onNodeWithText("Add retry").performTouchInput { swipeLeft() }
        composeRule.waitForIdle()
        composeRule.onAllNodes(hasText("Add retry")).assertCountEquals(0)
        composeRule.onNodeWithText("Undo").performClick()
        composeRule.waitForIdle()

        assertThat(events).containsExactly("undo")
        composeRule.onAllNodes(hasText("Marked as done")).assertCountEquals(0)
        val row = composeRule.onNodeWithText("Add retry").fetchSemanticsNode().boundsInRoot
        val heading = composeRule.onNodeWithText("Needs you").fetchSemanticsNode().boundsInRoot
        assertThat(row.left).isLessThan(heading.right)
        composeRule.onNodeWithText("Add retry").assertIsDisplayed()
    }

    @Test
    fun undo_goes_away_once_the_action_is_sent() {
        var state by mutableStateOf(grouped.copy(undo = PendingUndo(notificationThread("42").key, InboxAction.READ, serial = 1)))
        composeRule.setContent {
            InboxScreen(
                state = state, onSelectFilter = {}, onRefresh = {}, onOpen = {}, onMarkRead = {}, onMarkDone = {},
                onUnsubscribe = {}, onErrorShown = {}, onActionFailureShown = {},
            )
        }
        composeRule.onNodeWithText("Marked as read").assertIsDisplayed()

        state = state.copy(undo = null)
        composeRule.waitForIdle()

        composeRule.onAllNodes(hasText("Undo")).assertCountEquals(0)
    }

    @Test
    fun tapping_a_thread_opens_it() {
        setContent(grouped)

        composeRule.onNodeWithText("Add retry").performClick()

        assertThat(events).containsExactly("open:43")
    }

    @Test
    fun swiping_right_marks_read_and_left_marks_done() {
        setContent(grouped)

        composeRule.onNodeWithText("Launch fails on cold start").performTouchInput { swipeRight() }
        composeRule.onNodeWithText("Add retry").performTouchInput { swipeLeft() }
        composeRule.waitForIdle()

        assertThat(events).containsExactly("read:42", "done:43").inOrder()
    }

    @Test
    fun a_side_set_to_unsubscribe_unsubscribes() {
        userSettings = userSettings.copy(inboxSwipeLeft = fr.arthurbrugiere.forgeline.core.model.SwipeAction.UNSUBSCRIBE)
        setContent(grouped)

        composeRule.onNodeWithText("Add retry").performTouchInput { swipeLeft() }
        composeRule.waitForIdle()

        assertThat(events).containsExactly("unsubscribe:43")
    }

    private val readThread = notificationThread("44", repo = "acme/rocket", title = "Docs typo", reason = NotificationReason.MENTION, unread = false)

    @Test
    fun the_read_swipe_marks_a_read_thread_unread_again() {
        setContent(InboxUiState(filter = InboxFilter.ALL, groups = listOf(SectionGroup(InboxSection.NEEDS_YOU, listOf(readThread))), syncedAtMillis = 1))

        composeRule.onNodeWithText("Docs typo").performTouchInput { swipeRight() }
        composeRule.waitForIdle()

        assertThat(events).containsExactly("unread:44")
        composeRule.onNodeWithText("Docs typo").assertIsDisplayed()
    }

    @Test
    fun one_read_swipe_toggles_once_though_the_thread_changes_under_it() {
        var thread by androidx.compose.runtime.mutableStateOf(readThread)
        composeRule.setContent {
            InboxScreen(
                state = InboxUiState(filter = InboxFilter.ALL, groups = listOf(SectionGroup(InboxSection.NEEDS_YOU, listOf(thread))), syncedAtMillis = 1),
                onSelectFilter = {}, onRefresh = {}, onOpen = {},
                onMarkRead = { events += "read:${it.id}"; thread = thread.copy(unread = false) },
                onMarkUnread = { events += "unread:${it.id}"; thread = thread.copy(unread = true) },
                onMarkDone = {}, onUnsubscribe = {}, onErrorShown = {}, onActionFailureShown = {},
                nowMillis = java.time.Instant.parse("2026-09-27T10:00:00Z").toEpochMilli(),
            )
        }

        composeRule.onNodeWithText("Docs typo").performTouchInput { swipeRight() }
        composeRule.waitForIdle()
        assertThat(events).containsExactly("unread:44")

        composeRule.onNodeWithText("Docs typo").performTouchInput { swipeRight() }
        composeRule.waitForIdle()
        assertThat(events).containsExactly("unread:44", "read:44").inOrder()
    }

    @Test
    fun the_menu_marks_a_read_thread_unread_and_an_unread_one_read() {
        setContent(InboxUiState(filter = InboxFilter.ALL, groups = listOf(SectionGroup(InboxSection.NEEDS_YOU, listOf(readThread, mention))), syncedAtMillis = 1))

        composeRule.onAllNodes(hasContentDescription("More actions")).onFirst().performClick()
        composeRule.onNodeWithText("Mark as unread").performClick()
        composeRule.onAllNodes(hasContentDescription("More actions"))[1].performClick()
        composeRule.onNodeWithText("Mark as read").performClick()

        assertThat(events).containsExactly("unread:44", "read:42").inOrder()
    }

    @Test
    fun marking_unread_offers_undo() {
        setContent(grouped.copy(undo = PendingUndo("|44", InboxAction.UNREAD, serial = 1)))

        composeRule.onNodeWithText("Marked as unread").assertIsDisplayed()
    }

    @Test
    fun a_long_press_picks_a_thread() {
        setContent(grouped)

        composeRule.onNodeWithText("Add retry").performTouchInput { longClick() }

        assertThat(events).containsExactly("pick:43")
        composeRule.onNodeWithContentDescription("Cancel selection").assertDoesNotExist()
    }

    @Test
    fun a_long_press_held_still_picks_the_thread_once() {
        setContent(grouped)
        val at = composeRule.onNodeWithText("Add retry").fetchSemanticsNode().boundsInRoot.center

        composeRule.onRoot().performTouchInput {
            down(at)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
            move()
            advanceEventTime(100)
            move()
            up()
        }

        assertThat(events).containsExactly("pick:43")
    }

    @Test
    fun a_long_press_drawn_down_the_list_picks_every_thread_it_passes_over() {
        setContent(grouped)
        val from = composeRule.onNodeWithText("Launch fails on cold start").fetchSemanticsNode().boundsInRoot.center
        val to = composeRule.onNodeWithText("v2.0.0").fetchSemanticsNode().boundsInRoot.center

        composeRule.onRoot().performTouchInput {
            down(from)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
            moveTo(androidx.compose.ui.geometry.Offset(from.x, (from.y + to.y) / 2))
            moveTo(to)
            up()
        }

        assertThat(events.first()).isEqualTo("pick:42")
        assertThat(events.last()).isEqualTo("picked:42,43,9")
        assertThat(events.filter { it.startsWith("open") || it.startsWith("done") || it.startsWith("read") }).isEmpty()
    }

    @Test
    fun a_drag_from_a_picked_thread_lets_go_of_what_it_passes_over() {
        setContent(grouped.copy(selected = setOf(mention.key, review.key, release.key)))
        val from = composeRule.onNodeWithText("Add retry").fetchSemanticsNode().boundsInRoot.center
        val to = composeRule.onNodeWithText("v2.0.0").fetchSemanticsNode().boundsInRoot.center

        composeRule.onRoot().performTouchInput {
            down(from)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
            moveTo(to)
            up()
        }

        assertThat(events.last()).isEqualTo("picked:42")
    }

    @Test
    fun while_picking_a_tap_picks_instead_of_opening_and_nothing_swipes() {
        setContent(grouped.copy(selected = setOf(mention.key)))

        composeRule.onNodeWithText("Add retry").performClick()
        composeRule.onNodeWithText("Add retry").performTouchInput { swipeLeft() }
        composeRule.onNodeWithText("Launch fails on cold start").performTouchInput { swipeRight() }
        composeRule.waitForIdle()

        assertThat(events).containsExactly("pick:43")
        composeRule.onAllNodes(hasContentDescription("More actions")).assertCountEquals(0)
    }

    @Test
    fun the_selection_bar_counts_and_acts_on_what_is_picked() {
        setContent(grouped.copy(selected = setOf(mention.key, review.key)))

        composeRule.onNodeWithContentDescription("2 selected").assertIsDisplayed()
        composeRule.assertEveryTargetIsAtLeast48dp()
        composeRule.onNodeWithContentDescription("Mark as read").performClick()
        composeRule.onNodeWithContentDescription("Done").performClick()
        composeRule.onNodeWithContentDescription("Unsubscribe").performClick()
        composeRule.onNodeWithContentDescription("Select all").performClick()
        composeRule.onNodeWithContentDescription("Cancel selection").performClick()

        assertThat(events).containsExactly("selected:READ", "selected:DONE", "selected:UNSUBSCRIBE", "pick-all", "pick-none").inOrder()
    }

    @Test
    fun picked_threads_all_read_are_offered_unread() {
        setContent(InboxUiState(filter = InboxFilter.ALL, groups = listOf(SectionGroup(InboxSection.NEEDS_YOU, listOf(readThread))), syncedAtMillis = 1, selected = setOf(readThread.key)))

        composeRule.onNodeWithContentDescription("Mark as unread").performClick()

        assertThat(events).containsExactly("selected:UNREAD")
    }

    @Test
    fun a_screen_reader_hears_which_threads_are_picked() {
        setContent(grouped.copy(selected = setOf(mention.key)))

        composeRule.onNode(hasText("Launch fails on cold start") and androidx.compose.ui.test.isSelected()).assertExists()
        composeRule.onNode(hasText("Add retry") and androidx.compose.ui.test.isNotSelected()).assertExists()
    }

    @Test
    fun undo_says_how_many_threads_were_marked_read() {
        setContent(grouped.copy(undo = PendingUndo("|42", InboxAction.READ, serial = 1, others = listOf("|43"))))

        composeRule.onNodeWithText("Marked 2 as read").assertIsDisplayed()
    }

    @Test
    fun the_menu_offers_every_action() {
        setContent(grouped)

        composeRule.onAllNodes(hasContentDescription("More actions")).onFirst().performClick()
        composeRule.onNodeWithText("Unsubscribe").performClick()

        assertThat(events).containsExactly("unsubscribe:42")
    }

    @Test
    fun filters_are_chips() {
        setContent(grouped)

        composeRule.onNodeWithText("Participating").performClick()

        assertThat(events).containsExactly("filter:PARTICIPATING")
    }

    @Test
    fun an_inbox_of_forges_without_notifications_says_so_rather_than_load() {
        val sourceHut = fr.arthurbrugiere.forgeline.core.model.ForgeInstance(fr.arthurbrugiere.forgeline.core.model.ForgeType.SOURCEHUT, "git.sr.ht")
        setContent(InboxUiState(silentForges = listOf(sourceHut)))

        composeRule.onNodeWithText("No notifications here").assertIsDisplayed()
        composeRule.onNodeWithText("SourceHut keeps no notifications the app can show.").assertIsDisplayed()
    }

    @Test
    fun an_empty_unread_inbox_is_all_caught_up() {
        setContent(InboxUiState(syncedAtMillis = 1))

        composeRule.onNodeWithText("You're all caught up").assertIsDisplayed()
    }

    @Test
    fun an_empty_filtered_inbox_says_nothing_matches() {
        setContent(InboxUiState(filter = InboxFilter.ALL, syncedAtMillis = 1))

        composeRule.onNodeWithText("No notifications match this filter.").assertIsDisplayed()
    }

    @Test
    fun a_token_without_the_notifications_scope_is_explained() {
        setContent(InboxUiState(error = ForgeError.Http(403, "Missing the 'notifications' scope.")))

        composeRule.onNodeWithText("Your token can't read notifications", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Retry").performClick()

        assertThat(events).containsExactly("refresh")
    }

    @Test
    fun asks_for_the_notification_permission_when_needed() {
        setContent(grouped, NotificationPrompt.ASK)

        composeRule.onNodeWithText("Get notified about new activity").assertIsDisplayed()
        composeRule.onNodeWithText("Allow").performClick()
        assertThat(events).containsExactly("allow")
    }

    @Test
    fun once_denied_the_prompt_points_to_settings() {
        setContent(grouped, NotificationPrompt.OPEN_SETTINGS)

        composeRule.onNodeWithText("Open settings").performClick()
        assertThat(events).containsExactly("allow")
    }

    @Test
    fun no_prompt_when_notifications_are_allowed() {
        setContent(grouped)

        composeRule.onAllNodes(hasText("Get notified about new activity")).assertCountEquals(0)
    }

    @Test
    fun the_same_thread_id_on_two_forges_shows_twice() {
        val github = notificationThread("1", repo = "octo/tools", reason = NotificationReason.SUBSCRIBED).copy(accountId = "github:github.com:me")
        val codeberg = notificationThread("1", repo = "forgejo/forgejo", reason = NotificationReason.SUBSCRIBED)
            .let { it.copy(repo = it.repo.copy(forge = ForgeInstance.Codeberg), accountId = "forgejo:codeberg.org:me") }
        setContent(grouped.copy(groups = listOf(SectionGroup(InboxSection.OTHERS, listOf(github, codeberg))), showForge = true))

        forgeBadges("Codeberg").assertCountEquals(1)
        forgeBadges("GitHub").assertCountEquals(1)
    }

    @Test
    fun one_account_pill_starts_on_all_and_names_each_forge() {
        val github = Account(Account.idFor(ForgeInstance.GitHub, "me"), ForgeInstance.GitHub, ForgeUser("me", null, null))
        val codeberg = Account(Account.idFor(ForgeInstance.Codeberg, "me"), ForgeInstance.Codeberg, ForgeUser("me", null, null))
        val picked = mutableListOf<String?>()
        composeRule.setContent {
            InboxScreen(
                state = grouped.copy(accountTabs = listOf(github, codeberg)),
                onSelectFilter = {}, onRefresh = {}, onOpen = {}, onMarkRead = {}, onMarkDone = {}, onUnsubscribe = {},
                onErrorShown = {}, onActionFailureShown = {}, onSelectAccount = { picked += it },
            )
        }

        composeRule.onNodeWithContentDescription("Account").performClick()
        composeRule.onNodeWithText("@me · GitHub").assertIsDisplayed()
        composeRule.onNodeWithText("@me · Codeberg").performClick()
        composeRule.onNodeWithContentDescription("Account").performClick()
        composeRule.onNodeWithText("All accounts").performClick()

        assertThat(picked).containsExactly(codeberg.id, null).inOrder()
    }

    @Test
    fun screen_readers_hear_which_notifications_are_unread() {
        val read = notificationThread("44", repo = "acme/rocket", title = "Already seen", reason = NotificationReason.MENTION, unread = false)
        setContent(InboxUiState(groups = listOf(SectionGroup(InboxSection.NEEDS_YOU, listOf(mention, read))), syncedAtMillis = 1))

        composeRule.onNode(hasText("Launch fails on cold start") and SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Unread")).assertExists()
        composeRule.onNode(hasText("Already seen") and SemanticsMatcher.keyIsDefined(SemanticsProperties.StateDescription)).assertDoesNotExist()
    }

    private fun onForge(forge: ForgeInstance, id: String, repo: String) =
        notificationThread(id, repo = repo, title = "Thread $id", reason = NotificationReason.SUBSCRIBED)
            .let { it.copy(repo = it.repo.copy(forge = forge)) }

    private fun others(vararg threads: NotificationThread, showForge: Boolean = true) =
        setContent(InboxUiState(groups = listOf(SectionGroup(InboxSection.OTHERS, threads.toList())), syncedAtMillis = 1, showForge = showForge))

    private fun forgeIcons(name: String) = composeRule.onAllNodes(hasContentDescription(name) and isHeading())

    private fun forgeBadges(name: String) = composeRule.onAllNodes(hasContentDescription(name) and !isHeading())

    @Test
    fun a_repository_heading_wears_its_forge_after_the_name() {
        others(onForge(ForgeInstance.Codeberg, "1", "octo/tools"), onForge(ForgeInstance.GitHub, "2", "acme/rocket"))

        forgeIcons("Codeberg").assertCountEquals(1)
        forgeIcons("GitHub").assertCountEquals(1)
        forgeBadges("Codeberg").assertCountEquals(1)
        forgeBadges("GitHub").assertCountEquals(1)
    }

    @Test
    fun an_owner_with_several_repositories_wears_the_forge_on_the_owner_and_on_each_repository() {
        others(
            onForge(ForgeInstance.Codeberg, "1", "octo/tools"),
            onForge(ForgeInstance.Codeberg, "2", "octo/docs"),
        )

        forgeIcons("Codeberg").assertCountEquals(3)
        forgeBadges("Codeberg").assertCountEquals(2)
    }

    @Test
    fun the_same_owner_on_two_forges_gets_two_headings() {
        others(onForge(ForgeInstance.GitHub, "1", "acme/rocket"), onForge(ForgeInstance.Codeberg, "2", "acme/rocket"))

        forgeIcons("GitHub").assertCountEquals(1)
        forgeIcons("Codeberg").assertCountEquals(1)
    }

    @Test
    fun one_forge_alone_draws_no_logos_in_headings() {
        others(onForge(ForgeInstance.GitHub, "1", "acme/rocket"), showForge = false)

        forgeIcons("GitHub").assertCountEquals(0)
    }

    private val watched = InboxUiState(
        groups = listOf(
            SectionGroup(
                InboxSection.OTHERS,
                listOf(
                    notificationThread("50", repo = "octo/tools", title = "Flaky upload", reason = NotificationReason.SUBSCRIBED),
                    notificationThread("51", repo = "octo/tools", title = "Bump the SDK", reason = NotificationReason.SUBSCRIBED),
                    notificationThread("60", repo = "acme/rocket", title = "Fuel gauge drifts", reason = NotificationReason.SUBSCRIBED),
                ),
            ),
        ),
        syncedAtMillis = 1,
    )

    @Test
    fun a_repository_swiped_away_takes_every_thread_under_its_heading() {
        setContent(watched)

        composeRule.onNodeWithText("tools", substring = true).performTouchInput { swipeLeft() }
        composeRule.waitForIdle()

        assertThat(events).containsExactly("all-done:50,51")
    }

    @Test
    fun a_repository_heading_is_not_swiped_the_other_way() {
        setContent(watched)

        composeRule.onNodeWithText("tools", substring = true).performTouchInput { swipeRight() }
        composeRule.waitForIdle()

        assertThat(events).isEmpty()
    }

    @Test
    fun a_screen_reader_can_mark_a_whole_repository_done() {
        setContent(watched)

        val actions = composeRule.onNodeWithText("tools", substring = true).fetchSemanticsNode()
            .config[androidx.compose.ui.semantics.SemanticsActions.CustomActions]
        actions.single { it.label == "Mark all as done" }.action()

        assertThat(events).containsExactly("all-done:50,51")
    }

    @Test
    fun undo_says_how_many_threads_went_with_a_repository() {
        val keys = watched.groups.single().threads.take(2).map { it.key }
        setContent(watched.copy(undo = PendingUndo(keys[0], InboxAction.DONE, serial = 1, others = keys.drop(1))))

        composeRule.onNodeWithText("Marked 2 as done").assertIsDisplayed()
        composeRule.onNodeWithText("Undo").assertIsDisplayed()
    }

    @Test
    fun the_two_swipes_can_be_swapped_in_settings() {
        userSettings = userSettings.copy(inboxSwipeRight = fr.arthurbrugiere.forgeline.core.model.SwipeAction.DONE, inboxSwipeLeft = fr.arthurbrugiere.forgeline.core.model.SwipeAction.MARK_READ)
        setContent(grouped)

        composeRule.onNodeWithText("Launch fails on cold start").performTouchInput { swipeRight() }
        composeRule.onNodeWithText("Add retry").performTouchInput { swipeLeft() }
        composeRule.waitForIdle()

        assertThat(events).containsExactly("done:42", "read:43").inOrder()
    }

    @Test
    fun a_swipe_set_to_nothing_does_nothing() {
        userSettings = userSettings.copy(inboxSwipeRight = fr.arthurbrugiere.forgeline.core.model.SwipeAction.NONE, inboxSwipeLeft = fr.arthurbrugiere.forgeline.core.model.SwipeAction.NONE)
        setContent(grouped)

        composeRule.onNodeWithText("Launch fails on cold start").performTouchInput { swipeRight() }
        composeRule.onNodeWithText("Add retry").performTouchInput { swipeLeft() }
        composeRule.waitForIdle()

        assertThat(events).isEmpty()
        composeRule.onNodeWithText("Add retry").assertIsDisplayed()
    }

    @Test
    fun a_repository_is_swiped_away_toward_the_side_that_means_done() {
        userSettings = userSettings.copy(inboxSwipeRight = fr.arthurbrugiere.forgeline.core.model.SwipeAction.DONE, inboxSwipeLeft = fr.arthurbrugiere.forgeline.core.model.SwipeAction.MARK_READ)
        setContent(watched)

        composeRule.onNodeWithText("tools", substring = true).performTouchInput { swipeLeft() }
        composeRule.waitForIdle()
        assertThat(events).isEmpty()

        composeRule.onNodeWithText("tools", substring = true).performTouchInput { swipeRight() }
        composeRule.waitForIdle()
        assertThat(events).containsExactly("all-done:50,51")
    }

    @Test
    fun with_no_swipe_meaning_done_a_repository_is_not_swiped_away() {
        userSettings = userSettings.copy(inboxSwipeLeft = fr.arthurbrugiere.forgeline.core.model.SwipeAction.NONE)
        setContent(watched)

        composeRule.onNodeWithText("tools", substring = true).performTouchInput { swipeLeft() }
        composeRule.onNodeWithText("tools", substring = true).performTouchInput { swipeRight() }
        composeRule.waitForIdle()

        assertThat(events).isEmpty()
    }

    @Test
    @Config(qualifiers = "w411dp-h2400dp-xhdpi")
    fun every_target_is_48dp_at_least() {
        setContent(grouped)
        composeRule.assertEveryTargetIsAtLeast48dp()
    }

    @Test
    fun the_swipe_hint_says_what_each_side_does_and_is_put_away_with_got_it() {
        setContent(InboxUiState(groups = listOf(SectionGroup(InboxSection.NEEDS_YOU, listOf(mention))), syncedAtMillis = 1, hint = Hint.INBOX_SWIPES))

        composeRule.onNodeWithText("Sort with a swipe").assertIsDisplayed()
        composeRule.onNodeWithText(
            "Swipe a thread right to mark it read, or unread again. Swipe a thread left once you’re done with it. " +
                "Swipe a repository’s name the same way to be done with all of it. " +
                "Press and hold a thread to pick several. Swipes can be changed in Settings.",
        ).assertIsDisplayed()
        composeRule.onNodeWithText("Got it").performClick()

        assertThat(events).containsExactly("hint:INBOX_SWIPES")
    }

    @Test
    fun the_swipe_hint_follows_the_swipes_chosen_in_settings() {
        userSettings = userSettings.copy(inboxSwipeRight = fr.arthurbrugiere.forgeline.core.model.SwipeAction.DONE, inboxSwipeLeft = fr.arthurbrugiere.forgeline.core.model.SwipeAction.NONE)
        setContent(InboxUiState(groups = listOf(SectionGroup(InboxSection.NEEDS_YOU, listOf(mention))), syncedAtMillis = 1, hint = Hint.INBOX_SWIPES))

        composeRule.onNodeWithText("Swipe a thread right once you’re done with it.", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Swipe a repository’s name the same way", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Swipe a thread left", substring = true).assertDoesNotExist()
    }

    @Test
    fun a_swipe_hint_without_a_done_side_says_nothing_of_repositories() {
        userSettings = userSettings.copy(inboxSwipeLeft = fr.arthurbrugiere.forgeline.core.model.SwipeAction.NONE)
        setContent(InboxUiState(groups = listOf(SectionGroup(InboxSection.NEEDS_YOU, listOf(mention))), syncedAtMillis = 1, hint = Hint.INBOX_SWIPES))

        composeRule.onNodeWithText("Swipe a thread right to mark it read", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("repository’s name", substring = true).assertDoesNotExist()
    }

    @Test
    fun participating_and_yours_say_what_they_list() {
        var state by mutableStateOf(InboxUiState(filter = InboxFilter.PARTICIPATING, syncedAtMillis = 1, hint = Hint.INBOX_PARTICIPATING))
        composeRule.setContent {
            InboxScreen(
                state = state, onSelectFilter = {}, onRefresh = {}, onOpen = {}, onMarkRead = {}, onMarkDone = {}, onUnsubscribe = {},
                onErrorShown = {}, onActionFailureShown = {}, onDismissHint = { events += "hint:$it" },
            )
        }

        composeRule.onNodeWithText("Only what you take part in").assertIsDisplayed()
        composeRule.onNodeWithText("News from repositories you only watch stays under All.", substring = true).assertIsDisplayed()

        state = InboxUiState(filter = InboxFilter.YOURS, syncedAtMillis = 1, hint = Hint.INBOX_YOURS)
        composeRule.onNodeWithText("What waits on you").assertIsDisplayed()
        composeRule.onNodeWithText("Got it").performClick()

        assertThat(events).containsExactly("hint:INBOX_YOURS")
    }
}
