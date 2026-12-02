package fr.arthurbrugiere.forgeline.core.model

import java.time.Instant

enum class FileChange { ADDED, MODIFIED, REMOVED, RENAMED }

data class ChangedFile(
    val path: String,
    val previousPath: String?,
    val change: FileChange,
    val additions: Int,
    val deletions: Int,
    val patch: String?,
)

data class ChangedFiles(val files: List<ChangedFile>, val nextPage: Int?)

enum class DiffLineKind { CONTEXT, ADDED, REMOVED }

data class DiffLine(val kind: DiffLineKind, val text: String, val oldNumber: Int?, val newNumber: Int?)

data class DiffHunk(val header: String, val lines: List<DiffLine>)

private val hunkHeader = Regex("""^@@ -(\d+)(?:,\d+)? \+(\d+)(?:,\d+)? @@""")

fun parsePatch(patch: String): List<DiffHunk> {
    val hunks = mutableListOf<DiffHunk>()
    var header: String? = null
    var lines = mutableListOf<DiffLine>()
    var old = 0
    var new = 0
    fun close() {
        header?.let { hunks += DiffHunk(it, lines) }
        lines = mutableListOf()
    }
    patch.lineSequence().forEach { line ->
        val start = hunkHeader.find(line)
        when {
            start != null -> {
                close()
                header = line
                old = start.groupValues[1].toInt()
                new = start.groupValues[2].toInt()
            }
            header == null || line.startsWith("\\") -> Unit
            line.startsWith("+") -> lines += DiffLine(DiffLineKind.ADDED, line.drop(1), null, new++)
            line.startsWith("-") -> lines += DiffLine(DiffLineKind.REMOVED, line.drop(1), old++, null)
            else -> lines += DiffLine(DiffLineKind.CONTEXT, line.removePrefix(" "), old++, new++)
        }
    }
    close()
    return hunks.map { hunk ->
        val last = hunk.lines.lastOrNull()
        if (patch.endsWith("\n") && hunk === hunks.last() && last?.kind == DiffLineKind.CONTEXT && last.text.isEmpty()) hunk.copy(lines = hunk.lines.dropLast(1)) else hunk
    }
}

fun countChanges(patch: String): Pair<Int, Int> {
    var added = 0
    var removed = 0
    var inHunk = false
    patch.lineSequence().forEach { line ->
        when {
            line.startsWith("@@") -> inHunk = true
            !inHunk -> Unit
            line.startsWith("+") -> added++
            line.startsWith("-") -> removed++
        }
    }
    return added to removed
}

private val diffStart = Regex("""^diff --git "?a/(.*?)"? "?b/(.*?)"?$""")

fun parseUnifiedDiff(text: String): List<ChangedFile> {
    val files = mutableListOf<ChangedFile>()
    var oldPath: String? = null
    var newPath: String? = null
    var change = FileChange.MODIFIED
    var patch: StringBuilder? = null
    var started = false
    fun close() {
        if (!started) return
        val body = patch?.toString()
        val (added, removed) = body?.let(::countChanges) ?: (0 to 0)
        val path = (if (change == FileChange.REMOVED) oldPath else newPath) ?: oldPath ?: return
        files += ChangedFile(path, oldPath.takeIf { change == FileChange.RENAMED }, change, added, removed, body)
    }
    text.lineSequence().forEach { line ->
        val start = if (line.startsWith("diff --git ")) diffStart.find(line) else null
        when {
            line.startsWith("diff --git ") -> {
                close()
                started = true
                oldPath = start?.groupValues?.get(1)
                newPath = start?.groupValues?.get(2)
                change = FileChange.MODIFIED
                patch = null
            }
            !started -> Unit
            patch != null -> patch.append(line).append('\n')
            line.startsWith("@@") -> patch = StringBuilder(line).append('\n')
            line.startsWith("new file mode") -> change = FileChange.ADDED
            line.startsWith("deleted file mode") -> change = FileChange.REMOVED
            line.startsWith("rename from ") -> { change = FileChange.RENAMED; oldPath = line.removePrefix("rename from ") }
            line.startsWith("rename to ") -> newPath = line.removePrefix("rename to ")
        }
    }
    close()
    return files
}

