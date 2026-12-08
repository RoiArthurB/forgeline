package fr.arthurbrugiere.forgeline.feed

import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.model.FeedAction
import fr.arthurbrugiere.forgeline.core.model.FeedKind
import fr.arthurbrugiere.forgeline.core.model.FeedPreviews
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.ForgeUser
import fr.arthurbrugiere.forgeline.core.model.IssueRef
import fr.arthurbrugiere.forgeline.core.model.PullRequestAction
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.RepoPreview
import fr.arthurbrugiere.forgeline.core.testing.FakeAccountRepository
import fr.arthurbrugiere.forgeline.core.testing.FakeFeedPreviewRepository
import fr.arthurbrugiere.forgeline.core.testing.FakeFeedRepository
import fr.arthurbrugiere.forgeline.core.testing.FakeUserSettingsRepository
import fr.arthurbrugiere.forgeline.core.testing.MainDispatcherRule
import fr.arthurbrugiere.forgeline.core.testing.feedEvent
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import java.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class FeedViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(StandardTestDispatcher())

    private val feed = FakeFeedRepository()
    private val accounts = FakeAccountRepository()
    private val previews = FakeFeedPreviewRepository()
    private val settings = FakeUserSettingsRepository()

    private fun test(block: suspend TestScope.() -> Unit) = runTest(mainDispatcherRule.testDispatcher) { block() }

    private fun TestScope.viewModel() = FeedViewModel(feed, previews, settings, accounts, mainDispatcherRule.testDispatcher).also { it.state.launchIn(backgroundScope) }

    @Test
    fun the_left_off_mark_sits_above_what_the_last_visit_read() = test {
        feed.set(
            feedEvent("3", repo = "octo/new", createdAt = "2026-09-27T09:30:00Z"),
            feedEvent("2", repo = "octo/read", createdAt = "2026-09-27T09:00:00Z"),
            feedEvent("1", repo = "octo/older", createdAt = "2026-09-27T08:00:00Z"),
        )
        feed.readUpTo = Instant.parse("2026-09-27T09:00:00Z")

        val viewModel = viewModel()
        advanceUntilIdle()

        assertThat(viewModel.state.value.leftOffBefore).isEqualTo("2")
        viewModel.readThrough(viewModel.state.value.items.first())
        advanceUntilIdle()
        assertThat(feed.readUpTo).isEqualTo(Instant.parse("2026-09-27T09:30:00Z"))
        assertThat(viewModel.state.value.leftOffBefore).isEqualTo("2")
    }

    @Test
    fun a_pull_request_merged_since_shows_once_until_settings_ask_for_both() = test {
        feed.set(
            feedEvent("2", action = fr.arthurbrugiere.forgeline.core.model.FeedAction.PullRequest(fr.arthurbrugiere.forgeline.core.model.PullRequestAction.MERGED, 30), createdAt = "2026-09-27T09:00:00Z"),
            feedEvent("1", action = fr.arthurbrugiere.forgeline.core.model.FeedAction.PullRequest(fr.arthurbrugiere.forgeline.core.model.PullRequestAction.OPENED, 30), createdAt = "2026-09-27T08:00:00Z"),
        )
        val viewModel = viewModel()
        advanceUntilIdle()
        assertThat(viewModel.state.value.items.map { it.key }).containsExactly("2")

        settings.update { it.copy(feedHideSettled = false) }
        advanceUntilIdle()
        assertThat(viewModel.state.value.items.map { it.key }).containsExactly("2", "1").inOrder()
    }

    @Test
    fun hiding_a_repository_or_a_person_is_kept_in_settings_and_shows_again() = test {
        feed.set(
            feedEvent("3", actor = "alice", repo = "ada/dotfiles", createdAt = "2026-09-27T09:00:00Z"),
            feedEvent("2", actor = "bot", repo = "octo/tools", createdAt = "2026-09-27T08:00:00Z"),
            feedEvent("1", actor = "carol", repo = "octo/web", createdAt = "2026-09-27T07:00:00Z"),
        )
        val viewModel = viewModel()
        advanceUntilIdle()
        val dotfiles = fr.arthurbrugiere.forgeline.core.model.FeedSource.Repo(fr.arthurbrugiere.forgeline.core.model.RepoId("ada", "dotfiles"))
        val bot = fr.arthurbrugiere.forgeline.core.model.FeedSource.Person(fr.arthurbrugiere.forgeline.core.model.ForgeInstance.GitHub, "bot")

        viewModel.hide(dotfiles)
        viewModel.hide(bot)
        advanceUntilIdle()

        assertThat(viewModel.state.value.items.map { it.key }).containsExactly("1")
        assertThat(settings.settings.first().feedHidden).containsExactly(dotfiles, bot)

        viewModel.showAgain(dotfiles)
        advanceUntilIdle()

        assertThat(viewModel.state.value.items.map { it.key }).containsExactly("3", "1").inOrder()
        assertThat(settings.settings.first().feedHidden).containsExactly(bot)
    }

    @Test
    fun the_rows_are_not_rebuilt_when_a_preview_arrives_or_a_refresh_ends() = test {
        feed.set(feedEvent("2", createdAt = "2026-09-27T09:00:00Z"), feedEvent("1", repo = "octo/tools", createdAt = "2026-09-27T08:00:00Z"))
        val viewModel = viewModel()
        advanceUntilIdle()
        val rows = viewModel.state.value.items

        previews.previews.value = FeedPreviews(repos = mapOf(RepoId("octo", "tools") to RepoPreview("Tools", "Kotlin", 3)))
        viewModel.refresh()
        advanceUntilIdle()

        assertThat(viewModel.state.value.previews.repos).hasSize(1)
        assertThat(viewModel.state.value.items).isSameInstanceAs(rows)
    }

    @Test
    fun with_nothing_new_there_is_no_mark() = test {
        feed.set(feedEvent("2", createdAt = "2026-09-27T09:00:00Z"), feedEvent("1", repo = "octo/tools", createdAt = "2026-09-27T08:00:00Z"))
        feed.readUpTo = Instant.parse("2026-09-27T09:00:00Z")

        val viewModel = viewModel()
        advanceUntilIdle()

        assertThat(viewModel.state.value.leftOffBefore).isNull()
    }

    @Test
    fun shows_the_cached_feed_and_refreshes_it() = test {
        feed.set(feedEvent("2", actor = "alice"), feedEvent("1", actor = "bob", repo = "octo/tools"), hasMore = true)

        val viewModel = viewModel()
        advanceUntilIdle()

        val state = viewModel.state.value
        assertThat(state.items.map { it.key }).containsExactly("2", "1").inOrder()
        assertThat(state.hasMore).isTrue()
        assertThat(state.isRefreshing).isFalse()
        assertThat(feed.refreshes).containsExactly(false)
    }

    @Test
    fun follows_the_kinds_chosen_in_settings() = test {
        feed.set(feedEvent("2", action = FeedAction.Pushed("main")), feedEvent("1"))
        val viewModel = viewModel()
        advanceUntilIdle()
        assertThat(viewModel.state.value.items.map { it.key }).containsExactly("1")

        settings.setFeedKindShown(FeedKind.PUSHES, true)
        advanceUntilIdle()
        assertThat(viewModel.state.value.items.map { it.key }).containsExactly("2", "1").inOrder()
    }

    @Test
    fun pages_on_past_activity_settings_hide_until_something_shows() = test {
        feed.set(feedEvent("4", action = FeedAction.Pushed("main")), hasMore = true)
        feed.olderPages += listOf(feedEvent("3", action = FeedAction.Pushed("main")))
        feed.olderPages += listOf(feedEvent("2"), feedEvent("1", action = FeedAction.Pushed("main")))
        feed.olderPages += listOf(feedEvent("0"))

        val viewModel = viewModel()
        advanceUntilIdle()

        assertThat(viewModel.state.value.items.map { it.key }).containsExactly("2")
        assertThat(feed.loadMoreCalls).isEqualTo(2)
        assertThat(viewModel.state.value.isLoadingMore).isFalse()
    }

    @Test
    fun a_page_with_nothing_shown_asks_for_the_next() = test {
        feed.set(feedEvent("4", repo = "octo/four"), hasMore = true)
        feed.olderPages += listOf(feedEvent("3", action = FeedAction.Pushed("main")))
        feed.olderPages += listOf(feedEvent("2", repo = "octo/two"))
        feed.olderPages += listOf(feedEvent("1", repo = "octo/one"))
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.loadMore()
        advanceUntilIdle()

        assertThat(viewModel.state.value.items.map { it.key }).containsExactly("4", "2").inOrder()
        assertThat(feed.loadMoreCalls).isEqualTo(2)
        assertThat(viewModel.state.value.hasMore).isTrue()
    }

    @Test
    fun pull_to_refresh_forces_a_reload() = test {
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.refresh()
        advanceUntilIdle()

        assertThat(feed.refreshes).containsExactly(false, true).inOrder()
    }

    @Test
    fun failures_are_reported_until_shown() = test {
        feed.failure = ForgeError.Network
        val viewModel = viewModel()
        advanceUntilIdle()
        assertThat(viewModel.state.value.error).isEqualTo(ForgeError.Network)

        viewModel.errorShown()
        advanceUntilIdle()
        assertThat(viewModel.state.value.error).isNull()
    }

    @Test
    fun loads_older_activity_once_at_a_time() = test {
        feed.set(feedEvent("2"), hasMore = true)
        feed.olderPage = listOf(feedEvent("1", repo = "octo/tools", createdAt = "2026-09-27T08:00:00Z"))
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.loadMore()
        viewModel.loadMore()
        advanceUntilIdle()

        assertThat(feed.loadMoreCalls).isEqualTo(1)
        assertThat(viewModel.state.value.items.map { it.key }).containsExactly("2", "1").inOrder()
        assertThat(viewModel.state.value.hasMore).isFalse()
    }

    @Test
    fun visible_rows_ask_for_the_previews_they_show() = test {
        feed.set(
            feedEvent("3", action = FeedAction.PullRequest(PullRequestAction.OPENED, 7)),
            feedEvent("2", repo = "octo/tools"),
            feedEvent("1", action = FeedAction.Issue(fr.arthurbrugiere.forgeline.core.model.IssueAction.OPENED, 8, "Has a title")),
        )
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.onVisible(viewModel.state.value.items)
        advanceUntilIdle()

        assertThat(previews.requested).containsExactly(
            fr.arthurbrugiere.forgeline.core.forge.FeedDetailKey.Repo(RepoId("octo", "tools")),
            fr.arthurbrugiere.forgeline.core.forge.FeedDetailKey.Conversation(IssueRef(RepoId("acme", "rocket"), 7, isPullRequest = true)),
            fr.arthurbrugiere.forgeline.core.forge.FeedDetailKey.Conversation(IssueRef(RepoId("acme", "rocket"), 8, isPullRequest = false)),
        )
    }

    @Test
    fun previews_reach_the_state_as_they_arrive() = test {
        val viewModel = viewModel()
        advanceUntilIdle()

        val arrived = FeedPreviews(repos = mapOf(RepoId("acme", "rocket") to RepoPreview("Rockets", "Rust", 3)))
        previews.previews.value = arrived
        advanceUntilIdle()

        assertThat(viewModel.state.value.previews).isEqualTo(arrived)
    }

    @Test
    fun rows_name_their_forge_only_with_several_forges() = test {
        accounts.signIn(ForgeInstance.GitHub, ForgeUser("me", null, null), "g")
        feed.set(feedEvent("1"))
        val viewModel = viewModel()
        advanceUntilIdle()
        assertThat(viewModel.state.value.showForge).isFalse()

        accounts.signIn(ForgeInstance.Codeberg, ForgeUser("me", null, null), "c")
        advanceUntilIdle()

        assertThat(viewModel.state.value.showForge).isTrue()
    }

    @Test
    fun the_refresh_indicator_stays_until_every_forge_has_answered() = test {
        val slowForge = kotlinx.coroutines.CompletableDeferred<Unit>()
        feed.gate = slowForge
        val viewModel = viewModel()
        advanceUntilIdle()

        assertThat(feed.refreshes).isNotEmpty()
        assertThat(viewModel.state.value.isRefreshing).isTrue()

        slowForge.complete(Unit)
        advanceUntilIdle()
        assertThat(viewModel.state.value.isRefreshing).isFalse()
        assertThat(viewModel.state.value.error).isNull()
    }
}
