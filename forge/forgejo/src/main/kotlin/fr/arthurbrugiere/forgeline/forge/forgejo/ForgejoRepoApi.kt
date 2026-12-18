package fr.arthurbrugiere.forgeline.forge.forgejo

import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.forge.RepoApi
import fr.arthurbrugiere.forgeline.core.forge.VersionOrder
import fr.arthurbrugiere.forgeline.core.forge.map
import fr.arthurbrugiere.forgeline.core.model.ConversationFilter
import fr.arthurbrugiere.forgeline.core.model.ConversationSort
import fr.arthurbrugiere.forgeline.core.model.FileEdit
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.ForgeType
import fr.arthurbrugiere.forgeline.core.model.GitRefs
import fr.arthurbrugiere.forgeline.core.model.IssueQuery
import fr.arthurbrugiere.forgeline.core.model.IssueSummary
import fr.arthurbrugiere.forgeline.core.model.Readme
import fr.arthurbrugiere.forgeline.core.model.Release
import fr.arthurbrugiere.forgeline.core.model.ReleaseDraft
import fr.arthurbrugiere.forgeline.core.model.ReleasePage
import fr.arthurbrugiere.forgeline.core.model.RepoDetails
import fr.arthurbrugiere.forgeline.core.model.RepoFile
import fr.arthurbrugiere.forgeline.core.model.RepoFileType
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.RepoLanguage
import fr.arthurbrugiere.forgeline.core.model.RepoPage
import fr.arthurbrugiere.forgeline.core.model.RepoRights
import fr.arthurbrugiere.forgeline.core.model.WikiPage
import fr.arthurbrugiere.forgeline.core.model.WikiPageSummary
import fr.arthurbrugiere.forgeline.core.model.WorkflowRun
import fr.arthurbrugiere.forgeline.core.model.blobBaseUrl
import fr.arthurbrugiere.forgeline.core.model.languageShares
import fr.arthurbrugiere.forgeline.core.model.rawBaseUrl
import fr.arthurbrugiere.forgeline.core.model.wikiBaseUrl
import fr.arthurbrugiere.forgeline.core.model.withLatest
import fr.arthurbrugiere.forgeline.forge.common.ForgeJson
import fr.arthurbrugiere.forgeline.forge.common.MAX_FILE_TEXT_BYTES
import fr.arthurbrugiere.forgeline.forge.common.forgeCall
import fr.arthurbrugiere.forgeline.forge.forgejo.api.GitEntry
import fr.arthurbrugiere.forgeline.forge.forgejo.api.Issue
import fr.arthurbrugiere.forgeline.forge.forgejo.api.Reference
import fr.arthurbrugiere.forgeline.forge.forgejo.api.Repository
import fr.arthurbrugiere.forgeline.forge.forgejo.api.WikiPageMetaData
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import fr.arthurbrugiere.forgeline.forge.forgejo.api.Release as ApiRelease
import fr.arthurbrugiere.forgeline.forge.forgejo.api.WikiPage as ApiWikiPage

class ForgejoRepoApi(private val httpClient: HttpClient, private val forge: ForgeInstance) : RepoApi {
    override suspend fun repo(token: String?, id: RepoId): ForgeResult<RepoDetails> = repoAndRights(token, id).map { it.first }

    override suspend fun repoAndRights(token: String?, id: RepoId): ForgeResult<Pair<RepoDetails, RepoRights?>> = forgeCall {
        get(token, id).toResult {
            val repo = body<Repository>()
            repo.toDetails(forge) to token?.let { forgejoRights(repo) }
        }
    }

    override suspend fun languages(token: String?, id: RepoId): ForgeResult<List<RepoLanguage>> = forgeCall {
        get(token, id, "languages").toResult { languageShares(body<Map<String, Double>>()) }
    }

    override suspend fun forks(token: String?, id: RepoId, page: Int): ForgeResult<RepoPage> = forgeCall {
        get(token, id, "forks", query = mapOf("limit" to "$FORKS_PER_PAGE", "page" to "$page")).toResult {
            val forks = body<List<Repository>>()
            RepoPage(forks.map { it.toSummary(forge) }, nextPage() ?: (page + 1).takeIf { forks.size == FORKS_PER_PAGE })
        }
    }

    override suspend fun readme(token: String?, id: RepoId, ref: String?): ForgeResult<Readme?> = forgeCall {
        val root = when (val tree = httpClient.forgejoTree(forge, token, id, ref ?: "HEAD", "")) {
            is ForgeResult.Failure -> return@forgeCall tree
            is ForgeResult.Success -> tree.value ?: return@forgeCall ForgeResult.Success(null)
        }
        val path = readmeOf(root.filter { it.entryType == "blob" }.map { it.entryPath }) ?: return@forgeCall ForgeResult.Success(null)
        raw(token, id, path, ref).map { Readme(path, it) }
    }

