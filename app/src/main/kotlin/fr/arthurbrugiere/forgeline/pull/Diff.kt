package fr.arthurbrugiere.forgeline.pull

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddComment
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.CheckBoxOutlineBlank
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.arthurbrugiere.forgeline.R
import fr.arthurbrugiere.forgeline.core.markdown.CodeHighlighter
import fr.arthurbrugiere.forgeline.core.model.DiffLine
import fr.arthurbrugiere.forgeline.core.model.DiffLineKind
import fr.arthurbrugiere.forgeline.core.model.FileChange
import fr.arthurbrugiere.forgeline.core.model.LineComment
import fr.arthurbrugiere.forgeline.core.model.ReviewThread
import fr.arthurbrugiere.forgeline.core.ui.soft.Soft
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftIconButton
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTag
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTokens
import fr.arthurbrugiere.forgeline.ui.lineNumberWidth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal fun fileItemIndex(files: List<FileDiff>, isExpanded: (FileDiff) -> Boolean, path: String): Int? {
    var at = 0
    for (diff in files) {
        if (diff.file.path == path) return at
        at += 1
        if (!isExpanded(diff)) continue
        if (diff.hunks.isEmpty()) at += 1
        at += diff.hunks.sumOf { 1 + it.lines.size }
        at += diff.gaps.count { it != null }
    }
    return null
}

internal fun LazyListScope.fileDiffItems(
    files: List<FileDiff>,
    isExpanded: (FileDiff) -> Boolean,
    onToggle: (String) -> Unit,
    onLineClick: ((String, DiffLine) -> Unit)? = null,
    comments: List<LineComment> = emptyList(),
    onRemoveComment: (LineComment) -> Unit = {},
    onEditComment: ((LineComment) -> Unit)? = null,
    threads: List<ReviewThread> = emptyList(),
    onFileRemark: ((String) -> Unit)? = null,
    viewed: Set<String> = emptySet(),
    onToggleViewed: ((String) -> Unit)? = null,
    context: DiffContext = DiffContext(),
) {
    files.forEachIndexed { index, diff ->
        val expanded = isExpanded(diff)
        item(key = "file-$index", contentType = "file") {
            Column(Modifier.widthIn(max = SoftTokens.MaxReadingWidth).fillMaxWidth()) {
                FileHeading(
                    diff, expanded, onToggle = { onToggle(diff.file.path) },
                    onRemark = onFileRemark?.let { remark -> { remark(diff.file.path) } },
                    viewed = diff.file.path in viewed,
                    onToggleViewed = onToggleViewed?.let { toggle -> { toggle(diff.file.path) } },
                )
                threads.filter { it.path == diff.file.path && it.line == null }.forEach { ExistingThread(it) }
                comments.filter { it.onFile && it.path == diff.file.path }.forEach { remark ->
                    PendingRemark(remark, onRemove = { onRemoveComment(remark) }, onEdit = onEditComment?.let { edit -> { edit(remark) } })
                }
            }
        }
        if (!expanded) return@forEachIndexed
        if (diff.hunks.isEmpty()) {
            item(key = "file-$index-none", contentType = "none") {
                Text(
                    stringResource(R.string.changes_not_shown),
                    style = Soft.type.secondary,
                    color = Soft.colors.inkMuted,
                    modifier = Modifier.widthIn(max = SoftTokens.MaxReadingWidth).fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                )
            }
        }
        val remarks = comments.filter { it.path == diff.file.path }
        val said = threads.filter { it.path == diff.file.path && it.line != null && !it.outdated }
        val largest = diff.hunks.maxOfOrNull { hunk -> hunk.lines.maxOfOrNull { it.largestNumber } ?: 0 } ?: 0
        diff.hunks.forEachIndexed { hunkIndex, hunk ->
            gapItem(diff, index, hunkIndex, largest, context)
            item(key = "file-$index-hunk-$hunkIndex", contentType = "hunk") {
                Text(
                    hunk.header,
                    style = Soft.type.gutter,
                    color = Soft.colors.inkMuted,
                    maxLines = 1,
                    modifier = Modifier.widthIn(max = SoftTokens.MaxReadingWidth).fillMaxWidth().background(Soft.colors.surface).padding(horizontal = 12.dp, vertical = 4.dp),
                )
            }
            itemsIndexed(hunk.lines, key = { lineIndex, _ -> "file-$index-hunk-$hunkIndex-line-$lineIndex" }, contentType = { _, _ -> "line" }) { lineIndex, line ->
                val coloring = context.coloring
                if (coloring != null) LaunchedEffect(diff) { coloring.load(diff) }
                Column(Modifier.widthIn(max = SoftTokens.MaxReadingWidth).fillMaxWidth()) {
                    LineRow(
                        line,
                        largest,
                        onClick = onLineClick?.let { click -> { click(diff.file.path, line) } },
                        text = coloring?.line(diff, hunkIndex, lineIndex),
                    )
                    said.filter { it.line == (if (it.onOldSide) line.oldNumber else line.newNumber) }.forEach { ExistingThread(it) }
                    remarks.filter { it.oldLine == line.oldNumber && it.newLine == line.newNumber }.forEach { remark ->
                        PendingRemark(remark, onRemove = { onRemoveComment(remark) }, onEdit = onEditComment?.let { edit -> { edit(remark) } })
                    }
                }
            }
        }
        if (diff.hunks.isNotEmpty()) gapItem(diff, index, diff.hunks.size, largest, context)
    }
}

