package fr.arthurbrugiere.forgeline.repo.planning

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.arthurbrugiere.forgeline.R
import fr.arthurbrugiere.forgeline.core.model.LabelColors
import fr.arthurbrugiere.forgeline.core.model.LabelDraft
import fr.arthurbrugiere.forgeline.core.model.RepoLabel
import fr.arthurbrugiere.forgeline.core.ui.format.parseHexColor
import fr.arthurbrugiere.forgeline.core.ui.soft.Soft
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftButton
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftConfirmSheet
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftDangerButton
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftLoadingRows
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftNotice
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftSheet
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftSnackbarHost
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftStatusBarScrim
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTextField
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTokens
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTonalButton
import fr.arthurbrugiere.forgeline.core.ui.soft.softPressable
import fr.arthurbrugiere.forgeline.navigation.LabelsRoute
import fr.arthurbrugiere.forgeline.repo.Loadable
import fr.arthurbrugiere.forgeline.ui.LabelChip
import fr.arthurbrugiere.forgeline.ui.listBottomPadding
import fr.arthurbrugiere.forgeline.ui.message
import fr.arthurbrugiere.forgeline.ui.overBottomBarOrKeyboard
import fr.arthurbrugiere.forgeline.ui.sideSafeArea

const val LABEL_ROW_TAG = "repo-label"

@Composable
fun LabelsRoute(route: LabelsRoute, onBack: () -> Unit) {
    val viewModel = hiltViewModel<LabelsViewModel, LabelsViewModel.Factory>(key = "labels/${route.repo.key.lowercase()}") { it.create(route.repo) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    LabelsScreen(
        state,
        onBack = onBack,
        onRetry = viewModel::refresh,
        onSave = viewModel::save,
        onDelete = viewModel::delete,
        onRefusalShown = viewModel::refusalShown,
        onDeletedShown = viewModel::deletedShown,
    )
}

private sealed interface LabelEditing {
    data object New : LabelEditing

    data class Existing(val label: RepoLabel) : LabelEditing
}

@Composable
fun LabelsScreen(
    state: LabelsUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onSave: (RepoLabel?, LabelDraft) -> Unit,
    onDelete: (RepoLabel) -> Unit,
    modifier: Modifier = Modifier,
    onRefusalShown: () -> Unit = {},
    onDeletedShown: () -> Unit = {},
) {
    val colors = Soft.colors
    val listState = rememberLazyListState()
    val snackbar = remember { SnackbarHostState() }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var creating by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    val labels = (state.labels as? Loadable.Loaded)?.value.orEmpty()
    val editing: LabelEditing? = when {
        creating -> LabelEditing.New
        else -> labels.firstOrNull { it.id == editingId }?.let { LabelEditing.Existing(it) }
    }
    LaunchedEffect(state.done) {
        creating = false
        editingId = null
        deleting = null
    }
    RefusalSnackbar(state.refused, snackbar, onRefusalShown)
    val deletedText = state.deleted?.let { stringResource(R.string.labels_deleted, it) }
    LaunchedEffect(state.deleted) {
        if (deletedText != null) {
            snackbar.showSnackbar(deletedText)
            onDeletedShown()
        }
    }
    Box(modifier.fillMaxSize().background(colors.ground)) {
        LazyColumn(
            state = listState,
            horizontalAlignment = Alignment.CenterHorizontally,
            contentPadding = PaddingValues(bottom = listBottomPadding()),
            modifier = Modifier.fillMaxSize().sideSafeArea(),
        ) {
            item(key = "header") { PlanningHeader(stringResource(R.string.labels_title), state.repo.fullName, onBack) }
            if (state.mayEdit && state.labels is Loadable.Loaded) {
                item(key = "new") {
                    Box(Modifier.widthIn(max = SoftTokens.MaxReadingWidth).fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                        SoftTonalButton(stringResource(R.string.labels_new), onClick = { creating = true })
                    }
                }
            }
            when (val loadable = state.labels) {
                Loadable.Idle, Loadable.Loading -> item(key = "loading") { SoftLoadingRows(stringResource(R.string.labels_loading), rows = 6) }
                is Loadable.Failed -> item(key = "error") {
                    SoftNotice(stringResource(R.string.labels_error), stringResource(loadable.error.message), action = stringResource(R.string.retry), onAction = onRetry)
                }
                is Loadable.Loaded -> if (loadable.value.isEmpty()) {
                    item(key = "empty") { SoftNotice(stringResource(R.string.labels_empty_title), stringResource(R.string.labels_empty_body), icon = Icons.AutoMirrored.Outlined.Label) }
                } else {
                    items(loadable.value, key = { "label-${it.id}" }) { label ->
                        LabelRow(label, onClick = if (state.mayEdit) ({ editingId = label.id }) else null)
                    }
                }
            }
        }
        val scrolled by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 } }
        SoftStatusBarScrim(scrolled)
        SoftSnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).overBottomBarOrKeyboard())
    }
    editing?.let { edit ->
        val label = (edit as? LabelEditing.Existing)?.label
        LabelSheet(
            label = label,
            describes = state.describes,
            working = state.working,
            onSave = { onSave(label, it) },
            onDelete = {
                deleting = label?.id
                editingId = null
            },
            onDismiss = {
                creating = false
                editingId = null
            },
        )
    }
    labels.firstOrNull { it.id == deleting }?.let { label ->
        SoftConfirmSheet(
            title = stringResource(R.string.labels_delete_title, label.name),
            body = stringResource(R.string.labels_delete_body),
            confirm = stringResource(R.string.labels_delete),
            cancel = stringResource(R.string.cancel),
            danger = true,
            confirmEnabled = !state.working,
            onConfirm = { onDelete(label) },
            onDismiss = { deleting = null },
        )
    }
}

