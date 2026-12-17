package fr.arthurbrugiere.forgeline.core.testing

import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.forge.RepoApi
import fr.arthurbrugiere.forgeline.core.forge.map
import fr.arthurbrugiere.forgeline.core.model.GitRefs
import fr.arthurbrugiere.forgeline.core.model.IssueQuery
import fr.arthurbrugiere.forgeline.core.model.IssueState
import fr.arthurbrugiere.forgeline.core.model.IssueSummary
import fr.arthurbrugiere.forgeline.core.model.Readme
import fr.arthurbrugiere.forgeline.core.model.Release
import fr.arthurbrugiere.forgeline.core.model.RepoDetails
import fr.arthurbrugiere.forgeline.core.model.RepoFile
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.RepoRights
import fr.arthurbrugiere.forgeline.core.model.WorkflowRun

class FakeRepoApi : RepoApi {
    override var conversationFilters: Set<fr.arthurbrugiere.forgeline.core.model.ConversationFilter> = emptySet()

    override var conversationSorts: List<fr.arthurbrugiere.forgeline.core.model.ConversationSort> = emptyList()

    val details = mutableMapOf<RepoId, RepoDetails>()
    val readmes = mutableMapOf<RepoId, Readme?>()
    val directories = mutableMapOf<Pair<RepoId, String>, List<RepoFile>>()
    val files = mutableMapOf<Pair<RepoId, String>, String>()
    var issues: List<IssueSummary> = emptyList()
    var pulls: List<IssueSummary> = emptyList()
    var releases: List<Release> = emptyList()
    var runs: List<WorkflowRun> = emptyList()
    var refs = GitRefs(listOf("main"), emptyList())
    var failure: ForgeError? = null
    val calls = mutableListOf<String>()
    val tokens = mutableListOf<String?>()

    private fun <T> answer(call: String, token: String?, value: () -> T?): ForgeResult<T> {
        calls += call
        tokens += token
        failure?.let { return ForgeResult.Failure(it) }
        @Suppress("UNCHECKED_CAST")
        return value()?.let { ForgeResult.Success(it) } ?: ForgeResult.Success(null as T)
    }

    override suspend fun repo(token: String?, id: RepoId): ForgeResult<RepoDetails> {
        calls += "repo:${id.fullName}"
        tokens += token
        failure?.let { return ForgeResult.Failure(it) }
        return details[id]?.let { ForgeResult.Success(it) } ?: ForgeResult.Failure(ForgeError.Http(404, "Not Found"))
    }

    val rights = mutableMapOf<RepoId, RepoRights>()

    override suspend fun repoAndRights(token: String?, id: RepoId): ForgeResult<Pair<RepoDetails, RepoRights?>> =
        repo(token, id).map { it to rights[id]?.takeIf { token != null } }

    override suspend fun readme(token: String?, id: RepoId, ref: String?) =
        answer<Readme?>("readme:${id.fullName}" + (ref?.let { "@$it" } ?: ""), token) { readmes[id] }

    override suspend fun refs(token: String?, id: RepoId) = answer("refs:${id.fullName}", token) { refs }

    override suspend fun contents(token: String?, id: RepoId, path: String, ref: String): ForgeResult<List<RepoFile>> =
        answer("contents:${id.fullName}:$path@$ref", token) { directories[id to path] ?: emptyList() }

    var fundingLinks: ForgeResult<List<fr.arthurbrugiere.forgeline.core.model.FundingLink>> = ForgeResult.Failure(fr.arthurbrugiere.forgeline.core.forge.ForgeError.Unsupported)

    override suspend fun fundingLinks(token: String?, id: RepoId) = fundingLinks

    override suspend fun fileText(token: String?, id: RepoId, path: String, ref: String): ForgeResult<String> =
        answer("file:${id.fullName}:$path@$ref", token) { files[id to path] ?: "" }

    override suspend fun commitFile(token: String, id: RepoId, change: fr.arthurbrugiere.forgeline.core.model.FileEdit): ForgeResult<Unit> =
        answer("commitFile:${id.fullName}:${change.path}@${change.branch}" + (change.fromBranch?.let { "<$it" } ?: ""), token) { Unit }

    private fun List<IssueSummary>.matching(query: IssueQuery) =
        filter { (it.state == IssueState.OPEN) == query.open && it.title.contains(query.text.trim(), ignoreCase = true) }

    override suspend fun issues(token: String?, id: RepoId, query: IssueQuery) =
        answer("issues:${id.fullName}${query.suffix}", token) { issues.matching(query) }

    override suspend fun pullRequests(token: String?, id: RepoId, query: IssueQuery) =
        answer("pulls:${id.fullName}${query.suffix}", token) { pulls.matching(query) }

    var pinned = emptyList<IssueSummary>()

    override suspend fun pinnedIssues(token: String?, id: RepoId) = answer("pinned:${id.fullName}", token) { pinned }

    override suspend fun releases(token: String?, id: RepoId) = answer("releases:${id.fullName}", token) { releases }

    var forks: List<fr.arthurbrugiere.forgeline.core.model.RepoSummary> = emptyList()

    override suspend fun forks(token: String?, id: RepoId, page: Int) =
        answer("forks:${id.fullName}:$page", token) { fr.arthurbrugiere.forgeline.core.model.RepoPage(forks, null) }

    override suspend fun release(token: String?, id: RepoId, tag: String): ForgeResult<Release> {
        calls += "release:${id.fullName}@$tag"
        tokens += token
        failure?.let { return ForgeResult.Failure(it) }
        return releases.firstOrNull { it.tag == tag }?.let { ForgeResult.Success(it.copy(isLatest = false)) } ?: ForgeResult.Failure(ForgeError.Http(404, "Not Found"))
    }

