package fr.arthurbrugiere.forgeline.core.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.LocalDate

class PlanningTest {
    @Test
    fun a_colour_is_read_with_or_without_its_hash_and_short_forms_grow() {
        assertThat(LabelColors.parse("#0E8A16")).isEqualTo("0e8a16")
        assertThat(LabelColors.parse(" d73a4a ")).isEqualTo("d73a4a")
        assertThat(LabelColors.parse("#fC0")).isEqualTo("ffcc00")
        assertThat(LabelColors.parse("red")).isNull()
        assertThat(LabelColors.parse("12345")).isNull()
        assertThat(LabelColors.palette.all { LabelColors.parse(it) == it }).isTrue()
    }

    @Test
    fun a_label_needs_a_name_and_a_colour() {
        assertThat(LabelDraft("bug", "d73a4a").isValid).isTrue()
        assertThat(LabelDraft(" ", "d73a4a").isValid).isFalse()
        assertThat(LabelDraft("bug", "nope").isValid).isFalse()
        assertThat(LabelDraft.of(RepoLabel("1", "bug", null, null))).isEqualTo(LabelDraft("bug", "", ""))
    }

    @Test
    fun progress_is_the_share_of_closed_issues_once_any_are_known() {
        assertThat(MilestoneDetails(1, "v1", openIssues = 1, closedIssues = 3).progress).isEqualTo(0.75f)
        assertThat(MilestoneDetails(1, "v1", openIssues = 0, closedIssues = 0).progress).isNull()
        assertThat(MilestoneDetails(1, "v1").total).isNull()
    }

    @Test
    fun only_an_open_milestone_past_its_date_is_overdue() {
        val today = LocalDate.of(2026, 12, 8)
        assertThat(MilestoneDetails(1, "v1", dueOn = LocalDate.of(2026, 12, 7)).isOverdue(today)).isTrue()
        assertThat(MilestoneDetails(1, "v1", dueOn = today).isOverdue(today)).isFalse()
        assertThat(MilestoneDetails(1, "v1", dueOn = LocalDate.of(2026, 12, 7), state = MilestoneState.CLOSED).isOverdue(today)).isFalse()
        assertThat(MilestoneDetails(1, "v1").isOverdue(today)).isFalse()
    }

    @Test
    fun a_due_date_is_the_day_a_forge_writes_whatever_time_follows() {
        assertThat(MilestoneDraft.parseDate("2026-12-31T08:00:00Z")).isEqualTo(LocalDate.of(2026, 12, 31))
        assertThat(MilestoneDraft.parseDate("2026-12-31")).isEqualTo(LocalDate.of(2026, 12, 31))
        assertThat(MilestoneDraft.parseDate("soon")).isNull()
        assertThat(MilestoneDraft("  ").isValid).isFalse()
    }
}