    override suspend fun refs(token: String?, id: RepoId): ForgeResult<GitRefs> = forgeCall {
        val names = listOf("heads", "tags").map { kind ->
            val response = get(token, id, "git", "refs", kind)
            when (response.status) {
                HttpStatusCode.OK -> response.body<List<Reference>>().map { required(it.ref, "a ref's name").removePrefix("refs/$kind/") }
                HttpStatusCode.NotFound, HttpStatusCode.Conflict -> emptyList()
                else -> return@forgeCall response.failure()
            }
        }
        ForgeResult.Success(GitRefs(names[0].sortedWith(String.CASE_INSENSITIVE_ORDER), names[1].sortedWith(VersionOrder.reversed())))
    }

    override suspend fun contents(token: String?, id: RepoId, path: String, ref: String): ForgeResult<List<RepoFile>> = forgeCall {
        val entries = when (val tree = httpClient.forgejoTree(forge, token, id, ref, path)) {
            is ForgeResult.Failure -> return@forgeCall tree
            is ForgeResult.Success -> tree.value ?: return@forgeCall ForgeResult.Failure(ForgeError.Http(HttpStatusCode.NotFound.value, "Not Found"))
        }
        val folder = path.trim('/')
        ForgeResult.Success(
            entries
                .map { RepoFile(if (folder.isEmpty()) it.entryPath else "$folder/${it.entryPath}", it.entryPath, it.toFileType(), it.propertySize ?: 0) }
                .sortedWith(compareBy<RepoFile> { it.type != RepoFileType.DIR }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }),
        )
    }

    override suspend fun fileText(token: String?, id: RepoId, path: String, ref: String): ForgeResult<String> = forgeCall {
        raw(token, id, path, ref)
    }

    override suspend fun commitFile(token: String, id: RepoId, change: FileEdit): ForgeResult<Unit> = forgeCall {
        val base = change.fromBranch ?: change.branch
        val current = get(token, id, "contents", *change.path.segments(), query = mapOf("ref" to base))
        if (current.status.value !in 200..299) return@forgeCall current.failure()
        val payload = buildJsonObject {
            put("message", change.message)
            put("content", java.util.Base64.getEncoder().encodeToString(change.text.encodeToByteArray()))
            current.body<JsonObject>()["sha"]?.jsonPrimitive?.contentOrNull?.let { put("sha", it) }
            put("branch", base)
            if (change.fromBranch != null) put("new_branch", change.branch)
        }
        httpClient.forgejoApi(forge, token, "repos", id.owner, id.name, "contents", *change.path.segments(), method = HttpMethod.Put, body = payload).toResult { }
    }

    override suspend fun issues(token: String?, id: RepoId, query: IssueQuery): ForgeResult<List<IssueSummary>> = forgeCall { list(token, id, "issues", query) }

    override suspend fun pullRequests(token: String?, id: RepoId, query: IssueQuery): ForgeResult<List<IssueSummary>> = forgeCall {
        list(token, id, "pulls", query)
    }

    private suspend fun list(token: String?, id: RepoId, type: String, query: IssueQuery): ForgeResult<List<IssueSummary>> {
        val words = query.text.trim()
        val filters = listOfNotNull(query.label?.let { "labels" to it }, query.author?.let { "created_by" to it }, query.assignee?.let { "assigned_by" to it }, query.milestone?.let { "milestones" to it }).toMap()
        val order = if (query.sort != ConversationSort.NEWEST && query.sort in conversationSorts) mapOf("sort" to FORGEJO_SORTS.getValue(query.sort)) else emptyMap()
        val parameters = mapOf("state" to query.state, "type" to type, "limit" to "${IssueQuery.PAGE_SIZE}", "page" to "${query.page}") + filters + order + if (words.isEmpty()) emptyMap() else mapOf("q" to words)
        return get(token, id, "issues", query = parameters).toResult { body<List<Issue>>().map { it.toSummary() } }
    }

    override val conversationFilters: Set<ConversationFilter> get() = ConversationFilter.entries.toSet()

    override val conversationSorts: List<ConversationSort> get() = if (forge.type == ForgeType.GITEA) emptyList() else ConversationSort.entries

    private val IssueQuery.state get() = if (open) "open" else "closed"

    override suspend fun pinnedIssues(token: String?, id: RepoId): ForgeResult<List<IssueSummary>> = forgeCall {
        get(token, id, "issues", "pinned").toResult { body<List<Issue>>().filterNot { it.isPullRequest }.map { it.toSummary() } }
    }

    override suspend fun wikiPages(token: String?, id: RepoId): ForgeResult<List<WikiPageSummary>> = forgeCall {
        get(token, id, "wiki", "pages", query = mapOf("limit" to "50"))
            .toResult {
                body<List<WikiPageMetaData>>()
                    .map { required(it.subUrl, "a wiki page's address") to required(it.title, "a wiki page's title") }
                    .filterNot { (_, title) -> title.startsWith("_") }
                    .map { (key, title) -> WikiPageSummary(key, title) }
            }
    }

    override suspend fun wikiPage(token: String?, id: RepoId, key: String): ForgeResult<WikiPage> = forgeCall {
        get(token, id, "wiki", "page", key).toResult {
            val page = body<ApiWikiPage>()
            val text = page.contentBase64?.let { String(java.util.Base64.getMimeDecoder().decode(it), Charsets.UTF_8) }.orEmpty()
            WikiPage(required(page.subUrl, "a wiki page's address"), required(page.title, "a wiki page's title"), text, page.htmlUrl ?: "${id.wikiBaseUrl}$key")
        }
    }

    override suspend fun releases(token: String?, id: RepoId): ForgeResult<List<Release>> = releasePage(token, id, page = 1).map { it.releases }

    override suspend fun releasePage(token: String?, id: RepoId, page: Int): ForgeResult<ReleasePage> = forgeCall {
        get(token, id, "releases", query = mapOf("limit" to "$RELEASES_PER_PAGE", "page" to "$page"))
            .toResult {
                val all = body<List<ApiRelease>>()
                val listed = all.filterNot { it.isDraft }.map { it.toModel() }
                val more = nextPage()?.takeIf { it > page } ?: (page + 1).takeIf { all.size == RELEASES_PER_PAGE }
                ReleasePage(if (page == 1) listed.withLatest() else listed, more)
            }
    }

    override suspend fun release(token: String?, id: RepoId, tag: String): ForgeResult<Release> = forgeCall {
        get(token, id, "releases", "tags", *tag.split('/').filter { it.isNotEmpty() }.toTypedArray()).toResult { body<ApiRelease>().toModel() }
    }

    override suspend fun createRelease(token: String, id: RepoId, draft: ReleaseDraft): ForgeResult<String> = forgeCall {
        val payload = buildJsonObject {
            put("tag_name", draft.tag)
            put("target_commitish", draft.target)
            put("name", draft.name.ifBlank { draft.tag })
            put("body", draft.notes)
            put("prerelease", draft.isPrerelease)
            put("draft", false)
        }
        httpClient.forgejoApi(forge, token, "repos", id.owner, id.name, "releases", method = HttpMethod.Post, body = payload)
            .toResult { body<ApiRelease>().tagName ?: draft.tag }
    }

    override suspend fun updateRelease(token: String, id: RepoId, draft: ReleaseDraft): ForgeResult<Unit> = forgeCall {
        val found = get(token, id, "releases", "tags", *draft.tag.split('/').filter { it.isNotEmpty() }.toTypedArray())
        if (found.status.value !in 200..299) return@forgeCall found.failure()
        val releaseId = found.body<ApiRelease>().id ?: return@forgeCall ForgeResult.Failure(ForgeError.Http(404, "Not Found"))
        val payload = buildJsonObject {
            put("name", draft.name.ifBlank { draft.tag })
            put("body", draft.notes)
            put("prerelease", draft.isPrerelease)
        }
        httpClient.forgejoApi(forge, token, "repos", id.owner, id.name, "releases", releaseId.toString(), method = HttpMethod.Patch, body = payload)
            .toResult { }
    }

    override suspend fun deleteRelease(token: String, id: RepoId, tag: String): ForgeResult<Unit> = forgeCall {
        httpClient.forgejoApi(forge, token, "repos", id.owner, id.name, "releases", "tags", *tag.split('/').filter { it.isNotEmpty() }.toTypedArray(), method = HttpMethod.Delete)
            .toResult { }
    }

    override suspend fun workflowRuns(token: String?, id: RepoId): ForgeResult<List<WorkflowRun>> = ForgejoActionsApi(httpClient, forge).runs(token, id)

    override fun rawBaseUrl(id: RepoId, ref: String): String = id.rawBaseUrl(ref)

    override fun blobBaseUrl(id: RepoId, ref: String): String = id.blobBaseUrl(ref)

    private suspend fun get(token: String?, id: RepoId, vararg segments: String, query: Map<String, String> = emptyMap()): HttpResponse =
        httpClient.forgejoApi(forge, token, "repos", id.owner, id.name, *segments, method = HttpMethod.Get, query = query)

    private suspend fun raw(token: String?, id: RepoId, path: String, ref: String?): ForgeResult<String> =
        httpClient.forgejoText(forge, token, "repos", id.owner, id.name, "raw", *path.segments(), maxBytes = MAX_FILE_TEXT_BYTES, query = ref?.let { mapOf("ref" to it) } ?: emptyMap())

    private fun String.segments(): Array<String> = split('/').filter { it.isNotEmpty() }.toTypedArray()

    private fun GitEntry.toFileType() = when {
        entryType == "tree" -> RepoFileType.DIR
        entryType == "commit" -> RepoFileType.SUBMODULE
        mode == "120000" -> RepoFileType.SYMLINK
        else -> RepoFileType.FILE
    }

    private companion object {
        fun readmeOf(files: List<String>): String? {
            val candidates = files.filter { it.substringBefore('.').equals("readme", ignoreCase = true) }
            return candidates.firstOrNull { it.equals("README.md", ignoreCase = true) } ?: candidates.minByOrNull { it.length }
        }
    }
}

private const val FORKS_PER_PAGE = 30

internal const val RELEASES_PER_PAGE = 30

private val FORGEJO_SORTS = mapOf(
    ConversationSort.NEWEST to "latest",
    ConversationSort.OLDEST to "oldest",
    ConversationSort.RECENTLY_UPDATED to "recentupdate",
    ConversationSort.MOST_COMMENTED to "mostcomment",
)
