package fr.arthurbrugiere.forgeline.file

import android.content.ClipData
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.arthurbrugiere.forgeline.R
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.markdown.CodeHighlighter
import fr.arthurbrugiere.forgeline.core.markdown.ForgelineMarkdown
import fr.arthurbrugiere.forgeline.core.markdown.LocalMarkdownScroller
import fr.arthurbrugiere.forgeline.core.markdown.currentCodeColors
import fr.arthurbrugiere.forgeline.core.markdown.markdownViewport
import fr.arthurbrugiere.forgeline.core.markdown.rememberMarkdownScroller
import fr.arthurbrugiere.forgeline.core.markdown.rememberReadmeState
import fr.arthurbrugiere.forgeline.core.model.IssueRef
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.ui.soft.Soft
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftHeader
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftIconButton
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftNotice
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTokens
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTonalButton
import fr.arthurbrugiere.forgeline.navigation.FileRoute
import fr.arthurbrugiere.forgeline.navigation.ForgeLinks
import fr.arthurbrugiere.forgeline.navigation.IssueRoute
import fr.arthurbrugiere.forgeline.navigation.RepoRoute
import fr.arthurbrugiere.forgeline.navigation.UserRoute
import fr.arthurbrugiere.forgeline.navigation.openForgeLink
import fr.arthurbrugiere.forgeline.repo.Loadable
import fr.arthurbrugiere.forgeline.ui.HeaderRepoLink
import fr.arthurbrugiere.forgeline.ui.ShareLinkButton
import fr.arthurbrugiere.forgeline.ui.ZoomablePicture
import fr.arthurbrugiere.forgeline.ui.lineNumberWidth
import fr.arthurbrugiere.forgeline.ui.listBottomPadding
import fr.arthurbrugiere.forgeline.ui.rememberCustomTabOpener
import fr.arthurbrugiere.forgeline.ui.sideSafeArea
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

const val CODE_HIGHLIGHTED_TAG = "code-highlighted"
const val CODE_PLAIN_TAG = "code-plain"

const val CODE_LINKED_LINE_TAG = "code-linked-line"

