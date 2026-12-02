package fr.arthurbrugiere.forgeline.release

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.arthurbrugiere.forgeline.R
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.ui.format.ForgeMark
import fr.arthurbrugiere.forgeline.core.ui.soft.Soft
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftButton
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftCheckRow
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftConfirmSheet
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftDangerButton
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftHeader
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftLoadingRows
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftStatusBarScrim
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTextField
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTokens
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTonalButton
import fr.arthurbrugiere.forgeline.issue.PreviewToggle
import fr.arthurbrugiere.forgeline.issue.WritingPreview
import fr.arthurbrugiere.forgeline.navigation.NewReleaseRoute
import fr.arthurbrugiere.forgeline.session.SessionState
import fr.arthurbrugiere.forgeline.session.signedInOn
import fr.arthurbrugiere.forgeline.ui.listBottomPadding
import fr.arthurbrugiere.forgeline.ui.sideSafeArea
import fr.arthurbrugiere.forgeline.ui.staysAboveKeyboard

@Composable
fun NewReleaseRoute(
    route: NewReleaseRoute,
    session: SessionState,
    onBack: () -> Unit,
    onSignIn: () -> Unit,
    onPublished: (RepoId, String) -> Unit,
    onSaved: () -> Unit,
    onDeleted: () -> Unit,
) {
    val repo = route.repo
    val viewModel = hiltViewModel<NewReleaseViewModel, NewReleaseViewModel.Factory>(key = "release-form:${repo.key}@${route.editing.orEmpty()}") { it.create(repo, route.target, route.editing) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.published) { state.published?.let { if (state.isEditing) onSaved() else onPublished(repo, it) } }
    LaunchedEffect(state.deleted) { if (state.deleted) onDeleted() }
    NewReleaseScreen(
        state = state,
        signedIn = session.signedInOn(repo.forge),
        onTagChange = viewModel::tagChanged,
        onTargetChange = viewModel::targetChanged,
        onNameChange = viewModel::nameChanged,
        onNotesChange = viewModel::notesChanged,
        onPrereleaseChange = viewModel::prereleaseChanged,
        onSend = viewModel::send,
        onSignIn = onSignIn,
        onBack = onBack,
        onDelete = viewModel::delete,
        onRetryLoad = viewModel::readRelease,
    )
}

