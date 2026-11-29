package fr.arthurbrugiere.forgeline.issue

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.arthurbrugiere.forgeline.R
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.model.FormAnswer
import fr.arthurbrugiere.forgeline.core.model.IssueRef
import fr.arthurbrugiere.forgeline.core.model.IssueSummary
import fr.arthurbrugiere.forgeline.core.model.IssueTemplate
import fr.arthurbrugiere.forgeline.core.model.Label
import fr.arthurbrugiere.forgeline.core.ui.format.ForgeMark
import fr.arthurbrugiere.forgeline.core.ui.soft.Soft
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftButton
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftChoicePill
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftHairline
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftHeader
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftStatusBarScrim
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTextField
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTokens
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTonalButton
import fr.arthurbrugiere.forgeline.navigation.NewIssueRoute
import fr.arthurbrugiere.forgeline.session.SessionState
import fr.arthurbrugiere.forgeline.session.signedInOn
import fr.arthurbrugiere.forgeline.ui.LabelChip
import fr.arthurbrugiere.forgeline.ui.listBottomPadding
import fr.arthurbrugiere.forgeline.ui.rememberLinkOpener
import fr.arthurbrugiere.forgeline.ui.sideSafeArea
import fr.arthurbrugiere.forgeline.ui.staysAboveKeyboard

