package fr.arthurbrugiere.forgeline.repo

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fr.arthurbrugiere.forgeline.R
import fr.arthurbrugiere.forgeline.core.model.ConversationFilter
import fr.arthurbrugiere.forgeline.core.model.ConversationSort
import fr.arthurbrugiere.forgeline.core.model.IssueQuery
import fr.arthurbrugiere.forgeline.core.ui.soft.Soft
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftButton
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftChoicePill
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftChoiceRow
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftSheet
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTextField
import fr.arthurbrugiere.forgeline.core.ui.soft.softPressable

const val FILTER_CHIP_TAG = "conversation-filter"

const val CONVERSATION_SORT_TAG = "conversation-sort"

data class FilterChoices(
    val filters: Set<ConversationFilter> = emptySet(),
    val viewerLogin: String? = null,
    val labelNames: List<String>? = null,
    val onFilter: (ConversationFilter, String?) -> Unit = { _, _ -> },
    val onLoadLabels: () -> Unit = {},
    val onOpenMilestones: (() -> Unit)? = null,
    val onOpenLabels: (() -> Unit)? = null,
    val sorts: List<ConversationSort> = emptyList(),
    val onSort: (ConversationSort) -> Unit = {},
)

private val ConversationSort.label: Int
    get() = when (this) {
        ConversationSort.NEWEST -> R.string.conversation_sort_newest
        ConversationSort.OLDEST -> R.string.conversation_sort_oldest
        ConversationSort.RECENTLY_UPDATED -> R.string.conversation_sort_updated
        ConversationSort.MOST_COMMENTED -> R.string.conversation_sort_comments
    }

@Composable
private fun ConversationFilter.title(): String = stringResource(
    when (this) {
        ConversationFilter.LABEL -> R.string.repo_filter_label
        ConversationFilter.AUTHOR -> R.string.repo_filter_author
        ConversationFilter.ASSIGNEE -> R.string.repo_filter_assignee
    },
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FilterChips(query: IssueQuery, choices: FilterChoices) {
    if (choices.filters.isEmpty() && choices.sorts.size < 2 && choices.onOpenMilestones == null && choices.onOpenLabels == null) return
    var picking by rememberSaveable { mutableStateOf<ConversationFilter?>(null) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        choices.onOpenMilestones?.let { LinkChip(stringResource(R.string.milestones_title), it) }
        choices.onOpenLabels?.let { LinkChip(stringResource(R.string.labels_title), it) }
        ConversationFilter.entries.filter { it in choices.filters }.forEach { filter ->
            val value = query.filtered(filter)
            FilterChip(
                filter.title(),
                value,
                onPick = { picking = filter },
                onClear = { choices.onFilter(filter, null) },
            )
        }
        if (choices.sorts.size > 1) {
            SoftChoicePill(
                name = stringResource(R.string.choice_sort),
                options = choices.sorts.map { stringResource(it.label) },
                selected = choices.sorts.indexOf(query.sort).coerceAtLeast(0),
                onSelect = { choices.onSort(choices.sorts[it]) },
                modifier = Modifier.testTag(CONVERSATION_SORT_TAG),
            )
        }
    }
    picking?.let { filter ->
        FilterSheet(filter, query.filtered(filter), choices, onDismiss = { picking = null })
    }
}

@Composable
private fun LinkChip(title: String, onClick: () -> Unit) {
    val colors = Soft.colors
    Row(
        Modifier
            .heightIn(min = 36.dp)
            .background(colors.surface, CircleShape)
            .softPressable(role = Role.Button, onClick = onClick)
            .padding(start = 14.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = Soft.type.secondary, color = colors.ink, maxLines = 1)
        Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = colors.inkMuted, modifier = Modifier.padding(start = 2.dp).size(18.dp))
    }
}

@Composable
private fun FilterChip(title: String, value: String?, onPick: () -> Unit, onClear: () -> Unit) {
    val colors = Soft.colors
    val clear = stringResource(R.string.repo_filter_clear, title)
    Row(
        Modifier
            .heightIn(min = 36.dp)
            .background(if (value == null) colors.surface else colors.accent.copy(alpha = 0.18f), CircleShape)
            .softPressable(onClick = onPick)
            .padding(start = 14.dp, end = if (value == null) 14.dp else 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            if (value == null) title else "$title: $value",
            style = Soft.type.secondary,
            color = colors.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 200.dp),
        )
        if (value != null) {
            Icon(
                Icons.Outlined.Close,
                contentDescription = clear,
                tint = colors.inkMuted,
                modifier = Modifier.padding(start = 4.dp).size(28.dp).softPressable(role = Role.Button, onClick = onClear).padding(6.dp),
            )
        }
    }
}

@Composable
private fun FilterSheet(filter: ConversationFilter, current: String?, choices: FilterChoices, onDismiss: () -> Unit) {
    var typed by rememberSaveable { mutableStateOf(current.orEmpty()) }
    if (filter == ConversationFilter.LABEL) LaunchedEffect(Unit) { choices.onLoadLabels() }
    val pick = { value: String? ->
        onDismiss()
        choices.onFilter(filter, value)
    }
    SoftSheet(filter.title(), onDismiss) {
        SoftTextField(
            value = typed,
            onValueChange = { typed = it },
            placeholder = stringResource(if (filter == ConversationFilter.LABEL) R.string.repo_filter_label_hint else R.string.repo_filter_person_hint),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            onKeyboardAction = { pick(typed) },
            modifier = Modifier.fillMaxWidth(),
        )
        SoftButton(stringResource(R.string.repo_filter_apply), onClick = { pick(typed) }, enabled = typed.isNotBlank(), modifier = Modifier.fillMaxWidth())
        val suggestions = when (filter) {
            ConversationFilter.LABEL -> choices.labelNames.orEmpty().filter { typed.isBlank() || it.contains(typed.trim(), ignoreCase = true) }
            ConversationFilter.AUTHOR, ConversationFilter.ASSIGNEE -> listOfNotNull(choices.viewerLogin)
        }
        suggestions.take(MAX_SUGGESTIONS).forEach { suggestion ->
            val label = if (filter != ConversationFilter.LABEL && suggestion == choices.viewerLogin) stringResource(R.string.repo_filter_you, suggestion) else suggestion
            SoftChoiceRow(label, selected = suggestion.equals(current, ignoreCase = true), onSelect = { pick(suggestion) })
        }
        if (current != null) SoftChoiceRow(stringResource(R.string.repo_filter_remove), selected = false, onSelect = { pick(null) })
    }
}

private const val MAX_SUGGESTIONS = 30
