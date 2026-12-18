package fr.arthurbrugiere.forgeline.core.model

import com.github.difflib.DiffUtils
import com.github.difflib.patch.DeltaType

data class DiffGap(val oldStart: Int, val newStart: Int, val count: Int?) {
    val isTail: Boolean get() = count == null

    fun lines(source: List<String>): List<DiffLine> {
        val from = (newStart - 1).coerceIn(0, source.size)
        val until = count?.let { (from + it).coerceAtMost(source.size) } ?: source.size
        return source.subList(from, until).mapIndexed { index, text -> DiffLine(DiffLineKind.CONTEXT, text, oldStart + index, newStart + index) }
    }
}

private val hunkStarts = Regex("""^@@ -(\d+)(?:,\d+)? \+(\d+)(?:,\d+)? @@""")

fun diffGaps(hunks: List<DiffHunk>, change: FileChange): List<DiffGap?> {
    if (hunks.isEmpty()) return emptyList()
    var oldNext = 1
    var newNext = 1
    val gaps = hunks.map { hunk ->
        val starts = hunkStarts.find(hunk.header)
        val oldStart = starts?.groupValues?.get(1)?.toInt() ?: oldNext
        val newStart = starts?.groupValues?.get(2)?.toInt() ?: newNext
        val hidden = newStart - newNext
        val gap = DiffGap(oldNext, newNext, hidden).takeIf { hidden > 0 && starts != null }
        oldNext = oldStart + hunk.lines.count { it.kind != DiffLineKind.ADDED }
        newNext = newStart + hunk.lines.count { it.kind != DiffLineKind.REMOVED }
        gap
    }
    val tail = DiffGap(oldNext, newNext, null).takeIf { change == FileChange.MODIFIED || change == FileChange.RENAMED }
    return gaps + tail
}

private val wordTokens = Regex("""\w+|\s+|[^\w\s]""")

fun wordChanges(lines: List<DiffLine>): Map<Int, List<IntRange>> {
    val marks = mutableMapOf<Int, List<IntRange>>()
    var index = 0
    while (index < lines.size) {
        if (lines[index].kind != DiffLineKind.REMOVED) {
            index++
            continue
        }
        val removed = generateSequence(index) { it + 1 }.takeWhile { it < lines.size && lines[it].kind == DiffLineKind.REMOVED }.toList()
        val added = generateSequence(removed.last() + 1) { it + 1 }.takeWhile { it < lines.size && lines[it].kind == DiffLineKind.ADDED }.toList()
        removed.zip(added).forEach { (old, new) ->
            val (oldMarks, newMarks) = changedWords(lines[old].text, lines[new].text) ?: return@forEach
            if (oldMarks.isNotEmpty()) marks[old] = oldMarks
            if (newMarks.isNotEmpty()) marks[new] = newMarks
        }
        index = (added.lastOrNull() ?: removed.last()) + 1
    }
    return marks
}

private fun changedWords(old: String, new: String): Pair<List<IntRange>, List<IntRange>>? {
    val oldTokens = wordTokens.findAll(old).toList()
    val newTokens = wordTokens.findAll(new).toList()
    val deltas = DiffUtils.diff(oldTokens.map { it.value }, newTokens.map { it.value }).deltas
    val changed = deltas.filter { it.type != DeltaType.EQUAL }
    val kept = oldTokens.size - changed.sumOf { it.source.size() }
    if (changed.isEmpty() || kept == 0) return null
    fun ranges(tokens: List<MatchResult>, spans: List<Pair<Int, Int>>): List<IntRange> = spans.filter { (_, size) -> size > 0 }.map { (at, size) ->
        tokens[at].range.first..tokens[at + size - 1].range.last
    }
    return ranges(oldTokens, changed.map { it.source.position to it.source.size() }) to ranges(newTokens, changed.map { it.target.position to it.target.size() })
}
