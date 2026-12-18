package fr.arthurbrugiere.forgeline.forge.gitlab

import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.forge.RepoApi
import fr.arthurbrugiere.forgeline.core.forge.VersionOrder
import fr.arthurbrugiere.forgeline.core.forge.map
import fr.arthurbrugiere.forgeline.core.model.ConversationFilter
import fr.arthurbrugiere.forgeline.core.model.ConversationSort
import fr.arthurbrugiere.forgeline.core.model.FileEdit
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.GitRefs
import fr.arthurbrugiere.forgeline.core.model.IssueQuery
import fr.arthurbrugiere.forgeline.core.model.IssueState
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
import fr.arthurbrugiere.forgeline.core.model.languageShares
import fr.arthurbrugiere.forgeline.core.model.wikiBaseUrl
import fr.arthurbrugiere.forgeline.forge.common.MAX_FILE_TEXT_BYTES
import fr.arthurbrugiere.forgeline.forge.common.forgeCall
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class GitLabRepoApi(
    private val httpClient: HttpClient,
    private val forge: ForgeInstance = ForgeInstance.GitLab,
) : RepoApi {
    override suspend fun repo(token: String?, id: RepoId): ForgeResult<RepoDetails> = repoAndRights(token, id).map { it.first }

    override suspend fun repoAndRights(token: String?, id: RepoId): ForgeResult<Pair<RepoDetails, RepoRights?>> = forgeCall {
        coroutineScope {
            val openPulls = async { openMergeRequests(token, id) }
            httpClient.gitlabApi(id.forge, token, "projects", id.fullName)
                .toResult { body<GitLabProjectJson>().let { it.toDetails(id.forge) to token?.let { _ -> it.toRights() } } }
                .map { (details, rights) -> details.copy(openPulls = openPulls.await()) to rights }
        }
    }

    private suspend fun openMergeRequests(token: String?, id: RepoId): Int? = try {
        httpClient.gitlabApi(
            id.forge, token, "projects", id.fullName, "merge_requests", query = mapOf("state" to "opened", "per_page" to "1"),
        ).takeIf { it.status == HttpStatusCode.OK }?.totalCount()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    override suspend fun languages(token: String?, id: RepoId): ForgeResult<List<RepoLanguage>> = forgeCall {
        httpClient.gitlabApi(id.forge, token, "projects", id.fullName, "languages").toResult { languageShares(body<Map<String, Double>>()) }
    }

    override suspend fun forks(token: String?, id: RepoId, page: Int): ForgeResult<RepoPage> = forgeCall {
        val query = mapOf("order_by" to "star_count", "sort" to "desc", "per_page" to "$FORKS_PER_PAGE", "page" to "$page")
        httpClient.gitlabApi(id.forge, token, "projects", id.fullName, "forks", query = query)
            .toResult { RepoPage(body<List<GitLabProjectJson>>().map { it.toSummary(id.forge) }, nextPage()) }
    }

    override suspend fun readme(token: String?, id: RepoId, ref: String?): ForgeResult<Readme?> = forgeCall {
        val branch = ref ?: run {
            val projectResponse = httpClient.gitlabApi(id.forge, token, "projects", id.fullName)
            if (projectResponse.status != HttpStatusCode.OK) return@forgeCall projectResponse.failure()
            projectResponse.body<GitLabProjectJson>().defaultBranch ?: "main"
        }

        when (val direct = fileText(token, id, "README.md", branch)) {
            is ForgeResult.Success -> return@forgeCall ForgeResult.Success(Readme("README.md", direct.value))
            is ForgeResult.Failure -> if (direct.error == ForgeError.Network) return@forgeCall direct
        }

        val treeResponse = httpClient.gitlabApi(
            id.forge, token, "projects", id.fullName, "repository", "tree",
            query = mapOf("ref" to branch, "per_page" to "100"),
        )
        if (treeResponse.status != HttpStatusCode.OK) return@forgeCall treeResponse.failure()
        val items = treeResponse.body<List<GitLabTreeItemJson>>()
        val readmeItem = items.firstOrNull { it.type == "blob" && it.name.startsWith("readme", ignoreCase = true) }
            ?: return@forgeCall ForgeResult.Success(null)

        fileText(token, id, readmeItem.path, branch).map { Readme(readmeItem.path, it) }
    }

    override suspend fun refs(token: String?, id: RepoId): ForgeResult<GitRefs> = forgeCall {
        coroutineScope {
            val branchesDeferred = async {
                httpClient.gitlabApi(id.forge, token, "projects", id.fullName, "repository", "branches", query = mapOf("per_page" to "100"))
            }
            val tagsDeferred = async {
                httpClient.gitlabApi(id.forge, token, "projects", id.fullName, "repository", "tags", query = mapOf("per_page" to "100"))
            }
            val branchesRes = branchesDeferred.await()
            val tagsRes = tagsDeferred.await()

            if (branchesRes.status != HttpStatusCode.OK) return@coroutineScope branchesRes.failure()
            if (tagsRes.status != HttpStatusCode.OK) return@coroutineScope tagsRes.failure()

            val branches = branchesRes.body<List<GitLabBranchJson>>().map { it.name }.sortedWith(String.CASE_INSENSITIVE_ORDER)
            val tags = tagsRes.body<List<GitLabTagJson>>().map { it.name }.sortedWith(VersionOrder.reversed())
            ForgeResult.Success(GitRefs(branches, tags))
        }
    }

    override suspend fun contents(token: String?, id: RepoId, path: String, ref: String): ForgeResult<List<RepoFile>> = forgeCall {
        val query = mutableMapOf("ref" to ref, "per_page" to "100")
        if (path.isNotBlank()) query["path"] = path

        httpClient.gitlabApi(id.forge, token, "projects", id.fullName, "repository", "tree", query = query)
            .toResult {
                body<List<GitLabTreeItemJson>>()
                    .map { it.toRepoFile() }
                    .sortedWith(compareBy({ it.type != RepoFileType.DIR }, { it.name.lowercase() }))
            }
    }

    override suspend fun fileText(token: String?, id: RepoId, path: String, ref: String): ForgeResult<String> = forgeCall {
        httpClient.gitlabText(id.forge, token, "projects", id.fullName, "repository", "files", path, "raw", maxBytes = MAX_FILE_TEXT_BYTES, query = mapOf("ref" to ref))
    }

    override suspend fun commitFile(token: String, id: RepoId, change: FileEdit): ForgeResult<Unit> = forgeCall {
        val payload = buildJsonObject {
            put("branch", change.branch)
            change.fromBranch?.let { put("start_branch", it) }
            put("content", change.text)
            put("commit_message", change.message)
        }
        httpClient.gitlabApi(id.forge, token, "projects", id.fullName, "repository", "files", change.path, method = HttpMethod.Put, body = payload).toResult { }
    }

    override suspend fun issues(token: String?, id: RepoId, query: IssueQuery): ForgeResult<List<IssueSummary>> = forgeCall {
        val params = mutableMapOf(
            "state" to if (query.open) "opened" else "closed",
            "per_page" to "${IssueQuery.PAGE_SIZE}",
            "page" to "${query.page}",
        )
        if (query.text.isNotBlank()) params["search"] = query.text
        params += query.gitLabFilters() + query.gitLabOrder()

        httpClient.gitlabApi(id.forge, token, "projects", id.fullName, "issues", query = params)
            .toResult { body<List<GitLabIssueJson>>().map { it.toSummary(id) } }
    }

    override suspend fun pullRequests(token: String?, id: RepoId, query: IssueQuery): ForgeResult<List<IssueSummary>> = forgeCall {
        val states = if (query.open) listOf("opened") else listOf("merged", "closed")
        val answers = coroutineScope {
            states.map { state ->
                async {
                    val params = mutableMapOf("state" to state, "per_page" to "${IssueQuery.PAGE_SIZE}", "page" to "${query.page}")
                    if (query.text.isNotBlank()) params["search"] = query.text
                    params += query.gitLabFilters() + query.gitLabOrder()
                    httpClient.gitlabApi(id.forge, token, "projects", id.fullName, "merge_requests", query = params)
                }
            }.map { it.await() }
        }
        answers.firstOrNull { it.status != HttpStatusCode.OK }?.let { return@forgeCall it.failure() }
        val merged = answers.flatMap { it.body<List<GitLabMergeRequestJson>>() }.map { it.toSummary(id) }
        ForgeResult.Success(
            when (query.sort) {
                ConversationSort.OLDEST -> merged.sortedBy { it.createdAt }
                ConversationSort.RECENTLY_UPDATED -> merged.sortedByDescending { it.updatedAt }
                else -> merged.sortedByDescending { it.createdAt }
            },
        )
    }

    override val conversationFilters: Set<ConversationFilter> get() = ConversationFilter.entries.toSet()

    override val conversationSorts: List<ConversationSort> get() = listOf(ConversationSort.NEWEST, ConversationSort.OLDEST, ConversationSort.RECENTLY_UPDATED)

    private fun IssueQuery.gitLabOrder(): Map<String, String> = when (sort) {
        ConversationSort.OLDEST -> mapOf("order_by" to "created_at", "sort" to "asc")
        ConversationSort.RECENTLY_UPDATED -> mapOf("order_by" to "updated_at", "sort" to "desc")
        else -> mapOf("order_by" to "created_at", "sort" to "desc")
    }

    private fun IssueQuery.gitLabFilters(): Map<String, String> =
        listOfNotNull(label?.let { "labels" to it }, author?.let { "author_username" to it }, assignee?.let { "assignee_username" to it }, milestone?.let { "milestone" to it }).toMap()

    override suspend fun pinnedIssues(token: String?, id: RepoId): ForgeResult<List<IssueSummary>> =
        ForgeResult.Success(emptyList())

    override val wikiHome: String = "home"

    override suspend fun wikiPages(token: String?, id: RepoId): ForgeResult<List<WikiPageSummary>> = forgeCall {
        httpClient.gitlabApi(id.forge, token, "projects", id.fullName, "wikis")
            .toResult { body<List<GitLabWikiPageJson>>().map { WikiPageSummary(it.slug, it.title) } }
    }

    override suspend fun wikiPage(token: String?, id: RepoId, key: String): ForgeResult<WikiPage> = forgeCall {
        httpClient.gitlabApi(id.forge, token, "projects", id.fullName, "wikis", key).toResult {
            val page = body<GitLabWikiPageJson>()
            WikiPage(page.slug, page.title, page.content.orEmpty().replace("\r\n", "\n"), "${id.wikiBaseUrl}${page.slug}")
        }
    }

    override suspend fun releases(token: String?, id: RepoId): ForgeResult<List<Release>> = releasePage(token, id, page = 1).map { it.releases }

    override suspend fun releasePage(token: String?, id: RepoId, page: Int): ForgeResult<ReleasePage> = forgeCall {
        httpClient.gitlabApi(id.forge, token, "projects", id.fullName, "releases", query = mapOf("per_page" to "$RELEASES_PER_PAGE", "page" to "$page"))
            .toResult { ReleasePage(body<List<GitLabReleaseJson>>().map { it.toModel() }, nextPage()?.takeIf { it > page }) }
    }

    override suspend fun release(token: String?, id: RepoId, tag: String): ForgeResult<Release> = forgeCall {
        httpClient.gitlabApi(id.forge, token, "projects", id.fullName, "releases", tag)
            .toResult { body<GitLabReleaseJson>().toModel() }
    }

    override suspend fun createRelease(token: String, id: RepoId, draft: ReleaseDraft): ForgeResult<String> = forgeCall {
        val payload = buildJsonObject {
            put("tag_name", draft.tag)
            put("ref", draft.target)
            put("name", draft.name.ifBlank { draft.tag })
            put("description", draft.notes)
        }
        httpClient.gitlabApi(id.forge, token, "projects", id.fullName, "releases", method = HttpMethod.Post, body = payload)
            .toResult { body<GitLabReleaseJson>().tagName }
    }

    override suspend fun updateRelease(token: String, id: RepoId, draft: ReleaseDraft): ForgeResult<Unit> = forgeCall {
        val payload = buildJsonObject {
            put("name", draft.name.ifBlank { draft.tag })
            put("description", draft.notes)
        }
        httpClient.gitlabApi(id.forge, token, "projects", id.fullName, "releases", draft.tag, method = HttpMethod.Put, body = payload)
            .toResult { }
    }

    override suspend fun deleteRelease(token: String, id: RepoId, tag: String): ForgeResult<Unit> = forgeCall {
        httpClient.gitlabApi(id.forge, token, "projects", id.fullName, "releases", tag, method = HttpMethod.Delete)
            .toResult { }
    }

    override suspend fun workflowRuns(token: String?, id: RepoId): ForgeResult<List<WorkflowRun>> = forgeCall {
        httpClient.gitlabApi(id.forge, token, "projects", id.fullName, "pipelines", query = mapOf("per_page" to "30"))
            .toResult { body<List<GitLabPipelineJson>>().map { it.toRun() } }
    }

    override fun rawBaseUrl(id: RepoId, ref: String): String = "${id.forge.webUrl}/${id.fullName}/-/raw/$ref/"

    override fun blobBaseUrl(id: RepoId, ref: String): String = "${id.forge.webUrl}/${id.fullName}/-/blob/$ref/"
}

@kotlinx.serialization.Serializable
private data class GitLabWikiPageJson(val slug: String, val title: String, val content: String? = null)

private const val FORKS_PER_PAGE = 30

internal const val RELEASES_PER_PAGE = 50
