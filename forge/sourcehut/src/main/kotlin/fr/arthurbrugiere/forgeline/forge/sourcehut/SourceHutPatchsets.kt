package fr.arthurbrugiere.forgeline.forge.sourcehut

import com.apollographql.apollo.api.Operation
import com.apollographql.apollo.api.Optional
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.forge.map
import fr.arthurbrugiere.forgeline.core.model.ChangedFile
import fr.arthurbrugiere.forgeline.core.model.ChangedFiles
import fr.arthurbrugiere.forgeline.core.model.Check
import fr.arthurbrugiere.forgeline.core.model.CheckState
import fr.arthurbrugiere.forgeline.core.model.Commit
import fr.arthurbrugiere.forgeline.core.model.CommitDetails
import fr.arthurbrugiere.forgeline.core.model.FileChange
import fr.arthurbrugiere.forgeline.core.model.ForgeUser
import fr.arthurbrugiere.forgeline.core.model.IssueDetails
import fr.arthurbrugiere.forgeline.core.model.IssueQuery
import fr.arthurbrugiere.forgeline.core.model.IssueRef
import fr.arthurbrugiere.forgeline.core.model.IssueState
import fr.arthurbrugiere.forgeline.core.model.IssueSummary
import fr.arthurbrugiere.forgeline.core.model.Label
import fr.arthurbrugiere.forgeline.core.model.PullRequestInfo
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.TimelineItem
import fr.arthurbrugiere.forgeline.core.model.TimelinePage
import fr.arthurbrugiere.forgeline.core.model.parseUnifiedDiff
import fr.arthurbrugiere.forgeline.forge.common.forgeCall
import fr.arthurbrugiere.forgeline.forge.sourcehut.lists.FindListQuery
import fr.arthurbrugiere.forgeline.forge.sourcehut.lists.ListPatchsetsQuery
import fr.arthurbrugiere.forgeline.forge.sourcehut.lists.PatchEmailByIdQuery
import fr.arthurbrugiere.forgeline.forge.sourcehut.lists.PatchsetQuery
import fr.arthurbrugiere.forgeline.forge.sourcehut.lists.PatchsetThreadQuery
import fr.arthurbrugiere.forgeline.forge.sourcehut.lists.UpdatePatchsetMutation
import fr.arthurbrugiere.forgeline.forge.sourcehut.lists.fragment.PatchEmail
import fr.arthurbrugiere.forgeline.forge.sourcehut.lists.fragment.PatchsetFields
import fr.arthurbrugiere.forgeline.forge.sourcehut.lists.fragment.ThreadEmail
import fr.arthurbrugiere.forgeline.forge.sourcehut.lists.type.PatchsetStatus
import fr.arthurbrugiere.forgeline.forge.sourcehut.lists.type.ToolIcon
import io.ktor.client.HttpClient
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

internal const val LISTS_SRHT_QUERY = "https://lists.sr.ht/query"

class SourceHutPatchsets(private val httpClient: HttpClient) {
    private val lists = ConcurrentHashMap<String, String>()

    private suspend fun <D : Operation.Data> lists(token: String?, operation: Operation<D>) = httpClient.srht(token, operation, LISTS_SRHT_QUERY)

    suspend fun mailingList(token: String?, repo: RepoId): ForgeResult<String?> {
        val key = "${repo.owner.username}/${repo.name}".lowercase()
        lists[key]?.let { return ForgeResult.Success(it) }
        return lists(token, FindListQuery(repo.owner.username, "${repo.name}$DEVEL", "${repo.name}$DEV", repo.name)).map { data ->
            val name = data.user?.let { it.devel?.name ?: it.dev?.name ?: it.plain?.name }
            name?.also { lists[key] = it }
        }
    }

    suspend fun patchsets(token: String?, repo: RepoId, query: IssueQuery): ForgeResult<List<IssueSummary>> = forgeCall {
        if (query.isFiltered) return@forgeCall ForgeResult.Success(emptyList())
        val list = when (val found = mailingList(token, repo)) {
            is ForgeResult.Failure -> return@forgeCall found
            is ForgeResult.Success -> found.value ?: return@forgeCall notFound("mailing list of ${repo.fullName}")
        }
        val wanted = query.page * IssueQuery.PAGE_SIZE
        val found = mutableListOf<PatchsetFields>()
        var cursor: String? = null
        for (page in 1..MAX_PAGES) {
            val read = when (val result = lists(token, ListPatchsetsQuery(repo.owner.username, list, Optional.presentIfNotNull(cursor)))) {
                is ForgeResult.Failure -> return@forgeCall result
                is ForgeResult.Success -> result.value.user?.list?.patches ?: return@forgeCall notFound("mailing list $list")
            }
            found += read.results.map { it.patchsetFields }.filter { patchset ->
                (patchset.status.state == IssueState.OPEN) == query.open &&
                    (query.text.isBlank() || patchset.subject.contains(query.text.trim(), ignoreCase = true))
            }
            cursor = read.cursor
            if (cursor == null || found.size >= wanted) break
        }
        ForgeResult.Success(found.drop(wanted - IssueQuery.PAGE_SIZE).take(IssueQuery.PAGE_SIZE).map { it.toSummary() })
    }