@Composable
fun NewIssueRoute(route: NewIssueRoute, session: SessionState, onBack: () -> Unit, onSignIn: () -> Unit, onCreated: (IssueRef) -> Unit) {
    val repo = route.repo
    val editing = route.editing
    val key = if (editing == null) "new-issue:${repo.key}" else "edit-issue:${repo.key}${if (editing.isPullRequest == true) "!" else "#"}${editing.number}"
    val viewModel = hiltViewModel<NewIssueViewModel, NewIssueViewModel.Factory>(key = key) { it.create(repo, editing) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    // A new issue's conversation takes the form's place; an edited one is already under it.
    LaunchedEffect(state.created) { state.created?.let { if (editing == null) onCreated(it) else onBack() } }
    val suggestions by viewModel.references.offer.collectAsStateWithLifecycle()
    NewIssueScreen(
        state = state,
        suggestions = suggestions,
        onReferenceTyped = viewModel.references::typed,
        // Opening an issue takes an account on the repository's own forge.
        signedIn = session.signedInOn(repo.forge),
        onTitleChange = viewModel::titleChanged,
        onUseTemplate = viewModel::useTemplate,
        onDropLabels = viewModel::dropLabels,
        onOpenLink = rememberLinkOpener(),
        onBaseChange = viewModel::baseChanged,
        onBodyChange = viewModel::bodyChanged,
        onAnswer = viewModel::answer,
        onWriteAsText = viewModel::writeAsText,
        onSend = viewModel::send,
        onSignIn = onSignIn,
        onBack = onBack,
    )
}

/**
 * Writing an issue: its title, then a description that grows with what is written, and one action. Signed out of the
 * repository's forge, it says so and offers to sign in. An issue that wasn't sent stays written.
 */
@Composable
fun NewIssueScreen(
    state: NewIssueUiState,
    signedIn: Boolean,
    onTitleChange: (String) -> Unit,
    onBodyChange: (String) -> Unit,
    onSend: () -> Unit,
    onSignIn: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    /** The conversations the reference being typed in the description may mean. */
    suggestions: ReferenceOffer = ReferenceOffer(),
    onReferenceTyped: (TypedReference?) -> Unit = {},
    onUseTemplate: (IssueTemplate) -> Unit = {},
    onDropLabels: () -> Unit = {},
    /** Opens where the repository sends people instead: a page, or a mail to write. */
    onOpenLink: (String) -> Unit = {},
    onBaseChange: (String) -> Unit = {},
    /** Answers a field of the form being filled, by its place in it. */
    onAnswer: (Int, FormAnswer) -> Unit = { _, _ -> },
    /** Leaves the form for the description it has written, to go on with as text. */
    onWriteAsText: () -> Unit = {},
) {
    val colors = Soft.colors
    val forge = state.repo.forge.displayName
    val scroll = rememberScrollState()
    Box(modifier.fillMaxSize().background(colors.ground)) {
        Column(
            // The fields stay above the keyboard (edge-to-edge doesn't resize the window for it).
            Modifier.fillMaxSize().sideSafeArea().imePadding().verticalScroll(scroll),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // The field an open conversation wears: that is what this becomes.
            SoftHeader(
                title = stringResource(
                    when {
                        state.editing == null -> R.string.new_issue_title
                        state.isPullRequest -> R.string.edit_pull_title
                        else -> R.string.edit_issue_title
                    },
                ),
                onBack = onBack,
                backDescription = stringResource(R.string.navigate_up),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        state.repo.fullName,
                        style = Soft.type.secondary,
                        color = Soft.colors.inkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    ForgeMark(state.repo.forge, style = Soft.type.secondary, color = Soft.colors.inkMuted, size = 16.dp)
                }
            }
            Column(
                Modifier.widthIn(max = SoftTokens.MaxReadingWidth).fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (!signedIn) {
                    Text(stringResource(R.string.new_issue_sign_in, forge), style = Soft.type.body, color = colors.inkMuted)
                    SoftTonalButton(stringResource(R.string.sign_in), onSignIn)
                    return@Column
                }
                if (state.offersTemplates) {
                    // A repository that turned blank issues off asks for one of its templates; the API still takes either.
                    val hint = if (state.chooser.blankIssues) R.string.new_issue_templates_blank else R.string.new_issue_templates_asked
                    Templates(state.templates, state.pickingTemplate, state.templateError, onUseTemplate, hint = stringResource(hint))
                }
                if (state.offersLinks) ContactLinks(state.chooser.links, onOpenLink)
                // Where a pull request goes, said the way the form that opens one says it.
                if (state.offersBase) {
                    val names = state.branches.let { if (state.base in it) it else listOfNotNull(state.base) + it }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.new_pull_into), style = Soft.type.secondary, color = colors.inkMuted)
                        SoftChoicePill(
                            name = stringResource(R.string.new_pull_base),
                            options = names,
                            selected = names.indexOf(state.base).coerceAtLeast(0),
                            onSelect = { onBaseChange(names[it]) },
                            background = colors.surface,
                        )
                    }
                }
                SoftTextField(
                    value = state.title,
                    onValueChange = onTitleChange,
                    label = stringResource(R.string.new_issue_title_placeholder),
                    placeholder = "",
                    // Not to be changed while it is on its way.
                    readOnly = state.isSending,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (state.labels.isNotEmpty()) TemplateLabels(state.labels, enabled = !state.isSending, onDrop = onDropLabels)
                var previewing by rememberSaveable { mutableStateOf(false) }
                val showPreview = previewing && state.body.isNotBlank()
                if (showPreview) WritingPreview(state.body, state.repo)
                if (showPreview) state.error?.let { error ->
                    Text(
                        issueErrorText(error, forge, edits = state.editing != null),
                        style = Soft.type.secondary,
                        color = colors.accent,
                        modifier = Modifier.padding(start = 20.dp),
                    )
                }
                // The description, what is suggested under it and the action: kept in sight together above the keyboard.
                Column(Modifier.fillMaxWidth().staysAboveKeyboard(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    // The cursor is the field's own: it says where a reference is being typed, and goes after one picked.
                    val marks = state.repo.referenceMarks
                    var field by remember { mutableStateOf(TextFieldValue(state.body, TextRange(state.body.length))) }
                    // Text that came from elsewhere (a draft read from disk, an issue to edit) leaves the cursor at its end.
                    LaunchedEffect(state.body) {
                        if (field.text != state.body) field = TextFieldValue(state.body, TextRange(state.body.length))
                    }
                    if (!showPreview && state.fillsForm) {
                        IssueFormFields(state.form, state.answers, state.repo, enabled = !state.isSending, onAnswer = onAnswer, onLinkClick = onOpenLink)
                        state.error?.let { error ->
                            Text(issueErrorText(error, forge, edits = false), style = Soft.type.secondary, color = colors.accent, modifier = Modifier.padding(start = 14.dp))
                        }
                    }
                    if (!showPreview && !state.fillsForm) SoftTextField(
                        value = if (field.text == state.body) field else field.copy(text = state.body),
                        onValueChange = { written ->
                            val changed = written.text != state.body
                            field = written
                            if (changed) onBodyChange(written.text)
                            onReferenceTyped(written.typedReference(marks))
                        },
                        label = stringResource(R.string.new_issue_body_label),
                        placeholder = stringResource(R.string.new_issue_body_placeholder),
                        error = state.error?.let { issueErrorText(it, forge, edits = state.editing != null) },
                        singleLine = false,
                        minLines = 6,
                        readOnly = state.isSending,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (!showPreview && !state.fillsForm) {
                        ReferenceSuggestionList(suggestions) { picked ->
                            val typed = field.typedReference(marks) ?: return@ReferenceSuggestionList
                            field = field.withReference(typed, picked.number)
                            onBodyChange(field.text)
                            onReferenceTyped(null)
                        }
                    }
                    // Send waits for what the form requires: it says so, beside what can't be pressed yet.
                    if (!state.formAnswered) {
                        Text(stringResource(R.string.issue_form_incomplete), style = Soft.type.secondary, color = colors.inkMuted, modifier = Modifier.align(Alignment.End))
                    }
                    Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (state.fillsForm && !state.isSending) WritingAction(Icons.Outlined.EditNote, stringResource(R.string.issue_form_as_text), onClick = onWriteAsText)
                        if (state.body.isNotBlank()) PreviewToggle(showPreview) { previewing = !showPreview }
                        SoftButton(
                            stringResource(
                                when {
                                    state.editing != null -> if (state.isSending) R.string.issue_comment_saving else R.string.edit_issue_send
                                    state.isSending -> R.string.issue_comment_sending
                                    else -> R.string.new_issue_send
                                },
                            ),
                            onSend,
                            enabled = state.canSend,
                        )
                    }
                }
            }
            Spacer(Modifier.height(listBottomPadding()))
        }
        // Read as a flag: the scroll position itself changes at every frame of a fling.
        val scrolled by remember { derivedStateOf { scroll.value > 0 } }
        SoftStatusBarScrim(scrolled)
    }
}

