package fr.arthurbrugiere.forgeline.repo

import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.RepoSummary
import fr.arthurbrugiere.forgeline.core.testing.FakeRepoRepository
import fr.arthurbrugiere.forgeline.core.testing.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ForksViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(StandardTestDispatcher())

    private val repository = FakeRepoRepository()
    private val repo = RepoId("octo", "repo")

    private fun fork(owner: String) = RepoSummary(RepoId(owner, "repo"), null, null, 1, 0, true, null)

    private fun test(block: suspend TestScope.() -> Unit) = runTest(mainDispatcherRule.testDispatcher) { block() }

    @Test
    fun the_first_page_loads_at_once_and_the_next_when_asked() = test {
        repository.forkPages = listOf(listOf(fork("ana"), fork("bob")), listOf(fork("cy"), fork("ana")))

        val viewModel = ForksViewModel(repo, repository)
        advanceUntilIdle()

        assertThat(viewModel.state.value.forks.map { it.id.owner }).containsExactly("ana", "bob").inOrder()
        assertThat(viewModel.state.value.hasMore).isTrue()

        viewModel.loadMore()
        advanceUntilIdle()
        viewModel.loadMore()
        advanceUntilIdle()

        assertThat(viewModel.state.value.forks.map { it.id.owner }).containsExactly("ana", "bob", "cy").inOrder()
        assertThat(viewModel.state.value.hasMore).isFalse()
        assertThat(repository.forksAsked).containsExactly(1, 2).inOrder()
    }

    @Test
    fun a_failure_is_shown_and_retrying_asks_the_same_page_again() = test {
        repository.forkPages = listOf(listOf(fork("ana")))
        repository.forksFailure = ForgeError.Network

        val viewModel = ForksViewModel(repo, repository)
        advanceUntilIdle()

        assertThat(viewModel.state.value.error).isEqualTo(ForgeError.Network)

        repository.forksFailure = null
        viewModel.retry()
        advanceUntilIdle()

        assertThat(viewModel.state.value.error).isNull()
        assertThat(viewModel.state.value.forks.map { it.id.owner }).containsExactly("ana")
        assertThat(repository.forksAsked).containsExactly(1, 1)
    }
}
