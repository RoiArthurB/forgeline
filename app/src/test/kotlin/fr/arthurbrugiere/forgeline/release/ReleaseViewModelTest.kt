package fr.arthurbrugiere.forgeline.release

import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.core.data.issue.DefaultIssueRepository
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.ForgeUser
import fr.arthurbrugiere.forgeline.core.model.Reaction
import fr.arthurbrugiere.forgeline.core.model.Release
import fr.arthurbrugiere.forgeline.core.model.RepoAccess
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.testing.FakeAccountRepository
import fr.arthurbrugiere.forgeline.core.testing.FakeForgeClients
import fr.arthurbrugiere.forgeline.core.testing.FakeIssueApi
import fr.arthurbrugiere.forgeline.core.testing.FakeRepoRepository
import fr.arthurbrugiere.forgeline.core.testing.InMemoryConversationDao
import fr.arthurbrugiere.forgeline.core.testing.MainDispatcherRule
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import java.time.Clock

@OptIn(ExperimentalCoroutinesApi::class)
class ReleaseViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(StandardTestDispatcher())

    private val repos = FakeRepoRepository()
    private val accounts = FakeAccountRepository()
    private val issueApi = FakeIssueApi()
    private val conversations = DefaultIssueRepository(FakeForgeClients(issues = issueApi), accounts, InMemoryConversationDao(), Clock.systemUTC())
    private val repo = RepoId("octo", "repo")
    private val listed = Release("v2", "Tools 2.0", "Faster.", null, false, null, isLatest = true)

    private fun test(block: suspend TestScope.() -> Unit) = runTest(mainDispatcherRule.testDispatcher) { block() }

    private val loads get() = repos.calls.filter { it.startsWith("release:") }

    @Test
    fun a_release_opened_from_its_list_shows_at_once_and_asks_the_forge_nothing() = test {
        repos.seenReleases["v2"] = listed

        val viewModel = ReleaseViewModel(repo, "v2", repos, conversations)
        advanceUntilIdle()

        assertThat(viewModel.state.value).isEqualTo(ReleaseUiState(repo, "v2", listed))
        assertThat(loads).isEmpty()
    }

    @Test
    fun a_release_opened_from_a_link_is_loaded() = test {
        repos.releaseAnswers["v2"] = ForgeResult.Success(listed)
        repos.gate = CompletableDeferred()

        val viewModel = ReleaseViewModel(repo, "v2", repos, conversations)
        runCurrent()
        assertThat(viewModel.state.value.isRefreshing).isTrue()
        assertThat(viewModel.state.value.release).isNull()
        repos.gate?.complete(Unit)
        advanceUntilIdle()

        assertThat(viewModel.state.value).isEqualTo(ReleaseUiState(repo, "v2", listed))
        assertThat(loads).containsExactly("release:octo/repo@v2")
    }

    @Test
    fun a_tag_without_a_release_is_an_error_to_retry() = test {
        val viewModel = ReleaseViewModel(repo, "nope", repos, conversations)
        advanceUntilIdle()
        assertThat(viewModel.state.value.error).isEqualTo(ForgeError.Http(404, "Not Found"))
        assertThat(viewModel.state.value.release).isNull()
        assertThat(viewModel.state.value.isRefreshing).isFalse()

        repos.releaseAnswers["nope"] = ForgeResult.Success(listed.copy(tag = "nope"))
        viewModel.refresh()
        advanceUntilIdle()

        assertThat(viewModel.state.value.release?.tag).isEqualTo("nope")
        assertThat(viewModel.state.value.error).isNull()
    }

    @Test
    fun the_reactions_it_takes_are_the_ones_the_forge_takes_signed_in() = test {
        repos.seenReleases["v2"] = listed
        repos.releaseReactions = listOf(Reaction.HEART, Reaction.ROCKET)

        val viewModel = ReleaseViewModel(repo, "v2", repos, conversations)
        advanceUntilIdle()

        assertThat(viewModel.state.value.reactions).containsExactly(Reaction.HEART, Reaction.ROCKET).inOrder()
    }

    @Test
    fun a_reaction_given_shows_the_counts_the_forge_answers() = test {
        repos.seenReleases["v2"] = listed.copy(reactions = mapOf(Reaction.HEART to 1))
        repos.releaseReactions = listOf(Reaction.HEART, Reaction.ROCKET)
        repos.releaseReactionAnswer = ForgeResult.Success(mapOf(Reaction.HEART to 1, Reaction.ROCKET to 1))
        val viewModel = ReleaseViewModel(repo, "v2", repos, conversations)
        advanceUntilIdle()

        viewModel.react(Reaction.ROCKET)
        advanceUntilIdle()

        assertThat(repos.calls).contains("react:octo/repo@v2:ROCKET")
        assertThat(viewModel.state.value.release?.reactions).isEqualTo(mapOf(Reaction.HEART to 1, Reaction.ROCKET to 1))
        assertThat(viewModel.state.value.reactionError).isNull()
    }

    @Test
    fun a_reaction_the_forge_refused_keeps_the_counts_and_says_so() = test {
        repos.seenReleases["v2"] = listed.copy(reactions = mapOf(Reaction.HEART to 1))
        repos.releaseReactions = listOf(Reaction.HEART)
        repos.releaseReactionAnswer = ForgeResult.Failure(ForgeError.Network)
        val viewModel = ReleaseViewModel(repo, "v2", repos, conversations)
        advanceUntilIdle()

        viewModel.react(Reaction.HEART)
        advanceUntilIdle()

        assertThat(viewModel.state.value.release?.reactions).isEqualTo(mapOf(Reaction.HEART to 1))
        assertThat(viewModel.state.value.reactionError).isEqualTo(ForgeError.Network)
        viewModel.reactionErrorShown()
        assertThat(viewModel.state.value.reactionError).isNull()
    }

    @Test
    fun a_reaction_it_doesn_t_take_is_never_sent() = test {
        repos.seenReleases["v2"] = listed
        val viewModel = ReleaseViewModel(repo, "v2", repos, conversations)
        advanceUntilIdle()

        viewModel.react(Reaction.HEART)
        advanceUntilIdle()

        assertThat(repos.calls.none { it.startsWith("react:") }).isTrue()
    }

    @Test
    fun refreshing_loads_it_again_and_a_failure_keeps_what_was_shown() = test {
        repos.seenReleases["v2"] = listed
        val viewModel = ReleaseViewModel(repo, "v2", repos, conversations)
        repos.releaseAnswers["v2"] = ForgeResult.Success(listed.copy(body = "Faster, and fixed."))

        viewModel.refresh()
        advanceUntilIdle()
        assertThat(viewModel.state.value.release?.body).isEqualTo("Faster, and fixed.")

        repos.releaseAnswers["v2"] = ForgeResult.Failure(ForgeError.Network)
        viewModel.refresh()
        advanceUntilIdle()

        assertThat(viewModel.state.value.release?.body).isEqualTo("Faster, and fixed.")
        assertThat(viewModel.state.value.error).isEqualTo(ForgeError.Network)
        viewModel.errorShown()
        assertThat(viewModel.state.value.error).isNull()
    }

    @Test
    fun a_release_offers_the_changes_since_the_one_before_it() = test {
        repos.seenReleases["v2"] = listed
        repos.releases = ForgeResult.Success(listOf(listed, listed.copy(tag = "v1", isLatest = false), listed.copy(tag = "v0", isLatest = false)))

        val viewModel = ReleaseViewModel(repo, "v2", repos, conversations)
        advanceUntilIdle()

        assertThat(viewModel.state.value.previousTag).isEqualTo("v1")
    }

    @Test
    fun the_first_release_has_nothing_before_it() = test {
        repos.seenReleases["v2"] = listed
        repos.releases = ForgeResult.Success(listOf(listed))

        val viewModel = ReleaseViewModel(repo, "v2", repos, conversations)
        advanceUntilIdle()

        assertThat(viewModel.state.value.previousTag).isNull()
    }

    @Test
    fun a_forge_that_cannot_compare_is_not_asked_for_the_release_before() = test {
        val sourcehut = RepoId("~sircmpwn", "hare", fr.arthurbrugiere.forgeline.core.model.ForgeInstance.SourceHut)

        ReleaseViewModel(sourcehut, "v2", repos, conversations)
        advanceUntilIdle()

        assertThat(repos.calls.filter { it.startsWith("releases:") }).isEmpty()
    }

    @Test
    fun who_may_write_to_the_repository_may_edit_its_releases() = test {
        repos.seenReleases["v2"] = listed
        val reader = ReleaseViewModel(repo, "v2", repos, conversations)
        advanceUntilIdle()
        assertThat(reader.state.value.canEdit).isFalse()

        issueApi.access[repo] = RepoAccess.WRITE
        accounts.signIn(ForgeInstance.GitHub, ForgeUser("writer", null, null), "tok")
        val writer = ReleaseViewModel(repo, "v2", repos, conversations)
        advanceUntilIdle()
        assertThat(writer.state.value.canEdit).isTrue()
    }

    @Test
    fun an_edit_made_in_the_app_reads_the_release_again() = test {
        repos.seenReleases["v2"] = listed
        val viewModel = ReleaseViewModel(repo, "v2", repos, conversations)
        advanceUntilIdle()
        assertThat(loads).isEmpty()

        repos.releaseWrites.emit(RepoId("other", "repo"))
        advanceUntilIdle()
        assertThat(loads).isEmpty()

        repos.releaseWrites.emit(repo)
        advanceUntilIdle()
        assertThat(loads).containsExactly("release:octo/repo@v2")
        assertThat(viewModel.state.value.tag).isEqualTo("v2")
    }
}