data class Commit(
    val sha: String,
    val message: String,
    val authorName: String?,
    val author: ForgeUser?,
    val date: Instant?,
    val coAuthorAccounts: Map<String, CommitAccount> = emptyMap(),
) {
    val title: String get() = message.lineSequence().firstOrNull().orEmpty()

    val description: String? get() = message.substringAfter('\n', "").trim().ifEmpty { null }

    val shortSha: String get() = sha.take(7)

    val coAuthors: List<CoAuthor>
        get() = message.lineSequence()
            .mapNotNull { CO_AUTHORED_BY.matchEntire(it.trim()) }
            .map { match ->
                val email = match.groupValues[2].trim().ifEmpty { null }
                CoAuthor(match.groupValues[1].trim(), email, email?.let { coAuthorAccounts[it.lowercase()] ?: noReplyAccount(it) })
            }
            .filter { it.name.isNotEmpty() && !it.name.equals(authorName, ignoreCase = true) && !(it.login != null && it.login.equals(author?.login, ignoreCase = true)) }
            .distinctBy { it.label.lowercase() }
            .toList()
}

data class CommitAccount(val login: String?, val avatarUrl: String?)

data class CoAuthor(val name: String, val email: String?, val account: CommitAccount? = null) {
    val login: String? get() = account?.login

    val label: String get() = login ?: name

    val avatarUrl: String? get() = account?.avatarUrl
}

private val CO_AUTHORED_BY = Regex("""(?i)co-authored-by:\s*([^<]*?)\s*(?:<([^>]*)>)?""")

private val GITHUB_NO_REPLY = Regex("""(?i)(?:(\d+)\+)?([a-z0-9-]+(?:\[bot])?)@users\.noreply\.github\.com""")

private val GITLAB_NO_REPLY = Regex("""(?i)\d+-([^@]+)@users\.noreply\..+""")
private val FORGEJO_NO_REPLY = Regex("""(?i)([^@]+)@noreply\..+""")

internal fun noReplyAccount(email: String): CommitAccount? {
    GITHUB_NO_REPLY.matchEntire(email)?.let { match ->
        val (id, login) = match.destructured
        return CommitAccount(login, if (id.isNotEmpty()) "https://avatars.githubusercontent.com/u/$id" else "https://avatars.githubusercontent.com/$login".takeUnless { login.endsWith("[bot]") })
    }
    GITLAB_NO_REPLY.matchEntire(email)?.let { return CommitAccount(it.groupValues[1], null) }
    FORGEJO_NO_REPLY.matchEntire(email)?.let { return CommitAccount(it.groupValues[1], null) }
    return null
}

data class CommitDetails(val commit: Commit, val files: List<ChangedFile>)

data class CommitPage(val commits: List<Commit>, val nextPage: Int?)

data class Comparison(val commits: List<Commit>, val files: List<ChangedFile>?, val aheadBy: Int, val behindBy: Int?)

data class BlameRange(val startLine: Int, val endLine: Int, val commit: Commit)

enum class CheckState { PENDING, SUCCESS, FAILURE, SKIPPED }

fun Iterable<CheckState>.overall(): CheckState? {
    val states = toSet()
    return when {
        states.isEmpty() -> null
        CheckState.FAILURE in states -> CheckState.FAILURE
        CheckState.PENDING in states -> CheckState.PENDING
        CheckState.SUCCESS in states -> CheckState.SUCCESS
        else -> CheckState.SKIPPED
    }
}

data class Check(val name: String, val state: CheckState, val description: String?, val url: String?, val runId: Long? = null, val checkId: Long? = null)

data class CheckReport(
    val name: String,
    val state: CheckState,
    val app: String?,
    val title: String?,
    val summary: String?,
    val text: String?,
    val completedAt: Instant?,
    val detailsUrl: String?,
    val url: String?,
)

fun List<Check>.overall(): CheckState? = when {
    isEmpty() -> null
    any { it.state == CheckState.FAILURE } -> CheckState.FAILURE
    any { it.state == CheckState.PENDING } -> CheckState.PENDING
    all { it.state == CheckState.SKIPPED } -> CheckState.SKIPPED
    else -> CheckState.SUCCESS
}

enum class MergeMethod { MERGE, SQUASH, REBASE }