@Composable
fun NewReleaseScreen(
    state: NewReleaseUiState,
    signedIn: Boolean,
    onTagChange: (String) -> Unit,
    onTargetChange: (String) -> Unit,
    onNameChange: (String) -> Unit,
    onNotesChange: (String) -> Unit,
    onPrereleaseChange: (Boolean) -> Unit,
    onSend: () -> Unit,
    onSignIn: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onDelete: () -> Unit = {},
    onRetryLoad: () -> Unit = {},
) {
    val colors = Soft.colors
    val forge = state.repo.forge.displayName
    val scroll = rememberScrollState()
    Box(modifier.fillMaxSize().background(colors.ground)) {
        Column(
            Modifier.fillMaxSize().sideSafeArea().imePadding().verticalScroll(scroll),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            SoftHeader(title = stringResource(if (state.isEditing) R.string.edit_release_title else R.string.new_release_title), onBack = onBack, backDescription = stringResource(R.string.navigate_up)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(state.repo.fullName, style = Soft.type.secondary, color = Soft.colors.inkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    ForgeMark(state.repo.forge, style = Soft.type.secondary, color = Soft.colors.inkMuted, size = 16.dp)
                }
            }
            Column(
                Modifier.widthIn(max = SoftTokens.MaxReadingWidth).fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (!signedIn) {
                    Text(stringResource(R.string.new_release_sign_in, forge), style = Soft.type.body, color = colors.inkMuted)
                    SoftTonalButton(stringResource(R.string.sign_in), onSignIn)
                    return@Column
                }
                if (state.isLoading) {
                    SoftLoadingRows(stringResource(R.string.edit_release_loading), rows = 3)
                    return@Column
                }
                if (state.loadError != null) {
                    Text(stringResource(R.string.edit_release_load_failed), style = Soft.type.secondary, color = colors.accent)
                    SoftTonalButton(stringResource(R.string.retry), onRetryLoad)
                    return@Column
                }
                SoftTextField(
                    value = state.tag,
                    onValueChange = onTagChange,
                    label = stringResource(R.string.new_release_tag),
                    placeholder = stringResource(R.string.new_release_tag_placeholder),
                    readOnly = state.isSending || state.isEditing,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (!state.isEditing) {
                    SoftTextField(
                        value = state.target,
                        onValueChange = onTargetChange,
                        label = stringResource(R.string.new_release_target),
                        placeholder = "",
                        readOnly = state.isSending,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Next),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(stringResource(R.string.new_release_target_hint), style = Soft.type.secondary, color = colors.inkMuted)
                }
                SoftTextField(
                    value = state.name,
                    onValueChange = onNameChange,
                    label = stringResource(R.string.new_release_name),
                    placeholder = stringResource(R.string.new_release_name_placeholder),
                    readOnly = state.isSending,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (state.repo.forge.type.marksPrereleases) {
                    SoftCheckRow(
                        title = stringResource(R.string.new_release_prerelease),
                        checked = state.isPrerelease,
                        onCheckedChange = { if (!state.isSending) onPrereleaseChange(it) },
                        summary = stringResource(R.string.new_release_prerelease_summary),
                    )
                }
                var previewing by rememberSaveable { mutableStateOf(false) }
                val showPreview = previewing && state.notes.isNotBlank()
                if (showPreview) WritingPreview(state.notes, state.repo)
                val error = state.error?.let { releaseErrorText(it, forge) }
                if (showPreview && error != null) Text(error, style = Soft.type.secondary, color = colors.accent)
                Column(Modifier.fillMaxWidth().staysAboveKeyboard(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (!showPreview) {
                        SoftTextField(
                            value = state.notes,
                            onValueChange = onNotesChange,
                            label = stringResource(R.string.new_release_notes),
                            placeholder = stringResource(R.string.new_issue_body_placeholder),
                            error = error,
                            singleLine = false,
                            minLines = 6,
                            readOnly = state.isSending,
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (state.notes.isNotBlank()) PreviewToggle(showPreview) { previewing = !showPreview }
                        val send = when {
                            state.isSending -> R.string.new_release_sending
                            state.isEditing -> R.string.edit_release_save
                            else -> R.string.new_release_send
                        }
                        SoftButton(stringResource(send), onSend, enabled = state.canSend)
                    }
                    if (state.isEditing) {
                        var confirming by rememberSaveable { mutableStateOf(false) }
                        SoftDangerButton(stringResource(R.string.edit_release_delete), { confirming = true }, Modifier.align(Alignment.End), enabled = !state.isSending && !state.isDeleting)
                        if (confirming) {
                            SoftConfirmSheet(
                                title = stringResource(R.string.edit_release_delete_title, state.tag),
                                body = stringResource(R.string.edit_release_delete_body),
                                confirm = stringResource(if (state.isDeleting) R.string.edit_release_deleting else R.string.edit_release_delete),
                                cancel = stringResource(R.string.cancel),
                                danger = true,
                                confirmEnabled = !state.isDeleting,
                                onConfirm = {
                                    confirming = false
                                    onDelete()
                                },
                                onDismiss = { confirming = false },
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(listBottomPadding()))
        }
        val scrolled by remember { derivedStateOf { scroll.value > 0 } }
        SoftStatusBarScrim(scrolled)
    }
}

@Composable
private fun releaseErrorText(error: ForgeError, forge: String): String = when {
    error == ForgeError.Unauthorized -> stringResource(R.string.new_release_error_expired, forge)
    error is ForgeError.Http && error.status in setOf(403, 404, 409, 422) -> stringResource(R.string.new_release_error_refused, forge)
    error == ForgeError.Network -> stringResource(R.string.new_release_error_offline)
    else -> stringResource(R.string.new_release_error)
}
