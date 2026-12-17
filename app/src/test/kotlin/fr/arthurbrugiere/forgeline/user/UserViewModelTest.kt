package fr.arthurbrugiere.forgeline.user

import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.core.data.user.DefaultUserRepository
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.ForgeUser
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.RepoSummary
import fr.arthurbrugiere.forgeline.core.testing.FakeAccountRepository
import fr.arthurbrugiere.forgeline.core.testing.FakeForgeClients
import fr.arthurbrugiere.forgeline.core.testing.FakeUserApi
import fr.arthurbrugiere.forgeline.core.testing.MainDispatcherRule
import fr.arthurbrugiere.forgeline.core.testing.gistSummary
import fr.arthurbrugiere.forgeline.core.testing.userProfile
import fr.arthurbrugiere.forgeline.repo.Loadable
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class UserViewModelTest {
    private val ownerSettings = fr.arthurbrugiere.forgeline.core.testing.FakeOwnerSettingsRepository()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(StandardTestDispatcher())

    private val api = FakeUserApi()
    private val accounts = FakeAccountRepository()
    private val repository = DefaultUserRepository(FakeForgeClients(users = api), accounts)
    private val repo = RepoSummary(RepoId("octocat", "Hello-World"), "Hi", "Kotlin", 10, 2, false, null)

    private fun test(block: suspend TestScope.() -> Unit) = runTest(mainDispatcherRule.testDispatcher) { block() }

    private suspend fun signIn() = accounts.signIn(ForgeInstance.GitHub, ForgeUser("me", null, null), "t")

    @Test
    fun an_organisation_s_repositories_are_asked_once_it_is_known_to_be_one() = test {
        api.users["ACROSS-Lab"] = userProfile("ACROSS-Lab").copy(isOrganization = true)

        UserViewModel(ForgeInstance.GitHub, "ACROSS-Lab", repository, ownerSettings)
        advanceUntilIdle()

        assertThat(api.reposAsked).containsExactly("ACROSS-Lab organization")
    }

    @Test
    fun settings_are_offered_where_their_repository_says_so_once_the_profile_is_known() = test {
        api.users["ACROSS-Lab"] = userProfile("ACROSS-Lab").copy(isOrganization = true)
        api.users["octocat"] = userProfile("octocat")
        ownerSettings.offered = setOf("ACROSS-Lab")

        val owned = UserViewModel(ForgeInstance.GitHub, "ACROSS-Lab", repository, ownerSettings)
        val other = UserViewModel(ForgeInstance.GitHub, "octocat", repository, ownerSettings)
        advanceUntilIdle()

        assertThat(owned.state.value.offersSettings).isTrue()
        assertThat(other.state.value.offersSettings).isFalse()
    }

    @Test
    fun a_profile_with_a_readme_opens_on_it() = test {
        val reposApi = fr.arthurbrugiere.forgeline.core.testing.FakeRepoApi()
        reposApi.readmes[RepoId("octocat", "octocat")] = fr.arthurbrugiere.forgeline.core.model.Readme("README.md", "# Hi")
        api.users["octocat"] = userProfile("octocat")

        val viewModel = UserViewModel(ForgeInstance.GitHub, "octocat", DefaultUserRepository(FakeForgeClients(users = api, repos = reposApi), accounts), ownerSettings)
        advanceUntilIdle()

        assertThat(viewModel.state.value.tab).isEqualTo(UserTab.README)
        assertThat(viewModel.state.value.readme?.readme?.markdown).isEqualTo("# Hi")
    }

    @Test
    fun a_readme_found_after_a_tab_was_picked_leaves_that_tab() = test {
        val reposApi = fr.arthurbrugiere.forgeline.core.testing.FakeRepoApi()
        reposApi.readmes[RepoId("octocat", "octocat")] = fr.arthurbrugiere.forgeline.core.model.Readme("README.md", "# Hi")
        api.users["octocat"] = userProfile("octocat")

        val viewModel = UserViewModel(ForgeInstance.GitHub, "octocat", DefaultUserRepository(FakeForgeClients(users = api, repos = reposApi), accounts), ownerSettings)
        viewModel.selectTab(UserTab.STARRED)
        advanceUntilIdle()

        assertThat(viewModel.state.value.tab).isEqualTo(UserTab.STARRED)
        assertThat(viewModel.state.value.readme).isNotNull()
    }

    @Test
    fun loads_the_profile_and_repositories() = test {
        api.users["octocat"] = userProfile("octocat")
        api.repos["octocat"] = listOf(repo)

        val viewModel = UserViewModel(ForgeInstance.GitHub, "octocat", repository, ownerSettings)
        advanceUntilIdle()

        assertThat(viewModel.state.value.profile).isEqualTo(userProfile("octocat"))
        assertThat(viewModel.state.value.repos).isEqualTo(Loadable.Loaded(listOf(repo)))
        assertThat(viewModel.state.value.starred).isEqualTo(Loadable.Idle)
    }

    @Test
    fun the_starred_tab_loads_when_opened() = test {
        api.users["octocat"] = userProfile("octocat")
        api.starred["octocat"] = listOf(repo)
        val viewModel = UserViewModel(ForgeInstance.GitHub, "octocat", repository, ownerSettings)
        advanceUntilIdle()

        viewModel.selectTab(UserTab.STARRED)
        advanceUntilIdle()

        assertThat(viewModel.state.value.starred).isEqualTo(Loadable.Loaded(listOf(repo)))
    }

    @Test
    fun the_gists_tab_loads_a_page_at_a_time_once_opened() = test {
        api.users["octocat"] = userProfile("octocat")
        api.gistPages["octocat"] = listOf(listOf(gistSummary("a1")), listOf(gistSummary("b2"), gistSummary("a1")))
        val viewModel = UserViewModel(ForgeInstance.GitHub, "octocat", repository, ownerSettings)
        advanceUntilIdle()
        assertThat(api.gistsAsked).isEmpty()

        viewModel.selectTab(UserTab.GISTS)
        advanceUntilIdle()
        assertThat(viewModel.state.value.gists).isEqualTo(Loadable.Loaded(listOf(gistSummary("a1"))))
        assertThat(viewModel.state.value.hasMoreGists).isTrue()

        viewModel.loadMoreGists()
        advanceUntilIdle()
        assertThat(viewModel.state.value.gists).isEqualTo(Loadable.Loaded(listOf(gistSummary("a1"), gistSummary("b2"))))
        assertThat(viewModel.state.value.hasMoreGists).isFalse()

        viewModel.loadMoreGists()
        advanceUntilIdle()
        assertThat(api.gistsAsked).containsExactly("octocat 1", "octocat 2").inOrder()
    }

    @Test
    fun a_profile_s_repositories_load_a_page_at_a_time_as_the_list_ends() = test {
        api.users["octocat"] = userProfile("octocat")
        val second = repo.copy(id = RepoId("octocat", "Spoon-Knife"))
        api.repoPages["octocat RECENT" to 1] = fr.arthurbrugiere.forgeline.core.forge.ForgeResult.Success(fr.arthurbrugiere.forgeline.core.model.RepoPage(listOf(repo), nextPage = 2))
        api.repoPages["octocat RECENT" to 2] = fr.arthurbrugiere.forgeline.core.forge.ForgeResult.Success(fr.arthurbrugiere.forgeline.core.model.RepoPage(listOf(second, repo), nextPage = null))
        val viewModel = UserViewModel(ForgeInstance.GitHub, "octocat", repository, ownerSettings)
        advanceUntilIdle()
        assertThat(viewModel.state.value.reposPaging).isEqualTo(fr.arthurbrugiere.forgeline.repo.ListPaging(next = 2))

        viewModel.loadMore()
        viewModel.loadMore()
        advanceUntilIdle()

        assertThat(viewModel.state.value.repos).isEqualTo(Loadable.Loaded(listOf(repo, second)))
        assertThat(viewModel.state.value.reposPaging.next).isNull()
        assertThat(api.repoPagesAsked).containsExactly("octocat RECENT 1", "octocat RECENT 2").inOrder()
    }

    @Test
    fun another_order_reloads_the_repositories_from_their_first_page() = test {
        api.users["octocat"] = userProfile("octocat")
        api.orders = fr.arthurbrugiere.forgeline.core.model.RepoOrder.entries
        val starred = repo.copy(id = RepoId("octocat", "linguist"), stars = 900)
        api.repoPages["octocat MOST_STARS" to 1] = fr.arthurbrugiere.forgeline.core.forge.ForgeResult.Success(fr.arthurbrugiere.forgeline.core.model.RepoPage(listOf(starred), nextPage = null))
        val viewModel = UserViewModel(ForgeInstance.GitHub, "octocat", repository, ownerSettings)
        advanceUntilIdle()
        assertThat(viewModel.state.value.repoOrders).containsExactlyElementsIn(fr.arthurbrugiere.forgeline.core.model.RepoOrder.entries)

        viewModel.selectOrder(fr.arthurbrugiere.forgeline.core.model.RepoOrder.MOST_STARS)
        advanceUntilIdle()

        assertThat(viewModel.state.value.repoOrder).isEqualTo(fr.arthurbrugiere.forgeline.core.model.RepoOrder.MOST_STARS)
        assertThat(viewModel.state.value.repos).isEqualTo(Loadable.Loaded(listOf(starred)))
        assertThat(api.repoPagesAsked.last()).isEqualTo("octocat MOST_STARS 1")
    }

    @Test
    fun pinned_repositories_are_read_with_the_profile() = test {
        api.users["octocat"] = userProfile("octocat")
        val pinned = repo.copy(id = RepoId("octocat", "linguist"))
        api.pinned["octocat"] = listOf(pinned)

        val viewModel = UserViewModel(ForgeInstance.GitHub, "octocat", repository, ownerSettings)
        advanceUntilIdle()

        assertThat(viewModel.state.value.pinned).containsExactly(pinned)
    }

    @Test
    fun pinned_repositories_that_fail_to_read_leave_the_profile_as_it_was() = test {
        api.failure = fr.arthurbrugiere.forgeline.core.forge.ForgeError.Network

        val viewModel = UserViewModel(ForgeInstance.GitHub, "octocat", repository, ownerSettings)
        advanceUntilIdle()

        assertThat(viewModel.state.value.pinned).isEmpty()
    }

    @Test
    fun an_order_the_forge_can_t_give_is_not_asked_for() = test {
        api.users["octocat"] = userProfile("octocat")
        val viewModel = UserViewModel(ForgeInstance.GitHub, "octocat", repository, ownerSettings)
        advanceUntilIdle()

        viewModel.selectOrder(fr.arthurbrugiere.forgeline.core.model.RepoOrder.MOST_STARS)
        advanceUntilIdle()

        assertThat(viewModel.state.value.repoOrder).isEqualTo(fr.arthurbrugiere.forgeline.core.model.RepoOrder.RECENT)
        assertThat(api.repoPagesAsked.none { "MOST_STARS" in it }).isTrue()
    }

    @Test
    fun following_is_instant_and_adjusts_the_follower_count() = test {
        signIn()
        api.users["octocat"] = userProfile("octocat")
        val viewModel = UserViewModel(ForgeInstance.GitHub, "octocat", repository, ownerSettings)
        advanceUntilIdle()
        assertThat(viewModel.state.value.following).isFalse()

        viewModel.toggleFollow()
        runCurrent()

        assertThat(viewModel.state.value.following).isTrue()
        assertThat(viewModel.state.value.profile?.followers).isEqualTo(11)
        advanceUntilIdle()
        assertThat(api.following).containsExactly("octocat")
    }

    @Test
    fun a_failed_follow_is_rolled_back() = test {
        signIn()
        api.users["octocat"] = userProfile("octocat")
        val viewModel = UserViewModel(ForgeInstance.GitHub, "octocat", repository, ownerSettings)
        advanceUntilIdle()
        api.failure = ForgeError.Network

        viewModel.toggleFollow()
        advanceUntilIdle()

        assertThat(viewModel.state.value.following).isFalse()
        assertThat(viewModel.state.value.profile?.followers).isEqualTo(10)
        assertThat(viewModel.state.value.followFailed).isTrue()
    }

    @Test
    fun an_unknown_user_is_an_error() = test {
        val viewModel = UserViewModel(ForgeInstance.GitHub, "nobody", repository, ownerSettings)
        advanceUntilIdle()

        assertThat(viewModel.state.value.error).isEqualTo(ForgeError.Http(404, "Not Found"))
    }

    @Test
    fun a_person_s_year_of_activity_comes_with_their_profile_and_an_organisation_s_never() = test {
        val year = fr.arthurbrugiere.forgeline.core.model.Contributions(mapOf(java.time.LocalDate.parse("2026-10-27") to 4))
        api.users["octocat"] = userProfile("octocat")
        api.users["ACROSS-Lab"] = userProfile("ACROSS-Lab").copy(isOrganization = true)
        api.contributions["octocat"] = year
        api.contributions["ACROSS-Lab"] = year

        val person = UserViewModel(ForgeInstance.GitHub, "octocat", repository, ownerSettings)
        val organisation = UserViewModel(ForgeInstance.GitHub, "ACROSS-Lab", repository, ownerSettings)
        advanceUntilIdle()

        assertThat(person.state.value.contributions).isEqualTo(year)
        assertThat(organisation.state.value.contributions).isNull()
    }

    @Test
    fun an_empty_year_or_a_forge_that_doesn_t_tell_shows_no_graph() = test {
        api.users["octocat"] = userProfile("octocat")
        api.contributions["octocat"] = fr.arthurbrugiere.forgeline.core.model.Contributions(emptyMap())
        api.users["hubot"] = userProfile("hubot")

        val quiet = UserViewModel(ForgeInstance.GitHub, "octocat", repository, ownerSettings)
        val unknown = UserViewModel(ForgeInstance.GitHub, "hubot", repository, ownerSettings)
        advanceUntilIdle()

        assertThat(quiet.state.value.contributions).isNull()
        assertThat(unknown.state.value.contributions).isNull()
    }
}