@Composable
fun FileRoute(
    route: FileRoute,
    onBack: () -> Unit,
    onOpenRepo: (RepoId) -> Unit,
    onOpenIssue: (IssueRef) -> Unit,
    onOpenUser: (String) -> Unit,
    onOpenHistory: (FileTarget) -> Unit = {},
    onOpenBlame: (FileTarget) -> Unit = {},
    onEdit: (FileTarget) -> Unit = {},
) {
    val target = FileTarget(route.repo, route.path, route.ref)
    val viewModel = hiltViewModel<FileViewModel, FileViewModel.Factory>(
        key = "${target.id.key}@${target.ref}:${target.path}",
    ) { it.create(target) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val openUrl = rememberCustomTabOpener()
    val openDiscussion = fr.arthurbrugiere.forgeline.ui.LocalOpenDiscussion.current
    val openWiki = fr.arthurbrugiere.forgeline.ui.LocalOpenWiki.current
    val openCommit = fr.arthurbrugiere.forgeline.ui.LocalOpenCommit.current
    val openFile = fr.arthurbrugiere.forgeline.ui.LocalOpenFile.current
    val openGist = fr.arthurbrugiere.forgeline.ui.LocalOpenGist.current
    val openRelease = fr.arthurbrugiere.forgeline.ui.LocalOpenRelease.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    FileScreen(
        state = state,
        onBack = onBack,
        onRetry = viewModel::retry,
        onOpenInBrowser = openUrl,
        onLinkClick = { url -> openForgeLink(url, target.id.forge, onOpenRepo, onOpenIssue, onOpenUser, openUrl, onOpenRelease = openRelease, onOpenDiscussion = openDiscussion, onOpenWiki = openWiki, onOpenCommit = openCommit, onOpenFile = openFile, onOpenGist = openGist) },
        onCopy = { text -> scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(target.name, text))) } },
        onOpenHistory = { onOpenHistory(target) },
        onOpenBlame = { onOpenBlame(target) },
        onEdit = { onEdit(target) },
        onToggleSource = viewModel::toggleSource,
        lines = route.lines,
        onOpenRepo = { onOpenRepo(target.id) },
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FileScreen(
    state: FileUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onOpenInBrowser: (String) -> Unit,
    onLinkClick: (String) -> Unit,
    onCopy: (String) -> Unit,
    modifier: Modifier = Modifier,
    onOpenHistory: () -> Unit = {},
    onOpenBlame: () -> Unit = {},
    onEdit: () -> Unit = {},
    onToggleSource: () -> Unit = {},
    lines: IntRange? = null,
    onOpenRepo: (() -> Unit)? = null,
) {
    val colors = Soft.colors
    val content = state.content
    var finding by rememberSaveable { mutableStateOf(false) }
    var findQuery by rememberSaveable { mutableStateOf("") }
    var findCurrent by rememberSaveable { mutableIntStateOf(0) }
    val markdown = CodeHighlighter.isMarkdown(state.target.path)
    Column(modifier.fillMaxSize().background(colors.ground).sideSafeArea(), horizontalAlignment = Alignment.CenterHorizontally) {
        SoftHeader(
            onBack = onBack,
            backDescription = stringResource(R.string.navigate_up),
            actions = {
                if (content is Loadable.Loaded && content.value is FileContent.Text) {
                    if (state.canEdit) {
                        SoftIconButton(onClick = onEdit) {
                            Icon(Icons.Outlined.Edit, contentDescription = stringResource(R.string.file_edit), tint = Soft.colors.ink)
                        }
                    }
                    SoftIconButton(
                        onClick = {
                            finding = !finding
                            findQuery = ""
                        },
                    ) {
                        Icon(Icons.Outlined.Search, contentDescription = stringResource(R.string.file_find), tint = Soft.colors.ink)
                    }
                    SoftIconButton(onClick = { onCopy(content.value.text) }) {
                        Icon(Icons.Outlined.ContentCopy, contentDescription = stringResource(R.string.file_copy), tint = Soft.colors.ink)
                    }
                }
                ShareLinkButton(state.webUrl, state.target.name)
                SoftIconButton(onClick = { onOpenInBrowser(state.webUrl) }) {
                    Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = stringResource(R.string.repo_open_on_forge, state.target.id.forge.displayName), tint = Soft.colors.ink)
                }
            },
        ) {
            Column {
                Text(state.target.name, style = Soft.type.name, color = Soft.colors.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (onOpenRepo != null) {
                    HeaderRepoLink(state.target.id.fullName, onClick = onOpenRepo)
                    Text(state.target.path, style = Soft.type.meta, color = Soft.colors.inkMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                } else {
                    Text(
                        "${state.target.id.fullName} · ${state.target.path}",
                        style = Soft.type.meta,
                        color = Soft.colors.inkMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                FlowRow(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (state.notebook != null && lines == null && !finding) {
                        SoftTonalButton(stringResource(if (state.showSource) R.string.notebook_show_rendered else R.string.notebook_show_source), onClick = onToggleSource)
                    } else if (markdown && lines == null && !finding && content is Loadable.Loaded && content.value is FileContent.Text) {
                        SoftTonalButton(stringResource(if (state.showSource) R.string.file_show_rendered else R.string.file_show_source), onClick = onToggleSource)
                    }
                    if (state.hasHistory) SoftTonalButton(stringResource(R.string.history_open), onClick = onOpenHistory)
                    if (state.canBlame && content is Loadable.Loaded && content.value is FileContent.Text) {
                        SoftTonalButton(stringResource(R.string.blame_open), onClick = onOpenBlame)
                    }
                }
            }
        }
        val text = ((content as? Loadable.Loaded)?.value as? FileContent.Text)?.text
        val shownLines = remember(text) { text?.let { CodeHighlighter.lines(AnnotatedString(it)) }.orEmpty() }
        val matches = remember(shownLines, findQuery, finding) { if (finding) findMatches(shownLines, findQuery) else emptyList() }
        val current = matches.getOrNull(findCurrent.coerceIn(0, (matches.size - 1).coerceAtLeast(0)))
        if (finding && text != null) {
            FindBar(
                query = findQuery,
                onQueryChange = {
                    findQuery = it
                    findCurrent = 0
                },
                found = matches.size,
                current = matches.indexOf(current).coerceAtLeast(0),
                onStep = { step -> if (matches.isNotEmpty()) findCurrent = Math.floorMod(matches.indexOf(current) + step, matches.size) },
                onClose = {
                    finding = false
                    findQuery = ""
                },
            )
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (content) {
                Loadable.Idle, Loadable.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = colors.accent, trackColor = colors.surface)
                }
                is Loadable.Failed -> if (content.error is ForgeError.Http && content.error.status == 413) {
                    SoftNotice(
                        stringResource(R.string.file_too_large_title),
                        stringResource(R.string.file_too_large_body),
                        action = stringResource(R.string.repo_open_on_forge, state.target.id.forge.displayName),
                        onAction = { onOpenInBrowser(state.webUrl) },
                    )
                } else {
                    SoftNotice(
                        stringResource(R.string.file_error_title),
                        stringResource(if (content.error == ForgeError.Network) R.string.trending_error_offline else R.string.sign_in_error_unknown),
                        action = stringResource(R.string.retry),
                        onAction = onRetry,
                    )
                }
                is Loadable.Loaded -> when (val file = content.value) {
                    is FileContent.Picture -> Box(Modifier.fillMaxSize().padding(bottom = listBottomPadding())) {
                        ZoomablePicture(
                            file.url, state.target.name,
                            onOpenInBrowser = { onOpenInBrowser(state.webUrl) },
                            browserLabel = stringResource(R.string.repo_open_on_forge, state.target.id.forge.displayName),
                        )
                    }
                    FileContent.Binary -> SoftNotice(
                        stringResource(R.string.file_binary_title),
                        stringResource(R.string.file_binary_body),
                        action = stringResource(R.string.repo_open_on_forge, state.target.id.forge.displayName),
                        onAction = { onOpenInBrowser(state.webUrl) },
                    )
                    is FileContent.Text -> if (finding) {
                        CodeFile(file.text, state.target.path, lines, matches, current)
                    } else if (state.notebook != null && !state.showSource && lines == null) {
                        NotebookFile(state.notebook, state.readmeContext, onLinkClick)
                    } else if (markdown && !state.showSource && lines == null) {
                        MarkdownFile(file.text, state, onLinkClick)
                    } else {
                        CodeFile(file.text, state.target.path, lines)
                    }
                }
            }
        }
    }
}

@Composable
private fun MarkdownFile(text: String, state: FileUiState, onLinkClick: (String) -> Unit) {
    val colors = Soft.colors
    val parsed = rememberReadmeState(text, state.readmeContext, colors.isDark)
    if (parsed == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = colors.accent, trackColor = colors.surface) }
    } else {
        val scroll = rememberScrollState()
        val scroller = rememberMarkdownScroller(scroll)
        Column(
            Modifier.fillMaxSize().markdownViewport(scroller).verticalScroll(scroll).padding(bottom = listBottomPadding()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CompositionLocalProvider(LocalMarkdownScroller provides scroller) {
                ForgelineMarkdown(parsed, onLinkClick, Modifier.widthIn(max = SoftTokens.MaxReadingWidth).padding(horizontal = 20.dp, vertical = 16.dp), selectable = true)
            }
        }
    }
}

