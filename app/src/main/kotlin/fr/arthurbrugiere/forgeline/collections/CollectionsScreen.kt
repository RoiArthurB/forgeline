package fr.arthurbrugiere.forgeline.collections

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.SaveAlt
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.arthurbrugiere.forgeline.R
import fr.arthurbrugiere.forgeline.core.data.collections.ImportReport
import fr.arthurbrugiere.forgeline.core.model.Account
import fr.arthurbrugiere.forgeline.core.ui.soft.Soft
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftHeader
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftIconButton
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftLoadingRows
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftNotice
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftSectionTitle
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftSnackbarHost
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftStatusBarScrim
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTextField
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTokens
import fr.arthurbrugiere.forgeline.ui.listBottomPadding
import fr.arthurbrugiere.forgeline.ui.message
import fr.arthurbrugiere.forgeline.ui.overBottomBarOrKeyboard
import fr.arthurbrugiere.forgeline.ui.sideSafeArea
import fr.arthurbrugiere.forgeline.you.NavigationRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

@Composable
fun CollectionsRoute(onBack: () -> Unit, onOpenCollection: (String) -> Unit, viewModel: CollectionsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel) { viewModel.created.collect(onOpenCollection) }
    val resolver = LocalContext.current.contentResolver
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            viewModel.exportTo { text ->
                withContext(Dispatchers.IO) { resolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray()) } ?: throw IOException("No output for $uri") }
            }
        }
    }
    val restorer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            viewModel.restoreFrom {
                withContext(Dispatchers.IO) { resolver.openInputStream(uri)?.use { it.readBytes().decodeToString() } ?: throw IOException("No input for $uri") }
            }
        }
    }
    CollectionsScreen(
        state = state,
        onBack = onBack,
        onOpenCollection = onOpenCollection,
        onCreate = viewModel::create,
        onImport = viewModel::import,
        onImportShown = viewModel::importShown,
        onExport = { exporter.launch(COLLECTIONS_FILE_NAME) },
        onRestore = { restorer.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
    )
}

@Composable
fun CollectionsScreen(
    state: CollectionsUiState,
    onBack: () -> Unit,
    onOpenCollection: (String) -> Unit,
    onCreate: (String) -> Unit,
    onImport: (Account) -> Unit,
    onImportShown: () -> Unit,
    onExport: () -> Unit,
    onRestore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = Soft.colors
    val snackbar = remember { SnackbarHostState() }
    val importedText = state.imported?.let { importedMessage(it) }
    val failedText = state.importFailed?.let { stringResource(R.string.collections_import_failed, stringResource(it.message)) }
    val exportedText = state.exported?.let { pluralStringResource(R.plurals.collections_exported, it, it) }
    val restoredText = state.restored?.let { restoredMessage(it) }
    val fileFailedText = state.fileFailed?.let {
        stringResource(if (it == CollectionsFileFailure.WRITE) R.string.collections_export_failed else R.string.collections_restore_failed)
    }
    LaunchedEffect(importedText, failedText, exportedText, restoredText, fileFailedText) {
        val text = importedText ?: failedText ?: exportedText ?: restoredText ?: fileFailedText ?: return@LaunchedEffect
        snackbar.showSnackbar(text)
        onImportShown()
    }
    val listState = rememberLazyListState()
    Box(modifier.fillMaxSize().background(colors.ground)) {
        LazyColumn(
            state = listState,
            horizontalAlignment = Alignment.CenterHorizontally,
            contentPadding = PaddingValues(bottom = listBottomPadding()),
            modifier = Modifier.fillMaxSize().sideSafeArea(),
        ) {
            item(key = "header") {
                SoftHeader(onBack = onBack, backDescription = stringResource(R.string.navigate_up)) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(stringResource(R.string.collections_title), style = Soft.type.hero, color = Soft.colors.ink, modifier = Modifier.semantics { heading() })
                        Text(stringResource(R.string.collections_summary), style = Soft.type.secondary, color = Soft.colors.inkMuted)
                    }
                }
            }
            item(key = "new") { NewCollectionField(onCreate) }
            val collections = state.collections
            when {
                collections == null -> item(key = "loading") { SoftLoadingRows(stringResource(R.string.collections_loading), rows = 3) }
                collections.isEmpty() -> item(key = "empty") {
                    SoftNotice(stringResource(R.string.collections_empty_title), stringResource(R.string.collections_empty_body), icon = Icons.Outlined.Bookmarks)
                }
                else -> items(collections, key = { it.id }) { collection ->
                    NavigationRow(
                        Icons.Outlined.Bookmarks,
                        collection.name,
                        { onOpenCollection(collection.id) },
                        summary = pluralStringResource(R.plurals.collections_count, collection.repoCount, collection.repoCount),
                    )
                }
            }
            if (state.importable.isNotEmpty()) {
                item(key = "import-title") { SoftSectionTitle(stringResource(R.string.collections_import_title)) }
                items(state.importable, key = { "import-${it.id}" }) { account ->
                    val importing = state.importing == account.id
                    NavigationRow(
                        Icons.Outlined.CloudDownload,
                        stringResource(if (importing) R.string.collections_importing else R.string.collections_import, account.forge.displayName),
                        { onImport(account) },
                        summary = stringResource(R.string.collections_import_summary, fr.arthurbrugiere.forgeline.ui.handleOf(account.user.login)),
                    )
                }
            }
            item(key = "file-title") { SoftSectionTitle(stringResource(R.string.collections_file_title)) }
            item(key = "export") {
                NavigationRow(Icons.Outlined.SaveAlt, stringResource(R.string.collections_export), onExport, summary = stringResource(R.string.collections_export_summary))
            }
            item(key = "restore") {
                NavigationRow(Icons.Outlined.Restore, stringResource(R.string.collections_restore), onRestore, summary = stringResource(R.string.collections_restore_summary))
            }
        }
        val scrolled by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 } }
        SoftStatusBarScrim(scrolled)
        SoftSnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).overBottomBarOrKeyboard())
    }
}

@Composable
private fun importedMessage(report: ImportReport): String = when {
    report.lists == 0 -> stringResource(R.string.collections_imported_none)
    else -> pluralStringResource(R.plurals.collections_imported_lists, report.lists, report.lists) + " " +
        pluralStringResource(R.plurals.collections_imported_repos, report.added, report.added)
}

@Composable
private fun restoredMessage(report: ImportReport): String = when {
    report.lists == 0 -> stringResource(R.string.collections_restore_failed)
    else -> pluralStringResource(R.plurals.collections_restored_lists, report.lists, report.lists) + " " +
        pluralStringResource(R.plurals.collections_imported_repos, report.added, report.added)
}

const val COLLECTIONS_FILE_NAME = "forgeline-collections.json"

@Composable
private fun NewCollectionField(onCreate: (String) -> Unit) {
    val colors = Soft.colors
    var name by rememberSaveable { mutableStateOf("") }
    val create = {
        onCreate(name)
        name = ""
    }
    SoftTextField(
        value = name,
        onValueChange = { name = it },
        placeholder = stringResource(R.string.collections_new),
        background = colors.surface,
        trailing = if (name.isBlank()) {
            null
        } else {
            {
                SoftIconButton(onClick = create) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowForward, contentDescription = stringResource(R.string.collections_create), tint = colors.ink)
                }
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        onKeyboardAction = { if (name.isNotBlank()) create() },
        modifier = Modifier.widthIn(max = SoftTokens.MaxReadingWidth).fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp),
    )
}
