package fr.arthurbrugiere.forgeline.file

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.arthurbrugiere.forgeline.R
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.model.FileChange
import fr.arthurbrugiere.forgeline.core.ui.soft.Soft
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftButton
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftChoiceRow
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftConfirmSheet
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftHeader
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftLoadingRows
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftNotice
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTextField
import fr.arthurbrugiere.forgeline.core.ui.soft.rememberHoistedText
import fr.arthurbrugiere.forgeline.navigation.EditFileRoute
import fr.arthurbrugiere.forgeline.repo.Loadable
import fr.arthurbrugiere.forgeline.ui.listBottomPadding
import fr.arthurbrugiere.forgeline.ui.sideSafeArea

const val FILE_EDITOR_TAG = "file-editor"

@Composable
fun EditFileRoute(
    route: EditFileRoute,
    onBack: () -> Unit,
    onCommitted: (FileChange) -> Unit,
) {
    val target = FileTarget(route.repo, route.path, route.ref)
    val viewModel = hiltViewModel<EditFileViewModel, EditFileViewModel.Factory>(key = "edit:${target.id.key}@${target.ref}:${target.path}") { it.create(target) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.committed) { state.committed?.let(onCommitted) }
    EditFileScreen(
        state = state,
        onBack = onBack,
        onRetry = viewModel::load,
        onTextChange = viewModel::textChanged,
        onMessageChange = viewModel::messageChanged,
        onNewBranchChosen = viewModel::newBranchChosen,
        onNewBranchChange = viewModel::newBranchChanged,
        onSend = viewModel::send,
    )
}

@Composable
fun EditFileScreen(
    state: EditFileUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onTextChange: (String) -> Unit,
    onMessageChange: (String) -> Unit,
    onNewBranchChosen: (Boolean) -> Unit,
    onNewBranchChange: (String) -> Unit,
    onSend: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = Soft.colors
    var committing by rememberSaveable { mutableStateOf(false) }
    var discarding by rememberSaveable { mutableStateOf(false) }
    val leave = { if (state.isChanged && state.committed == null) discarding = true else onBack() }
    BackHandler(enabled = state.isChanged && state.committed == null) { discarding = true }
    Column(modifier.fillMaxSize().background(colors.ground).sideSafeArea().imePadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        SoftHeader(
            onBack = leave,
            backDescription = stringResource(R.string.navigate_up),
            actions = {
                if (state.original is Loadable.Loaded) {
                    SoftButton(stringResource(R.string.edit_file_commit), { committing = true }, enabled = state.isChanged && !state.isSending)
                }
            },
        ) {
            Column {
                Text(stringResource(R.string.edit_file_title, state.target.name), style = Soft.type.name, color = Soft.colors.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    "${state.target.id.fullName} · ${state.target.path} · ${stringResource(R.string.edit_file_on_branch, state.target.ref)}",
                    style = Soft.type.meta,
                    color = Soft.colors.inkMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (val original = state.original) {
                Loadable.Idle, Loadable.Loading -> SoftLoadingRows(stringResource(R.string.edit_file_loading), Modifier.padding(20.dp), rows = 6, leadingDot = false)
                is Loadable.Failed -> SoftNotice(
                    stringResource(R.string.edit_file_load_failed),
                    stringResource(if (original.error == ForgeError.Network) R.string.trending_error_offline else R.string.sign_in_error_unknown),
                    action = stringResource(R.string.retry),
                    onAction = onRetry,
                )
                is Loadable.Loaded -> CodeEditor(state.text, onTextChange, readOnly = state.isSending)
            }
        }
    }
    if (committing) {
        SoftConfirmSheet(
            title = stringResource(R.string.edit_file_commit_title),
            confirm = stringResource(if (state.isSending) R.string.edit_file_sending else R.string.edit_file_send),
            cancel = stringResource(R.string.cancel),
            onConfirm = onSend,
            onDismiss = { if (!state.isSending) committing = false },
            confirmEnabled = state.canSend,
        ) {
            CommitForm(state, onMessageChange, onNewBranchChosen, onNewBranchChange)
        }
    }
    if (discarding) {
        SoftConfirmSheet(
            title = stringResource(R.string.edit_file_discard_title),
            body = stringResource(R.string.edit_file_discard_body),
            confirm = stringResource(R.string.edit_file_discard),
            cancel = stringResource(R.string.cancel),
            danger = true,
            onConfirm = {
                discarding = false
                onBack()
            },
            onDismiss = { discarding = false },
        )
    }
}

@Composable
private fun CodeEditor(text: String, onTextChange: (String) -> Unit, readOnly: Boolean) {
    val colors = Soft.colors
    val hoisted = rememberHoistedText(text, onTextChange)
    val label = stringResource(R.string.file_edit)
    BasicTextField(
        state = hoisted.state,
        readOnly = readOnly,
        inputTransformation = hoisted.reporting,
        textStyle = Soft.type.code.copy(color = colors.ink),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
        lineLimits = TextFieldLineLimits.MultiLine(),
        cursorBrush = SolidColor(colors.accent),
        modifier = Modifier.fillMaxSize().testTag(FILE_EDITOR_TAG).semantics { contentDescription = label },
        decorator = TextFieldDecorator { field -> Box(Modifier.padding(PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = listBottomPadding()))) { field() } },
    )
}

@Composable
private fun CommitForm(
    state: EditFileUiState,
    onMessageChange: (String) -> Unit,
    onNewBranchChosen: (Boolean) -> Unit,
    onNewBranchChange: (String) -> Unit,
) {
    val forge = state.target.id.forge.displayName
    Column {
        SoftTextField(
            value = state.message,
            onValueChange = onMessageChange,
            label = stringResource(R.string.edit_file_message),
            placeholder = state.defaultMessage,
            readOnly = state.isSending,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        )
        SoftChoiceRow(
            title = stringResource(R.string.edit_file_to_branch, state.target.ref),
            selected = !state.toNewBranch,
            onSelect = { if (!state.isSending) onNewBranchChosen(false) },
            summary = stringResource(R.string.edit_file_to_branch_summary),
        )
        SoftChoiceRow(
            title = stringResource(R.string.edit_file_to_new_branch),
            selected = state.toNewBranch,
            onSelect = { if (!state.isSending) onNewBranchChosen(true) },
            summary = stringResource(R.string.edit_file_to_new_branch_summary, state.target.ref),
        )
        if (state.toNewBranch) {
            SoftTextField(
                value = state.newBranch,
                onValueChange = onNewBranchChange,
                label = stringResource(R.string.edit_file_branch_name),
                placeholder = suggestedBranch(state.target.name),
                error = stringResource(R.string.edit_file_branch_invalid).takeIf { !state.branchIsValid },
                readOnly = state.isSending,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Done),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
        }
        state.error?.let { Text(commitErrorText(it, forge), style = Soft.type.secondary, color = Soft.colors.accent, modifier = Modifier.padding(top = 12.dp)) }
    }
}

@Composable
private fun commitErrorText(error: ForgeError, forge: String): String = when {
    error == ForgeError.Unauthorized -> stringResource(R.string.edit_file_error_expired, forge)
    error is ForgeError.Http && error.status in setOf(400, 403, 404, 409, 422) -> stringResource(R.string.edit_file_error_refused, forge)
    error == ForgeError.Network -> stringResource(R.string.edit_file_error_offline)
    else -> stringResource(R.string.edit_file_error)
}