/** The labels the template picked puts on the issue, with a way to open it without them. */
@Composable
private fun TemplateLabels(labels: List<String>, enabled: Boolean, onDrop: () -> Unit) {
    val colors = Soft.colors
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.new_issue_labels), style = Soft.type.secondary, color = colors.inkMuted)
        labels.forEach { LabelChip(Label(it, null)) }
        Text(
            stringResource(R.string.new_issue_labels_drop),
            style = Soft.type.control,
            color = colors.accent,
            modifier = Modifier
                .clip(SoftTokens.RowCorner)
                .clickable(enabled = enabled, role = Role.Button, onClick = onDrop)
                .heightIn(min = 48.dp)
                .wrapContentHeight()
                .padding(horizontal = 8.dp),
        )
    }
}

/** Why an issue wasn't opened, or its changes not saved ([edits]), in words that say what to do next. */
@Composable
private fun issueErrorText(error: ForgeError, forge: String, edits: Boolean): String = when {
    error == ForgeError.Unauthorized -> stringResource(if (edits) R.string.edit_issue_error_expired else R.string.new_issue_error_expired, forge)
    error is ForgeError.Http && error.status in REFUSED -> stringResource(if (edits) R.string.edit_issue_error_refused else R.string.new_issue_error_refused)
    error == ForgeError.Network -> stringResource(if (edits) R.string.edit_issue_error_offline else R.string.new_issue_error_offline)
    else -> stringResource(if (edits) R.string.edit_issue_error else R.string.new_issue_error)
}

// 410 is GitHub's answer when a repository's issues are switched off.
private val REFUSED = setOf(403, 404, 410)
