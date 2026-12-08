package fr.arthurbrugiere.forgeline.forge.gitlab

import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.forge.IssueApi
import fr.arthurbrugiere.forgeline.core.model.AttachmentRule
import fr.arthurbrugiere.forgeline.core.model.CloseReason
import fr.arthurbrugiere.forgeline.core.model.ConversationAction
import fr.arthurbrugiere.forgeline.core.model.ConversationEvent
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.ForgeUser
import fr.arthurbrugiere.forgeline.core.model.IssueDetails
import fr.arthurbrugiere.forgeline.core.model.IssueRef
import fr.arthurbrugiere.forgeline.core.model.IssueState
import fr.arthurbrugiere.forgeline.core.model.IssueTemplate
import fr.arthurbrugiere.forgeline.core.model.Label
import fr.arthurbrugiere.forgeline.core.model.LabelDraft
import fr.arthurbrugiere.forgeline.core.model.LinkedIssue
import fr.arthurbrugiere.forgeline.core.model.Milestone
import fr.arthurbrugiere.forgeline.core.model.MilestoneDetails
import fr.arthurbrugiere.forgeline.core.model.MilestoneDraft
import fr.arthurbrugiere.forgeline.core.model.MilestoneState
import fr.arthurbrugiere.forgeline.core.model.Reaction
import fr.arthurbrugiere.forgeline.core.model.RepoAccess
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.RepoLabel
import fr.arthurbrugiere.forgeline.core.model.RepoRights
import fr.arthurbrugiere.forgeline.core.model.SavedReply
import fr.arthurbrugiere.forgeline.core.model.TimeTracking
import fr.arthurbrugiere.forgeline.core.model.TimelineItem
import fr.arthurbrugiere.forgeline.core.model.TimelinePage
import fr.arthurbrugiere.forgeline.forge.common.ForgeJson
import fr.arthurbrugiere.forgeline.forge.common.forgeCall
import fr.arthurbrugiere.forgeline.forge.common.orNull
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.forms.MultiPartFormDataContent
import io.ktor.client.request.forms.formData
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.appendPathSegments
import io.ktor.http.takeFrom
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.put
import java.time.Duration
import java.time.Instant
import java.time.LocalDate

