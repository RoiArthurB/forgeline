package fr.arthurbrugiere.forgeline.you

import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.NewRepo
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.RepoLicense
import fr.arthurbrugiere.forgeline.core.testing.FakeStarRepository
import fr.arthurbrugiere.forgeline.core.testing.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NewRepoViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(StandardTestDispatcher())

    private val stars = FakeStarRepository()

    private fun viewModel(vararg forges: ForgeInstance) = NewRepoViewModel(stars).also { it.offer(forges.toList()) }

    @Test
    fun only_names_a_forge_accepts_can_be_sent() {
        assertThat(isValidRepoName("field-notes_2.0")).isTrue()
        listOf("", ".", "..", "two words", "café", "a/b", "x".repeat(101)).forEach { assertThat(isValidRepoName(it)).isFalse() }

        val viewModel = viewModel(ForgeInstance.GitHub)
        assertThat(viewModel.state.value.canSend).isFalse()
        viewModel.nameChanged("two words")
        assertThat(viewModel.state.value.nameIsWrong).isTrue()
        assertThat(viewModel.state.value.canSend).isFalse()
        viewModel.nameChanged(" notes ")
        assertThat(viewModel.state.value.canSend).isTrue()
    }

    @Test
    fun nothing_can_be_sent_without_a_forge_to_create_on() {
        val viewModel = viewModel()
        viewModel.nameChanged("notes")

        assertThat(viewModel.state.value.forge).isNull()
        assertThat(viewModel.state.value.canSend).isFalse()
    }

    @Test
    fun the_repository_is_created_as_written_and_says_where_it_is() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = viewModel(ForgeInstance.GitHub, ForgeInstance.Codeberg)
        viewModel.forgeChanged(ForgeInstance.Codeberg)
        viewModel.nameChanged(" notes ")
        viewModel.descriptionChanged(" Field notes ")
        viewModel.privateChanged(true)
        viewModel.readmeChanged(false)
        viewModel.licenseChanged(RepoLicense.MIT)

        viewModel.send()
        assertThat(viewModel.state.value.isSending).isTrue()
        advanceUntilIdle()

        assertThat(stars.created).containsExactly(ForgeInstance.Codeberg to NewRepo("notes", "Field notes", isPrivate = true, withReadme = false, license = RepoLicense.MIT))
        assertThat(viewModel.state.value.created).isEqualTo(RepoId("me", "notes", ForgeInstance.Codeberg))
        assertThat(viewModel.state.value.canSend).isFalse()
    }

    @Test
    fun gitlab_takes_no_license_so_none_is_kept_when_switching_to_it() = runTest(mainDispatcherRule.testDispatcher) {
        val viewModel = viewModel(ForgeInstance.GitHub, ForgeInstance.GitLab)
        viewModel.licenseChanged(RepoLicense.GPL_3)
        assertThat(viewModel.state.value.license).isEqualTo(RepoLicense.GPL_3)

        viewModel.forgeChanged(ForgeInstance.GitLab)
        viewModel.licenseChanged(RepoLicense.MIT)
        assertThat(viewModel.state.value.offersLicenses).isFalse()
        viewModel.nameChanged("notes")
        viewModel.send()
        advanceUntilIdle()

        assertThat(stars.created.single().second.license).isNull()
    }

    @Test
    fun a_refusal_is_shown_and_cleared_by_the_next_edit() = runTest(mainDispatcherRule.testDispatcher) {
        stars.createFailure = ForgeError.Http(422, "name already exists")
        val viewModel = viewModel(ForgeInstance.GitHub)
        viewModel.nameChanged("notes")

        viewModel.send()
        advanceUntilIdle()

        assertThat(viewModel.state.value.error).isEqualTo(ForgeError.Http(422, "name already exists"))
        assertThat(viewModel.state.value.isSending).isFalse()
        assertThat(viewModel.state.value.created).isNull()
        viewModel.nameChanged("notes-2")
        assertThat(viewModel.state.value.error).isNull()
    }

    @Test
    fun a_forge_that_is_no_longer_signed_in_is_replaced() {
        val viewModel = viewModel(ForgeInstance.GitHub, ForgeInstance.GitLab)
        viewModel.forgeChanged(ForgeInstance.GitLab)

        viewModel.offer(listOf(ForgeInstance.GitHub))

        assertThat(viewModel.state.value.forge).isEqualTo(ForgeInstance.GitHub)
    }
}