class DiffContext(
    val revealedLines: (FileDiff, Int) -> List<DiffLine>? = { _, _ -> null },
    val revealing: Set<GapKey> = emptySet(),
    val onReveal: ((String, Int) -> Unit)? = null,
    val coloring: DiffColoring? = null,
)

private fun LazyListScope.gapItem(diff: FileDiff, index: Int, gap: Int, largest: Int, context: DiffContext) {
    val hidden = diff.gaps.getOrNull(gap) ?: return
    item(key = "file-$index-gap-$gap", contentType = "gap") {
        Column(Modifier.widthIn(max = SoftTokens.MaxReadingWidth).fillMaxWidth()) {
            val revealed = context.revealedLines(diff, gap)
            if (revealed != null) {
                val colored = context.coloring?.let { coloring ->
                    val read by produceState<List<AnnotatedString>?>(null, revealed, coloring) { value = coloring.color(diff.file.path, revealed) }
                    read
                }
                revealed.forEachIndexed { at, line -> LineRow(line, maxOf(largest, line.largestNumber), onClick = null, text = colored?.getOrNull(at)) }
                return@Column
            }
            val onReveal = context.onReveal ?: return@Column
            val loading = GapKey(diff.file.path, gap) in context.revealing
            val count = hidden.count
            Text(
                when {
                    loading -> stringResource(R.string.changes_gap_loading)
                    count == null -> stringResource(R.string.changes_gap_rest)
                    else -> pluralStringResource(R.plurals.changes_gap_show, count, count)
                },
                style = Soft.type.gutter,
                color = Soft.colors.inkMuted,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Soft.colors.surface)
                    .clickable(enabled = !loading, role = Role.Button) { onReveal(diff.file.path, gap) }
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 12.dp, vertical = 14.dp)
                    .testTag(GAP_TAG),
            )
        }
    }
}

const val GAP_TAG = "diff-gap"

class DiffColoring(private val darkTheme: Boolean, private val mark: SpanStyle) {
    private val colored = mutableStateMapOf<String, List<List<AnnotatedString>>>()
    private val started = mutableSetOf<String>()

    fun line(diff: FileDiff, hunk: Int, line: Int): AnnotatedString? = colored[diff.file.path]?.getOrNull(hunk)?.getOrNull(line)

    suspend fun load(diff: FileDiff) {
        val key = diff.file.path
        if (!started.add(key)) return
        colored[key] = withContext(Dispatchers.Default) {
            diff.hunks.mapIndexed { at, hunk -> colorHunk(hunk.lines, diff.wordMarks.getOrNull(at).orEmpty(), key, darkTheme, mark) }
        }
    }