class GitLabIssueApi(
    private val httpClient: HttpClient,
    private val forge: ForgeInstance = ForgeInstance.GitLab,
) : IssueApi {
    override val actions: Set<ConversationAction> = setOf(
        ConversationAction.LABELS,
        ConversationAction.ASSIGNEES,
        ConversationAction.MILESTONE,
        ConversationAction.LOCK,
        ConversationAction.DUE_DATE,
        ConversationAction.TIME_TRACKING,
        ConversationAction.DELETE,
        ConversationAction.REVIEWERS,
        ConversationAction.DRAFT,
    )

    override val issueOnly: Set<ConversationAction> = setOf(ConversationAction.DUE_DATE, ConversationAction.DELETE)

    private fun targetKind(ref: IssueRef): String =
        if (ref.isPullRequest == true) "merge_requests" else "issues"

    override suspend fun issue(token: String?, ref: IssueRef): ForgeResult<IssueDetails> = forgeCall {
        if (ref.isPullRequest == true) fetchMergeRequest(token, ref) else fetchIssue(token, ref)
    }

    private suspend fun fetchIssue(token: String?, ref: IssueRef): ForgeResult<IssueDetails> = coroutineScope {
        val reactionsDeferred = async {
            httpClient.gitlabApi(ref.repo.forge, token, "projects", ref.repo.fullName, "issues", ref.number.toString(), "award_emoji")
        }
        val response = httpClient.gitlabApi(ref.repo.forge, token, "projects", ref.repo.fullName, "issues", ref.number.toString())
        if (response.status != HttpStatusCode.OK) return@coroutineScope response.failure()

        val issueJson = response.body<GitLabIssueJson>()
        val reactionsRes = reactionsDeferred.await()
        val reactions = if (reactionsRes.status == HttpStatusCode.OK) {
            parseReactions(reactionsRes.body<List<GitLabAwardEmojiJson>>())
        } else {
            emptyMap()
        }
        ForgeResult.Success(issueJson.toDetails(ref.repo, reactions))
    }

    private suspend fun fetchMergeRequest(token: String?, ref: IssueRef): ForgeResult<IssueDetails> = coroutineScope {
        val reactionsDeferred = async {
            httpClient.gitlabApi(ref.repo.forge, token, "projects", ref.repo.fullName, "merge_requests", ref.number.toString(), "award_emoji")
        }
        val response = httpClient.gitlabApi(ref.repo.forge, token, "projects", ref.repo.fullName, "merge_requests", ref.number.toString())
        if (response.status != HttpStatusCode.OK) return@coroutineScope response.failure()

        val mrJson = response.body<GitLabMergeRequestJson>()
        val reactionsRes = reactionsDeferred.await()
        val reactions = if (reactionsRes.status == HttpStatusCode.OK) {
            parseReactions(reactionsRes.body<List<GitLabAwardEmojiJson>>())
        } else {
            emptyMap()
        }
        ForgeResult.Success(mrJson.toDetails(ref.repo, reactions))
    }

    private fun parseReactions(emojis: List<GitLabAwardEmojiJson>): Map<Reaction, Int> {
        val counts = mutableMapOf<Reaction, Int>()
        for (emoji in emojis) {
            val reaction = emoji.toReaction() ?: continue
            counts[reaction] = (counts[reaction] ?: 0) + 1
        }
        return counts
    }

    private fun withoutEchoes(changes: List<TimelineItem.StateChanged>): List<TimelineItem.StateChanged> =
        changes.filterIndexed { index, change ->
            val before = changes.getOrNull(index - 1)
            !(
                change.commit == null && before?.commit != null && before.change == change.change &&
                    before.actor?.login == change.actor?.login && Duration.between(before.createdAt, change.createdAt) <= ECHO_WINDOW
                )
        }

    private suspend fun withCommitMessages(token: String?, repo: RepoId, changes: List<TimelineItem.StateChanged>): List<TimelineItem.StateChanged> = coroutineScope {
        changes.map { change ->
            val commit = change.commit ?: return@map async { change }
            async {
                val message = orNull {
                    val response = httpClient.gitlabApi(repo.forge, token, "projects", repo.fullName, "repository", "commits", commit.sha)
                    if (response.status == HttpStatusCode.OK) response.body<GitLabCommitMessageJson>().message else null
                }
                if (message == null) change else change.copy(commit = commit.copy(message = message))
            }
        }.awaitAll()
    }

    override suspend fun timeline(token: String?, ref: IssueRef, page: Int): ForgeResult<TimelinePage> = forgeCall {
        coroutineScope {
            val kind = targetKind(ref)
            val stateEvents = async { resourceEvents<GitLabStateEventJson>(token, ref, kind, "resource_state_events") }
            val labelEvents = async { resourceEvents<GitLabLabelEventJson>(token, ref, kind, "resource_label_events") }
            val milestoneEvents = async { resourceEvents<GitLabMilestoneEventJson>(token, ref, kind, "resource_milestone_events") }
            val weightEvents = async { if (kind == "issues") resourceEvents<GitLabWeightEventJson>(token, ref, kind, "resource_weight_events") else emptyList() }
            val iterationEvents = async { if (kind == "issues") resourceEvents<GitLabIterationEventJson>(token, ref, kind, "resource_iteration_events") else emptyList() }
            val response = httpClient.gitlabApi(
                ref.repo.forge, token, "projects", ref.repo.fullName, kind, ref.number.toString(), "notes",
                query = mapOf("sort" to "asc", "page" to page.toString(), "per_page" to "$NOTES_PER_PAGE"),
            )
            if (response.status != HttpStatusCode.OK) {
                listOf(stateEvents, labelEvents, milestoneEvents, weightEvents, iterationEvents).forEach { it.cancel() }
                return@coroutineScope response.failure()
            }
            val notes = response.body<List<GitLabNoteJson>>().flatMap { it.toTimelineItems(ref.repo) }
            val nextPage = response.nextPage()
            val from = if (page == 1) Instant.MIN else notes.firstOrNull()?.createdAt ?: Instant.MIN
            val until = if (nextPage == null) Instant.MAX else notes.lastOrNull()?.createdAt ?: Instant.MIN
            fun TimelineItem.inStretch() = createdAt.let { it != null && it >= from && it <= until }
            val states = withCommitMessages(token, ref.repo, withoutEchoes(stateEvents.await().mapNotNull { it.toTimelineItem(ref.repo) }.filter { it.inStretch() }))
            val others = (
                labelEvents.await().mapNotNull { it.toTimelineItem() } +
                    milestoneEvents.await().mapNotNull { it.toTimelineItem() } +
                    weightEvents.await().mapNotNull { it.toTimelineItem() } +
                    iterationEvents.await().mapNotNull { it.toTimelineItem() }
                ).filter { it.inStretch() }
            ForgeResult.Success(TimelinePage((notes + states + others).sortedBy { it.createdAt ?: Instant.MIN }, nextPage, response.lastPage()))
        }
    }

    private suspend inline fun <reified T> resourceEvents(token: String?, ref: IssueRef, kind: String, segment: String): List<T> {
        val events = mutableListOf<T>()
        for (page in 1..RESOURCE_PAGES) {
            val response = orNull {
                httpClient.gitlabApi(ref.repo.forge, token, "projects", ref.repo.fullName, kind, ref.number.toString(), segment, query = mapOf("per_page" to "100", "page" to "$page"))
            } ?: break
            if (response.status != HttpStatusCode.OK) break
            val read = orNull { response.body<List<T>>() } ?: break
            events += read
            if (response.nextPage() == null) break
        }
        return events
    }

    private fun GitLabNoteJson.toTimelineItems(home: RepoId): List<TimelineItem> {
        if (type == "DiffNote") return emptyList()
        if (!system) return listOf(toComment())
        return systemNoteItems(id, body, author?.toForgeUser(), gitlabInstant(createdAt) ?: Instant.EPOCH, home)
    }

    override suspend fun comment(token: String, ref: IssueRef, body: String): ForgeResult<TimelineItem.Comment> = forgeCall {
        val kind = targetKind(ref)
        val payload = buildJsonObject { put("body", body) }
        httpClient.gitlabApi(
            ref.repo.forge, token, "projects", ref.repo.fullName, kind, ref.number.toString(), "notes",
            method = HttpMethod.Post,
            body = payload,
        ).toResult { body<GitLabNoteJson>().toComment() }
    }

    override val editsComments: Boolean = true

    override val reacts: Boolean = true

    override suspend fun editComment(token: String, ref: IssueRef, commentId: Long, body: String): ForgeResult<Unit> = forgeCall {
        httpClient.gitlabApi(
            ref.repo.forge, token, "projects", ref.repo.fullName, targetKind(ref), ref.number.toString(), "notes", commentId.toString(),
            method = HttpMethod.Put,
            body = buildJsonObject { put("body", body) },
        ).toResult { }
    }

    override suspend fun deleteComment(token: String, ref: IssueRef, commentId: Long): ForgeResult<Unit> = forgeCall {
        httpClient.gitlabApi(
            ref.repo.forge, token, "projects", ref.repo.fullName, targetKind(ref), ref.number.toString(), "notes", commentId.toString(),
            method = HttpMethod.Delete,
        ).toResult { }
    }

    override suspend fun edit(token: String, ref: IssueRef, title: String, body: String): ForgeResult<Unit> = forgeCall {
        httpClient.gitlabApi(
            ref.repo.forge, token, "projects", ref.repo.fullName, targetKind(ref), ref.number.toString(),
            method = HttpMethod.Put,
            body = buildJsonObject {
                put("title", title)
                put("description", body)
            },
        ).toResult { }
    }

    override suspend fun toggleReaction(token: String, login: String, ref: IssueRef, commentId: Long?, reaction: Reaction): ForgeResult<Map<Reaction, Int>> = forgeCall {
        val target = listOfNotNull("projects", ref.repo.fullName, targetKind(ref), ref.number.toString(), commentId?.let { "notes" }, commentId?.toString(), "award_emoji").toTypedArray()
        val listed = httpClient.gitlabApi(ref.repo.forge, token, *target, query = mapOf("per_page" to "100"))
        if (listed.status != HttpStatusCode.OK) return@forgeCall listed.failure()
        val given = listed.body<List<GitLabAwardEmojiJson>>()
        val mine = given.firstOrNull { it.toReaction() == reaction && it.user?.username.equals(login, ignoreCase = true) }
        val changed = if (mine != null) {
            httpClient.gitlabApi(ref.repo.forge, token, *target, mine.id.toString(), method = HttpMethod.Delete)
        } else {
            httpClient.gitlabApi(ref.repo.forge, token, *target, method = HttpMethod.Post, body = buildJsonObject { put("name", reaction.awardName) })
        }
        if (changed.status.value !in 200..299) return@forgeCall changed.failure()
        val counts = parseReactions(given)
        val now = (counts[reaction] ?: 0) + if (mine != null) -1 else 1
        ForgeResult.Success(if (now > 0) counts + (reaction to now) else counts - reaction)
    }

    private val Reaction.awardName: String
        get() = when (this) {
            Reaction.THUMBS_UP -> "thumbsup"
            Reaction.THUMBS_DOWN -> "thumbsdown"
            Reaction.LAUGH -> "laughing"
            Reaction.HOORAY -> "tada"
            Reaction.CONFUSED -> "confused"
            Reaction.HEART -> "heart"
            Reaction.ROCKET -> "rocket"
            Reaction.EYES -> "eyes"
        }

    override val attachments: AttachmentRule = AttachmentRule.ANYONE

    override suspend fun attach(token: String, ref: IssueRef, name: String, mimeType: String, bytes: ByteArray): ForgeResult<String> =
        attachToRepository(token, ref.repo, name, mimeType, bytes)

    override val attachesToRepository: Boolean = true

    override suspend fun attachToRepository(token: String, repo: RepoId, name: String, mimeType: String, bytes: ByteArray): ForgeResult<String> = forgeCall {
        httpClient.post {
            url {
                takeFrom("${repo.forge.webUrl}/api/v4")
                appendPathSegments(listOf("projects", repo.fullName, "uploads"), encodeSlash = true)
            }
            header(HttpHeaders.Accept, "application/json")
            header(HttpHeaders.Authorization, "Bearer $token")
            setBody(
                MultiPartFormDataContent(
                    formData {
                        append(
                            "file", bytes,
                            Headers.build {
                                append(HttpHeaders.ContentType, mimeType)
                                append(HttpHeaders.ContentDisposition, "filename=\"${name.replace("\"", "")}\"")
                            },
                        )
                    },
                ),
            )
        }.toResult {
            val kept = body<GitLabUploadJson>()
            "![${kept.alt.replace(Regex("""[\[\]\\]"""), "").ifBlank { "image" }}](${repo.forge.webUrl}${kept.fullPath})"
        }
    }

    override suspend fun create(token: String, repo: RepoId, title: String, body: String, labels: List<String>): ForgeResult<IssueDetails> = forgeCall {
        val payload = buildJsonObject {
            put("title", title)
            put("description", body)
            if (labels.isNotEmpty()) put("labels", labels.joinToString(","))
        }
        httpClient.gitlabApi(
            repo.forge, token, "projects", repo.fullName, "issues",
            method = HttpMethod.Post,
            body = payload,
        ).toResult { body<GitLabIssueJson>().toDetails(repo) }
    }

    override suspend fun issueTemplates(token: String, repo: RepoId): ForgeResult<List<IssueTemplate>> = forgeCall {
        httpClient.gitlabApi(repo.forge, token, "projects", repo.fullName, "templates", "issues", query = mapOf("per_page" to "100"))
            .toResult { body<List<GitLabTemplateJson>>().map { IssueTemplate(it.key, it.name) } }
    }

    override suspend fun issueTemplate(token: String, repo: RepoId, template: IssueTemplate): ForgeResult<IssueTemplate> = forgeCall {
        if (template.body != null) return@forgeCall ForgeResult.Success(template)
        httpClient.gitlabApi(repo.forge, token, "projects", repo.fullName, "templates", "issues", template.key)
            .toResult { template.copy(body = body<GitLabTemplateJson>().content.orEmpty()) }
    }

    override suspend fun setOpen(token: String, ref: IssueRef, open: Boolean, reason: CloseReason?): ForgeResult<Unit> = forgeCall {
        val kind = targetKind(ref)
        val payload = buildJsonObject {
            put("state_event", if (open) "reopen" else "close")
        }
        httpClient.gitlabApi(
            ref.repo.forge, token, "projects", ref.repo.fullName, kind, ref.number.toString(),
            method = HttpMethod.Put,
            body = payload,
        ).toResult { }
    }

    override suspend fun access(token: String, repo: RepoId): ForgeResult<RepoRights> = forgeCall {
        httpClient.gitlabApi(repo.forge, token, "projects", repo.fullName).toResult { body<GitLabProjectJson>().toRights() }
    }

    override suspend fun labels(token: String, repo: RepoId): ForgeResult<List<Label>> = forgeCall {
        httpClient.gitlabApi(repo.forge, token, "projects", repo.fullName, "labels", query = mapOf("per_page" to "100"))
            .toResult { body<List<GitLabLabelJson>>().map { it.toModel() } }
    }

    override val keepsSavedReplies: Boolean = true

    override suspend fun savedReplies(token: String): ForgeResult<List<SavedReply>> = forgeCall {
        httpClient.gitlabGraphQl(forge, token, "{ currentUser { savedReplies(first: 50) { nodes { name content } } } }").toResult {
            val nodes = ForgeJson.parseToJsonElement(bodyAsText()).let { it as? kotlinx.serialization.json.JsonObject }
                ?.get("data")?.let { it as? kotlinx.serialization.json.JsonObject }
                ?.get("currentUser")?.let { it as? kotlinx.serialization.json.JsonObject }
                ?.get("savedReplies")?.let { it as? kotlinx.serialization.json.JsonObject }
                ?.get("nodes")
            nodes?.let { runCatching { ForgeJson.decodeFromJsonElement<List<GitLabSavedReplyJson>>(it) }.getOrNull() }.orEmpty().map { SavedReply(it.name, it.content) }
        }
    }

    override suspend fun closingPulls(token: String?, ref: IssueRef): ForgeResult<List<LinkedIssue>> = forgeCall {
        httpClient.gitlabApi(ref.repo.forge, token, "projects", ref.repo.fullName, "issues", ref.number.toString(), "closed_by")
            .toResult { body<List<GitLabClosingMrJson>>().mapNotNull { it.toModel(ref.repo) } }
    }

    override suspend fun createLabel(token: String, repo: RepoId, name: String, color: String): ForgeResult<Label> = forgeCall {
        httpClient.gitlabApi(
            repo.forge, token, "projects", repo.fullName, "labels", method = HttpMethod.Post,
            body = buildJsonObject {
                put("name", name)
                put("color", color)
            },
        ).toResult { body<GitLabLabelJson>().toModel() }
    }

    override suspend fun setLabels(token: String, ref: IssueRef, names: List<String>): ForgeResult<Unit> = forgeCall {
        val kind = targetKind(ref)
        val payload = buildJsonObject {
            put("labels", names.joinToString(","))
        }
        httpClient.gitlabApi(
            ref.repo.forge, token, "projects", ref.repo.fullName, kind, ref.number.toString(),
            method = HttpMethod.Put,
            body = payload,
        ).toResult { }
    }

    override suspend fun assignable(token: String, repo: RepoId): ForgeResult<List<ForgeUser>> = forgeCall {
        httpClient.gitlabApi(repo.forge, token, "projects", repo.fullName, "users", query = mapOf("per_page" to "100"))
            .toResult { body<List<GitLabUserJson>>().map { it.toForgeUser() } }
    }

    override suspend fun setAssignees(token: String, ref: IssueRef, logins: List<String>): ForgeResult<Unit> = setPeople(token, ref, "assignee_ids", logins)

    override suspend fun setReviewers(token: String, ref: IssueRef, logins: List<String>): ForgeResult<Unit> = setPeople(token, ref, "reviewer_ids", logins)

    private suspend fun setPeople(token: String, ref: IssueRef, field: String, logins: List<String>): ForgeResult<Unit> = forgeCall {
        val kind = targetKind(ref)
        val membersRes = httpClient.gitlabApi(ref.repo.forge, token, "projects", ref.repo.fullName, "users", query = mapOf("per_page" to "100"))
        if (membersRes.status != HttpStatusCode.OK) return@forgeCall membersRes.failure()
        val members = membersRes.body<List<GitLabUserJson>>()
        val ids = logins.mapNotNull { login -> members.firstOrNull { it.username.equals(login, ignoreCase = true) }?.id }

        val payload = buildJsonObject {
            put(field, ids.joinToString(","))
        }
        httpClient.gitlabApi(
            ref.repo.forge, token, "projects", ref.repo.fullName, kind, ref.number.toString(),
            method = HttpMethod.Put,
            body = payload,
        ).toResult { }
    }

    override suspend fun setDraft(token: String, ref: IssueRef, draft: Boolean): ForgeResult<Unit> = forgeCall {
        val current = httpClient.gitlabApi(ref.repo.forge, token, "projects", ref.repo.fullName, "merge_requests", ref.number.toString())
        if (current.status != HttpStatusCode.OK) return@forgeCall current.failure()
        val request = current.body<GitLabMergeRequestJson>()
        if (request.isDraft == draft) return@forgeCall ForgeResult.Success(Unit)
        val title = if (draft) "Draft: ${request.title}" else request.title.replace(gitLabDraftMark, "")
        httpClient.gitlabApi(
            ref.repo.forge, token, "projects", ref.repo.fullName, "merge_requests", ref.number.toString(),
            method = HttpMethod.Put,
            body = buildJsonObject { put("title", title) },
        ).toResult { }
    }

    override suspend fun setBase(token: String, ref: IssueRef, branch: String): ForgeResult<Unit> = forgeCall {
        if (ref.isPullRequest != true) return@forgeCall ForgeResult.Failure(ForgeError.Unsupported)
        httpClient.gitlabApi(
            ref.repo.forge, token, "projects", ref.repo.fullName, "merge_requests", ref.number.toString(),
            method = HttpMethod.Put,
            body = buildJsonObject { put("target_branch", branch) },
        ).toResult { }
    }

    override suspend fun milestones(token: String, repo: RepoId): ForgeResult<List<Milestone>> = forgeCall {
        httpClient.gitlabApi(repo.forge, token, "projects", repo.fullName, "milestones", query = mapOf("state" to "active", "per_page" to "100"))
            .toResult { body<List<GitLabMilestoneJson>>().map { Milestone(it.id, it.title) } }
    }

    override val managesLabels: Boolean = true

    override suspend fun repoLabels(token: String, repo: RepoId): ForgeResult<List<RepoLabel>> = forgeCall {
        httpClient.gitlabApi(repo.forge, token, "projects", repo.fullName, "labels", query = mapOf("per_page" to "100", "include_ancestor_groups" to "false"))
            .toResult { body<List<GitLabLabelJson>>().map { it.toRepoLabel() } }
    }

    override suspend fun createLabel(token: String, repo: RepoId, draft: LabelDraft): ForgeResult<RepoLabel> = forgeCall {
        httpClient.gitlabApi(
            repo.forge, token, "projects", repo.fullName, "labels", method = HttpMethod.Post,
            body = buildJsonObject {
                put("name", draft.name.trim())
                put("color", "#${draft.hex}")
                put("description", draft.trimmedDescription)
            },
        ).toResult { body<GitLabLabelJson>().toRepoLabel() }
    }

    override suspend fun updateLabel(token: String, repo: RepoId, label: RepoLabel, draft: LabelDraft): ForgeResult<RepoLabel> = forgeCall {
        httpClient.gitlabApi(
            repo.forge, token, "projects", repo.fullName, "labels", label.id, method = HttpMethod.Put,
            body = buildJsonObject {
                if (draft.name.trim() != label.name) put("new_name", draft.name.trim())
                put("color", "#${draft.hex}")
                put("description", draft.trimmedDescription)
            },
        ).toResult { body<GitLabLabelJson>().toRepoLabel() }
    }

    override suspend fun deleteLabel(token: String, repo: RepoId, label: RepoLabel): ForgeResult<Unit> = forgeCall {
        httpClient.gitlabApi(repo.forge, token, "projects", repo.fullName, "labels", label.id, method = HttpMethod.Delete).toResult { }
    }

    override val managesMilestones: Boolean = true

    override suspend fun milestoneDetails(token: String?, repo: RepoId, state: MilestoneState): ForgeResult<List<MilestoneDetails>> = forgeCall {
        val listed = httpClient.gitlabApi(
            repo.forge, token, "projects", repo.fullName, "milestones",
            query = mapOf("state" to if (state == MilestoneState.OPEN) "active" else "closed", "per_page" to "100"),
        )
        if (listed.status != HttpStatusCode.OK) return@forgeCall listed.failure()
        val milestones = listed.body<List<GitLabMilestoneJson>>()
        val counted = coroutineScope { milestones.map { milestone -> async { counts(token, repo, milestone.title) } }.awaitAll() }
        val details = milestones.zip(counted) { milestone, counts -> milestone.toDetails(counts) }
        ForgeResult.Success(if (state == MilestoneState.OPEN) details.sortedWith(compareBy(nullsLast()) { it.dueOn }) else details)
    }

    private suspend fun counts(token: String?, repo: RepoId, title: String): GitLabIssueCountsJson? {
        val answer = httpClient.gitlabApi(repo.forge, token, "projects", repo.fullName, "issues_statistics", query = mapOf("milestone" to title, "scope" to "all"))
        if (answer.status != HttpStatusCode.OK) return null
        return answer.body<GitLabIssueStatisticsJson>().statistics?.counts
    }

    override suspend fun createMilestone(token: String, repo: RepoId, draft: MilestoneDraft): ForgeResult<MilestoneDetails> = forgeCall {
        httpClient.gitlabApi(repo.forge, token, "projects", repo.fullName, "milestones", method = HttpMethod.Post, body = draft.toGitLab())
            .toResult { body<GitLabMilestoneJson>().toDetails(GitLabIssueCountsJson()) }
    }

    override suspend fun updateMilestone(token: String, repo: RepoId, milestone: MilestoneDetails, draft: MilestoneDraft): ForgeResult<MilestoneDetails> =
        putMilestone(token, repo, milestone, draft.toGitLab())

    override suspend fun setMilestoneState(token: String, repo: RepoId, milestone: MilestoneDetails, state: MilestoneState): ForgeResult<MilestoneDetails> =
        putMilestone(token, repo, milestone, buildJsonObject { put("state_event", if (state == MilestoneState.OPEN) "activate" else "close") })

    private suspend fun putMilestone(token: String, repo: RepoId, milestone: MilestoneDetails, body: JsonObject) = forgeCall {
        httpClient.gitlabApi(repo.forge, token, "projects", repo.fullName, "milestones", milestone.id.toString(), method = HttpMethod.Put, body = body)
            .toResult { body<GitLabMilestoneJson>().toDetails().copy(openIssues = milestone.openIssues, closedIssues = milestone.closedIssues) }
    }

    override suspend fun deleteMilestone(token: String, repo: RepoId, milestone: MilestoneDetails): ForgeResult<Unit> = forgeCall {
        httpClient.gitlabApi(repo.forge, token, "projects", repo.fullName, "milestones", milestone.id.toString(), method = HttpMethod.Delete).toResult { }
    }

    private fun MilestoneDraft.toGitLab() = buildJsonObject {
        put("title", title.trim())
        put("description", description.trim())
        if (dueOn == null) put("due_date", JsonNull) else put("due_date", dueOn.toString())
    }

    override suspend fun setMilestone(token: String, ref: IssueRef, milestone: Milestone?): ForgeResult<Unit> = forgeCall {
        val kind = targetKind(ref)
        val payload = buildJsonObject {
            put("milestone_id", milestone?.id ?: 0L)
        }
        httpClient.gitlabApi(
            ref.repo.forge, token, "projects", ref.repo.fullName, kind, ref.number.toString(),
            method = HttpMethod.Put,
            body = payload,
        ).toResult { }
    }

    override suspend fun setLocked(token: String, ref: IssueRef, locked: Boolean): ForgeResult<Unit> = forgeCall {
        val kind = targetKind(ref)
        val payload = buildJsonObject {
            put("discussion_locked", locked)
        }
        httpClient.gitlabApi(
            ref.repo.forge, token, "projects", ref.repo.fullName, kind, ref.number.toString(),
            method = HttpMethod.Put,
            body = payload,
        ).toResult { }
    }

    override suspend fun isSubscribed(token: String, login: String, ref: IssueRef): ForgeResult<Boolean> = forgeCall {
        httpClient.gitlabApi(ref.repo.forge, token, "projects", ref.repo.fullName, targetKind(ref), ref.number.toString())
            .toResult { body<GitLabSubscribedJson>().subscribed }
    }

    override suspend fun setSubscribed(token: String, login: String, ref: IssueRef, subscribed: Boolean): ForgeResult<Unit> = forgeCall {
        val answer = httpClient.gitlabApi(
            ref.repo.forge, token, "projects", ref.repo.fullName, targetKind(ref), ref.number.toString(), if (subscribed) "subscribe" else "unsubscribe",
            method = HttpMethod.Post,
        )
        if (answer.status == HttpStatusCode.NotModified) ForgeResult.Success(Unit) else answer.toResult { }
    }

    override suspend fun setDueDate(token: String, ref: IssueRef, date: LocalDate?): ForgeResult<Unit> = forgeCall {
        if (ref.isPullRequest == true) return@forgeCall ForgeResult.Failure(ForgeError.Unsupported)
        val payload = buildJsonObject {
            put("due_date", date?.toString() ?: "")
        }
        httpClient.gitlabApi(
            ref.repo.forge, token, "projects", ref.repo.fullName, "issues", ref.number.toString(),
            method = HttpMethod.Put,
            body = payload,
        ).toResult { }
    }

    override suspend fun timeTracking(token: String, ref: IssueRef): ForgeResult<TimeTracking> = forgeCall {
        val kind = targetKind(ref)
        httpClient.gitlabApi(ref.repo.forge, token, "projects", ref.repo.fullName, kind, ref.number.toString(), "time_stats")
            .toResult {
                val stats = body<GitLabTimeStatsJson>()
                TimeTracking(totalSeconds = stats.totalTimeSpent, runningSince = null)
            }
    }

    override suspend fun addTime(token: String, ref: IssueRef, seconds: Long): ForgeResult<Unit> = forgeCall {
        val kind = targetKind(ref)
        httpClient.gitlabApi(
            ref.repo.forge, token, "projects", ref.repo.fullName, kind, ref.number.toString(), "add_spent_time",
            method = HttpMethod.Post,
            query = mapOf("duration" to "${seconds}s"),
        ).toResult { }
    }

    override suspend fun delete(token: String, ref: IssueRef): ForgeResult<Unit> = forgeCall {
        if (ref.isPullRequest == true) return@forgeCall ForgeResult.Failure(ForgeError.Unsupported)
        httpClient.gitlabApi(
            ref.repo.forge, token, "projects", ref.repo.fullName, "issues", ref.number.toString(),
            method = HttpMethod.Delete,
        ).toResult { }
    }

    private companion object {
        const val NOTES_PER_PAGE = 30

        const val RESOURCE_PAGES = 5

        val ECHO_WINDOW: Duration = Duration.ofSeconds(2)
    }
}

internal fun GitLabProjectJson.toRights(): RepoRights {
    val accessLevel = maxOf(permissions?.projectAccess?.accessLevel ?: 0, permissions?.groupAccess?.accessLevel ?: 0)
    return RepoRights(
        when {
            accessLevel >= 40 -> RepoAccess.ADMIN
            accessLevel >= 30 -> RepoAccess.WRITE
            accessLevel >= 20 -> RepoAccess.TRIAGE
            else -> RepoAccess.NONE
        },
    )
}

private val gitLabDraftMark = Regex("""^\s*(\[draft]|\(draft\)|draft:|draft\s+-|wip:|\[wip])\s*""", RegexOption.IGNORE_CASE)

@kotlinx.serialization.Serializable
private data class GitLabClosingMrJson(val iid: Int, val title: String = "", val state: String = "opened", val references: GitLabReferencesJson? = null) {
    fun toModel(home: RepoId): LinkedIssue? {
        val path = references?.full?.substringBeforeLast('!')?.takeIf { '/' in it }
        val repo = path?.let { RepoId(it.substringBeforeLast('/'), it.substringAfterLast('/'), home.forge) } ?: home
        val state = when (state) {
            "merged" -> IssueState.MERGED
            "closed" -> IssueState.CLOSED
            else -> IssueState.OPEN
        }
        return LinkedIssue(IssueRef(repo, iid, isPullRequest = true), title, state)
    }
}

@kotlinx.serialization.Serializable
private data class GitLabReferencesJson(val full: String? = null)

@kotlinx.serialization.Serializable
private data class GitLabSavedReplyJson(val name: String, val content: String = "")
