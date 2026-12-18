package fr.arthurbrugiere.forgeline.core.model

data class RepoId(val owner: String, val name: String, val forge: ForgeInstance = ForgeInstance.GitHub) {
    val fullName: String get() = "$owner/$name"

    val webUrl: String get() = "${forge.webUrl}/$fullName"

    val key: String get() = "${forge.host}/$fullName"

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is RepoId) return false
        return forge == other.forge &&
            owner.equals(other.owner, ignoreCase = true) &&
            name.equals(other.name, ignoreCase = true)
    }

    override fun hashCode(): Int {
        var result = forge.hashCode()
        result = 31 * result + owner.caseInsensitiveHash()
        result = 31 * result + name.caseInsensitiveHash()
        return result
    }

    companion object {
        fun fromKey(key: String): RepoId? {
            val parts = key.split('/')
            if (parts.size < 3 || parts.any { it.isEmpty() }) return null
            return RepoId(parts.subList(1, parts.size - 1).joinToString("/"), parts.last(), ForgeInstance.of(parts[0]))
        }
    }
}

private fun String.caseInsensitiveHash(): Int {
    var hash = 0
    for (char in this) hash = 31 * hash + Character.toLowerCase(Character.toUpperCase(char)).code
    return hash
}

enum class TrendingPeriod { DAILY, WEEKLY, MONTHLY }

data class TrendingRepo(
    val id: RepoId,
    val description: String?,
    val language: String?,
    val languageColor: String?,
    val stars: Int,
    val forks: Int,
    val periodStars: Int,
    val builtBy: List<ForgeUser>,
    val ownerAvatarUrl: String? = null,
)

data class RepoDetails(
    val id: RepoId,
    val description: String?,
    val homepage: String?,
    val topics: List<String>,
    val stars: Int,
    val forks: Int,
    val watchers: Int,
    val language: String?,
    val license: String?,
    val defaultBranch: String,
    val ownerAvatarUrl: String?,
    val isFork: Boolean,
    val isArchived: Boolean,
    val pushedAt: java.time.Instant?,
    val hasActions: Boolean = true,
    val hasIssues: Boolean = true,
    val hasDiscussions: Boolean = false,
    val hasWiki: Boolean = false,
    val openIssues: Int? = null,
    val openPulls: Int? = null,
    val isEmpty: Boolean = false,
    val listsConversations: Boolean = true,
    val listsPullRequests: Boolean = true,
    val listsReleases: Boolean = true,
    val parent: RepoId? = null,
    val mirrorOf: String? = null,
)

data class RepoPage(val repos: List<RepoSummary>, val nextPage: Int?)

enum class RepoOrder(val descending: Boolean) {
    RECENT(true),
    LEAST_RECENT(false),
    NAME(false),
    NAME_DESC(true),
    MOST_STARS(true),
    FEWEST_STARS(false),
    ;

    val byStars: Boolean get() = this == MOST_STARS || this == FEWEST_STARS

    val byName: Boolean get() = this == NAME || this == NAME_DESC

    companion object {
        val withoutStars = listOf(RECENT, LEAST_RECENT, NAME, NAME_DESC)
    }
}

fun List<RepoSummary>.ordered(order: RepoOrder): List<RepoSummary> {
    val comparator: Comparator<RepoSummary> = when {
        order.byName -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.id.name }
        order.byStars -> compareBy { it.stars }
        else -> compareBy(nullsFirst()) { it.pushedAt ?: it.updatedAt }
    }
    return sortedWith(if (order.descending) comparator.reversed() else comparator)
}

data class Readme(val path: String, val markdown: String)

data class RepoLanguage(val name: String, val share: Double)

fun languageShares(amounts: Map<String, Double>): List<RepoLanguage> {
    val total = amounts.values.filter { it > 0 }.sum().takeIf { it > 0 } ?: return emptyList()
    return amounts.filterValues { it > 0 }.map { (name, amount) -> RepoLanguage(name, amount / total) }.sortedByDescending { it.share }
}

data class ProfileReadme(val repo: RepoId, val readme: Readme)

data class GitRefs(val branches: List<String>, val tags: List<String>)

enum class RepoFileType { FILE, DIR, SYMLINK, SUBMODULE }

data class RepoFile(val path: String, val name: String, val type: RepoFileType, val size: Long)

data class Label(val name: String, val color: String?)

enum class IssueState { OPEN, CLOSED, MERGED }

enum class ConversationFilter { LABEL, AUTHOR, ASSIGNEE }

enum class ConversationSort { NEWEST, OLDEST, RECENTLY_UPDATED, MOST_COMMENTED }