    suspend fun color(path: String, lines: List<DiffLine>): List<AnnotatedString> = withContext(Dispatchers.Default) {
        colorHunk(lines, emptyMap(), path, darkTheme, mark)
    }
}

internal fun colorHunk(lines: List<DiffLine>, marks: Map<Int, List<IntRange>>, path: String, darkTheme: Boolean, mark: SpanStyle): List<AnnotatedString> {
    fun side(keep: (DiffLine) -> Boolean): Iterator<AnnotatedString> {
        val text = lines.filter(keep).joinToString("\n") { it.text }
        return CodeHighlighter.lines(CodeHighlighter.highlight(text, path, darkTheme)).iterator()
    }
    val newSide = side { it.kind != DiffLineKind.REMOVED }
    val oldSide = side { it.kind != DiffLineKind.ADDED }
    return lines.mapIndexed { at, line ->
        val highlighted = when (line.kind) {
            DiffLineKind.ADDED -> newSide.nextOrNull()
            DiffLineKind.REMOVED -> oldSide.nextOrNull()
            DiffLineKind.CONTEXT -> newSide.nextOrNull().also { oldSide.nextOrNull() }
        }?.takeIf { it.text == line.text } ?: AnnotatedString(line.text)
        val changed = marks[at] ?: return@mapIndexed highlighted
        buildAnnotatedString {
            append(highlighted)
            changed.forEach { range -> addStyle(mark, range.first.coerceAtMost(length), (range.last + 1).coerceAtMost(length)) }
        }
    }
}

private fun <T> Iterator<T>.nextOrNull(): T? = if (hasNext()) next() else null