    private suspend fun patchset(token: String?, ref: IssueRef): ForgeResult<PatchsetQuery.Patchset> =
        lists(token, PatchsetQuery(ref.number)).then { data ->
            data.patchset?.takeIf { it.list.belongsTo(ref.repo) }?.let { ForgeResult.Success(it) } ?: notFound("patchset ${ref.number}")
        }

    suspend fun details(token: String?, ref: IssueRef): ForgeResult<IssueDetails> = forgeCall {
        patchset(token, ref).map { patchset ->
            val fields = patchset.patchsetFields
            val emails = patchset.patches.results.map { it.patchEmail }
            val files = emails.flatMap { it.files() }.merged()
            IssueDetails(
                ref = ref.copy(isPullRequest = true),
                title = fields.subject,
                body = patchset.coverLetter?.body?.let(::withoutSignature)?.trim()?.takeIf { it.isNotEmpty() }
                    ?: emails.singleOrNull()?.message()?.substringAfter('\n', "")?.trim()?.takeIf { it.isNotEmpty() },
                state = fields.status.state,
                stateReason = fields.status.named,
                author = ForgeUser(fields.submitter.canonicalName, null, null),
                labels = fields.labels(),
                createdAt = instant(fields.created) ?: Instant.EPOCH,
                closedAt = if (fields.status.state == IssueState.OPEN) null else instant(fields.updated),
                comments = fields.thread.replies,
                reactions = emptyMap(),
                pullRequest = PullRequestInfo(
                    isDraft = false,
                    isMerged = fields.status == PatchsetStatus.APPLIED,
                    baseRef = "",
                    headRef = "",
                    additions = files.sumOf { it.additions },
                    deletions = files.sumOf { it.deletions },
                    changedFiles = files.size,
                    commits = emails.size,
                ),
            )
        }
    }

    suspend fun title(token: String?, ref: IssueRef): ForgeResult<String> = forgeCall { patchset(token, ref).map { it.patchsetFields.subject } }

    suspend fun timeline(token: String?, ref: IssueRef, page: Int): ForgeResult<TimelinePage> = forgeCall {
        if (page > 1) return@forgeCall ForgeResult.Success(TimelinePage(emptyList(), null))
        val replies = mutableListOf<ThreadEmail>()
        var skipped = emptySet<Int>()
        var cursor: String? = null
        for (round in 1..MAX_PAGES) {
            val read = when (val result = lists(token, PatchsetThreadQuery(ref.number, Optional.presentIfNotNull(cursor)))) {
                is ForgeResult.Failure -> return@forgeCall result
                is ForgeResult.Success -> result.value.patchset?.takeIf { it.list.belongsTo(ref.repo) } ?: return@forgeCall notFound("patchset ${ref.number}")
            }
            if (round == 1) {
                skipped = (read.patches.results.map { it.id } + listOfNotNull(read.coverLetter?.id)).toSet()
                replies += read.thread.root.threadEmail
            }
            replies += read.thread.descendants.results.map { it.threadEmail }
            cursor = read.thread.descendants.cursor ?: break
        }
        val comments = replies.filter { it.id !in skipped }.distinctBy { it.id }.map { email ->
            TimelineItem.Comment(
                id = email.id.toLong(),
                author = ForgeUser(email.sender.canonicalName, null, null),
                body = withoutSignature(email.body).trim(),
                createdAt = instant(email.received) ?: Instant.EPOCH,
                reactions = emptyMap(),
            )
        }
        ForgeResult.Success(TimelinePage(comments.sortedBy { it.createdAt }, nextPage = null))
    }

    suspend fun setOpen(token: String, ref: IssueRef, open: Boolean): ForgeResult<Unit> = forgeCall {
        patchset(token, ref).then {
            lists(token, UpdatePatchsetMutation(ref.number, if (open) PatchsetStatus.PROPOSED else PatchsetStatus.REJECTED)).map { }
        }
    }

    suspend fun files(token: String?, ref: IssueRef): ForgeResult<ChangedFiles> = forgeCall {
        patchset(token, ref).map { patchset -> ChangedFiles(patchset.patches.results.flatMap { it.patchEmail.files() }.merged(), nextPage = null) }
    }

    suspend fun commits(token: String?, ref: IssueRef): ForgeResult<List<Commit>> = forgeCall {
        patchset(token, ref).map { patchset -> patchset.patches.results.map { it.patchEmail.toCommit() } }
    }

    suspend fun checks(token: String?, ref: IssueRef): ForgeResult<List<Check>> = forgeCall {
        patchset(token, ref).map { patchset ->
            patchset.tools.map { tool ->
                val details = tool.details.trim()
                Check(
                    name = SourceHutActionsApi.noteTitle(details).orEmpty().ifBlank { "#${tool.id}" },
                    state = tool.icon.state,
                    description = null,
                    url = LINK.find(details)?.groupValues?.get(1),
                )
            }
        }
    }

