package fr.arthurbrugiere.forgeline.gist

import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.core.data.user.DefaultUserRepository
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.ForgeType
import fr.arthurbrugiere.forgeline.core.model.Gist
import fr.arthurbrugiere.forgeline.core.model.GistFile
import fr.arthurbrugiere.forgeline.core.testing.FakeAccountRepository
import fr.arthurbrugiere.forgeline.core.testing.FakeForgeClients
import fr.arthurbrugiere.forgeline.core.testing.FakeUserApi
import fr.arthurbrugiere.forgeline.core.testing.MainDispatcherRule
import fr.arthurbrugiere.forgeline.core.testing.gistSummary
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class GistsViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(StandardTestDispatcher())

    private val api = FakeUserApi()
    private val repository = DefaultUserRepository(FakeForgeClients(users = api), FakeAccountRepository())

    private fun test(block: suspend TestScope.() -> Unit) = runTest(mainDispatcherRule.testDispatcher) { block() }

    @Test
    fun someone_s_gists_load_a_page_at_a_time() = test {
        api.gistPages["octocat"] = listOf(listOf(gistSummary("a1"), gistSummary("b2")), listOf(gistSummary("c3"), gistSummary("a1")))

        val viewModel = GistsViewModel(ForgeInstance.GitHub, "octocat", repository)
        advanceUntilIdle()
        assertThat(viewModel.state.value.gists.map { it.id }).containsExactly("a1", "b2").inOrder()
        assertThat(viewModel.state.value.hasMore).isTrue()

        viewModel.loadMore()
        advanceUntilIdle()

        assertThat(viewModel.state.value.gists.map { it.id }).containsExactly("a1", "b2", "c3").inOrder()
        assertThat(viewModel.state.value.hasMore).isFalse()
        viewModel.loadMore()
        advanceUntilIdle()
        assertThat(api.gistsAsked).containsExactly("octocat 1", "octocat 2").inOrder()
    }

    @Test
    fun a_failure_is_said_and_tried_again() = test {
        val viewModel = GistsViewModel(ForgeInstance.GitHub, "octocat", repository)
        advanceUntilIdle()
        assertThat(viewModel.state.value.error).isEqualTo(ForgeError.Unsupported)

        api.gistPages["octocat"] = listOf(listOf(gistSummary("a1")))
        viewModel.retry()
        advanceUntilIdle()

        assertThat(viewModel.state.value.error).isNull()
        assertThat(viewModel.state.value.gists.map { it.id }).containsExactly("a1")
    }

    @Test
    fun only_github_lists_gists() {
        assertThat(ForgeType.entries.filter { it.listsGists }).containsExactly(ForgeType.GITHUB)
    }

    @Test
    fun a_gist_opens_on_its_first_file_and_switches_between_them() = test {
        api.gists["a1"] = Gist(gistSummary("a1", files = listOf("a.kt", "b.md")), listOf(GistFile("a.kt", "Kotlin", "val a = 1", false, null), GistFile("b.md", "Markdown", "# B", false, null)), "https://gist.github.com/a1")

        val viewModel = GistViewModel(ForgeInstance.GitHub, "a1", repository)
        advanceUntilIdle()
        assertThat(viewModel.state.value.gist?.files).hasSize(2)
        assertThat(viewModel.state.value.file).isEqualTo(0)

        viewModel.selectFile(1)
        assertThat(viewModel.state.value.file).isEqualTo(1)
        viewModel.selectFile(5)
        assertThat(viewModel.state.value.file).isEqualTo(1)
    }

    @Test
    fun a_gist_that_couldn_t_be_read_is_read_again() = test {
        val viewModel = GistViewModel(ForgeInstance.GitHub, "a1", repository)
        advanceUntilIdle()
        assertThat(viewModel.state.value.error).isEqualTo(ForgeError.Http(404, "Not Found"))
        assertThat(viewModel.state.value.webUrl).isEqualTo("https://gist.github.com/a1")

        api.gists["a1"] = Gist(gistSummary("a1"), listOf(GistFile("hello.kt", "Kotlin", "x", false, null)), "https://gist.github.com/octocat/a1")
        viewModel.load()
        advanceUntilIdle()

        assertThat(viewModel.state.value.error).isNull()
        assertThat(viewModel.state.value.webUrl).isEqualTo("https://gist.github.com/octocat/a1")
    }
}
