package fr.arthurbrugiere.forgeline.search

import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.core.data.search.InMemoryRecentSearches
import fr.arthurbrugiere.forgeline.core.data.search.SearchRepository
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.ForgeUser
import fr.arthurbrugiere.forgeline.core.model.SearchScope
import fr.arthurbrugiere.forgeline.core.model.SearchSort
import fr.arthurbrugiere.forgeline.core.model.UserSummary
import fr.arthurbrugiere.forgeline.core.model.YourRepos
import fr.arthurbrugiere.forgeline.core.testing.FakeAccountRepository
import fr.arthurbrugiere.forgeline.core.testing.FakeForgeClients
import fr.arthurbrugiere.forgeline.core.testing.FakeSearchApi
import fr.arthurbrugiere.forgeline.core.testing.FakeYourReposRepository
import fr.arthurbrugiere.forgeline.core.testing.MainDispatcherRule
import fr.arthurbrugiere.forgeline.core.testing.repoSummary
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(StandardTestDispatcher())

    private val api = FakeSearchApi(pageSize = 2).apply {
        repositories = listOf(repoSummary("acme/rocket"), repoSummary("acme/fuel"), repoSummary("acme/pad"))
        users = listOf(UserSummary("octocat", null, isOrganization = false))
    }

    private val yours = FakeYourReposRepository()

    private fun TestScope.signedInWith(vararg repos: String) {
        yours.stored.value = YourRepos.of(
            listOf(ForgeUser("me", null, null) to ForgeInstance.GitHub),
            repos.map { it.split('@').let { parts -> repoSummary(parts[0], forge = if (parts.size > 1) ForgeInstance.Codeberg else ForgeInstance.GitHub) } },
            emptyList(),
            1L,
        )
    }

    private fun test(block: suspend TestScope.() -> Unit) = runTest(mainDispatcherRule.testDispatcher) { block() }

    private val accountsOfDefault = FakeAccountRepository()

    private val recent = InMemoryRecentSearches()

    private fun TestScope.viewModel(saved: SavedStateHandle = SavedStateHandle()) =
        SearchViewModel(saved, SearchRepository(FakeForgeClients(search = api), accountsOfDefault), yours, recent).also { it.state.launchIn(backgroundScope) }

    @Test
    fun a_submitted_search_is_remembered_and_shown_under_an_empty_field() = test {
        val viewModel = viewModel()
        viewModel.onQueryChange(" rocket ")
        viewModel.submit()
        advanceUntilIdle()

        assertThat(viewModel.state.value.recent).containsExactly("rocket")
        assertThat(viewModel.state.value.showsRecent).isFalse()

        viewModel.onQueryChange("")
        advanceUntilIdle()
        assertThat(viewModel.state.value.showsRecent).isTrue()
    }

    @Test
    fun a_recent_search_runs_again_in_one_tap() = test {
        recent.remember("rocket")
        recent.remember("launch")
        val viewModel = viewModel()

        viewModel.searchAgain("rocket")
        advanceUntilIdle()

        assertThat(viewModel.state.value.query).isEqualTo("rocket")
        assertThat(api.calls).containsExactly("repos:rocket@1")
        assertThat(viewModel.state.value.recent).containsExactly("rocket", "launch").inOrder()
    }

    @Test
    fun recent_searches_are_removed_one_by_one_or_all_at_once() = test {
        listOf("rocket", "launch", "orbit").forEach { recent.remember(it) }
        val viewModel = viewModel()

        viewModel.forgetRecent("launch")
        advanceUntilIdle()
        assertThat(viewModel.state.value.recent).containsExactly("orbit", "rocket").inOrder()

        viewModel.clearRecent()
        advanceUntilIdle()
        assertThat(viewModel.state.value.recent).isEmpty()
        assertThat(viewModel.state.value.showsRecent).isFalse()
    }

    @Test
    fun nothing_is_searched_until_submitted() = test {
        val viewModel = viewModel()

        viewModel.onQueryChange("rocket")
        advanceUntilIdle()

        assertThat(api.calls).isEmpty()
        assertThat(viewModel.state.value.query).isEqualTo("rocket")
        assertThat(viewModel.state.value.results.submitted).isFalse()
    }

    @Test
    fun submitting_searches_the_current_scope() = test {
        val viewModel = viewModel()
        viewModel.onQueryChange("  rocket ")

        viewModel.submit()
        advanceUntilIdle()

        val results = viewModel.state.value.results
        assertThat(api.calls).containsExactly("repos:rocket@1")
        assertThat(results.items).hasSize(2)
        assertThat(results.totalCount).isEqualTo(3)
        assertThat(results.hasMore).isTrue()
    }

    @Test
    fun blank_queries_are_ignored() = test {
        val viewModel = viewModel()
        viewModel.onQueryChange("   ")

        viewModel.submit()
        advanceUntilIdle()

        assertThat(api.calls).isEmpty()
    }

    @Test
    fun switching_scope_searches_it_once_for_the_same_query() = test {
        val viewModel = viewModel()
        viewModel.onQueryChange("octo")
        viewModel.submit()
        advanceUntilIdle()

        viewModel.selectScope(SearchScope.USERS)
        advanceUntilIdle()
        assertThat(viewModel.state.value.results.items).containsExactly(SearchResult.User(UserSummary("octocat", null, false)))

        viewModel.selectScope(SearchScope.REPOSITORIES)
        viewModel.selectScope(SearchScope.USERS)
        advanceUntilIdle()
        assertThat(api.calls).containsExactly("repos:octo@1", "users:octo@1").inOrder()
    }

    @Test
    fun a_new_query_replaces_every_scope() = test {
        val viewModel = viewModel()
        viewModel.onQueryChange("octo")
        viewModel.submit()
        viewModel.selectScope(SearchScope.USERS)
        advanceUntilIdle()

        viewModel.onQueryChange("rocket")
        viewModel.submit()
        viewModel.selectScope(SearchScope.REPOSITORIES)
        advanceUntilIdle()

        assertThat(api.calls).containsExactly("repos:octo@1", "users:octo@1", "users:rocket@1", "repos:rocket@1").inOrder()
    }

    @Test
    fun more_results_are_appended_once_at_a_time() = test {
        val viewModel = viewModel()
        viewModel.onQueryChange("acme")
        viewModel.submit()
        advanceUntilIdle()

        viewModel.loadMore()
        viewModel.loadMore()
        advanceUntilIdle()

        val results = viewModel.state.value.results
        assertThat(results.items.map { (it as SearchResult.Repository).repo.id.name }).containsExactly("rocket", "fuel", "pad").inOrder()
        assertThat(results.hasMore).isFalse()
        assertThat(api.calls).containsExactly("repos:acme@1", "repos:acme@2").inOrder()
    }

    @Test
    fun failures_are_shown_and_retried() = test {
        api.failure = ForgeError.RateLimited(null)
        val viewModel = viewModel()
        viewModel.onQueryChange("acme")
        viewModel.submit()
        advanceUntilIdle()
        assertThat(viewModel.state.value.results.error).isEqualTo(ForgeError.RateLimited(null))

        api.failure = null
        viewModel.retry()
        advanceUntilIdle()
        assertThat(viewModel.state.value.results.error).isNull()
        assertThat(viewModel.state.value.results.items).hasSize(2)
    }

    @Test
    fun the_query_and_scope_survive_process_death() = test {
        val saved = SavedStateHandle()
        val first = viewModel(saved)
        first.onQueryChange("octo")
        first.submit()
        first.selectScope(SearchScope.USERS)
        advanceUntilIdle()

        val restored = viewModel(saved)
        advanceUntilIdle()

        assertThat(restored.state.value.query).isEqualTo("octo")
        assertThat(restored.state.value.scope).isEqualTo(SearchScope.USERS)
        assertThat(restored.state.value.results.items).hasSize(1)
    }

    @Test
    fun a_codeberg_account_mixes_its_results_in_and_pages_each_forge_on_its_own() = test {
        val codebergApi = FakeSearchApi(pageSize = 2).apply {
            repositories = listOf(repoSummary("ziglang/zig", forge = ForgeInstance.Codeberg))
        }
        val clients = FakeForgeClients(search = api).also { it.put(ForgeInstance.Codeberg, FakeForgeClients(search = codebergApi)) }
        val accounts = FakeAccountRepository().apply { signIn(ForgeInstance.Codeberg, ForgeUser("me", null, null), "t") }
        val viewModel = SearchViewModel(SavedStateHandle(), SearchRepository(clients, accounts), yours).also { it.state.launchIn(backgroundScope) }
        viewModel.onQueryChange("tool")

        viewModel.submit()
        advanceUntilIdle()

        val first = viewModel.state.value.results
        assertThat(first.items.map { (it as SearchResult.Repository).repo.id.key })
            .containsExactly("github.com/acme/rocket", "codeberg.org/ziglang/zig", "github.com/acme/fuel").inOrder()
        assertThat(first.totalCount).isEqualTo(4)
        assertThat(first.showForge).isTrue()

        viewModel.loadMore()
        advanceUntilIdle()

        assertThat(viewModel.state.value.results.items).hasSize(4)
        assertThat(viewModel.state.value.results.totalCount).isEqualTo(4)
        assertThat(viewModel.state.value.results.hasMore).isFalse()
        assertThat(codebergApi.calls).containsExactly("repos:tool@1")
    }

    @Test
    fun picking_a_forge_searches_it_alone_and_all_forges_again_after() = test {
        val codebergApi = FakeSearchApi(pageSize = 2).apply {
            repositories = listOf(repoSummary("ziglang/zig", forge = ForgeInstance.Codeberg))
        }
        val clients = FakeForgeClients(search = api).also { it.put(ForgeInstance.Codeberg, FakeForgeClients(search = codebergApi)) }
        val accounts = FakeAccountRepository().apply { signIn(ForgeInstance.Codeberg, ForgeUser("me", null, null), "t") }
        val saved = SavedStateHandle()
        val viewModel = SearchViewModel(saved, SearchRepository(clients, accounts), yours).also { it.state.launchIn(backgroundScope) }
        viewModel.onQueryChange("tool")
        viewModel.submit()
        advanceUntilIdle()
        assertThat(viewModel.state.value.forges).containsExactly(ForgeInstance.GitHub, ForgeInstance.Codeberg, ForgeInstance.GitLab).inOrder()

        viewModel.selectForge(ForgeInstance.Codeberg)
        advanceUntilIdle()

        assertThat(viewModel.state.value.onlyForge).isEqualTo(ForgeInstance.Codeberg)
        assertThat(viewModel.state.value.results.items.map { (it as SearchResult.Repository).repo.id.forge }.toSet())
            .containsExactly(ForgeInstance.Codeberg)
        assertThat(api.calls).containsExactly("repos:tool@1")

        viewModel.selectForge(null)
        advanceUntilIdle()
        assertThat(viewModel.state.value.results.items).hasSize(3)
        assertThat(api.calls).containsExactly("repos:tool@1", "repos:tool@1")
    }

    @Test
    fun one_s_own_repositories_match_as_it_is_typed_without_asking_the_forge() = test {
        signedInWith("me/rocket-site", "me/notes", "acme/rocket")
        val viewModel = viewModel()

        viewModel.onQueryChange("r")
        advanceUntilIdle()
        assertThat(viewModel.state.value.yours).isEmpty()

        viewModel.onQueryChange("rocket")
        advanceUntilIdle()

        assertThat(viewModel.state.value.yours.map { it.id.fullName }).containsExactly("me/rocket-site", "acme/rocket")
        assertThat(api.calls).isEmpty()
    }

    @Test
    fun the_forge_s_results_leave_out_what_was_already_shown_as_one_s_own() = test {
        signedInWith("acme/rocket")
        val viewModel = viewModel()
        viewModel.onQueryChange("rocket")

        viewModel.submit()
        advanceUntilIdle()

        val state = viewModel.state.value
        assertThat(state.results.items.map { (it as SearchResult.Repository).repo.id.fullName }).contains("acme/rocket")
        assertThat(state.forgeItems.map { (it as SearchResult.Repository).repo.id.fullName }).doesNotContain("acme/rocket")
        assertThat(state.yours.map { it.id.fullName }).containsExactly("acme/rocket")
    }

    @Test
    fun one_s_own_show_only_for_repositories_and_the_forge_picked() = test {
        signedInWith("me/rocket", "me/rocket-mirror@codeberg")
        val accounts = FakeAccountRepository().apply { signIn(ForgeInstance.Codeberg, ForgeUser("me", null, null), "t") }
        val clients = FakeForgeClients(search = api).also { it.put(ForgeInstance.Codeberg, FakeForgeClients(search = FakeSearchApi())) }
        val viewModel = SearchViewModel(SavedStateHandle(), SearchRepository(clients, accounts), yours).also { it.state.launchIn(backgroundScope) }
        viewModel.onQueryChange("rocket")
        advanceUntilIdle()
        assertThat(viewModel.state.value.yours).hasSize(2)

        viewModel.selectForge(ForgeInstance.Codeberg)
        advanceUntilIdle()
        assertThat(viewModel.state.value.yours.map { it.id.fullName }).containsExactly("me/rocket-mirror")

        viewModel.selectScope(SearchScope.USERS)
        advanceUntilIdle()
        assertThat(viewModel.state.value.yours).isEmpty()
    }

    @Test
    fun a_forge_turning_a_signed_out_search_away_is_named_and_asked_again_once_signed_in_there() = test {
        val codebergApi = FakeSearchApi(pageSize = 2).apply {
            repositories = listOf(repoSummary("ziglang/zig", forge = ForgeInstance.Codeberg))
            failure = ForgeError.Unauthorized
        }
        val clients = FakeForgeClients(search = api).also { it.put(ForgeInstance.Codeberg, FakeForgeClients(search = codebergApi)) }
        val accounts = FakeAccountRepository()
        val viewModel = SearchViewModel(SavedStateHandle(), SearchRepository(clients, accounts), yours).also { it.state.launchIn(backgroundScope) }
        viewModel.onQueryChange("zig")
        viewModel.submit()
        advanceUntilIdle()

        assertThat(viewModel.state.value.results.refused).containsExactly(ForgeInstance.Codeberg)
        assertThat(viewModel.state.value.results.error).isNull()

        codebergApi.failure = null
        accounts.signIn(ForgeInstance.Codeberg, ForgeUser("me", null, null), "t")
        advanceUntilIdle()

        val results = viewModel.state.value.results
        assertThat(results.refused).isEmpty()
        assertThat(results.items.map { (it as SearchResult.Repository).repo.id.key }).contains("codeberg.org/ziglang/zig")
        assertThat(codebergApi.tokens).containsExactly(null, "t").inOrder()
    }

    @Test
    fun signing_in_elsewhere_doesnt_search_again() = test {
        val viewModel = viewModel()
        viewModel.onQueryChange("rocket")
        viewModel.submit()
        advanceUntilIdle()

        accountsOfDefault.signIn(ForgeInstance.GitHub, ForgeUser("me", null, null), "t")
        advanceUntilIdle()

        assertThat(api.calls).containsExactly("repos:rocket@1")
    }

    @Test
    fun picking_an_order_searches_again_in_it_and_survives_process_death() = test {
        val saved = SavedStateHandle()
        val viewModel = viewModel(saved)
        viewModel.onQueryChange("rocket")
        viewModel.submit()
        advanceUntilIdle()
        assertThat(viewModel.state.value.sorts).containsExactly(SearchSort.BEST_MATCH, SearchSort.STARS, SearchSort.UPDATED).inOrder()

        viewModel.selectSort(SearchSort.STARS)
        advanceUntilIdle()

        assertThat(viewModel.state.value.sort).isEqualTo(SearchSort.STARS)
        assertThat(api.calls).containsExactly("repos:rocket@1", "repos:rocket@1~STARS").inOrder()
        assertThat(viewModel.state.value.results.items).hasSize(2)

        val restored = viewModel(saved)
        advanceUntilIdle()
        assertThat(restored.state.value.sort).isEqualTo(SearchSort.STARS)
        assertThat(api.calls.last()).isEqualTo("repos:rocket@1~STARS")
    }

    @Test
    fun each_scope_keeps_its_own_order_and_people_offer_none() = test {
        val viewModel = viewModel()
        viewModel.selectSort(SearchSort.STARS)
        viewModel.selectScope(SearchScope.ISSUES)
        advanceUntilIdle()

        assertThat(viewModel.state.value.sort).isEqualTo(SearchSort.BEST_MATCH)
        assertThat(viewModel.state.value.sorts).containsExactly(SearchSort.BEST_MATCH, SearchSort.NEWEST, SearchSort.UPDATED).inOrder()

        viewModel.selectScope(SearchScope.USERS)
        advanceUntilIdle()
        assertThat(viewModel.state.value.sorts).containsExactly(SearchSort.BEST_MATCH)

        viewModel.selectScope(SearchScope.REPOSITORIES)
        advanceUntilIdle()
        assertThat(viewModel.state.value.sort).isEqualTo(SearchSort.STARS)
    }

    @Test
    fun a_forge_picked_that_cant_sort_so_falls_back_to_best_match() = test {
        val codebergApi = FakeSearchApi(pageSize = 2).apply {
            repositories = listOf(repoSummary("ziglang/zig", forge = ForgeInstance.Codeberg))
            sorts = { setOf(SearchSort.BEST_MATCH) }
        }
        val clients = FakeForgeClients(search = api).also { it.put(ForgeInstance.Codeberg, FakeForgeClients(search = codebergApi)) }
        val viewModel = SearchViewModel(SavedStateHandle(), SearchRepository(clients, accountsOfDefault), yours).also { it.state.launchIn(backgroundScope) }
        viewModel.onQueryChange("tool")
        viewModel.selectSort(SearchSort.STARS)
        viewModel.submit()
        advanceUntilIdle()

        assertThat(viewModel.state.value.results.unsorted).containsExactly(ForgeInstance.Codeberg)
        assertThat(codebergApi.calls).isEmpty()

        viewModel.selectForge(ForgeInstance.Codeberg)
        advanceUntilIdle()

        assertThat(viewModel.state.value.sorts).containsExactly(SearchSort.BEST_MATCH)
        assertThat(viewModel.state.value.sort).isEqualTo(SearchSort.BEST_MATCH)
        assertThat(codebergApi.calls).containsExactly("repos:tool@1")
    }
}