data class IssueQuery(
    val open: Boolean = true,
    val text: String = "",
    val page: Int = 1,
    val label: String? = null,
    val author: String? = null,
    val assignee: String? = null,
    val milestone: String? = null,
    val sort: ConversationSort = ConversationSort.NEWEST,
) {
    val isDefault: Boolean get() = open && text.isBlank() && page == 1 && !isFiltered && sort == ConversationSort.NEWEST

    val isFiltered: Boolean get() = label != null || author != null || assignee != null || milestone != null

    fun filtered(filter: ConversationFilter): String? = when (filter) {
        ConversationFilter.LABEL -> label
        ConversationFilter.AUTHOR -> author
        ConversationFilter.ASSIGNEE -> assignee
    }

    fun filteredBy(filter: ConversationFilter, value: String?): IssueQuery {
        val kept = value?.trim()?.removePrefix("@")?.takeIf { it.isNotEmpty() }
        return when (filter) {
            ConversationFilter.LABEL -> copy(label = kept)
            ConversationFilter.AUTHOR -> copy(author = kept)
            ConversationFilter.ASSIGNEE -> copy(assignee = kept)
        }
    }

    companion object {
        const val PAGE_SIZE = 30
    }
}

data class IssueSummary(
    val number: Int,
    val title: String,
    val state: IssueState,
    val author: ForgeUser?,
    val comments: Int?,
    val createdAt: java.time.Instant,
    val labels: List<Label>,
    val isPullRequest: Boolean,
    val isDraft: Boolean,
    val updatedAt: java.time.Instant? = null,
)

data class FileEdit(
    val path: String,
    val branch: String,
    val text: String,
    val message: String,
    val fromBranch: String? = null,
)

data class ReleaseDraft(
    val tag: String,
    val target: String,
    val name: String = "",
    val notes: String = "",
    val isPrerelease: Boolean = false,
)

data class Release(
    val tag: String,
    val name: String?,
    val body: String?,
    val publishedAt: java.time.Instant?,
    val isPrerelease: Boolean,
    val author: ForgeUser?,
    val assets: List<ReleaseAsset> = emptyList(),
    val zipUrl: String? = null,
    val tarUrl: String? = null,
    val webUrl: String? = null,
    val reactions: Map<Reaction, Int> = emptyMap(),
    val isLatest: Boolean = false,
)

data class ReleasePage(val releases: List<Release>, val nextPage: Int?)

data class ReleaseAsset(val name: String, val sizeBytes: Long, val downloads: Int?, val url: String)

fun List<Release>.withLatest(): List<Release> {
    val latest = indexOfFirst { !it.isPrerelease }
    return mapIndexed { index, release -> if (index == latest) release.copy(isLatest = true) else release }
}

enum class RunStatus { QUEUED, IN_PROGRESS, COMPLETED, OTHER }

enum class RunConclusion { SUCCESS, FAILURE, CANCELLED, SKIPPED, NEUTRAL, TIMED_OUT, ACTION_REQUIRED, OTHER }

data class WorkflowRun(
    val id: Long,
    val workflowName: String,
    val title: String,
    val status: RunStatus,
    val conclusion: RunConclusion?,
    val branch: String?,
    val event: String,
    val runNumber: Int,
    val createdAt: java.time.Instant,
    val actor: ForgeUser?,
    val workflowId: Long? = null,
    val attempt: Int = 1,
    val startedAt: java.time.Instant? = null,
    val updatedAt: java.time.Instant? = null,
    val webUrl: String? = null,
)

data class RunStep(
    val number: Int,
    val name: String,
    val status: RunStatus,
    val conclusion: RunConclusion?,
    val startedAt: java.time.Instant? = null,
    val completedAt: java.time.Instant? = null,
)

data class RunJob(
    val id: Long,
    val name: String,
    val status: RunStatus,
    val conclusion: RunConclusion?,
    val startedAt: java.time.Instant?,
    val completedAt: java.time.Instant?,
    val steps: List<RunStep>,
)

data class Workflow(val id: Long, val name: String, val path: String)

enum class DispatchInputType { STRING, CHOICE, BOOLEAN, NUMBER, ENVIRONMENT }

data class DispatchInput(
    val name: String,
    val description: String?,
    val type: DispatchInputType,
    val required: Boolean,
    val default: String?,
    val options: List<String>,
)

enum class LogLineKind { PLAIN, COMMAND, ERROR, WARNING, NOTICE, DEBUG }

data class JobLog(val entries: List<LogEntry>)

class LogPart(val bytes: ByteArray, val start: Long, val total: Long)

data class LogStep(
    val title: String?,
    val start: Long,
    val end: Long,
    val conclusion: RunConclusion? = null,
    val lines: Int? = null,
    val errors: Int? = null,
) {
    val isEmpty: Boolean get() = end <= start
}

enum class LogFormat {
    GITHUB,

    FORGEJO,

    GITLAB,
}

sealed interface LogEntry {
    data class Line(val text: String, val kind: LogLineKind = LogLineKind.PLAIN) : LogEntry

    data class Group(val title: String, val lines: List<Line>) : LogEntry
}

enum class WatchLevel { WATCHING, PARTICIPATING, MENTIONS, DEFAULT, IGNORING, CUSTOM }

enum class RepoLicense { MIT, APACHE_2, GPL_3 }

data class NewRepo(
    val name: String,
    val description: String = "",
    val isPrivate: Boolean = false,
    val withReadme: Boolean = true,
    val license: RepoLicense? = null,
)
