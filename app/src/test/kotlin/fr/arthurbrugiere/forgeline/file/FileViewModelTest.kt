package fr.arthurbrugiere.forgeline.file

import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.core.data.issue.DefaultIssueRepository
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.FileEdit
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.ForgeUser
import fr.arthurbrugiere.forgeline.core.model.GitRefs
import fr.arthurbrugiere.forgeline.core.model.RepoAccess
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.testing.FakeAccountRepository
import fr.arthurbrugiere.forgeline.core.testing.FakeForgeClients
import fr.arthurbrugiere.forgeline.core.testing.FakeIssueApi
import fr.arthurbrugiere.forgeline.core.testing.FakeRepoRepository
import fr.arthurbrugiere.forgeline.core.testing.InMemoryConversationDao
import fr.arthurbrugiere.forgeline.core.testing.MainDispatcherRule
import fr.arthurbrugiere.forgeline.repo.Loadable
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import java.time.Clock

@OptIn(ExperimentalCoroutinesApi::class)
class FileViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(StandardTestDispatcher())

    private val id = RepoId("octo", "repo")
    private val repos = FakeRepoRepository()
    private val pulls = fr.arthurbrugiere.forgeline.core.data.pull.DefaultPullRequestRepository(
        fr.arthurbrugiere.forgeline.core.testing.FakeForgeClients().apply {
            put(fr.arthurbrugiere.forgeline.core.model.ForgeInstance.Codeberg, fr.arthurbrugiere.forgeline.core.testing.FakeForgeClients(pulls = fr.arthurbrugiere.forgeline.core.testing.FakePullRequestApi(supportsBlame = false)))
        },
        fr.arthurbrugiere.forgeline.core.testing.FakeAccountRepository(),
    )

    private val accounts = FakeAccountRepository()
    private val issueApi = FakeIssueApi()
    private val conversations = DefaultIssueRepository(FakeForgeClients(issues = issueApi), accounts, InMemoryConversationDao(), Clock.systemUTC())

    private fun test(block: suspend TestScope.() -> Unit) = runTest(mainDispatcherRule.testDispatcher) { block() }

    private fun viewModel(path: String) = FileViewModel(FileTarget(id, path, "main"), repos, pulls, conversations)

    @Test
    fun loads_text_files() = test {
        repos.files["src/Main.kt"] = ForgeResult.Success("fun main() {}\n")

        val viewModel = viewModel("src/Main.kt")
        advanceUntilIdle()

        assertThat(viewModel.state.value.content).isEqualTo(Loadable.Loaded(FileContent.Text("fun main() {}\n")))
        assertThat(repos.calls).containsExactly("file:octo/repo:src/Main.kt@main")
    }

    private val notebook = """{"cells":[{"cell_type":"markdown","source":"# Iris"},{"cell_type":"code","execution_count":1,"source":"print(1)","outputs":[{"output_type":"stream","name":"stdout","text":"1"}]}],"metadata":{"language_info":{"name":"python"}}}"""

    @Test
    fun a_notebook_is_read_as_cells_and_its_json_is_a_tap_away() = test {
        repos.files["analysis/iris.ipynb"] = ForgeResult.Success(notebook)

        val viewModel = viewModel("analysis/iris.ipynb")
        advanceUntilIdle()

        val read = viewModel.state.value.notebook!!
        assertThat(read.language).isEqualTo("python")
        assertThat(read.cells.first()).isEqualTo(NotebookCell.Markdown("# Iris"))
        assertThat(viewModel.state.value.content).isEqualTo(Loadable.Loaded(FileContent.Text(notebook)))
        assertThat(viewModel.state.value.showSource).isFalse()

        viewModel.toggleSource()
        assertThat(viewModel.state.value.showSource).isTrue()
        viewModel.toggleSource()
        assertThat(viewModel.state.value.showSource).isFalse()
    }

    @Test
    fun a_notebook_that_does_not_parse_or_json_elsewhere_stays_text() = test {
        repos.files["broken.ipynb"] = ForgeResult.Success("{ not json")
        repos.files["data.json"] = ForgeResult.Success(notebook)

        val broken = viewModel("broken.ipynb")
        val json = viewModel("data.json")
        advanceUntilIdle()

        assertThat(broken.state.value.notebook).isNull()
        assertThat(broken.state.value.content).isEqualTo(Loadable.Loaded(FileContent.Text("{ not json")))
        assertThat(json.state.value.notebook).isNull()
    }

    @Test
    fun binary_files_are_not_shown_as_text() = test {
        repos.files["font.woff2"] = ForgeResult.Success("wOF2\u0000\u0001garbage")

        val viewModel = viewModel("font.woff2")
        advanceUntilIdle()

        assertThat(viewModel.state.value.content).isEqualTo(Loadable.Loaded(FileContent.Binary))
    }

    @Test
    fun failures_are_reported_and_can_be_retried() = test {
        repos.files["big.json"] = ForgeResult.Failure(ForgeError.Http(413, "File too large to preview"))
        val viewModel = viewModel("big.json")
        advanceUntilIdle()
        assertThat(viewModel.state.value.content).isEqualTo(Loadable.Failed(ForgeError.Http(413, "File too large to preview")))

        repos.files["big.json"] = ForgeResult.Success("{}")
        viewModel.retry()
        advanceUntilIdle()

        assertThat(viewModel.state.value.content).isEqualTo(Loadable.Loaded(FileContent.Text("{}")))
    }

    @Test
    fun exposes_where_the_file_lives_on_the_forge() = test {
        val viewModel = viewModel("docs/GUIDE.md")

        assertThat(viewModel.state.value.webUrl).isEqualTo("https://blob.example/octo/repo/main/docs/GUIDE.md")
        assertThat(viewModel.state.value.readmeContext.directory).isEqualTo("docs/")
        assertThat(viewModel.state.value.readmeContext.rawBaseUrl).isEqualTo("https://raw.example/octo/repo/main/")
    }

    @Test
    fun a_picture_is_shown_from_where_its_bytes_are_served_without_being_read_as_text() = test {
        val viewModel = viewModel("docs/logo.PNG")
        advanceUntilIdle()

        assertThat(viewModel.state.value.content).isEqualTo(Loadable.Loaded(FileContent.Picture("https://raw.example/octo/repo/main/docs/logo.PNG")))
        assertThat(repos.calls).isEmpty()
    }

    @Test
    fun a_picture_s_address_takes_the_spaces_and_signs_of_its_path() = test {
        val viewModel = viewModel("screen shots/vue d'ensemble #1.jpg")
        advanceUntilIdle()

        assertThat(viewModel.state.value.content)
            .isEqualTo(Loadable.Loaded(FileContent.Picture("https://raw.example/octo/repo/main/screen%20shots/vue%20d%27ensemble%20%231.jpg")))
    }

    @Test
    fun pictures_are_told_by_their_name() {
        assertThat(listOf("a.png", "b.JPG", "c.jpeg", "d.gif", "e.webp", "f.svg", "g.ico", "h.avif", "i.bmp").all(::isPicture)).isTrue()
        assertThat(listOf("png", "a.png.txt", "README.md", "Makefile", "x.pdf").none(::isPicture)).isTrue()
    }

    @Test
    fun blame_is_offered_where_the_forge_can_tell_it() {
        val onCodeberg = FileViewModel(FileTarget(RepoId("forgejo", "forgejo", fr.arthurbrugiere.forgeline.core.model.ForgeInstance.Codeberg), "go.mod", "forgejo"), repos, pulls, conversations)

        assertThat(viewModel("src/Main.kt").state.value.canBlame).isTrue()
        assertThat(onCodeberg.state.value.canBlame).isFalse()
    }

    private suspend fun canWrite() {
        accounts.signIn(ForgeInstance.GitHub, ForgeUser("me", null, null), "tok")
        issueApi.access[id] = RepoAccess.WRITE
    }

    @Test
    fun a_text_file_on_a_branch_can_be_edited_by_someone_who_may_push() = test {
        canWrite()
        repos.files["README.md"] = ForgeResult.Success("hello")

        val viewModel = viewModel("README.md")
        advanceUntilIdle()

        assertThat(viewModel.state.value.canEdit).isTrue()
    }

    @Test
    fun a_file_seen_at_a_tag_or_commit_is_not_edited() = test {
        canWrite()
        repos.refs = ForgeResult.Success(GitRefs(listOf("main"), listOf("v1")))

        val viewModel = FileViewModel(FileTarget(id, "README.md", "v1"), repos, pulls, conversations)
        advanceUntilIdle()

        assertThat(viewModel.state.value.canEdit).isFalse()
    }

    @Test
    fun a_file_is_not_edited_without_push_rights() = test {
        accounts.signIn(ForgeInstance.GitHub, ForgeUser("me", null, null), "tok")
        issueApi.access[id] = RepoAccess.TRIAGE

        val viewModel = viewModel("README.md")
        advanceUntilIdle()

        assertThat(viewModel.state.value.canEdit).isFalse()
        assertThat(repos.calls.none { it.startsWith("refs:") }).isTrue()
    }

    @Test
    fun a_file_is_not_edited_on_a_forge_that_cannot_commit_from_the_app() = test {
        val sourcehut = RepoId("~sircmpwn", "hare", ForgeInstance.SourceHut)

        val viewModel = FileViewModel(FileTarget(sourcehut, "README", "master"), repos, pulls, conversations)
        advanceUntilIdle()

        assertThat(viewModel.state.value.canEdit).isFalse()
        assertThat(issueApi.calls).isEmpty()
    }

    @Test
    fun a_commit_to_the_shown_branch_shows_the_new_text() = test {
        canWrite()
        repos.files["README.md"] = ForgeResult.Success("hello")
        val viewModel = viewModel("README.md")
        advanceUntilIdle()

        repos.commitFile(id, FileEdit("README.md", "main", "hello, world", "Fix"))
        advanceUntilIdle()

        assertThat(viewModel.state.value.content).isEqualTo(Loadable.Loaded(FileContent.Text("hello, world")))
    }

    @Test
    fun a_commit_to_another_branch_leaves_the_file_as_it_is() = test {
        canWrite()
        repos.files["README.md"] = ForgeResult.Success("hello")
        val viewModel = viewModel("README.md")
        advanceUntilIdle()

        repos.commitFile(id, FileEdit("README.md", "edit-readme", "hello, world", "Fix", fromBranch = "main"))
        advanceUntilIdle()

        assertThat(viewModel.state.value.content).isEqualTo(Loadable.Loaded(FileContent.Text("hello")))
    }
}
