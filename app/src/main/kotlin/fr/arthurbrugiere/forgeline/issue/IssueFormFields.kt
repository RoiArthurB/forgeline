package fr.arthurbrugiere.forgeline.issue

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import fr.arthurbrugiere.forgeline.R
import fr.arthurbrugiere.forgeline.core.model.FormAnswer
import fr.arthurbrugiere.forgeline.core.model.FormField
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.ui.soft.Soft
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftCheckRow
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftChoiceRow
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTextField
import fr.arthurbrugiere.forgeline.ui.Markdown
import fr.arthurbrugiere.forgeline.ui.conversationContext

/**
 * An issue form, filled field by field as on the forge's site: its own words, a line or a box of text to write, one
 * choice or several to pick, boxes to tick. What must be answered says so. [enabled] is false while the issue is on
 * its way: nothing changes then.
 */
@Composable
internal fun IssueFormFields(
    fields: List<FormField>,
    answers: List<FormAnswer>,
    repo: RepoId,
    enabled: Boolean,
    onAnswer: (Int, FormAnswer) -> Unit,
    onLinkClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Links and pictures relative to the repository resolve as they will in the issue.
    val context = remember(repo) { repo.conversationContext() }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        fields.forEachIndexed { index, field ->
            if (!field.inForm) return@forEachIndexed
            val answer = answers.getOrElse(index) { FormAnswer() }
            fun answer(changed: FormAnswer) {
                if (enabled) onAnswer(index, changed)
            }
            val label = field.label?.trim().orEmpty().let { if (field.required) stringResource(R.string.issue_form_required, it) else it }
            when (field.type) {
                "markdown" -> field.value?.takeIf { it.isNotBlank() }?.let { Markdown(it, context, onLinkClick) }
                "input", "textarea" -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    field.description?.takeIf { it.isNotBlank() }?.let { Help(it, context, onLinkClick) }
                    SoftTextField(
                        value = answer.text,
                        onValueChange = { answer(answer.copy(text = it)) },
                        label = label,
                        placeholder = field.placeholder?.trim().orEmpty(),
                        singleLine = field.type == "input",
                        minLines = if (field.type == "input") 1 else 4,
                        readOnly = !enabled,
                        // Code is written as it is, not as a sentence.
                        keyboardOptions = KeyboardOptions(capitalization = if (field.render != null) KeyboardCapitalization.None else KeyboardCapitalization.Sentences),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                "dropdown", "checkboxes" -> Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(label, style = Soft.type.label, color = Soft.colors.ink, modifier = Modifier.semantics { heading() })
                    field.description?.takeIf { it.isNotBlank() }?.let { Help(it, context, onLinkClick) }
                    val many = field.type == "checkboxes" || field.multiple
                    Column(if (many) Modifier else Modifier.selectableGroup()) {
                        field.options.forEachIndexed { place, option ->
                            val picked = place in answer.picked
                            if (many) {
                                val named = if (place in field.requiredOptions) stringResource(R.string.issue_form_required, option) else option
                                SoftCheckRow(named, picked, { on -> answer(answer.copy(picked = if (on) answer.picked + place else answer.picked - place)) })
                            } else {
                                // One choice: picking the one picked again leaves nothing picked, where nothing is required.
                                SoftChoiceRow(option, picked, { answer(answer.copy(picked = if (picked && !field.required) emptySet() else setOf(place))) })
                            }
                        }
                    }
                }
            }
        }
    }
}

/** What a field says about itself, written in Markdown as the forge shows it: it may link to where to look. */
@Composable
private fun Help(text: String, context: fr.arthurbrugiere.forgeline.core.markdown.ReadmeContext, onLinkClick: (String) -> Unit) {
    Column(Modifier.padding(bottom = 2.dp)) { Markdown(text.trim(), context, onLinkClick) }
}
