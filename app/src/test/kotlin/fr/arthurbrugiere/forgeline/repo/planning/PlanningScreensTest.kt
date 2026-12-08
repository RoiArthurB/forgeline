package fr.arthurbrugiere.forgeline.repo.planning

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnySibling
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.PHONE
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.model.MilestoneDetails
import fr.arthurbrugiere.forgeline.core.model.MilestoneState
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.RepoLabel
import fr.arthurbrugiere.forgeline.core.testing.issueSummary
import fr.arthurbrugiere.forgeline.repo.Loadable
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class PlanningScreensTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val events = mutableListOf<String>()
    private val repo = RepoId("octo", "repo")
    private val today = LocalDate.of(2026, 12, 8)
    private val bug = RepoLabel("1", "bug", "d73a4a", "Something is wrong")
    private val labels = Loadable.Loaded(listOf(bug, RepoLabel("2", "enhancement", "a2eeef")))
    private val october = MilestoneDetails(4, "2026.10", "October release", LocalDate.of(2026, 10, 31), openIssues = 2, closedIssues = 6)
    private val november = MilestoneDetails(5, "2026.11", dueOn = LocalDate.of(2026, 12, 20), openIssues = 0, closedIssues = 0)

    private fun field(index: Int) = composeRule.onAllNodes(hasSetTextAction())[index]

    private fun setLabels(state: LabelsUiState) = composeRule.setContent {
        LabelsScreen(
            state,
            onBack = {},
            onRetry = { events += "retry" },
            onSave = { label, draft -> events += "save:${label?.name} ${draft.name}/${draft.hex}/${draft.description}" },
            onDelete = { events += "delete:${it.name}" },
        )
    }

    private fun setMilestones(state: MilestonesUiState) = composeRule.setContent {
        MilestonesScreen(
            state,
            onBack = {},
            onShow = { events += "show:$it" },
            onRetry = {},
            onOpen = { events += "open:${it.title}" },
            onCreate = { events += "create:${it.title}/${it.dueOn}" },
            today = today,
        )
    }

    private fun setMilestone(state: MilestoneUiState) = composeRule.setContent {
        MilestoneScreen(
            state,
            onBack = {},
            onRetry = {},
            onShowOpen = { events += "open:$it" },
            onOpenIssue = { number, pull -> events += "issue:$number:$pull" },
            onEdit = { events += "edit:${it.title}/${it.description}" },
            onSetState = { events += "state:$it" },
            onDelete = { events += "delete" },
            today = today,
        )
    }

    @Test
    fun labels_show_their_descriptions_and_only_a_writer_may_open_them() {
        setLabels(LabelsUiState(repo, labels = labels, mayEdit = false))

        composeRule.onNodeWithText("Something is wrong").assertIsDisplayed()
        composeRule.onNodeWithText("New label").assertDoesNotExist()
        composeRule.onNodeWithText("bug").performClick()

        composeRule.onNodeWithText("Edit label").assertDoesNotExist()
        assertThat(composeRule.onAllNodesWithTag(LABEL_ROW_TAG).fetchSemanticsNodes()).hasSize(2)
    }

    @Test
    fun a_new_label_takes_a_name_a_picked_colour_and_a_description() {
        setLabels(LabelsUiState(repo, labels = labels, mayEdit = true))

        composeRule.onNodeWithText("New label").performClick()
        composeRule.onNodeWithText("Save").assertIsNotEnabled()
        field(0).performTextReplacement("docs")
        composeRule.onNodeWithContentDescription("Colour 0075ca").performClick()
        field(2).performTextReplacement("Documentation")
        composeRule.onNodeWithText("Save").performClick()

        assertThat(events).containsExactly("save:null docs/0075ca/Documentation")
    }

    @Test
    fun a_colour_that_isn_t_one_is_pointed_out_and_can_t_be_saved() {
        setLabels(LabelsUiState(repo, labels = labels, mayEdit = true))

        composeRule.onNodeWithText("bug").performClick()
        field(1).performTextReplacement("blue")

        composeRule.onNodeWithText("A colour is six hexadecimal digits, like d73a4a.").assertExists()
        composeRule.onNodeWithText("Save").assertIsNotEnabled()
    }

    @Test
    fun a_label_is_renamed_from_its_sheet() {
        setLabels(LabelsUiState(repo, labels = labels, mayEdit = true))

        composeRule.onNodeWithText("bug").performClick()
        composeRule.onNodeWithText("Edit label").assertIsDisplayed()
        field(0).performTextReplacement("defect")
        composeRule.onNodeWithText("Save").performClick()

        assertThat(events).containsExactly("save:bug defect/d73a4a/Something is wrong")
    }

    @Test
    fun a_label_is_deleted_once_confirmed() {
        setLabels(LabelsUiState(repo, labels = labels, mayEdit = true))

        composeRule.onNodeWithText("bug").performClick()
        composeRule.onNodeWithText("Delete").performClick()
        composeRule.onNodeWithText("Delete bug?").assertIsDisplayed()
        composeRule.onNode(hasText("Delete") and hasAnySibling(hasText("Cancel"))).performClick()

        assertThat(events).containsExactly("delete:bug")
    }

    @Test
    fun labels_that_can_t_be_read_offer_a_retry_and_a_refusal_is_said() {
        setLabels(LabelsUiState(repo, labels = Loadable.Failed(ForgeError.Network), refused = ForgeError.Http(422, "Validation Failed")))

        composeRule.onNodeWithText("That didn't go through: Validation Failed").assertExists()
        composeRule.onNodeWithText("Retry").performClick()

        assertThat(events).containsExactly("retry")
    }

    @Test
    fun milestones_show_their_due_date_and_progress_and_open() {
        setMilestones(MilestonesUiState(repo, milestones = Loadable.Loaded(listOf(october, november))))

        composeRule.onNodeWithText("Overdue since Oct 31, 2026").assertIsDisplayed()
        composeRule.onNodeWithText("Due Dec 20, 2026").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("6 of 8 closed, 75%").assertExists()
        composeRule.onNodeWithText("New milestone").assertDoesNotExist()
        composeRule.onNodeWithText("2026.10").performClick()
        composeRule.onNodeWithText("Closed").performClick()

        assertThat(events).containsExactly("open:2026.10", "show:CLOSED").inOrder()
    }

    @Test
    fun a_writer_makes_a_milestone_with_a_title() {
        setMilestones(MilestonesUiState(repo, milestones = Loadable.Loaded(emptyList()), mayEdit = true))

        composeRule.onNodeWithText("No open milestones").assertIsDisplayed()
        composeRule.onNodeWithText("New milestone").performClick()
        composeRule.onNodeWithText("Save").assertIsNotEnabled()
        field(0).performTextReplacement("2026.12")
        composeRule.onNodeWithText("Save").assertIsEnabled().performClick()

        assertThat(events).containsExactly("create:2026.12/null")
    }

    @Test
    fun a_milestone_shows_what_it_is_about_and_its_issues() {
        setMilestone(MilestoneUiState(repo, milestone = Loadable.Loaded(october), issues = Loadable.Loaded(listOf(issueSummary(7, "Crash on start"), issueSummary(8, "Speed up", isPullRequest = true)))))

        composeRule.onNodeWithText("October release").assertIsDisplayed()
        composeRule.onNodeWithText("Edit milestone").assertDoesNotExist()
        composeRule.onNodeWithText("Speed up", substring = true).performClick()
        composeRule.onNodeWithText("Closed").performClick()

        assertThat(events).containsExactly("issue:8:true", "open:false").inOrder()
    }

    private val editable = MilestoneUiState(repo, milestone = Loadable.Loaded(october), issues = Loadable.Loaded(emptyList()), mayEdit = true)

    @Test
    fun a_writer_closes_a_milestone() {
        setMilestone(editable)

        composeRule.onNodeWithText("Nothing open in this milestone.").assertIsDisplayed()
        composeRule.onNodeWithText("Close").performClick()

        assertThat(events).containsExactly("state:CLOSED")
    }

    @Test
    fun a_writer_edits_a_milestone() {
        setMilestone(editable)

        composeRule.onNodeWithText("Edit milestone").performClick()
        composeRule.onNodeWithText("Save").assertIsNotEnabled()
        field(1).performTextReplacement("Patch release")
        composeRule.onNodeWithText("Save").performClick()

        assertThat(events).containsExactly("edit:2026.10/Patch release")
    }

    @Test
    fun a_writer_deletes_a_milestone_once_confirmed() {
        setMilestone(editable)

        composeRule.onNodeWithText("Delete").performClick()
        composeRule.onNodeWithText("Delete 2026.10?").assertIsDisplayed()
        composeRule.onNode(hasText("Delete") and hasAnySibling(hasText("Cancel"))).performClick()

        assertThat(events).containsExactly("delete")
    }

    @Test
    fun a_closed_milestone_offers_to_reopen() {
        setMilestone(MilestoneUiState(repo, milestone = Loadable.Loaded(october.copy(state = MilestoneState.CLOSED)), issues = Loadable.Loaded(emptyList()), mayEdit = true))

        composeRule.onNodeWithText("Reopen").performClick()

        assertThat(events).containsExactly("state:OPEN")
    }
}