    override var releaseReactions: List<fr.arthurbrugiere.forgeline.core.model.Reaction> = emptyList()

    var releaseReactionCounts: Map<fr.arthurbrugiere.forgeline.core.model.Reaction, Int> = emptyMap()

    override suspend fun toggleReleaseReaction(token: String, id: RepoId, tag: String, reaction: fr.arthurbrugiere.forgeline.core.model.Reaction) =
        answer("react:${id.fullName}@$tag:$reaction", token) { releaseReactionCounts }

    override suspend fun createRelease(token: String, id: RepoId, draft: fr.arthurbrugiere.forgeline.core.model.ReleaseDraft) =
        answer("createRelease:${id.fullName}@${draft.tag}<-${draft.target}", token) { draft.tag }

    override suspend fun updateRelease(token: String, id: RepoId, draft: fr.arthurbrugiere.forgeline.core.model.ReleaseDraft) =
        answer("updateRelease:${id.fullName}@${draft.tag}:${draft.name}:${draft.isPrerelease}", token) { }

    override suspend fun deleteRelease(token: String, id: RepoId, tag: String) = answer("deleteRelease:${id.fullName}@$tag", token) { }

    override suspend fun workflowRuns(token: String?, id: RepoId) = answer("runs:${id.fullName}", token) { runs }

    val discussionPages = mutableMapOf<String?, fr.arthurbrugiere.forgeline.core.model.DiscussionPage>()
    val discussions = mutableMapOf<Int, fr.arthurbrugiere.forgeline.core.model.Discussion>()

    override suspend fun discussions(token: String?, id: RepoId, after: String?) =
        answer("discussions:${id.fullName}${after?.let { " after $it" }.orEmpty()}", token) { discussionPages[after] }

    override suspend fun discussion(token: String?, id: RepoId, number: Int) = answer("discussion:${id.fullName}#$number", token) { discussions[number] }

    var wikiPageList: List<fr.arthurbrugiere.forgeline.core.model.WikiPageSummary>? = null
    val wikiPageByKey = mutableMapOf<String, fr.arthurbrugiere.forgeline.core.model.WikiPage>()

    override suspend fun wikiPages(token: String?, id: RepoId): ForgeResult<List<fr.arthurbrugiere.forgeline.core.model.WikiPageSummary>> =
        wikiPageList?.let { pages -> answer("wikiPages:${id.fullName}", token) { pages } } ?: ForgeResult.Failure(ForgeError.Unsupported)

    override suspend fun wikiPage(token: String?, id: RepoId, key: String): ForgeResult<fr.arthurbrugiere.forgeline.core.model.WikiPage> {
        calls += "wikiPage:${id.fullName}:$key"
        tokens += token
        failure?.let { return ForgeResult.Failure(it) }
        return wikiPageByKey[key]?.let { ForgeResult.Success(it) } ?: ForgeResult.Failure(ForgeError.Http(404, "Not Found"))
    }

    override fun rawBaseUrl(id: RepoId, ref: String) = "https://raw.example/${id.fullName}/$ref/"

    override fun blobBaseUrl(id: RepoId, ref: String) = "https://blob.example/${id.fullName}/$ref/"
}

fun repoDetails(fullName: String, defaultBranch: String = "main", stars: Int = 100): RepoDetails {
    val (owner, name) = fullName.split('/')
    return RepoDetails(
        id = RepoId(owner, name), description = "About $fullName", homepage = null, topics = listOf("kotlin"),
        stars = stars, forks = 3, watchers = 2, language = "Kotlin", license = "MIT", defaultBranch = defaultBranch,
        ownerAvatarUrl = null, isFork = false, isArchived = false, pushedAt = null,
    )
}

fun issueSummary(number: Int, title: String, isPullRequest: Boolean = false, state: IssueState = IssueState.OPEN) = fr.arthurbrugiere.forgeline.core.model.IssueSummary(
    number = number,
    title = title,
    state = state,
    author = fr.arthurbrugiere.forgeline.core.model.ForgeUser("octocat", null, null),
    comments = if (isPullRequest) null else 2,
    createdAt = java.time.Instant.parse("2026-09-26T08:00:00Z"),
    labels = listOf(fr.arthurbrugiere.forgeline.core.model.Label("bug", "d73a4a")),
    isPullRequest = isPullRequest,
    isDraft = false,
)

val IssueQuery.suffix: String get() = (if (open) "" else " closed") + (if (text.isBlank()) "" else " \"${text.trim()}\"") + (if (page == 1) "" else " page $page") +
    listOfNotNull(label?.let { " label:$it" }, author?.let { " author:$it" }, assignee?.let { " assignee:$it" }, milestone?.let { " milestone:$it" }).joinToString("")

fun discussionSummary(number: Int, title: String, category: String? = "Q&A", comments: Int = 0, isAnswered: Boolean? = false, upvotes: Int = 0) =
    fr.arthurbrugiere.forgeline.core.model.DiscussionSummary(
        number, title, fr.arthurbrugiere.forgeline.core.model.ForgeUser("alice", null, null), java.time.Instant.parse("2026-09-26T08:00:00Z"), category, comments, upvotes, isAnswered,
    )

fun discussionComment(id: String, body: String, login: String = "bob", isAnswer: Boolean = false, upvotes: Int = 0, replies: List<fr.arthurbrugiere.forgeline.core.model.DiscussionComment> = emptyList()) =
    fr.arthurbrugiere.forgeline.core.model.DiscussionComment(
        id, fr.arthurbrugiere.forgeline.core.model.ForgeUser(login, null, null), body, java.time.Instant.parse("2026-09-26T09:00:00Z"), upvotes, isAnswer, replies,
    )
