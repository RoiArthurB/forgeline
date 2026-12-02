package fr.arthurbrugiere.forgeline.issue

import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.core.data.issue.DefaultIssueRepository
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.ForgeUser
import fr.arthurbrugiere.forgeline.core.model.FormAnswer
import fr.arthurbrugiere.forgeline.core.model.FormField
import fr.arthurbrugiere.forgeline.core.model.IssueRef
import fr.arthurbrugiere.forgeline.core.model.IssueTemplate
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.testing.FakeAccountRepository
import fr.arthurbrugiere.forgeline.core.testing.FakeForgeClients
import fr.arthurbrugiere.forgeline.core.testing.FakeIssueApi
import fr.arthurbrugiere.forgeline.core.testing.InMemoryConversationDao
import fr.arthurbrugiere.forgeline.core.testing.MainDispatcherRule
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import java.time.Clock

@OptIn(ExperimentalCoroutinesApi::class)
class NewIssueViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(StandardTestDispatcher())

    private val api = FakeIssueApi()
    private val accounts = FakeAccountRepository()
    private val repository = DefaultIssueRepository(FakeForgeClients(issues = api), accounts, InMemoryConversationDao(), Clock.systemUTC())
    private val drafts = IssueDrafts()
    private val repo = RepoId("octo", "repo")

    private fun test(block: suspend TestScope.() -> Unit) = runTest(mainDispatcherRule.testDispatcher) {
        accounts.signIn(ForgeInstance.GitHub, ForgeUser("me", null, null), "tok")
        block()
    }

    private fun viewModel() = NewIssueViewModel(repo, repository, drafts)

    @Test
    fun an_issue_needs_a_title_but_not_a_description() = test {
        val viewModel = viewModel()
        assertThat(viewModel.state.value.canSend).isFalse()

        viewModel.bodyChanged("Steps")
        assertThat(viewModel.state.value.canSend).isFalse()
        viewModel.titleChanged("   ")
        assertThat(viewModel.state.value.canSend).isFalse()

        viewModel.titleChanged("Crash")
        viewModel.bodyChanged("")
        assertThat(viewModel.state.value.canSend).isTrue()
    }

    @Test
    fun sending_without_a_title_asks_the_forge_nothing() = test {
        val viewModel = viewModel()
        viewModel.bodyChanged("Steps")

        viewModel.send()
        advanceUntilIdle()

        assertThat(api.calls).containsExactly("templates:octo/repo", "chooser:octo/repo")
    }

    @Test
    fun sending_opens_the_issue_trimmed_and_hands_over_its_conversation() = test {
        val viewModel = viewModel()
        viewModel.titleChanged("  Crash on start ")
        viewModel.bodyChanged("Steps:\n1. Open it\n")

        viewModel.send()
        advanceUntilIdle()

        assertThat(api.opened).containsExactly("octo/repo: Crash on start / Steps:\n1. Open it")
        assertThat(viewModel.state.value.created).isEqualTo(IssueRef(repo, 100))
        assertThat(viewModel.state.value.isSending).isFalse()
        assertThat(repository.cached(IssueRef(repo, 100))?.issue?.title).isEqualTo("Crash on start")
    }

    @Test
    fun while_it_is_on_its_way_it_can_t_be_sent_twice() = test {
        api.gate = CompletableDeferred()
        val viewModel = viewModel()
        viewModel.titleChanged("Crash")

        viewModel.send()
        advanceUntilIdle()
        assertThat(viewModel.state.value.isSending).isTrue()
        assertThat(viewModel.state.value.canSend).isFalse()
        viewModel.send()
        api.gate?.complete(Unit)
        advanceUntilIdle()

        assertThat(api.opened).hasSize(1)
    }

    @Test
    fun a_failure_keeps_what_was_written_and_says_why() = test {
        api.createFailure = ForgeError.Network
        val viewModel = viewModel()
        viewModel.titleChanged("Crash")
        viewModel.bodyChanged("Steps")

        viewModel.send()
        advanceUntilIdle()

        val state = viewModel.state.value
        assertThat(state.error).isEqualTo(ForgeError.Network)
        assertThat(state.title).isEqualTo("Crash")
        assertThat(state.body).isEqualTo("Steps")
        assertThat(state.created).isNull()
        assertThat(state.canSend).isTrue()

        viewModel.bodyChanged("Steps, again")
        assertThat(viewModel.state.value.error).isNull()
    }

    @Test
    fun without_an_account_on_the_forge_nothing_is_sent() = test {
        val codeberg = RepoId("octo", "repo", ForgeInstance.Codeberg)
        val viewModel = NewIssueViewModel(codeberg, repository, drafts)
        viewModel.titleChanged("Crash")

        viewModel.send()
        advanceUntilIdle()

        assertThat(viewModel.state.value.error).isEqualTo(ForgeError.Unauthorized)
        assertThat(api.opened).isEmpty()
    }

    @Test
    fun an_issue_left_half_written_is_there_when_the_form_reopens() = test {
        viewModel().run {
            titleChanged("Crash")
            bodyChanged("Steps")
        }

        val reopened = viewModel()

        assertThat(reopened.state.value.title).isEqualTo("Crash")
        assertThat(reopened.state.value.body).isEqualTo("Steps")
        assertThat(NewIssueViewModel(RepoId("octo", "other"), repository, drafts).state.value.title).isEmpty()
    }

    @Test
    fun an_issue_that_was_opened_is_not_offered_again() = test {
        val viewModel = viewModel()
        viewModel.titleChanged("Crash")
        viewModel.send()
        advanceUntilIdle()

        assertThat(viewModel().state.value.title).isEmpty()
    }

    private val bug = IssueTemplate("bug.md", "Bug report", "Something broke", title = "Bug: ", body = "## Steps\n")
    private val listedOnly = IssueTemplate("Feature", "Feature")

    @Test
    fun a_new_issue_starts_from_a_template_the_repository_offers() = test {
        api.templates = listOf(bug)
        val viewModel = viewModel()
        advanceUntilIdle()
        assertThat(viewModel.state.value.offersTemplates).isTrue()

        viewModel.useTemplate(bug)

        assertThat(viewModel.state.value.title).isEqualTo("Bug: ")
        assertThat(viewModel.state.value.body).isEqualTo("## Steps\n")
        assertThat(viewModel.state.value.offersTemplates).isFalse()
        assertThat(drafts[repo]).isEqualTo(IssueDraft("Bug: ", "## Steps\n"))
    }

    @Test
    fun a_template_listed_without_its_text_is_asked_for_it_when_picked() = test {
        api.templates = listOf(listedOnly)
        api.templateTexts = mapOf("Feature" to "## Proposal\n")
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.useTemplate(listedOnly)
        assertThat(viewModel.state.value.pickingTemplate).isEqualTo("Feature")
        advanceUntilIdle()

        assertThat(api.calls).contains("template:Feature")
        assertThat(viewModel.state.value.pickingTemplate).isNull()
        assertThat(viewModel.state.value.body).isEqualTo("## Proposal\n")
    }

    @Test
    fun a_template_that_can_t_be_had_leaves_the_form_empty_and_says_so() = test {
        api.templates = listOf(listedOnly)
        val viewModel = viewModel()
        advanceUntilIdle()
        api.manageFailure = ForgeError.Network

        viewModel.useTemplate(listedOnly)
        advanceUntilIdle()

        assertThat(viewModel.state.value.templateError).isEqualTo(ForgeError.Network)
        assertThat(viewModel.state.value.body).isEmpty()
        assertThat(viewModel.state.value.offersTemplates).isTrue()
    }

    private val crash = IssueTemplate("ice.md", "Internal Compiler Error", title = "[ICE]: ", body = "Code\n", labels = listOf("I-ICE", "C-bug"))

    @Test
    fun an_issue_from_a_template_is_opened_with_the_template_s_labels() = test {
        api.templates = listOf(crash)
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.useTemplate(crash)
        assertThat(viewModel.state.value.labels).containsExactly("I-ICE", "C-bug").inOrder()
        viewModel.titleChanged("[ICE]: crash in borrowck")
        viewModel.send()
        advanceUntilIdle()

        assertThat(api.opened).containsExactly("octo/repo: [ICE]: crash in borrowck / Code [I-ICE, C-bug]")
        assertThat(repository.cached(IssueRef(repo, 100))?.issue?.labels?.map { it.name }).containsExactly("I-ICE", "C-bug").inOrder()
    }

    @Test
    fun a_template_s_labels_can_be_left_off() = test {
        api.templates = listOf(crash)
        val viewModel = viewModel()
        advanceUntilIdle()
        viewModel.useTemplate(crash)

        viewModel.dropLabels()
        viewModel.send()
        advanceUntilIdle()

        assertThat(api.opened).containsExactly("octo/repo: [ICE]: / Code")
    }

    @Test
    fun taking_away_everything_a_template_wrote_takes_its_labels_away_too() = test {
        api.templates = listOf(crash)
        val viewModel = viewModel()
        advanceUntilIdle()
        viewModel.useTemplate(crash)

        viewModel.titleChanged("")
        assertThat(viewModel.state.value.labels).isNotEmpty()
        viewModel.bodyChanged("")

        assertThat(viewModel.state.value.labels).isEmpty()
        assertThat(viewModel.state.value.offersTemplates).isTrue()
    }

    private val form = IssueTemplate(
        "bug.yml", "Bug report", title = "[Bug]: ", body = "### Version\n\n", labels = listOf("bug"),
        fields = listOf(
            FormField("markdown", value = "Thanks!"),
            FormField("input", "Version", required = true),
            FormField("dropdown", "Platform", options = listOf("Android", "Web"), default = 0),
            FormField("checkboxes", "Checks", options = listOf("I searched"), requiredOptions = setOf(0)),
        ),
    )

    @Test
    fun a_form_is_filled_field_by_field_starting_from_its_defaults() = test {
        api.templates = listOf(form)
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.useTemplate(form)

        val state = viewModel.state.value
        assertThat(state.fillsForm).isTrue()
        assertThat(state.form).isEqualTo(form.fields)
        assertThat(state.answers).containsExactly(FormAnswer(), FormAnswer(), FormAnswer(picked = setOf(0)), FormAnswer()).inOrder()
        assertThat(state.title).isEqualTo("[Bug]: ")
        assertThat(state.labels).containsExactly("bug")
        assertThat(state.body).isEqualTo("### Version\n\n_No response_\n\n### Platform\n\nAndroid\n\n### Checks\n\n- [ ] I searched")
    }

    @Test
    fun a_form_is_sent_only_once_what_it_requires_is_answered() = test {
        api.templates = listOf(form)
        val viewModel = viewModel()
        advanceUntilIdle()
        viewModel.useTemplate(form)
        viewModel.titleChanged("[Bug]: the list is empty")

        assertThat(viewModel.state.value.canSend).isFalse()
        viewModel.send()
        advanceUntilIdle()
        assertThat(api.opened).isEmpty()

        viewModel.answer(1, FormAnswer(text = "2.1"))
        assertThat(viewModel.state.value.canSend).isFalse()
        viewModel.answer(3, FormAnswer(picked = setOf(0)))
        assertThat(viewModel.state.value.canSend).isTrue()
        viewModel.answer(2, FormAnswer(picked = setOf(1)))
        viewModel.send()
        advanceUntilIdle()

        assertThat(api.opened).containsExactly(
            "octo/repo: [Bug]: the list is empty / ### Version\n\n2.1\n\n### Platform\n\nWeb\n\n### Checks\n\n- [X] I searched [bug]",
        )
    }

    @Test
    fun a_form_left_for_text_keeps_what_it_wrote() = test {
        api.templates = listOf(form)
        val viewModel = viewModel()
        advanceUntilIdle()
        viewModel.useTemplate(form)
        viewModel.answer(1, FormAnswer(text = "2.1"))

        viewModel.writeAsText()

        val state = viewModel.state.value
        assertThat(state.fillsForm).isFalse()
        assertThat(state.body).startsWith("### Version\n\n2.1\n\n")
        assertThat(state.formAnswered).isTrue()
        viewModel.bodyChanged(state.body + "\n\nMore words.")
        assertThat(viewModel.state.value.body).endsWith("More words.")
        assertThat(drafts[repo].body).endsWith("More words.")
    }

    @Test
    fun an_answer_to_a_field_the_form_doesn_t_have_or_with_no_form_changes_nothing() = test {
        api.templates = listOf(form, bug)
        val viewModel = viewModel()
        advanceUntilIdle()
        viewModel.useTemplate(bug)

        viewModel.answer(1, FormAnswer(text = "2.1"))
        assertThat(viewModel.state.value.body).isEqualTo("## Steps\n")

        viewModel.titleChanged("")
        viewModel.bodyChanged("")
        viewModel.useTemplate(form)
        viewModel.answer(9, FormAnswer(text = "nowhere"))
        assertThat(viewModel.state.value.answers).hasSize(4)
    }

    @Test
    fun an_answered_form_is_the_draft_kept() = test {
        api.templates = listOf(form)
        val viewModel = viewModel()
        advanceUntilIdle()
        viewModel.useTemplate(form)

        viewModel.answer(1, FormAnswer(text = "2.1"))

        assertThat(drafts[repo].body).startsWith("### Version\n\n2.1")
    }

    @Test
    fun editing_an_issue_offers_no_template() = test {
        api.templates = listOf(bug)
        val viewModel = editing()
        advanceUntilIdle()

        assertThat(viewModel.state.value.offersTemplates).isFalse()
        assertThat(api.calls).doesNotContain("templates:octo/repo")
        assertThat(api.calls).doesNotContain("chooser:octo/repo")
    }

    @Test
    fun where_else_the_repository_sends_people_is_offered_until_something_is_written() = test {
        val links = listOf(fr.arthurbrugiere.forgeline.core.model.ContactLink("Questions", "https://forum.example", "Ask here"))
        api.chooser = fr.arthurbrugiere.forgeline.core.model.IssueChooser(blankIssues = false, links = links)
        val viewModel = viewModel()
        advanceUntilIdle()

        assertThat(viewModel.state.value.chooser.blankIssues).isFalse()
        assertThat(viewModel.state.value.chooser.links).isEqualTo(links)
        assertThat(viewModel.state.value.offersLinks).isTrue()
        viewModel.titleChanged("Crash")
        assertThat(viewModel.state.value.offersLinks).isFalse()
    }

    @Test
    fun a_chooser_that_can_t_be_read_allows_blank_issues_and_offers_no_link() = test {
        api.failure = fr.arthurbrugiere.forgeline.core.forge.ForgeError.Network
        val viewModel = viewModel()
        advanceUntilIdle()

        assertThat(viewModel.state.value.chooser).isEqualTo(fr.arthurbrugiere.forgeline.core.model.IssueChooser())
        assertThat(viewModel.state.value.offersLinks).isFalse()
    }

    private val pull = fr.arthurbrugiere.forgeline.core.model.IssueRef(repo, 8, isPullRequest = true)

    private suspend fun editingPull(state: fr.arthurbrugiere.forgeline.core.model.IssueState = fr.arthurbrugiere.forgeline.core.model.IssueState.OPEN): NewIssueViewModel {
        api.issues[pull] = fr.arthurbrugiere.forgeline.core.testing.issueDetails(pull, state = state)
            .copy(pullRequest = fr.arthurbrugiere.forgeline.core.model.PullRequestInfo(false, false, "main", "fix/it", 1, 1, 1, 1))
        repository.issue(pull)
        return NewIssueViewModel(repo, repository, drafts, pull, branches = Branches { ForgeResult.Success(listOf("main", "release/2.0", "fix/it")) })
    }

    @Test
    fun an_open_pull_request_is_pointed_at_another_branch_with_its_title() = test {
        val viewModel = editingPull()
        advanceUntilIdle()
        assertThat(viewModel.state.value.offersBase).isTrue()
        assertThat(viewModel.state.value.base).isEqualTo("main")

        viewModel.baseChanged("release/2.0")
        viewModel.send()
        advanceUntilIdle()

        assertThat(api.managed).containsExactly("base octo/repo#8: release/2.0")
        assertThat(api.edited).isNotEmpty()
        assertThat(viewModel.state.value.created).isEqualTo(pull)
        assertThat(repository.cached(pull)?.issue?.pullRequest?.baseRef).isEqualTo("release/2.0")
    }

    @Test
    fun a_branch_left_as_it_was_is_not_sent() = test {
        val viewModel = editingPull()
        advanceUntilIdle()

        viewModel.titleChanged("Better")
        viewModel.send()
        advanceUntilIdle()

        assertThat(api.managed).isEmpty()
    }

    @Test
    fun a_branch_the_forge_refuses_saves_nothing_and_says_why() = test {
        val viewModel = editingPull()
        advanceUntilIdle()
        api.manageFailure = ForgeError.Http(422, "Proposed base branch was not found")

        viewModel.baseChanged("release/2.0")
        viewModel.titleChanged("Better")
        viewModel.send()
        advanceUntilIdle()

        assertThat(viewModel.state.value.error).isEqualTo(ForgeError.Http(422, "Proposed base branch was not found"))
        assertThat(viewModel.state.value.created).isNull()
        assertThat(api.edited).isEmpty()
    }

    @Test
    fun a_closed_pull_request_or_an_issue_offers_no_branch() = test {
        val closed = editingPull(fr.arthurbrugiere.forgeline.core.model.IssueState.CLOSED)
        val issue = editing()
        advanceUntilIdle()

        assertThat(closed.state.value.offersBase).isFalse()
        assertThat(issue.state.value.offersBase).isFalse()
    }

    private val edited = fr.arthurbrugiere.forgeline.core.model.IssueRef(repo, 7)

    private suspend fun editing(): NewIssueViewModel {
        api.issues[edited] = fr.arthurbrugiere.forgeline.core.testing.issueDetails(edited)
        repository.issue(edited)
        return NewIssueViewModel(repo, repository, drafts, edited)
    }

    @Test
    fun editing_starts_from_the_title_and_text_as_last_read() = test {
        val state = editing().state.value

        assertThat(state.editing).isEqualTo(edited)
        assertThat(state.title).isEqualTo("An issue")
        assertThat(state.body).isEqualTo("Body of #7")
        assertThat(state.isPullRequest).isFalse()
        assertThat(state.canSend).isTrue()
    }

    @Test
    fun editing_ignores_the_new_issue_being_written_and_leaves_it_alone() = test {
        drafts.keep(repo, IssueDraft("Not opened yet", "Still thinking"))
        val viewModel = editing()

        viewModel.titleChanged("A better title")

        assertThat(viewModel.state.value.title).isEqualTo("A better title")
        assertThat(drafts[repo]).isEqualTo(IssueDraft("Not opened yet", "Still thinking"))
    }

    @Test
    fun saving_changes_the_conversation_and_opens_no_issue() = test {
        val viewModel = editing()
        viewModel.titleChanged("  A better title ")
        viewModel.bodyChanged("")

        viewModel.send()
        assertThat(viewModel.state.value.isSending).isTrue()
        advanceUntilIdle()

        assertThat(api.edited).containsExactly("octo/repo#7: A better title / ")
        assertThat(api.opened).isEmpty()
        assertThat(viewModel.state.value.created).isEqualTo(edited)
        assertThat(repository.cached(edited)?.issue?.title).isEqualTo("A better title")
    }

    @Test
    fun changes_the_forge_refuses_stay_written_and_say_why() = test {
        val viewModel = editing()
        viewModel.titleChanged("A better title")
        api.editFailure = ForgeError.Http(403, "no")

        viewModel.send()
        advanceUntilIdle()

        assertThat(viewModel.state.value.error).isEqualTo(ForgeError.Http(403, "no"))
        assertThat(viewModel.state.value.title).isEqualTo("A better title")
        assertThat(viewModel.state.value.created).isNull()
    }

    @Test
    fun an_edited_conversation_still_needs_a_title() = test {
        val viewModel = editing()

        viewModel.titleChanged("  ")

        assertThat(viewModel.state.value.canSend).isFalse()
    }

    @Test
    fun a_pull_request_being_edited_is_said_to_be_one() = test {
        api.issues[edited] = fr.arthurbrugiere.forgeline.core.testing.issueDetails(edited)
            .copy(pullRequest = fr.arthurbrugiere.forgeline.core.model.PullRequestInfo(false, false, "main", "fix", 1, 1, 1, 1))
        repository.issue(edited)

        assertThat(NewIssueViewModel(repo, repository, drafts, edited).state.value.isPullRequest).isTrue()
    }

    private fun picture(size: Int = 3) = fr.arthurbrugiere.forgeline.ui.PickedPicture("shot.png", "image/png", ByteArray(size))

    @Test
    fun a_new_issue_attaches_a_picture_where_the_repository_keeps_it_before_the_issue_exists() = test {
        api.attachesToRepository = true
        val viewModel = viewModel()
        viewModel.bodyChanged("Steps:  ")
        assertThat(viewModel.state.value.canAttach).isTrue()

        viewModel.attach(picture())
        assertThat(viewModel.state.value.isAttaching).isTrue()
        assertThat(viewModel.state.value.canSend).isFalse()
        advanceUntilIdle()

        assertThat(api.attached).containsExactly("octo/repo: shot.png (image/png, 3 bytes)")
        assertThat(viewModel.state.value.body).isEqualTo("Steps:\n\n![shot](https://files.example/1/shot.png)\n")
        assertThat(viewModel.state.value.isAttaching).isFalse()
        assertThat(drafts[repo].body).isEqualTo("Steps:\n\n![shot](https://files.example/1/shot.png)\n")
    }

    @Test
    fun where_the_repository_keeps_no_picture_before_an_issue_exists_none_is_offered() = test {
        api.attachesToRepository = false
        val viewModel = viewModel()

        assertThat(viewModel.state.value.canAttach).isFalse()
        viewModel.attach(picture())
        advanceUntilIdle()

        assertThat(api.attached).isEmpty()
    }

    @Test
    fun an_issue_being_edited_attaches_its_picture_to_itself() = test {
        api.attachesToRepository = false
        api.attachments = fr.arthurbrugiere.forgeline.core.model.AttachmentRule.AUTHOR_OR_WRITER
        val viewModel = editing()
        assertThat(viewModel.state.value.canAttach).isTrue()

        viewModel.attach(picture())
        advanceUntilIdle()

        assertThat(api.attached).containsExactly("octo/repo#7: shot.png (image/png, 3 bytes)")
        assertThat(viewModel.state.value.body).isEqualTo("Body of #7\n\n![shot](https://files.example/1/shot.png)\n")
        assertThat(drafts[repo].body).isEmpty()
    }

    @Test
    fun a_picture_the_forge_refused_or_that_couldn_t_be_read_says_why_and_leaves_the_text() = test {
        api.attachesToRepository = true
        val viewModel = viewModel()
        viewModel.bodyChanged("Steps")

        viewModel.attach(null)
        assertThat(viewModel.state.value.attachError).isEqualTo(ForgeError.Unreadable)
        viewModel.attach(fr.arthurbrugiere.forgeline.ui.PickedPicture("huge.png", "image/png", bytes = null))
        assertThat(viewModel.state.value.attachError).isEqualTo(ForgeError.Http(413, null))

        api.attachFailure = ForgeError.Http(403, "no")
        viewModel.attach(picture())
        assertThat(viewModel.state.value.attachError).isNull()
        advanceUntilIdle()

        assertThat(viewModel.state.value.attachError).isEqualTo(ForgeError.Http(403, "no"))
        assertThat(viewModel.state.value.isAttaching).isFalse()
        assertThat(viewModel.state.value.body).isEqualTo("Steps")
    }

    @Test
    fun an_issue_form_takes_no_picture_since_its_text_is_made_from_the_answers() = test {
        api.attachesToRepository = true
        val viewModel = viewModel()
        viewModel.useTemplate(form)

        assertThat(viewModel.state.value.fillsForm).isTrue()
        assertThat(viewModel.state.value.canAttach).isFalse()
    }

    @Test
    fun where_only_writers_may_attach_a_new_issue_offers_it_once_the_reader_is_known_to_write() = test {
        api.attachesToRepository = true
        api.attachments = fr.arthurbrugiere.forgeline.core.model.AttachmentRule.WRITER
        api.access[repo] = fr.arthurbrugiere.forgeline.core.model.RepoAccess.WRITE
        val viewModel = viewModel()
        assertThat(viewModel.state.value.canAttach).isFalse()

        advanceUntilIdle()

        assertThat(viewModel.state.value.canAttach).isTrue()
    }

    @Test
    fun where_only_writers_may_attach_whoever_only_triages_is_offered_no_picture() = test {
        api.attachesToRepository = true
        api.attachments = fr.arthurbrugiere.forgeline.core.model.AttachmentRule.WRITER
        api.access[repo] = fr.arthurbrugiere.forgeline.core.model.RepoAccess.TRIAGE
        val viewModel = viewModel()
        advanceUntilIdle()

        assertThat(viewModel.state.value.canAttach).isFalse()
    }
}