data class MergeInfo(
    val mergeable: Boolean?,
    val canMerge: Boolean,
    val methods: List<MergeMethod>,
    val deleteBranch: Boolean? = null,
    val canMergeWhenChecksPass: Boolean = false,
    val mergesWhenChecksPass: Boolean = false,
    val behind: Boolean = false,
    val blockers: List<MergeBlocker> = emptyList(),
    val deletedBranch: DeletedBranch? = null,
    val canRevert: Boolean = false,
)

data class DeletedBranch(val name: String, val sha: String)

enum class MergeBlocker {
    CONFLICTS,

    CHECKS,

    REVIEWS,

    CHANGES_REQUESTED,

    THREADS,

    BEHIND,

    OTHER,
}

enum class ReviewVerdict { COMMENT, APPROVE, REQUEST_CHANGES }

data class LineComment(
    val path: String,
    val oldLine: Int?,
    val newLine: Int?,
    val body: String,
    val previousPath: String? = null,
    val startOldLine: Int? = null,
    val startNewLine: Int? = null,
    val onFile: Boolean = false,
) {
    val onOldSide: Boolean get() = newLine == null

    val isRange: Boolean get() = !onFile && (startOldLine != null || startNewLine != null)

    val startsOnOldSide: Boolean get() = startNewLine == null
}

data class NewPullRequest(val title: String, val body: String, val head: String, val base: String, val draft: Boolean = false)

data class ReviewThread(
    val id: String,
    val path: String,
    val line: Int?,
    val onOldSide: Boolean,
    val hunk: String?,
    val comments: List<ThreadComment>,
    val resolved: Boolean,
    val canResolve: Boolean,
    val outdated: Boolean = false,
    val startLine: Int? = null,
    val reviewId: Long? = null,
) {
    val suggestedOver: List<DiffLine>
        get() {
            val last = line ?: return emptyList()
            if (onOldSide || outdated) return emptyList()
            val first = startLine ?: last
            val lines = hunk?.let { parsePatch(it).lastOrNull()?.lines }.orEmpty().filter { it.kind != DiffLineKind.REMOVED && it.newNumber in first..last }
            return lines.takeIf { it.size == last - first + 1 }.orEmpty()
        }
}

data class Suggesting(val text: String, val suggestions: List<List<String>>)

private val suggestionFence = Regex("""^ {0,3}(`{3,}|~{3,})\s*suggestion(:-\d+\+\d+)?\s*$""")

fun splitSuggestions(body: String): Suggesting {
    val lines = body.lines()
    val kept = mutableListOf<String>()
    val suggestions = mutableListOf<List<String>>()
    var i = 0
    while (i < lines.size) {
        val fence = suggestionFence.find(lines[i])?.groupValues?.get(1)
        val end = fence?.let { open -> (i + 1 until lines.size).firstOrNull { lines[it].trim().let { line -> line.startsWith(open) && line.all { c -> c == open[0] } } } }
        if (fence == null || end == null) {
            kept += lines[i++]
            continue
        }
        suggestions += lines.subList(i + 1, end)
        i = end + 1
    }
    return Suggesting(kept.joinToString("\n").trim(), suggestions)
}

fun replaceLines(text: String, first: Int, expected: List<String>, replacement: List<String>): String? {
    val crlf = text.contains("\r\n")
    val breaks = if (crlf) "\r\n" else "\n"
    val lines = text.removeSuffix("\n").removeSuffix("\r").split("\n").map { it.removeSuffix("\r") }
    val start = first - 1
    if (start < 0 || expected.isEmpty() || start + expected.size > lines.size) return null
    if (lines.subList(start, start + expected.size) != expected) return null
    val joined = (lines.subList(0, start) + replacement + lines.subList(start + expected.size, lines.size)).joinToString(breaks)
    return if (text.endsWith("\n")) joined + breaks else joined
}

data class ThreadComment(
    val id: Long,
    val author: ForgeUser?,
    val body: String,
    val createdAt: Instant?,
    val suggestions: List<KeptSuggestion> = emptyList(),
    val reactions: Map<Reaction, Int> = emptyMap(),
)

data class KeptSuggestion(val id: Long, val firstLine: Int, val over: List<String>, val lines: List<String>, val appliable: Boolean, val applied: Boolean)