@Composable
internal fun CodeFile(text: String, path: String, linked: IntRange? = null, matches: List<FindMatch> = emptyList(), current: FindMatch? = null) {
    val colors = currentCodeColors
    val darkTheme = colors.isDark
    val highlighted by produceState<List<AnnotatedString>?>(initialValue = null, text, path, darkTheme) {
        value = withContext(Dispatchers.Default) { CodeHighlighter.lines(CodeHighlighter.highlight(text, path, darkTheme)) }
    }
    val lines = highlighted ?: remember(text) { CodeHighlighter.lines(AnnotatedString(text)) }
    val code = Soft.type.code
    val gutter = lineNumberWidth(lines.size, code, floor = (lines.size.toString().length * 9 + 8).dp) + 12.dp
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = linked?.let { (it.first - 3).coerceIn(0, (lines.size - 1).coerceAtLeast(0)) } ?: 0)
    LaunchedEffect(current) { current?.let { listState.animateScrollToItem((it.line - 3).coerceAtLeast(0)) } }
    val byLine = remember(matches) { matches.groupBy { it.line } }
    SelectionContainer {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().background(colors.ground).testTag(if (highlighted != null) CODE_HIGHLIGHTED_TAG else CODE_PLAIN_TAG),
            contentPadding = PaddingValues(top = 12.dp, bottom = listBottomPadding()),
        ) {
            itemsIndexed(lines) { index, line ->
                val marked = linked != null && index + 1 in linked
                val mark = if (marked) Modifier.background(colors.accentSoft).testTag(CODE_LINKED_LINE_TAG) else Modifier
                Row(Modifier.fillMaxWidth().then(mark).padding(start = 4.dp, end = 16.dp)) {
                    DisableSelection {
                        Text(
                            "${index + 1}",
                            modifier = Modifier.width(gutter).padding(end = 12.dp),
                            style = code,
                            color = colors.inkMuted,
                            textAlign = TextAlign.End,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                    val found = byLine[index]
                    Text(if (found == null) line else line.marking(found, current, colors.accentSoft, colors.accent.copy(alpha = 0.45f)), style = code, color = colors.ink)
                }
            }
        }
    }
}
