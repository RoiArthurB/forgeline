package fr.arthurbrugiere.forgeline.user

import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.core.data.user.DefaultUserRepository
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.Relation
import fr.arthurbrugiere.forgeline.core.model.UserSummary
import fr.arthurbrugiere.forgeline.core.testing.FakeAccountRepository
import fr.arthurbrugiere.forgeline.core.testing.FakeForgeClients
import fr.arthurbrugiere.forgeline.core.testing.FakeUserApi
import fr.arthurbrugiere.forgeline.core.testing.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PeopleViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(StandardTestDispatcher())

    private val api = FakeUserApi()
    private val repository = DefaultUserRepository(FakeForgeClients(users = api), FakeAccountRepository())

    private fun person(login: String) = UserSummary(login, null, isOrganization = false)

    private fun test(block: suspend TestScope.() -> Unit) = runTest(mainDispatcherRule.testDispatcher) { block() }

    @Test
    fun the_first_page_loads_at_once_and_the_next_when_asked() = test {
        api.people["octocat" to Relation.FOLLOWERS] = listOf(listOf(person("ada"), person("bob")), listOf(person("cy")))

        val viewModel = PeopleViewModel(ForgeInstance.GitHub, "octocat", Relation.FOLLOWERS, repository)
        advanceUntilIdle()

        assertThat(viewModel.state.value.people.map { it.login }).containsExactly("ada", "bob").inOrder()
        assertThat(viewModel.state.value.hasMore).isTrue()

        viewModel.loadMore()
        advanceUntilIdle()

        assertThat(viewModel.state.value.people.map { it.login }).containsExactly("ada", "bob", "cy").inOrder()
        assertThat(viewModel.state.value.hasMore).isFalse()
        assertThat(viewModel.state.value.isLoading).isFalse()

        viewModel.loadMore()
        advanceUntilIdle()

        assertThat(api.peopleAsked).containsExactly("octocat FOLLOWERS 1", "octocat FOLLOWERS 2").inOrder()
    }

    @Test
    fun someone_listed_on_two_pages_shows_once() = test {
        api.people["octocat" to Relation.FOLLOWING] = listOf(listOf(person("ada")), listOf(person("Ada"), person("bob")))

        val viewModel = PeopleViewModel(ForgeInstance.GitHub, "octocat", Relation.FOLLOWING, repository)
        advanceUntilIdle()
        viewModel.loadMore()
        advanceUntilIdle()

        assertThat(viewModel.state.value.people.map { it.login }).containsExactly("ada", "bob").inOrder()
    }

    @Test
    fun a_failure_is_shown_and_retrying_asks_the_same_page_again() = test {
        api.people["octocat" to Relation.FOLLOWERS] = listOf(listOf(person("ada")))
        api.failure = ForgeError.Network

        val viewModel = PeopleViewModel(ForgeInstance.GitHub, "octocat", Relation.FOLLOWERS, repository)
        advanceUntilIdle()

        assertThat(viewModel.state.value.error).isEqualTo(ForgeError.Network)
        assertThat(viewModel.state.value.people).isEmpty()

        api.failure = null
        viewModel.retry()
        advanceUntilIdle()

        assertThat(viewModel.state.value.error).isNull()
        assertThat(viewModel.state.value.people.map { it.login }).containsExactly("ada")
        assertThat(api.peopleAsked).containsExactly("octocat FOLLOWERS 1", "octocat FOLLOWERS 1")
    }

    @Test
    fun a_repository_s_stargazers_are_asked_of_the_repository() = test {
        val repo = fr.arthurbrugiere.forgeline.core.model.RepoId("octo", "rocket")
        api.repoPeople[repo to Relation.STARGAZERS] = listOf(listOf(person("ada")))

        val viewModel = PeopleViewModel(ForgeInstance.GitHub, "octo", Relation.STARGAZERS, repository, repo)
        advanceUntilIdle()

        assertThat(viewModel.state.value.people.map { it.login }).containsExactly("ada")
        assertThat(viewModel.state.value.repo).isEqualTo(repo)
        assertThat(api.peopleAsked).containsExactly("octo/rocket STARGAZERS 1")
    }
}
