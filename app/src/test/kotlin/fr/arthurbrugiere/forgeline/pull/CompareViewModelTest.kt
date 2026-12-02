package fr.arthurbrugiere.forgeline.pull

import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.core.data.pull.DefaultPullRequestRepository
import fr.arthurbrugiere.forgeline.core.data.repo.RepoSnapshot
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.Comparison
import fr.arthurbrugiere.forgeline.core.model.ForgeType
import fr.arthurbrugiere.forgeline.core.model.GitRefs
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.testing.FakeAccountRepository
import fr.arthurbrugiere.forgeline.core.testing.FakeForgeClients
import fr.arthurbrugiere.forgeline.core.testing.FakePullRequestApi
import fr.arthurbrugiere.forgeline.core.testing.FakeRepoRepository
import fr.arthurbrugiere.forgeline.core.testing.MainDispatcherRule
import fr.arthurbrugiere.forgeline.core.testing.commit
import fr.arthurbrugiere.forgeline.core.testing.repoDetails
import fr.arthurbrugiere.forgeline.repo.Loadable
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CompareViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(StandardTestDispatcher())

    private val tools = RepoId("octo", "tools")
    private val repos = FakeRepoRepository().apply {
        snapshot.value = RepoSnapshot(repoDetails("octo/tools", defaultBranch = "main"), null, null)
        refs = ForgeResult.Success(GitRefs(listOf("main", "fix/retry"), listOf("v1.0")))
    }
    private val api = FakePullRequestApi()
    private val pulls = DefaultPullRequestRepository(FakeForgeClients(pulls = api), FakeAccountRepository())
    private val ahead = Comparison(listOf(commit("b2", "Retry"), commit("a1", "Log")), emptyList(), aheadBy = 2, behindBy = 1)

    private fun test(block: suspend TestScope.() -> Unit) = runTest(mainDispatcherRule.testDispatcher) { block() }

    private val compared get() = api.calls.filter { it.startsWith("compare:") }

    @Test
    fun the_default_branch_is_the_base_until_something_is_picked_to_compare_with() = test {
        val viewModel = CompareViewModel(tools, null, null, repos, pulls)
        advanceUntilIdle()

        assertThat(viewModel.state.value.base).isEqualTo("main")
        assertThat(viewModel.state.value.head).isNull()
        assertThat(viewModel.state.value.comparison).isEqualTo(Loadable.Idle)
        assertThat(compared).isEmpty()
    }

    @Test
    fun picking_what_to_compare_with_compares_it() = test {
        api.comparisons["main" to "fix/retry"] = ahead
        val viewModel = CompareViewModel(tools, null, null, repos, pulls)
        advanceUntilIdle()

        viewModel.headChanged("fix/retry")
        advanceUntilIdle()

        assertThat(viewModel.state.value.comparison).isEqualTo(Loadable.Loaded(ahead))
        assertThat(compared).containsExactly("compare:octo/tools:main...fix/retry")
    }

    @Test
    fun a_release_compares_with_the_one_before_it_at_once() = test {
        api.comparisons["v1.0" to "v1.1"] = ahead

        val viewModel = CompareViewModel(tools, "v1.0", "v1.1", repos, pulls)
        advanceUntilIdle()

        assertThat(viewModel.state.value.base).isEqualTo("v1.0")
        assertThat(viewModel.state.value.comparison).isEqualTo(Loadable.Loaded(ahead))
    }

    @Test
    fun swapping_compares_the_other_way() = test {
        val viewModel = CompareViewModel(tools, "main", "fix/retry", repos, pulls)
        advanceUntilIdle()

        viewModel.swap()
        advanceUntilIdle()

        assertThat(viewModel.state.value.base).isEqualTo("fix/retry")
        assertThat(viewModel.state.value.head).isEqualTo("main")
        assertThat(compared).containsExactly("compare:octo/tools:main...fix/retry", "compare:octo/tools:fix/retry...main").inOrder()
    }

    @Test
    fun a_ref_is_not_compared_with_itself() = test {
        val viewModel = CompareViewModel(tools, "main", "main", repos, pulls)
        advanceUntilIdle()

        assertThat(viewModel.state.value.isSameRef).isTrue()
        assertThat(compared).isEmpty()
    }

    @Test
    fun a_comparison_that_failed_can_be_asked_again() = test {
        api.failure = ForgeError.Network
        val viewModel = CompareViewModel(tools, "main", "fix/retry", repos, pulls)
        advanceUntilIdle()
        assertThat(viewModel.state.value.comparison).isEqualTo(Loadable.Failed(ForgeError.Network))

        api.failure = null
        api.comparisons["main" to "fix/retry"] = ahead
        viewModel.compare()
        advanceUntilIdle()

        assertThat(viewModel.state.value.comparison).isEqualTo(Loadable.Loaded(ahead))
    }

    @Test
    fun the_refs_are_asked_for_once_when_a_picker_opens() = test {
        val viewModel = CompareViewModel(tools, null, null, repos, pulls)
        advanceUntilIdle()

        viewModel.loadRefs()
        advanceUntilIdle()
        viewModel.loadRefs()
        advanceUntilIdle()

        assertThat(viewModel.state.value.refs).isEqualTo(Loadable.Loaded(GitRefs(listOf("main", "fix/retry"), listOf("v1.0"))))
        assertThat(repos.calls.filter { it.startsWith("refs:") }).hasSize(1)
    }

    @Test
    fun refs_are_compared_where_the_forge_s_api_can() {
        assertThat(ForgeType.entries.filter { it.comparesRefs }).containsExactly(ForgeType.GITHUB, ForgeType.GITLAB, ForgeType.FORGEJO, ForgeType.GITEA)
    }
}