    suspend fun patch(token: String?, repo: RepoId, emailId: Int): ForgeResult<CommitDetails> = forgeCall {
        lists(token, PatchEmailByIdQuery(emailId)).then { data ->
            val email = data.email ?: return@then notFound("patch $emailId")
            val patchset = email.patchset?.id ?: return@then notFound("patch $emailId")
            patchset(token, IssueRef(repo, patchset, isPullRequest = true)).map { CommitDetails(email.patchEmail.toCommit(), email.patchEmail.files()) }
        }
    }

    private fun PatchsetQuery.List.belongsTo(repo: RepoId) =
        owner.canonicalName.equals(repo.owner.username.canonical, ignoreCase = true) &&
            name.lowercase() in listNames(repo)

    private fun PatchsetThreadQuery.List.belongsTo(repo: RepoId) =
        owner.canonicalName.equals(repo.owner.username.canonical, ignoreCase = true) &&
            name.lowercase() in listNames(repo)

    private fun listNames(repo: RepoId) = setOf(repo.name, "${repo.name}$DEVEL", "${repo.name}$DEV").map { it.lowercase() }.toSet()

    private fun PatchsetFields.toSummary() = IssueSummary(
        number = id,
        title = subject,
        state = status.state,
        author = ForgeUser(submitter.canonicalName, null, null),
        comments = thread.replies,
        createdAt = instant(created) ?: Instant.EPOCH,
        labels = labels(),
        isPullRequest = true,
        isDraft = false,
        updatedAt = instant(updated),
    )

    private fun PatchsetFields.labels(): List<Label> = listOfNotNull(
        status.named?.let { Label(it, status.color) },
        version.takeIf { it > 1 }?.let { Label("v$it", null) },
    )

    private fun PatchEmail.message(): String {
        val title = patch?.subject?.takeIf { it.isNotBlank() } ?: subject
        val text = body.substringBefore(MESSAGE_END, "").trim()
        return if (text.isEmpty()) title else "$title\n\n$text"
    }

    private fun PatchEmail.toCommit() = Commit(
        sha = id.toString(),
        message = message(),
        authorName = sender.canonicalName,
        author = ForgeUser(sender.canonicalName, null, null),
        date = instant(date) ?: instant(received),
    )

    private fun PatchEmail.files(): List<ChangedFile> = parseUnifiedDiff(withoutSignature(body))

    private fun List<ChangedFile>.merged(): List<ChangedFile> = groupBy { it.path }.map { (_, same) ->
        if (same.size == 1) {
            same.single()
        } else {
            same.first().copy(
                additions = same.sumOf { it.additions },
                deletions = same.sumOf { it.deletions },
                patch = same.mapNotNull { it.patch }.joinToString("\n").ifEmpty { null },
                change = if (same.last().change == FileChange.REMOVED) FileChange.REMOVED else same.first().change,
            )
        }
    }

    companion object {
        private const val DEVEL = "-devel"
        private const val DEV = "-dev"
        private const val MAX_PAGES = 10
        private const val MESSAGE_END = "\n---\n"
        private val LINK = Regex("""(https?://\S+?)[)\]>.,]*(?:\s|$)""")

        fun isPatch(sha: String): Boolean = sha.length < 40 && sha.isNotEmpty() && sha.all(Char::isDigit)

        internal fun withoutSignature(body: String): String {
            val normalized = body.replace("\r\n", "\n")
            val end = normalized.lastIndexOf("\n-- \n")
            return if (end >= 0) normalized.substring(0, end + 1) else normalized
        }
    }
}

private val PatchsetStatus.state: IssueState get() = when (this) {
    PatchsetStatus.APPLIED -> IssueState.MERGED
    PatchsetStatus.REJECTED, PatchsetStatus.SUPERSEDED -> IssueState.CLOSED
    else -> IssueState.OPEN
}

private val PatchsetStatus.named: String? get() = when (this) {
    PatchsetStatus.NEEDS_REVISION -> "Needs revision"
    PatchsetStatus.APPROVED -> "Approved"
    PatchsetStatus.SUPERSEDED -> "Superseded"
    PatchsetStatus.REJECTED -> "Rejected"
    PatchsetStatus.APPLIED -> "Applied"
    else -> null
}

private val PatchsetStatus.color: String? get() = when (this) {
    PatchsetStatus.NEEDS_REVISION -> "e5a50a"
    PatchsetStatus.APPROVED, PatchsetStatus.APPLIED -> "2ec27e"
    PatchsetStatus.REJECTED -> "c01c28"
    else -> null
}

private val ToolIcon.state: CheckState get() = when (this) {
    ToolIcon.SUCCESS -> CheckState.SUCCESS
    ToolIcon.FAILED -> CheckState.FAILURE
    ToolIcon.CANCELLED -> CheckState.SKIPPED
    else -> CheckState.PENDING
}
