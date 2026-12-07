package fr.arthurbrugiere.forgeline.core.model

import java.time.Instant

enum class FeedKind(val shownByDefault: Boolean) {
    STARS(true),
    FORKS(true),
    NEW_REPOS(true),
    RELEASES(true),

    PRERELEASES(true),

    ANNOUNCEMENTS(true),
    ISSUES_OPENED(true),
    ISSUES_CLOSED(true),
    PRS_OPENED(true),
    PRS_CLOSED(true),
    COMMENTS(false),
    REVIEWS(false),
    PUSHES(false),
    BRANCHES(false),
    MEMBERS(false),
    ;

    companion object {
        val defaults: Set<FeedKind> = entries.filter { it.shownByDefault }.toSet()
    }
}

enum class IssueAction { OPENED, CLOSED, REOPENED }

enum class PullRequestAction { OPENED, CLOSED, MERGED, REOPENED }

sealed interface FeedAction {
    val kind: FeedKind

    data object Starred : FeedAction {
        override val kind = FeedKind.STARS
    }

    data class Forked(val fork: RepoId) : FeedAction {
        override val kind = FeedKind.FORKS
    }

    data class CreatedRepo(val description: String?) : FeedAction {
        override val kind = FeedKind.NEW_REPOS
    }

    data object MadePublic : FeedAction {
        override val kind = FeedKind.NEW_REPOS
    }

    data class Released(val tag: String, val name: String?, val prerelease: Boolean) : FeedAction {
        override val kind = if (prerelease) FeedKind.PRERELEASES else FeedKind.RELEASES
    }

    data class Announced(val number: Int, val title: String) : FeedAction {
        override val kind = FeedKind.ANNOUNCEMENTS
    }

    data class Issue(val action: IssueAction, val number: Int, val title: String) : FeedAction {
        override val kind = if (action == IssueAction.CLOSED) FeedKind.ISSUES_CLOSED else FeedKind.ISSUES_OPENED
    }

    data class PullRequest(val action: PullRequestAction, val number: Int, val title: String? = null) : FeedAction {
        override val kind = when (action) {
            PullRequestAction.CLOSED, PullRequestAction.MERGED -> FeedKind.PRS_CLOSED
            else -> FeedKind.PRS_OPENED
        }
    }

    data class Commented(val number: Int, val title: String?, val isPullRequest: Boolean) : FeedAction {
        override val kind = FeedKind.COMMENTS
    }

    data class Reviewed(val number: Int, val state: ReviewState) : FeedAction {
        override val kind = FeedKind.REVIEWS
    }

    data class Pushed(val branch: String) : FeedAction {
        override val kind = FeedKind.PUSHES
    }

    data class Branch(val name: String, val isTag: Boolean, val deleted: Boolean) : FeedAction {
        override val kind = FeedKind.BRANCHES
    }

    data class AddedMember(val login: String) : FeedAction {
        override val kind = FeedKind.MEMBERS
    }
}

data class FeedEvent(
    val id: String,
    val actor: ForgeUser,
    val repo: RepoId,
    val action: FeedAction,
    val createdAt: Instant,
)

data class RepoPreview(
    val description: String?,
    val language: String?,
    val stars: Int,
    val pushedAt: Instant? = null,
)

data class ReleaseRef(val repo: RepoId, val tag: String)

data class ReleasePreview(
    val summary: String?,
    val previousTag: String?,
    val imageUrl: String?,
    val logoUrl: String?,
    val reactions: Map<Reaction, Int> = emptyMap(),
)

data class ConversationPreview(
    val title: String?,
    val labels: List<Label> = emptyList(),
    val comments: Int? = null,
    val additions: Int? = null,
    val deletions: Int? = null,
    val changedFiles: Int? = null,
)

data class FeedPreviews(
    val repos: Map<RepoId, RepoPreview> = emptyMap(),
    val releases: Map<ReleaseRef, ReleasePreview> = emptyMap(),
    val conversations: Map<IssueRef, ConversationPreview> = emptyMap(),
)

enum class ReleaseJump { MAJOR, MINOR, PATCH }

fun releaseJump(tag: String, previous: String?): ReleaseJump? {
    val now = versionNumbers(tag) ?: return null
    val before = previous?.let(::versionNumbers) ?: return null
    val index = (0 until maxOf(now.size, before.size)).firstOrNull { now.getOrElse(it) { 0 } != before.getOrElse(it) { 0 } } ?: return null
    val initialDevelopment = now.first() == 0L && before.first() == 0L
    return when (if (initialDevelopment) index - 1 else index) {
        0 -> ReleaseJump.MAJOR
        1 -> ReleaseJump.MINOR
        else -> ReleaseJump.PATCH
    }
}

private val versionCore = Regex("""(\d+(?:\.\d+)*)""")

private fun versionNumbers(tag: String): List<Long>? =
    versionCore.find(tag)?.value?.split('.')?.take(3)?.map { it.toLongOrNull() ?: return null }

private val markdownImage = Regex("""!\[([^\]]*)]\((https://[^)\s]+)[^)]*\)""")
private val htmlImage = Regex("""<img\b[^>]*>""", RegexOption.IGNORE_CASE)

private val badgeHosts = setOf("img.shields.io", "badgen.net", "badge.fury.io")
private val iconHosts = setOf("cdn.simpleicons.org", "simpleicons.org", "avatars.githubusercontent.com", "img.buymeacoffee.com", "storage.ko-fi.com")
private val decorativeAlt = Regex(
    """\b(logo|icon|badge|avatar|qr|sponsors?|donate|donations?|patreon|ko-?fi|paypal|liberapay|open ?collective|boosty|buy ?me ?a ?coffee)\b""",
    RegexOption.IGNORE_CASE,
)
private const val SMALLEST_PREVIEW_SIDE = 160

