package fr.arthurbrugiere.forgeline.release

import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.ForgeType
import fr.arthurbrugiere.forgeline.core.model.Release
import fr.arthurbrugiere.forgeline.core.model.RepoId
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
class NewReleaseViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(StandardTestDispatcher())

    private val repo = RepoId("octo", "repo")
    private val repos = FakeRepoRepository()

    private fun test(block: suspend TestScope.() -> Unit) = runTest(mainDispatcherRule.testDispatcher) { block() }

    @Test
    fun it_starts_from_the_default_branch_and_needs_a_tag_without_spaces() = test {
        val viewModel = NewReleaseViewModel(repo, "main", null, repos)

        assertThat(viewModel.state.value.target).isEqualTo("main")
        assertThat(viewModel.state.value.canSend).isFalse()
        viewModel.tagChanged("v 1")
        assertThat(viewModel.state.value.canSend).isFalse()
        viewModel.tagChanged("  v1.0.0 ")
        assertThat(viewModel.state.value.tag).isEqualTo("v1.0.0")
        assertThat(viewModel.state.value.canSend).isTrue()
        viewModel.targetChanged(" ")
        assertThat(viewModel.state.value.canSend).isFalse()
    }

    @Test
    fun a_release_is_published_with_what_was_written_and_its_tag_kept() = test {
        val viewModel = NewReleaseViewModel(repo, "main", null, repos)

        viewModel.tagChanged("v1.0.0")
        viewModel.targetChanged("release")
        viewModel.nameChanged(" First ")
        viewModel.notesChanged("All new. ")
        viewModel.prereleaseChanged(true)
        viewModel.send()
        assertThat(viewModel.state.value.isSending).isTrue()
        advanceUntilIdle()

        assertThat(repos.calls.last()).isEqualTo("createRelease:octo/repo:v1.0.0:release:First:All new.:true")
        assertThat(viewModel.state.value.published).isEqualTo("v1.0.0")
        assertThat(viewModel.state.value.canSend).isFalse()
    }

    @Test
    fun one_refused_says_why_and_stays_written() = test {
        repos.releaseWriteFailure = ForgeError.Http(422, "Validation Failed")
        val viewModel = NewReleaseViewModel(repo, "main", null, repos)

        viewModel.tagChanged("v1.0.0")
        viewModel.notesChanged("Notes")
        viewModel.send()
        advanceUntilIdle()

        assertThat(viewModel.state.value.error).isEqualTo(ForgeError.Http(422, "Validation Failed"))
        assertThat(viewModel.state.value.published).isNull()
        assertThat(viewModel.state.value.notes).isEqualTo("Notes")
        assertThat(viewModel.state.value.canSend).isTrue()
        viewModel.notesChanged("Notes!")
        assertThat(viewModel.state.value.error).isNull()
    }

    @Test
    fun gitlab_has_no_pre_releases_to_mark() = test {
        val viewModel = NewReleaseViewModel(RepoId("octo", "repo", ForgeInstance.GitLab), "main", null, repos)

        viewModel.prereleaseChanged(true)

        assertThat(viewModel.state.value.isPrerelease).isFalse()
        assertThat(ForgeType.GITLAB.publishesReleases).isTrue()
        assertThat(ForgeType.GITLAB.marksPrereleases).isFalse()
        assertThat(ForgeType.entries.filter { it.publishesReleases }).containsExactly(ForgeType.GITHUB, ForgeType.FORGEJO, ForgeType.GITLAB, ForgeType.GITEA)
        assertThat(ForgeType.entries.filter { it.marksPrereleases }).containsExactly(ForgeType.GITHUB, ForgeType.FORGEJO, ForgeType.GITEA)
    }

    private val v2 = Release("v2", "Tools 2.0", "Faster.", null, true, null, isLatest = true)

    @Test
    fun a_release_being_edited_starts_from_what_it_says_and_keeps_its_tag() = test {
        repos.seenReleases["v2"] = v2
        val viewModel = NewReleaseViewModel(repo, "", "v2", repos)

        assertThat(viewModel.state.value.name).isEqualTo("Tools 2.0")
        assertThat(viewModel.state.value.notes).isEqualTo("Faster.")
        assertThat(viewModel.state.value.isPrerelease).isTrue()
        assertThat(viewModel.state.value.canSend).isTrue()
        viewModel.tagChanged("v3")
        assertThat(viewModel.state.value.tag).isEqualTo("v2")

        viewModel.prereleaseChanged(false)
        viewModel.notesChanged("Faster still.")
        viewModel.send()
        advanceUntilIdle()

        assertThat(repos.calls.last()).isEqualTo("updateRelease:octo/repo:v2:Tools 2.0:Faster still.:false")
        assertThat(viewModel.state.value.published).isEqualTo("v2")
        assertThat(repos.calls.none { it.startsWith("createRelease") }).isTrue()
    }

    @Test
    fun a_release_not_yet_read_is_asked_of_the_forge_before_it_is_edited() = test {
        val viewModel = NewReleaseViewModel(repo, "", "v2", repos)
        advanceUntilIdle()
        assertThat(viewModel.state.value.loadError).isNotNull()
        assertThat(viewModel.state.value.canSend).isFalse()

        repos.releaseAnswers["v2"] = ForgeResult.Success(v2)
        viewModel.readRelease()
        advanceUntilIdle()

        assertThat(viewModel.state.value.loadError).isNull()
        assertThat(viewModel.state.value.name).isEqualTo("Tools 2.0")
    }

    @Test
    fun a_release_being_edited_is_deleted_once() = test {
        repos.seenReleases["v2"] = v2
        val viewModel = NewReleaseViewModel(repo, "", "v2", repos)

        viewModel.delete()
        viewModel.delete()
        advanceUntilIdle()

        assertThat(repos.calls.filter { it.startsWith("deleteRelease") }).containsExactly("deleteRelease:octo/repo:v2")
        assertThat(viewModel.state.value.deleted).isTrue()
        assertThat(viewModel.state.value.canSend).isFalse()
    }

    @Test
    fun a_new_release_can_t_be_deleted() = test {
        val viewModel = NewReleaseViewModel(repo, "main", null, repos)

        viewModel.delete()
        advanceUntilIdle()

        assertThat(repos.calls.none { it.startsWith("deleteRelease") }).isTrue()
    }
}
