package fr.arthurbrugiere.forgeline.file

import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.FileChange
import fr.arthurbrugiere.forgeline.core.model.ForgeType
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.testing.FakeRepoRepository
import fr.arthurbrugiere.forgeline.core.testing.MainDispatcherRule
import fr.arthurbrugiere.forgeline.repo.Loadable
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class EditFileViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(StandardTestDispatcher())

    private val repos = FakeRepoRepository()
    private val target = FileTarget(RepoId("octo", "repo"), "docs/Getting Started.md", "main")

    private fun test(block: suspend TestScope.() -> Unit) = runTest(mainDispatcherRule.testDispatcher) { block() }

    private suspend fun TestScope.loaded(text: String = "hello"): EditFileViewModel {
        repos.files[target.path] = ForgeResult.Success(text)
        return EditFileViewModel(target, repos).also { advanceUntilIdle() }
    }

    @Test
    fun the_file_is_loaded_into_the_editor_and_nothing_is_committed_until_it_changes() = test {
        val viewModel = loaded()

        val state = viewModel.state.value
        assertThat(state.original).isEqualTo(Loadable.Loaded("hello"))
        assertThat(state.text).isEqualTo("hello")
        assertThat(state.isChanged).isFalse()
        assertThat(state.canSend).isFalse()

        viewModel.textChanged("hello, world")
        assertThat(viewModel.state.value.canSend).isTrue()
        viewModel.textChanged("hello")
        assertThat(viewModel.state.value.canSend).isFalse()
    }

    @Test
    fun a_file_that_cannot_be_loaded_can_be_asked_again() = test {
        repos.files[target.path] = ForgeResult.Failure(ForgeError.Network)
        val viewModel = EditFileViewModel(target, repos)
        advanceUntilIdle()
        assertThat(viewModel.state.value.original).isEqualTo(Loadable.Failed(ForgeError.Network))

        repos.files[target.path] = ForgeResult.Success("hello")
        viewModel.load()
        advanceUntilIdle()

        assertThat(viewModel.state.value.original).isEqualTo(Loadable.Loaded("hello"))
    }

    @Test
    fun a_commit_to_the_branch_uses_the_default_message_when_none_is_written() = test {
        val viewModel = loaded()
        viewModel.textChanged("hello, world")

        viewModel.send()
        advanceUntilIdle()

        val change = FileChange("docs/Getting Started.md", "main", "hello, world", "Update Getting Started.md")
        assertThat(repos.committed).containsExactly(change)
        assertThat(viewModel.state.value.committed).isEqualTo(change)
    }

    @Test
    fun a_commit_on_a_new_branch_starts_from_the_shown_one() = test {
        val viewModel = loaded()
        viewModel.textChanged("hello, world")
        viewModel.messageChanged("  Fix the intro  ")
        viewModel.newBranchChosen(true)
        assertThat(viewModel.state.value.newBranch).isEqualTo("edit-getting-started")
        viewModel.newBranchChanged("docs/fix intro")

        viewModel.send()
        advanceUntilIdle()

        assertThat(repos.committed).containsExactly(FileChange("docs/Getting Started.md", "docs/fix-intro", "hello, world", "Fix the intro", fromBranch = "main"))
    }

    @Test
    fun a_new_branch_needs_a_name_git_accepts_and_not_the_shown_branch() = test {
        val viewModel = loaded()
        viewModel.textChanged("hello, world")
        viewModel.newBranchChosen(true)

        for (name in listOf("", "main", "a..b", "ends.lock", "-dash", "x:y", "trailing/")) {
            viewModel.newBranchChanged(name)
            assertThat(viewModel.state.value.canSend).isFalse()
        }
        viewModel.newBranchChanged("fix/intro-2")
        assertThat(viewModel.state.value.canSend).isTrue()
    }

    @Test
    fun a_refused_commit_keeps_the_edit_and_says_why() = test {
        val viewModel = loaded()
        viewModel.textChanged("hello, world")
        repos.commitFailure = ForgeError.Http(409, "Conflict")
        repos.gate = CompletableDeferred()

        viewModel.send()
        runCurrent()
        assertThat(viewModel.state.value.isSending).isTrue()
        assertThat(viewModel.state.value.canSend).isFalse()
        repos.gate?.complete(Unit)
        advanceUntilIdle()

        val state = viewModel.state.value
        assertThat(state.isSending).isFalse()
        assertThat(state.error).isEqualTo(ForgeError.Http(409, "Conflict"))
        assertThat(state.text).isEqualTo("hello, world")
        assertThat(state.committed).isNull()
    }

    @Test
    fun files_are_edited_where_the_forge_takes_commits() {
        assertThat(ForgeType.entries.filter { it.editsFiles }).containsExactly(ForgeType.GITHUB, ForgeType.GITLAB, ForgeType.FORGEJO, ForgeType.GITEA)
    }
}