@Composable
private fun FileHeading(
    diff: FileDiff,
    expanded: Boolean,
    onToggle: () -> Unit,
    onRemark: (() -> Unit)? = null,
    viewed: Boolean = false,
    onToggleViewed: (() -> Unit)? = null,
) {
    val colors = Soft.colors
    val file = diff.file
    val state = stringResource(if (expanded) R.string.changes_file_shown else R.string.changes_file_folded)
    Row(
        Modifier
            .widthIn(max = SoftTokens.MaxReadingWidth)
            .fillMaxWidth()
            .padding(top = 12.dp)
            .clickable(role = Role.Button, onClick = onToggle)
            .heightIn(min = 48.dp)
            .padding(start = 16.dp, end = 12.dp, top = 6.dp, bottom = 6.dp)
            .semantics(mergeDescendants = true) {
                heading()
                stateDescription = state
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, contentDescription = null, tint = colors.inkMuted, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(file.path, style = Soft.type.code.copy(fontWeight = FontWeight.SemiBold), color = colors.ink)
            val note = when (file.change) {
                FileChange.ADDED -> stringResource(R.string.changes_file_added)
                FileChange.REMOVED -> stringResource(R.string.changes_file_removed)
                FileChange.RENAMED -> stringResource(R.string.changes_file_renamed, file.previousPath.orEmpty())
                FileChange.MODIFIED -> null
            }
            if (note != null) Text(note, style = Soft.type.meta, color = colors.inkMuted)
        }
        Spacer(Modifier.width(8.dp))
        val counts = spokenLineCounts(file.additions, file.deletions)
        Row(Modifier.clearAndSetSemantics { contentDescription = counts }, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (file.additions > 0) SoftTag("+${file.additions}", background = colors.fields[2])
            if (file.deletions > 0) SoftTag("−${file.deletions}", background = colors.fields[0])
        }
        if (onToggleViewed != null) {
            SoftIconButton(onClick = onToggleViewed) {
                Icon(
                    if (viewed) Icons.Outlined.CheckBox else Icons.Outlined.CheckBoxOutlineBlank,
                    contentDescription = stringResource(if (viewed) R.string.changes_file_viewed else R.string.changes_file_mark_viewed, file.path),
                    tint = if (viewed) colors.ink else colors.inkMuted,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        if (onRemark != null) {
            SoftIconButton(onClick = onRemark) {
                Icon(Icons.Outlined.AddComment, contentDescription = stringResource(R.string.changes_file_remark, file.path), tint = colors.inkMuted, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
internal fun LineRow(line: DiffLine, largest: Int, onClick: (() -> Unit)?, text: AnnotatedString? = null) {
    val colors = Soft.colors
    val number = Soft.type.gutter
    val numberWidth = lineNumberWidth(largest, number, floor = 34.dp)
    val spoken = stringResource(
        when (line.kind) {
            DiffLineKind.ADDED -> R.string.changes_line_added
            DiffLineKind.REMOVED -> R.string.changes_line_removed
            DiffLineKind.CONTEXT -> R.string.changes_line_same
        },
        line.newNumber ?: line.oldNumber ?: 0,
        line.text,
    )
    val remark = stringResource(R.string.changes_remark_on_line)
    Row(
        Modifier
            .fillMaxWidth()
            .background(
                when (line.kind) {
                    DiffLineKind.ADDED -> colors.fields[2]
                    DiffLineKind.REMOVED -> colors.fields[0]
                    DiffLineKind.CONTEXT -> colors.ground
                },
            )
            .then(if (onClick != null) Modifier.clickable(onClickLabel = remark, onClick = onClick) else Modifier)
            .padding(vertical = 1.dp)
            .clearAndSetSemantics { contentDescription = spoken },
    ) {
        Text(line.oldNumber?.toString().orEmpty(), style = number, color = colors.inkMuted, textAlign = TextAlign.End, maxLines = 1, softWrap = false, modifier = Modifier.width(numberWidth))
        Text(line.newNumber?.toString().orEmpty(), style = number, color = colors.inkMuted, textAlign = TextAlign.End, maxLines = 1, softWrap = false, modifier = Modifier.width(numberWidth))
        Text(
            when (line.kind) {
                DiffLineKind.ADDED -> "+"
                DiffLineKind.REMOVED -> "−"
                DiffLineKind.CONTEXT -> ""
            },
            style = Soft.type.codeDense,
            color = colors.ink,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(18.dp),
        )
        Text(
            text ?: AnnotatedString(line.text),
            style = Soft.type.codeDense,
            color = colors.ink,
            modifier = Modifier.weight(1f).padding(end = 8.dp),
        )
    }
}

@Composable
private fun ExistingThread(thread: ReviewThread) {
    val colors = Soft.colors
    val first = thread.comments.firstOrNull() ?: return
    val answers = thread.comments.size - 1
    Column(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp).clip(SoftTokens.TileCorner).background(colors.surface)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Text(
            listOfNotNull(
                first.author?.login,
                pluralStringResource(R.plurals.thread_answers, answers, answers).takeIf { answers > 0 },
                stringResource(R.string.thread_resolved).takeIf { thread.resolved },
            ).joinToString(" · "),
            style = Soft.type.meta,
            color = colors.inkMuted,
        )
        Text(first.body, style = Soft.type.secondary, color = colors.ink, maxLines = 4, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun PendingRemark(remark: LineComment, onRemove: () -> Unit, onEdit: (() -> Unit)? = null) {
    val colors = Soft.colors
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp).clip(SoftTokens.TileCorner).background(colors.surface).padding(start = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val editLabel = stringResource(R.string.changes_remark_edit)
        Column(
            Modifier
                .weight(1f)
                .then(if (onEdit != null) Modifier.clickable(onClickLabel = editLabel, role = Role.Button, onClick = onEdit) else Modifier)
                .padding(vertical = 10.dp),
        ) {
            Text(stringResource(R.string.changes_remark_pending), style = Soft.type.meta, color = colors.inkMuted)
            Text(remark.body, style = Soft.type.secondary, color = colors.ink)
        }
        SoftIconButton(onClick = onRemove) {
            Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.changes_remark_remove), tint = colors.inkMuted)
        }
    }
}

@Composable
internal fun spokenLineCounts(added: Int, removed: Int): String = stringResource(
    R.string.lines_changed_spoken,
    pluralStringResource(R.plurals.lines_added_spoken, added, added),
    pluralStringResource(R.plurals.lines_removed_spoken, removed, removed),
)

internal val DiffLine.largestNumber: Int get() = maxOf(oldNumber ?: 0, newNumber ?: 0)
