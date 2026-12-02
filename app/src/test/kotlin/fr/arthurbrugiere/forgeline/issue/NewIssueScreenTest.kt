package fr.arthurbrugiere.forgeline.issue

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.PHONE
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.model.ContactLink
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.FormAnswer
import fr.arthurbrugiere.forgeline.core.model.FormField
import fr.arthurbrugiere.forgeline.core.model.IssueChooser
import fr.arthurbrugiere.forgeline.core.model.IssueTemplate
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.testing.issueSummary
import fr.arthurbrugiere.forgeline.ui.assertEveryTargetIsAtLeast48dp
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class NewIssueScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val events = mutableListOf<String>()
    private val empty = NewIssueUiState(RepoId("octo", "repo"))
    private val shown = mutableStateOf(empty)

    private fun setContent(state: NewIssueUiState = empty, signedIn: Boolean = true, mentions: MentionSource = MentionSource(emptyList()) {}) {
        shown.value = state
        composeRule.setContent {
            androidx.compose.runtime.CompositionLocalProvider(LocalMentionSource provides mentions) {
                NewIssueScreen(
                    state = shown.value,
                    signedIn = signedIn,
                    onTitleChange = { events += "title:$it" },
                    onBodyChange = { events += "body:$it" },
                    onSend = { events += "send" },
                    onSignIn = { events += "signin" },
                    onBack = { events += "back" },
                    suggestions = suggested.value,
                    onReferenceTyped = { typedReferences += it },
                    onUseTemplate = { events += "template:${it.key}" },
                    onDropLabels = { events += "dropLabels" },
                    onOpenLink = { events += "link:$it" },
                    onAnswer = { index, answer -> events += "answer:$index:${answer.text}${answer.picked.sorted()}" },
                    onWriteAsText = { events += "asText" },
                    onPickPicture = { events += "pick" },
                )
            }
        }
    }

    @Test
    fun a_new_issue_names_the_repository_s_people_when_at_is_typed() {
        var asked = 0
        setContent(empty.copy(title = "Crash", body = "cc @"), mentions = MentionSource(listOf(fr.arthurbrugiere.forgeline.core.model.ForgeUser("maintainer", null, null))) { asked++ })

        composeRule.onNodeWithContentDescription("@maintainer").performClick()

        assertThat(asked).isEqualTo(1)
        assertThat(events).contains("body:cc @maintainer ")
    }

    private val templates = listOf(
        IssueTemplate("bug.md", "Bug report", "Something broke", body = "## Steps"),
        IssueTemplate("feature.md", "Feature request", null, body = "## Idea"),
    )

    private val bugForm = listOf(
        FormField("markdown", value = "Thanks for **reporting**."),
        FormField("input", "Version", "Which version you run.", placeholder = "e.g. 2.1", required = true),
        FormField("textarea", "Logs", render = "shell"),
        FormField("dropdown", "Platform", options = listOf("Android", "Web"), required = true),
        FormField("dropdown", "Browsers", options = listOf("Firefox", "Chrome"), multiple = true),
        FormField("checkboxes", "Before you send", options = listOf("I searched", "I'd like to fix it"), requiredOptions = setOf(0)),
        FormField("markdown", value = "Only in the issue.", inForm = false, inIssue = true),
    )

    private fun filling(answers: List<FormAnswer> = bugForm.map { FormAnswer() }) =
        empty.copy(title = "[Bug]: ", body = "### Version", form = bugForm, answers = answers)

    @Test
    fun a_form_shows_each_field_as_what_it_asks_and_marks_what_is_required() {
        setContent(filling())

        composeRule.waitUntil(5_000) { composeRule.onAllNodes(hasText("Thanks for reporting.", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithText("Which version you run.").assertExists()
        composeRule.onNodeWithContentDescription("Version (required)").assertExists()
        composeRule.onNodeWithText("e.g. 2.1").assertExists()
        composeRule.onNodeWithContentDescription("Logs").assertExists()
        composeRule.onNodeWithText("Platform (required)").assertExists()
        composeRule.onNodeWithText("I searched (required)").assertExists()
        composeRule.onNodeWithText("I'd like to fix it").assertExists()
        composeRule.onNodeWithText("Only in the issue.").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Description").assertDoesNotExist()
    }

    @Test
    fun a_field_answered_is_told_by_its_place_in_the_form() {
        setContent(filling())

        composeRule.onNodeWithContentDescription("Version (required)").performTextInput("2.1")
        composeRule.onNode(hasScrollAction() and !SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText)).performScrollToNode(hasText("Web"))
        composeRule.onNodeWithText("Web").performClick()
        composeRule.onNode(hasScrollAction() and !SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText)).performScrollToNode(hasText("Chrome"))
        composeRule.onNodeWithText("Chrome").performClick()
        composeRule.onNode(hasScrollAction() and !SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText)).performScrollToNode(hasText("I searched (required)"))
        composeRule.onNodeWithText("I searched (required)").performClick()

        assertThat(events).containsExactly("answer:1:2.1[]", "answer:3:[1]", "answer:4:[1]", "answer:5:[0]").inOrder()
    }

    @Test
    fun one_choice_is_a_radio_and_several_are_boxes_to_tick() {
        setContent(filling(bugForm.map { FormAnswer() }.toMutableList().also { it[3] = FormAnswer(picked = setOf(0)); it[4] = FormAnswer(picked = setOf(0, 1)) }))
        composeRule.onNode(hasScrollAction() and !SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText)).performScrollToNode(hasText("Chrome"))

        composeRule.onNodeWithText("Android").assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)).assertIsSelected()
        composeRule.onNodeWithText("Web").assertIsNotSelected()
        composeRule.onNodeWithText("Firefox").assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox)).assertIsOn()
        composeRule.onNodeWithText("Chrome").assertIsOn()
    }

    @Test
    fun a_form_missing_what_it_requires_can_t_be_sent_and_says_why() {
        setContent(filling())
        composeRule.onNode(hasScrollAction() and !SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText)).performScrollToNode(hasText("Open issue"))

        composeRule.onNodeWithText("Fill in what is required to open the issue.").assertExists()
        composeRule.onNodeWithText("Open issue").assertIsNotEnabled()

        shown.value = filling(bugForm.map { FormAnswer() }.toMutableList().also { it[1] = FormAnswer(text = "2.1"); it[3] = FormAnswer(picked = setOf(0)); it[5] = FormAnswer(picked = setOf(0)) })
        composeRule.onNodeWithText("Fill in what is required to open the issue.").assertDoesNotExist()
        composeRule.onNodeWithText("Open issue").assertIsEnabled().performClick()
        assertThat(events).contains("send")
    }

    @Test
    fun a_form_can_be_left_for_the_text_it_wrote() {
        setContent(filling())
        composeRule.onNode(hasScrollAction() and !SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText)).performScrollToNode(androidx.compose.ui.test.hasContentDescription("Edit as text"))

        composeRule.onNodeWithContentDescription("Edit as text").performClick()

        assertThat(events).containsExactly("asText")
    }

    @Test
    fun a_form_s_fields_and_actions_are_large_enough_to_tap() {
        val small = listOf(
            FormField("input", "Version"),
            FormField("dropdown", "Platform", options = listOf("Android", "Web")),
            FormField("checkboxes", "Before you send", options = listOf("I searched")),
        )
        setContent(empty.copy(title = "[Bug]: ", body = "### Version", form = small, answers = small.map { FormAnswer() }))
        composeRule.onNodeWithContentDescription("Edit as text").assertIsDisplayed()

        composeRule.assertEveryTargetIsAtLeast48dp()
    }

    @Test
    fun a_blank_form_offers_the_repository_s_templates_to_start_from() {
        setContent(empty.copy(templates = templates))

        composeRule.onNodeWithText("Start from a template").assertIsDisplayed()
        composeRule.onNodeWithText("Something broke").assertIsDisplayed()
        composeRule.onNodeWithText("Or write it from scratch below.").assertIsDisplayed()
        composeRule.assertEveryTargetIsAtLeast48dp()
        composeRule.onNodeWithText("Feature request").performClick()

        assertThat(events).containsExactly("template:feature.md")
    }

    private val chooser = IssueChooser(
        blankIssues = false,
        links = listOf(ContactLink("💬 Matrix Chat Room", "https://matrix.to/#/#forgejo-chat:matrix.org", "Please ask questions here."), ContactLink("🔓 Security Reports", "mailto:security@forgejo.org")),
    )

    @Test
    fun a_repository_that_turned_blank_issues_off_asks_for_a_template() {
        setContent(empty.copy(templates = templates, chooser = chooser))

        composeRule.onNodeWithText("This repository asks for issues to start from one of these.").assertIsDisplayed()
        composeRule.onNodeWithText("Or write it from scratch below.").assertDoesNotExist()
    }

    @Test
    fun where_else_the_repository_sends_people_opens_out_of_the_app() {
        setContent(empty.copy(templates = templates, chooser = chooser))

        composeRule.onNodeWithText("Not an issue? Go here instead").assertIsDisplayed()
        composeRule.onNodeWithText("Please ask questions here.").assertIsDisplayed()
        composeRule.assertEveryTargetIsAtLeast48dp()
        composeRule.onNodeWithText("💬 Matrix Chat Room").performClick()
        composeRule.onNodeWithText("🔓 Security Reports").performClick()

        assertThat(events).containsExactly("link:https://matrix.to/#/#forgejo-chat:matrix.org", "link:mailto:security@forgejo.org").inOrder()
    }

    @Test
    fun links_show_without_templates_and_step_aside_once_something_is_written() {
        setContent(empty.copy(chooser = chooser))
        composeRule.onNodeWithText("Not an issue? Go here instead").assertIsDisplayed()
        composeRule.onNodeWithText("Start from a template").assertDoesNotExist()

        shown.value = empty.copy(chooser = chooser, title = "Crash")
        composeRule.onNodeWithText("Not an issue? Go here instead").assertDoesNotExist()
    }

    @Test
    fun once_something_is_written_templates_step_aside() {
        setContent(empty.copy(templates = templates, body = "Steps"))

        composeRule.onNodeWithText("Start from a template").assertDoesNotExist()
    }

    @Test
    fun the_labels_a_template_puts_on_the_issue_are_shown_and_can_be_removed() {
        setContent(empty.copy(title = "[ICE]: ", body = "Code", labels = listOf("I-ICE", "C-bug")))

        composeRule.onNodeWithText("Labels").assertIsDisplayed()
        composeRule.onNodeWithText("I-ICE").assertIsDisplayed()
        composeRule.onNodeWithText("C-bug").assertIsDisplayed()
        composeRule.assertEveryTargetIsAtLeast48dp()
        composeRule.onNodeWithText("Remove").performClick()

        assertThat(events).containsExactly("dropLabels")
    }

    @Test
    fun without_template_labels_no_label_line_shows() {
        setContent(empty.copy(title = "Crash"))

        composeRule.onNodeWithText("Labels").assertDoesNotExist()
    }

    @Test
    fun a_template_being_fetched_can_t_be_picked_again_and_one_that_failed_says_so() {
        setContent(empty.copy(templates = templates, pickingTemplate = "bug.md"))
        composeRule.onNodeWithText("Feature request").performClick()
        assertThat(events).isEmpty()

        shown.value = empty.copy(templates = templates, templateError = ForgeError.Network)
        composeRule.onNodeWithText("That template couldn't be loaded. Try again.").assertIsDisplayed()
    }

    @Test
    fun an_open_pull_request_being_edited_can_be_pointed_at_another_branch() {
        val pull = fr.arthurbrugiere.forgeline.core.model.IssueRef(RepoId("octo", "repo"), 8, isPullRequest = true)
        composeRule.setContent {
            NewIssueScreen(
                state = empty.copy(title = "Fix it", editing = pull, isPullRequest = true, base = "main", baseWas = "main", branches = listOf("main", "release/2.0")),
                signedIn = true,
                onTitleChange = {}, onBodyChange = {}, onSend = {}, onSignIn = {}, onBack = {},
                onBaseChange = { events += "base:$it" },
            )
        }

        composeRule.onNodeWithText("Into").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Branch the change goes into").performClick()
        composeRule.onNodeWithText("release/2.0").performClick()

        assertThat(events).containsExactly("base:release/2.0")
    }

    @Test
    fun a_new_issue_names_no_branch() {
        setContent(empty.copy(branches = listOf("main", "release/2.0")))

        composeRule.onNodeWithText("Into").assertDoesNotExist()
    }

    private val typedReferences = mutableListOf<TypedReference?>()
    private val suggested = mutableStateOf(ReferenceOffer())

    @Test
    fun says_what_it_opens_and_where() {
        setContent(NewIssueUiState(RepoId("octo", "repo", ForgeInstance.Codeberg)))

        composeRule.onNode(hasText("New issue") and isHeading()).assertIsDisplayed()
        composeRule.onNodeWithText("octo/repo").assertIsDisplayed()
        composeRule.onNodeWithText("Codeberg").assertIsDisplayed()
    }

    @Test
    fun the_title_and_the_description_are_written_separately() {
        setContent()

        composeRule.onAllNodes(hasSetTextAction())[0].performTextInput("Crash")
        composeRule.onAllNodes(hasSetTextAction())[1].performTextInput("Steps")

        assertThat(events).containsAtLeast("title:Crash", "body:Steps").inOrder()
    }

    @Test
    fun an_issue_without_a_title_can_t_be_sent_and_a_titled_one_can() {
        setContent(empty.copy(body = "Steps"))
        composeRule.onNodeWithText("Open issue").assertIsNotEnabled()

        shown.value = empty.copy(title = "Crash")
        composeRule.onNodeWithText("Open issue").assertIsEnabled().performClick()

        assertThat(events).containsExactly("send")
    }

    @Test
    fun while_it_is_sent_the_action_says_so_and_waits() {
        setContent(empty.copy(title = "Crash", isSending = true))

        composeRule.onNodeWithText("Sending").assertIsNotEnabled()
        composeRule.onNodeWithText("Open issue").assertDoesNotExist()
    }

    @Test
    fun a_refusal_says_the_repository_may_not_take_issues() {
        setContent(empty.copy(title = "Crash", error = ForgeError.Http(410, "Issues are disabled for this repo")))

        composeRule.onNodeWithText("You can't open an issue here.", substring = true).assertIsDisplayed()
    }

    @Test
    fun a_lost_connection_says_the_issue_is_kept() {
        setContent(empty.copy(title = "Crash", error = ForgeError.Network))

        composeRule.onNodeWithText("Your issue is kept.", substring = true).assertIsDisplayed()
    }

    @Test
    fun an_expired_sign_in_names_the_forge() {
        setContent(NewIssueUiState(RepoId("octo", "repo", ForgeInstance.Codeberg), title = "Crash", error = ForgeError.Unauthorized))

        composeRule.onNodeWithText("Your sign-in to Codeberg no longer works.", substring = true).assertIsDisplayed()
    }

    @Test
    fun signed_out_of_the_forge_it_offers_to_sign_in_instead_of_fields() {
        setContent(NewIssueUiState(RepoId("octo", "repo", ForgeInstance.Codeberg)), signedIn = false)

        composeRule.onNodeWithText("Sign in to Codeberg to open an issue.").assertIsDisplayed()
        assertThat(composeRule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes()).isEmpty()
        composeRule.onNodeWithText("Sign in").performClick()

        assertThat(events).containsExactly("signin")
    }

    @Test
    fun back_leaves_the_form() {
        setContent()

        composeRule.onNodeWithContentDescription("Navigate up").performClick()

        assertThat(events).containsExactly("back")
    }

    @Test
    fun targets_are_large_enough() {
        setContent(empty.copy(title = "Crash"))

        composeRule.assertEveryTargetIsAtLeast48dp()
    }

    private val editing = empty.copy(title = "Crash on start", body = "Steps", editing = fr.arthurbrugiere.forgeline.core.model.IssueRef(empty.repo, 7))

    @Test
    fun editing_says_so_and_starts_from_what_is_there() {
        setContent(editing)

        composeRule.onNode(hasText("Edit issue") and isHeading()).assertIsDisplayed()
        composeRule.onNodeWithText("Crash on start").assertIsDisplayed()
        composeRule.onNodeWithText("Steps").assertIsDisplayed()
        composeRule.onNodeWithText("Save changes").assertIsEnabled().performClick()
        assertThat(events).containsExactly("send")
    }

    @Test
    fun a_pull_request_being_edited_is_named_as_one() {
        setContent(editing.copy(isPullRequest = true))

        composeRule.onNode(hasText("Edit pull request") and isHeading()).assertIsDisplayed()
    }

    @Test
    fun changes_on_their_way_can_t_be_sent_again() {
        setContent(editing.copy(isSending = true))

        composeRule.onNodeWithText("Saving").assertIsNotEnabled()
    }

    @Test
    fun changes_that_weren_t_saved_say_why_in_their_own_words() {
        setContent(editing.copy(error = fr.arthurbrugiere.forgeline.core.forge.ForgeError.Http(403, "no")))
        composeRule.onNodeWithText("You can't change this. Your sign-in may not allow it.").assertIsDisplayed()

        shown.value = editing.copy(error = fr.arthurbrugiere.forgeline.core.forge.ForgeError.Network)
        composeRule.onNodeWithText("Not saved: check your connection and save again. Your changes are kept.").assertIsDisplayed()
    }

    private fun previews() = composeRule.onAllNodes(androidx.compose.ui.test.hasTestTag(WRITING_PREVIEW_TAG)).fetchSemanticsNodes().size

    @Test
    fun the_description_can_be_read_as_it_will_look_and_the_title_stays_a_field() {
        setContent(empty.copy(title = "Crash", body = "Steps:\n\n1. Open **it**"))

        composeRule.onNode(hasContentDescription("Preview")).performClick()

        composeRule.waitUntil(5_000) { composeRule.onAllNodes(hasText("Open it", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        assertThat(previews()).isEqualTo(1)
        assertThat(composeRule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes()).hasSize(1)
        composeRule.onNodeWithText("Open issue").assertIsEnabled()

        composeRule.onNode(hasContentDescription("Back to writing")).performClick()

        assertThat(previews()).isEqualTo(0)
        assertThat(composeRule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes()).hasSize(2)
    }

    @Test
    fun an_issue_without_a_description_has_nothing_to_preview() {
        setContent(empty.copy(title = "Crash"))

        assertThat(composeRule.onAllNodes(hasContentDescription("Preview")).fetchSemanticsNodes()).isEmpty()
    }

    @Test
    fun an_issue_refused_while_previewed_still_says_why() {
        setContent(empty.copy(title = "Crash", body = "Steps"))
        composeRule.onNode(hasContentDescription("Preview")).performClick()

        shown.value = empty.copy(title = "Crash", body = "Steps", error = fr.arthurbrugiere.forgeline.core.forge.ForgeError.Network)

        composeRule.onNodeWithText("Not sent: check your connection and send again. Your issue is kept.").assertIsDisplayed()
    }

    @Test
    fun every_action_of_the_form_is_large_enough_to_tap() {
        setContent(empty.copy(title = "Crash", body = "Steps"))

        composeRule.assertEveryTargetIsAtLeast48dp()
    }

    @Test
    fun a_reference_typed_in_the_description_says_which() {
        setContent()

        composeRule.onAllNodes(hasSetTextAction())[1].performTextInput("Like #12")

        assertThat(events).containsExactly("body:Like #12")
        assertThat(typedReferences).containsExactly(TypedReference(5, '#', "12"))
    }

    @Test
    fun a_conversation_suggested_for_the_description_writes_its_number_when_picked() {
        setContent(empty.copy(title = "Crash", body = "Like #hea"))
        suggested.value = ReferenceOffer(listOf(issueSummary(14127, "Heartbeat recovery escalates too early")))
        composeRule.waitForIdle()

        composeRule.onNode(hasContentDescription("Issue #14127, Heartbeat recovery escalates too early")).performClick()

        assertThat(events).containsExactly("body:Like #14127 ")
        assertThat(typedReferences.last()).isNull()
    }

    @Test
    fun a_title_takes_no_reference() {
        setContent()

        composeRule.onAllNodes(hasSetTextAction())[0].performTextInput("Like #12")

        assertThat(typedReferences).isEmpty()
    }

    @Test
    fun typing_in_the_middle_of_a_description_keeps_the_cursor_where_it_is() {
        setContent(empty.copy(body = "Hello world"))
        composeRule.onAllNodes(hasSetTextAction())[1].performTextInputSelection(androidx.compose.ui.text.TextRange(5))
        composeRule.onAllNodes(hasSetTextAction())[1].performTextInput(",")
        shown.value = shown.value.copy(body = "Hello, world")
        composeRule.waitForIdle()

        val selection = composeRule.onAllNodes(hasSetTextAction())[1].fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.TextSelectionRange]
        assertThat(events).containsExactly("body:Hello, world")
        assertThat(selection).isEqualTo(androidx.compose.ui.text.TextRange(6))
    }

    @Test
    fun a_picture_is_asked_for_beside_the_description_where_the_forge_can_keep_it() {
        setContent(empty.copy(attachesPictures = true))

        composeRule.onNode(hasContentDescription("Attach a picture")).performScrollTo().performClick()

        assertThat(events).containsExactly("pick")
    }

    @Test
    fun no_picture_is_offered_where_the_forge_can_t_keep_one() {
        setContent(empty)

        assertThat(composeRule.onAllNodes(hasContentDescription("Attach a picture")).fetchSemanticsNodes()).isEmpty()
    }

    @Test
    fun while_a_picture_uploads_the_issue_waits_and_a_refused_one_says_why() {
        setContent(empty.copy(title = "Crash", attachesPictures = true, isAttaching = true))

        composeRule.onNode(hasContentDescription("Attaching the picture")).performScrollTo()
        composeRule.onNodeWithText("Open issue").performScrollTo().assertIsNotEnabled()

        shown.value = empty.copy(title = "Crash", attachesPictures = true, attachError = ForgeError.Http(413, null))
        composeRule.onNodeWithText("That picture is too large: 10 MB at most.").performScrollTo().assertIsDisplayed()
    }
}