@Composable
private fun LabelRow(label: RepoLabel, onClick: (() -> Unit)?) {
    Column(
        Modifier
            .widthIn(max = SoftTokens.MaxReadingWidth)
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.softPressable(onClick = onClick) else Modifier)
            .heightIn(min = 48.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .testTag(LABEL_ROW_TAG),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        LabelChip(label.label)
        label.description?.let { Text(it, style = Soft.type.secondary, color = Soft.colors.inkMuted, maxLines = 2, overflow = TextOverflow.Ellipsis) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LabelSheet(label: RepoLabel?, describes: Boolean, working: Boolean, onSave: (LabelDraft) -> Unit, onDelete: () -> Unit, onDismiss: () -> Unit) {
    val start = label?.let(LabelDraft::of) ?: LabelDraft("", LabelColors.palette.first())
    var name by rememberSaveable { mutableStateOf(start.name) }
    var color by rememberSaveable { mutableStateOf(start.color) }
    var description by rememberSaveable { mutableStateOf(start.description) }
    val draft = LabelDraft(name, color, description)
    val changed = label == null || draft.name.trim() != start.name || draft.hex != LabelColors.parse(start.color) || draft.trimmedDescription != start.description.trim()
    SoftSheet(stringResource(if (label == null) R.string.labels_new else R.string.labels_edit), onDismiss) {
        SoftTextField(
            value = name,
            onValueChange = { name = it },
            placeholder = stringResource(R.string.labels_name),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth(),
        )
        draft.hex?.let { hex -> LabelChip(fr.arthurbrugiere.forgeline.core.model.Label(name.trim().ifEmpty { stringResource(R.string.labels_name) }, hex)) }
        SoftTextField(
            value = color,
            onValueChange = { color = it },
            placeholder = stringResource(R.string.labels_color),
            error = stringResource(R.string.labels_color_invalid).takeIf { draft.hex == null && color.isNotBlank() },
            keyboardOptions = KeyboardOptions(imeAction = if (describes) ImeAction.Next else ImeAction.Done),
            modifier = Modifier.fillMaxWidth(),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            LabelColors.palette.forEach { swatch -> Swatch(swatch, picked = draft.hex == swatch, onPick = { color = swatch }) }
        }
        if (describes) {
            SoftTextField(
                value = description,
                onValueChange = { description = it },
                placeholder = stringResource(R.string.labels_description),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
            if (label != null) SoftDangerButton(stringResource(R.string.labels_delete), onClick = onDelete, enabled = !working)
            SoftButton(
                stringResource(if (working) R.string.manage_saving else R.string.manage_save),
                onClick = { onSave(draft) },
                enabled = !working && draft.isValid && changed,
            )
        }
    }
}

@Composable
private fun Swatch(hex: String, picked: Boolean, onPick: () -> Unit) {
    val fill = parseHexColor("#$hex") ?: Soft.colors.surface
    val description = stringResource(R.string.labels_color_pick, hex)
    Box(
        Modifier
            .size(36.dp)
            .background(fill, CircleShape)
            .border(if (picked) 2.dp else 0.dp, if (picked) Soft.colors.ink else fill, CircleShape)
            .softPressable(role = Role.RadioButton, onClick = onPick)
            .semantics {
                contentDescription = description
                selected = picked
            },
        contentAlignment = Alignment.Center,
    ) {
        if (picked) Icon(Icons.Outlined.Check, contentDescription = null, tint = fr.arthurbrugiere.forgeline.core.ui.soft.readableOn(fill), modifier = Modifier.size(18.dp))
    }
}
