package fr.arthurbrugiere.forgeline.repo.planning

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import fr.arthurbrugiere.forgeline.R
import fr.arthurbrugiere.forgeline.core.model.MilestoneDetails
import fr.arthurbrugiere.forgeline.core.model.MilestoneDraft
import fr.arthurbrugiere.forgeline.core.model.MilestoneState
import fr.arthurbrugiere.forgeline.core.ui.soft.Soft
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftButton
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftSheet
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTextField
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTokens
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTonalButton
import fr.arthurbrugiere.forgeline.issue.formatDay
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@Composable
internal fun MilestoneProgress(milestone: MilestoneDetails, modifier: Modifier = Modifier) {
    val colors = Soft.colors
    val total = milestone.total?.takeIf { it > 0 } ?: return
    val closed = milestone.closedIssues ?: 0
    val percent = ((milestone.progress ?: 0f) * 100).toInt()
    val summary = pluralStringResource(R.plurals.milestone_progress, total, closed, total, percent)
    Column(modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = summary }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        LinearProgressIndicator(
            progress = { milestone.progress ?: 0f },
            modifier = Modifier.fillMaxWidth().height(6.dp).clip(SoftTokens.ControlCorner),
            color = if (milestone.state == MilestoneState.CLOSED) colors.inkMuted else colors.accent,
            trackColor = colors.surface,
            drawStopIndicator = {},
        )
        Text(summary, style = Soft.type.meta, color = colors.inkMuted)
    }
}

@Composable
internal fun dueText(milestone: MilestoneDetails, today: LocalDate): String? {
    val due = milestone.dueOn ?: return null
    return when {
        milestone.isOverdue(today) -> stringResource(R.string.milestone_overdue, formatDay(due))
        else -> stringResource(R.string.milestone_due, formatDay(due))
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun MilestoneSheet(milestone: MilestoneDetails?, working: Boolean, onSave: (MilestoneDraft) -> Unit, onDismiss: () -> Unit) {
    val colors = Soft.colors
    val start = milestone?.let(MilestoneDraft::of) ?: MilestoneDraft("")
    var title by rememberSaveable { mutableStateOf(start.title) }
    var description by rememberSaveable { mutableStateOf(start.description) }
    var due by rememberSaveable { mutableStateOf(start.dueOn?.toString()) }
    var picking by rememberSaveable { mutableStateOf(false) }
    val dueOn = due?.let(LocalDate::parse)
    val draft = MilestoneDraft(title, description, dueOn)
    val changed = milestone == null || draft.title.trim() != start.title || draft.description.trim() != start.description.trim() || draft.dueOn != start.dueOn
    SoftSheet(stringResource(if (milestone == null) R.string.milestones_new else R.string.milestone_edit), onDismiss) {
        SoftTextField(
            value = title,
            onValueChange = { title = it },
            placeholder = stringResource(R.string.milestone_title_hint),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth(),
        )
        SoftTextField(
            value = description,
            onValueChange = { description = it },
            placeholder = stringResource(R.string.milestone_description_hint),
            singleLine = false,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                dueOn?.let { stringResource(R.string.milestone_due, formatDay(it)) } ?: stringResource(R.string.milestone_no_due),
                style = Soft.type.body,
                color = colors.ink,
                modifier = Modifier.weight(1f),
            )
            if (dueOn != null) SoftTonalButton(stringResource(R.string.milestone_due_remove), onClick = { due = null })
            SoftTonalButton(stringResource(R.string.milestone_due_pick), onClick = { picking = !picking })
        }
        if (picking) {
            val picker = rememberDatePickerState(initialSelectedDateMillis = dueOn?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli())
            LaunchedEffect(picker.selectedDateMillis) {
                picker.selectedDateMillis?.let { due = Instant.ofEpochMilli(it).atOffset(ZoneOffset.UTC).toLocalDate().toString() }
            }
            DatePicker(
                state = picker,
                title = null,
                headline = null,
                showModeToggle = false,
                colors = DatePickerDefaults.colors(
                    containerColor = colors.ground,
                    weekdayContentColor = colors.inkMuted,
                    subheadContentColor = colors.inkMuted,
                    navigationContentColor = colors.ink,
                    yearContentColor = colors.ink,
                    currentYearContentColor = colors.accent,
                    selectedYearContentColor = colors.onThumb,
                    selectedYearContainerColor = colors.thumb,
                    dayContentColor = colors.ink,
                    selectedDayContentColor = colors.onThumb,
                    selectedDayContainerColor = colors.thumb,
                    todayContentColor = colors.accent,
                    todayDateBorderColor = colors.accent,
                    dividerColor = colors.surface,
                ),
            )
        }
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End)) {
            SoftButton(
                stringResource(if (working) R.string.manage_saving else R.string.manage_save),
                onClick = { onSave(draft) },
                enabled = !working && draft.isValid && changed,
            )
        }
    }
}