private class NotesImage(val at: Int, val url: String, val alt: String, val width: Int?, val height: Int?)

private fun htmlAttribute(tag: String, name: String): String? =
    Regex("""\s$name\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>"']+))""", RegexOption.IGNORE_CASE).find(tag)
        ?.groupValues?.drop(1)?.firstOrNull { it.isNotEmpty() }

private fun pixels(value: String?): Int? =
    value?.trim()?.takeUnless { it.endsWith("%") }?.let { Regex("""^\d+""").find(it)?.value?.toIntOrNull() }

private fun notesImages(markdown: String): List<NotesImage> {
    val fromMarkdown = markdownImage.findAll(markdown).map { NotesImage(it.range.first, it.groupValues[2], it.groupValues[1], null, null) }
    val fromHtml = htmlImage.findAll(markdown).mapNotNull { match ->
        val tag = match.value
        htmlAttribute(tag, "src")?.takeIf { it.startsWith("https://") }?.let { src ->
            NotesImage(match.range.first, src, htmlAttribute(tag, "alt").orEmpty(), pixels(htmlAttribute(tag, "width")), pixels(htmlAttribute(tag, "height")))
        }
    }
    return (fromMarkdown + fromHtml).sortedBy { it.at }.toList()
}

private fun host(url: String): String = url.removePrefix("https://").substringBefore('/').substringBefore(':').lowercase()

private fun isBadge(url: String): Boolean {
    val path = url.substringBefore('?').substringBefore('#').lowercase()
    return host(url) in badgeHosts || path.endsWith("/badge.svg") || "/badges/" in path
}

private fun NotesImage.isDecoration(repeated: Set<String>): Boolean =
    isBadge(url) || host(url) in iconHosts || url in repeated || decorativeAlt.containsMatchIn(alt) ||
        listOfNotNull(width, height).any { it < SMALLEST_PREVIEW_SIDE }

fun previewImage(markdown: String?): String? {
    if (markdown == null) return null
    val images = notesImages(markdown)
    val repeated = images.groupingBy { it.url }.eachCount().filterValues { it > 1 }.keys
    return images.firstOrNull { !it.isDecoration(repeated) }?.url
}

fun releaseSummary(markdown: String?, maxLength: Int = 280): String? {
    if (markdown.isNullOrBlank()) return null
    var fenced = false
    val lines = markdown.replace("\r", "").lines().filter { line ->
        val fence = line.trimStart().startsWith("```") || line.trimStart().startsWith("~~~")
        if (fence) fenced = !fenced
        !fence && !fenced
    }
    val paragraphs = mutableListOf<MutableList<String>>()
    var current = mutableListOf<String>()
    fun close() {
        if (current.isNotEmpty()) paragraphs += current
        current = mutableListOf()
    }
    lines.forEach { raw ->
        val line = raw.trim()
        if (line.isEmpty()) close() else current += line
    }
    close()
    val prose = paragraphs.firstOrNull { paragraph -> paragraph.none { it.isStructure() } && paragraph.any { it.isProse() } }
        ?.joinToString(" ") { it.plain() }?.takeIf { it.isNotBlank() }
    val text = prose ?: lines.map { it.trim() }.filter { it.isBullet() }.map { it.plain() }.filter { it.isNotBlank() }.take(3)
        .takeIf { it.isNotEmpty() }?.joinToString(" · ")
    return text?.let { if (it.length > maxLength) it.take(maxLength).substringBeforeLast(' ').trimEnd(',', ';', ':') + "…" else it }
}

private fun String.isBullet() = startsWith("- ") || startsWith("* ") || startsWith("+ ")

private fun String.isStructure() =
    startsWith("#") || startsWith(">") || startsWith("|") || startsWith("---") || startsWith("***") || startsWith("<") ||
        isBullet() || Regex("""^\d+\. """).containsMatchIn(this) || markdownImage.matches(this)

private fun String.isProse(): Boolean {
    val text = plain()
    return text.count { it.isLetter() } >= 20 && !text.startsWith("Full Changelog", ignoreCase = true)
}

private fun String.plain(): String = removePrefix("- ").removePrefix("* ").removePrefix("+ ")
    .replace(markdownImage, "")
    .replace(Regex("""\[!\[[^\]]*]\([^)]*\)]\([^)]*\)"""), "")
    .replace(Regex("""\((?:\s*\[[^\]]*]\s*-?\s*)+\)"""), "")
    .replace(Regex("""\s*\(dependency\)"""), "")
    .replace(Regex("""\(?\[#\d+]\([^)]*\)\)?"""), "")
    .replace(Regex("""\[([^\]]*)]\([^)]*\)"""), "$1")
    .replace(Regex("""\[([^\]]*)]\[[^\]]*]"""), "$1")
    .replace(Regex("""\s+by @[\w.-]+(?:\[bot])?\s+in\s+\S+"""), "")
    .replace(Regex("""\s*\(#\d+\)"""), "")
    .replace(Regex("""https?://[^\s)]+"""), "")
    .replace(Regex("""<[^>]+>"""), "")
    .replace(Regex("""\(\s*\)"""), "")
    .replace(Regex("""(\*\*|__|\*|_|`)(\S(?:.*?\S)?)\1"""), "$2")
    .replace(Regex("""\s{2,}"""), " ")
    .trim()
    .trimEnd(';', ',')
