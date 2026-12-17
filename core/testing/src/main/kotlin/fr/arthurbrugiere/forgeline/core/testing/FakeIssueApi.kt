package fr.arthurbrugiere.forgeline.core.testing

import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.forge.IssueApi
import fr.arthurbrugiere.forgeline.core.forge.UserApi
import fr.arthurbrugiere.forgeline.core.model.AttachmentRule
import fr.arthurbrugiere.forgeline.core.model.CloseReason
import fr.arthurbrugiere.forgeline.core.model.ConversationAction
import fr.arthurbrugiere.forgeline.core.model.ForgeUser
import fr.arthurbrugiere.forgeline.core.model.HideReason
import fr.arthurbrugiere.forgeline.core.model.IssueChooser
import fr.arthurbrugiere.forgeline.core.model.IssueDetails
import fr.arthurbrugiere.forgeline.core.model.IssueRef
import fr.arthurbrugiere.forgeline.core.model.IssueState
import fr.arthurbrugiere.forgeline.core.model.IssueTemplate
import fr.arthurbrugiere.forgeline.core.model.IssueType
import fr.arthurbrugiere.forgeline.core.model.Label
import fr.arthurbrugiere.forgeline.core.model.LinkedIssue
import fr.arthurbrugiere.forgeline.core.model.Milestone
import fr.arthurbrugiere.forgeline.core.model.ProjectItem
import fr.arthurbrugiere.forgeline.core.model.ProjectStatus
import fr.arthurbrugiere.forgeline.core.model.Reaction
import fr.arthurbrugiere.forgeline.core.model.RepoAccess
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.RepoRights
import fr.arthurbrugiere.forgeline.core.model.RepoSummary
import fr.arthurbrugiere.forgeline.core.model.SavedReply
import fr.arthurbrugiere.forgeline.core.model.SubIssues
import fr.arthurbrugiere.forgeline.core.model.TimeTracking
import fr.arthurbrugiere.forgeline.core.model.TimelineItem
import fr.arthurbrugiere.forgeline.core.model.TimelinePage
import fr.arthurbrugiere.forgeline.core.model.UserProfile
import kotlinx.coroutines.CompletableDeferred
import java.time.Instant
import java.util.concurrent.CopyOnWriteArrayList

class FakeIssueApi : IssueApi {
    val issues = mutableMapOf<IssueRef, IssueDetails>()
    val pages = mutableMapOf<Pair<IssueRef, Int>, TimelinePage>()
    var failure: ForgeError? = null

    val failingPages = mutableSetOf<Int>()

    override var issueOnly: Set<ConversationAction> = emptySet()

    val calls: MutableList<String> = CopyOnWriteArrayList()
    val tokens: MutableList<String?> = CopyOnWriteArrayList()

    var gate: CompletableDeferred<Unit>? = null

    override suspend fun issue(token: String?, ref: IssueRef): ForgeResult<IssueDetails> {
        calls += "issue:${ref.repo.fullName}#${ref.number}"
        gate?.await()
        tokens += token
        failure?.let { return ForgeResult.Failure(it) }
        return issues[ref]?.let { ForgeResult.Success(it) } ?: ForgeResult.Failure(ForgeError.Http(404, "Not Found"))
    }

    override suspend fun timeline(token: String?, ref: IssueRef, page: Int): ForgeResult<TimelinePage> {
        calls += "timeline:${ref.repo.fullName}#${ref.number}@$page"
        tokens += token
        failure?.let { return ForgeResult.Failure(it) }
        if (page in failingPages) return ForgeResult.Failure(ForgeError.Network)
        return ForgeResult.Success(pages[ref to page] ?: TimelinePage(emptyList(), null))
    }

    val posted = mutableListOf<String>()

    var commentFailure: ForgeError? = null

    override suspend fun comment(token: String, ref: IssueRef, body: String): ForgeResult<TimelineItem.Comment> {
        calls += "comment:${ref.repo.fullName}#${ref.number}"
        gate?.await()
        tokens += token
        commentFailure?.let { return ForgeResult.Failure(it) }
        posted += "${ref.repo.fullName}#${ref.number}: $body"
        return ForgeResult.Success(comment(1_000L + posted.size, body, login = "me"))
    }

    val commentChanges = mutableListOf<String>()

    var editFailure: ForgeError? = null

    private suspend fun change(token: String, call: String, what: String, apply: () -> Unit = {}): ForgeResult<Unit> {
        calls += call
        gate?.await()
        tokens += token
        editFailure?.let { return ForgeResult.Failure(it) }
        commentChanges += what
        apply()
        return ForgeResult.Success(Unit)
    }

    override suspend fun editComment(token: String, ref: IssueRef, commentId: Long, body: String) =
        change(token, "editComment:${ref.label}", "edit ${ref.label} comment $commentId: $body")

    override suspend fun deleteComment(token: String, ref: IssueRef, commentId: Long) =
        change(token, "deleteComment:${ref.label}", "delete ${ref.label} comment $commentId")

    val reacted = mutableMapOf<Pair<IssueRef, Long?>, MutableList<Pair<String, Reaction>>>()

    var reactionFailure: ForgeError? = null

    override suspend fun toggleReaction(token: String, login: String, ref: IssueRef, commentId: Long?, reaction: Reaction): ForgeResult<Map<Reaction, Int>> {
        calls += "react:${ref.label}${commentId?.let { " comment $it" }.orEmpty()}"
        gate?.await()
        tokens += token
        reactionFailure?.let { return ForgeResult.Failure(it) }
        val given = reacted.getOrPut(ref to commentId) { mutableListOf() }
        if (!given.remove(login to reaction)) given += login to reaction
        return ForgeResult.Success(given.groupingBy { it.second }.eachCount())
    }

    override var attachments: AttachmentRule = AttachmentRule.ANYONE

    val attached = mutableListOf<String>()

    var attachFailure: ForgeError? = null

    override suspend fun attach(token: String, ref: IssueRef, name: String, mimeType: String, bytes: ByteArray): ForgeResult<String> {
        calls += "attach:${ref.label}"
        gate?.await()
        tokens += token
        attachFailure?.let { return ForgeResult.Failure(it) }
        attached += "${ref.label}: $name ($mimeType, ${bytes.size} bytes)"
        return ForgeResult.Success("![${name.substringBeforeLast('.')}](https://files.example/${attached.size}/$name)")
    }

    override var attachesToRepository: Boolean = false

    override suspend fun attachToRepository(token: String, repo: RepoId, name: String, mimeType: String, bytes: ByteArray): ForgeResult<String> {
        calls += "attach:${repo.fullName}"
        gate?.await()
        tokens += token
        attachFailure?.let { return ForgeResult.Failure(it) }
        attached += "${repo.fullName}: $name ($mimeType, ${bytes.size} bytes)"
        return ForgeResult.Success("![${name.substringBeforeLast('.')}](https://files.example/${attached.size}/$name)")
    }

    val edited = mutableListOf<String>()

    override suspend fun edit(token: String, ref: IssueRef, title: String, body: String) = change(token, "edit:${ref.label}", "issue ${ref.label}") {
        edited += "${ref.label}: $title / $body"
        issues[ref]?.let { issues[ref] = it.copy(title = title, body = body.ifBlank { null }) }
    }

    val opened = mutableListOf<String>()

    var createFailure: ForgeError? = null

    var nextNumber = 100

    var templates = emptyList<IssueTemplate>()
    var templateTexts = emptyMap<String, String>()

    var chooser = IssueChooser()

    override suspend fun issueTemplates(token: String, repo: RepoId) = read(token, "templates:${repo.fullName}", templates)

    override suspend fun issueChooser(token: String, repo: RepoId) = read(token, "chooser:${repo.fullName}", chooser)

    override suspend fun issueTemplate(token: String, repo: RepoId, template: IssueTemplate) =
        read(token, "template:${template.key}", template.copy(body = template.body ?: templateTexts[template.key]))

    override suspend fun create(token: String, repo: RepoId, title: String, body: String, labels: List<String>): ForgeResult<IssueDetails> {
        calls += "create:${repo.fullName}"
        gate?.await()
        tokens += token
        createFailure?.let { return ForgeResult.Failure(it) }
        opened += "${repo.fullName}: $title / $body" + if (labels.isEmpty()) "" else " $labels"
        val created = issueDetails(IssueRef(repo, nextNumber++), title)
            .copy(body = body.ifBlank { null }, author = ForgeUser("me", null, null), comments = 0, labels = labels.map { Label(it, null) })
        issues[created.ref] = created
        return ForgeResult.Success(created)
    }

    val stateChanges = mutableListOf<String>()

    var stateFailure: ForgeError? = null

    override suspend fun setOpen(token: String, ref: IssueRef, open: Boolean, reason: CloseReason?): ForgeResult<Unit> {
        calls += "setOpen:${ref.repo.fullName}#${ref.number}"
        gate?.await()
        tokens += token
        stateFailure?.let { return ForgeResult.Failure(it) }
        stateChanges += "${ref.repo.fullName}#${ref.number}: ${if (open) "open" else "closed"}" + reason?.let { " as ${it.name.lowercase()}" }.orEmpty()
        issues[ref]?.let { issues[ref] = it.copy(state = if (open) IssueState.OPEN else IssueState.CLOSED, stateReason = reason?.name?.lowercase()) }
        return ForgeResult.Success(Unit)
    }

    override var actions: Set<ConversationAction> = ConversationAction.entries.toSet()

    var repoLabels = listOf(Label("bug", "d73a4a"), Label("enhancement", "a2eeef"), Label("question", "d876e3"))
    var assignableUsers = listOf(ForgeUser("octocat", null, null), ForgeUser("hubot", null, null))
    var repoMilestones = listOf(Milestone(4, "2026.10"), Milestone(5, "2026.11"))
    val pinned = mutableSetOf<IssueRef>()

    var transferredNumber: Int? = null

    val managed = mutableListOf<String>()

    var manageFailure: ForgeError? = null

    private suspend fun <T> manage(token: String, what: String, change: () -> T): ForgeResult<T> {
        calls += "manage:$what"
        gate?.await()
        tokens += token
        manageFailure?.let { return ForgeResult.Failure(it) }
        managed += what
        return ForgeResult.Success(change())
    }

    private fun <T> read(token: String, what: String, value: T): ForgeResult<T> {
        calls += what
        tokens += token
        manageFailure?.let { return ForgeResult.Failure(it) }
        return ForgeResult.Success(value)
    }

    private val IssueRef.label get() = "${repo.fullName}#$number"

    override suspend fun labels(token: String, repo: RepoId) = read(token, "labels:${repo.fullName}", repoLabels)

    override var managesLabels: Boolean = true

    override var describesLabels: Boolean = true

    override var managesMilestones: Boolean = true

    var managedLabels = listOf(
        fr.arthurbrugiere.forgeline.core.model.RepoLabel("1", "bug", "d73a4a", "Something is wrong"),
        fr.arthurbrugiere.forgeline.core.model.RepoLabel("2", "enhancement", "a2eeef"),
    )

    var milestoneList = listOf(
        fr.arthurbrugiere.forgeline.core.model.MilestoneDetails(4, "2026.10", "October", java.time.LocalDate.of(2026, 10, 31), openIssues = 2, closedIssues = 6),
        fr.arthurbrugiere.forgeline.core.model.MilestoneDetails(5, "2026.11", openIssues = 0, closedIssues = 0),
        fr.arthurbrugiere.forgeline.core.model.MilestoneDetails(3, "2026.09", state = fr.arthurbrugiere.forgeline.core.model.MilestoneState.CLOSED, openIssues = 0, closedIssues = 5),
    )

    override suspend fun repoLabels(token: String, repo: RepoId) = read(token, "repoLabels:${repo.fullName}", managedLabels)

    override suspend fun createLabel(token: String, repo: RepoId, draft: fr.arthurbrugiere.forgeline.core.model.LabelDraft) =
        manage(token, "create label ${draft.name} #${draft.hex} ${draft.trimmedDescription}".trim()) {
            fr.arthurbrugiere.forgeline.core.model.RepoLabel("${managedLabels.size + 10}", draft.name.trim(), draft.hex, draft.trimmedDescription.ifEmpty { null })
                .also { managedLabels = managedLabels + it }
        }

    override suspend fun updateLabel(token: String, repo: RepoId, label: fr.arthurbrugiere.forgeline.core.model.RepoLabel, draft: fr.arthurbrugiere.forgeline.core.model.LabelDraft) =
        manage(token, "update label ${label.name} to ${draft.name} #${draft.hex} ${draft.trimmedDescription}".trim()) {
            label.copy(name = draft.name.trim(), color = draft.hex, description = draft.trimmedDescription.ifEmpty { null })
                .also { changed -> managedLabels = managedLabels.map { if (it.id == label.id) changed else it } }
        }

    override suspend fun deleteLabel(token: String, repo: RepoId, label: fr.arthurbrugiere.forgeline.core.model.RepoLabel) = manage(token, "delete label ${label.name}") {
        managedLabels = managedLabels.filterNot { it.id == label.id }
    }

    val milestonesAsked: MutableList<String?> = CopyOnWriteArrayList()

    override suspend fun milestoneDetails(token: String?, repo: RepoId, state: fr.arthurbrugiere.forgeline.core.model.MilestoneState): ForgeResult<List<fr.arthurbrugiere.forgeline.core.model.MilestoneDetails>> {
        calls += "milestoneDetails:${repo.fullName} $state"
        milestonesAsked += token
        manageFailure?.let { return ForgeResult.Failure(it) }
        return ForgeResult.Success(milestoneList.filter { it.state == state })
    }

    override suspend fun createMilestone(token: String, repo: RepoId, draft: fr.arthurbrugiere.forgeline.core.model.MilestoneDraft) =
        manage(token, "create milestone ${draft.title} ${draft.dueOn ?: "-"} ${draft.description}".trim()) {
            fr.arthurbrugiere.forgeline.core.model.MilestoneDetails(
                (milestoneList.maxOfOrNull { it.id } ?: 0) + 1, draft.title.trim(), draft.description.ifBlank { null }, draft.dueOn, openIssues = 0, closedIssues = 0,
            ).also { milestoneList = milestoneList + it }
        }

    override suspend fun updateMilestone(
        token: String,
        repo: RepoId,
        milestone: fr.arthurbrugiere.forgeline.core.model.MilestoneDetails,
        draft: fr.arthurbrugiere.forgeline.core.model.MilestoneDraft,
    ) = manage(token, "update milestone ${milestone.title} to ${draft.title} ${draft.dueOn ?: "-"} ${draft.description}".trim()) {
        milestone.copy(title = draft.title.trim(), description = draft.description.ifBlank { null }, dueOn = draft.dueOn)
            .also { changed -> milestoneList = milestoneList.map { if (it.id == milestone.id) changed else it } }
    }

    override suspend fun setMilestoneState(
        token: String,
        repo: RepoId,
        milestone: fr.arthurbrugiere.forgeline.core.model.MilestoneDetails,
        state: fr.arthurbrugiere.forgeline.core.model.MilestoneState,
    ) = manage(token, "milestone ${milestone.title} $state") {
        milestone.copy(state = state).also { changed -> milestoneList = milestoneList.map { if (it.id == milestone.id) changed else it } }
    }

    override suspend fun deleteMilestone(token: String, repo: RepoId, milestone: fr.arthurbrugiere.forgeline.core.model.MilestoneDetails) =
        manage(token, "delete milestone ${milestone.title}") { milestoneList = milestoneList.filterNot { it.id == milestone.id } }

    override var keepsSavedReplies: Boolean = true

    var replies: List<SavedReply> = emptyList()

    override suspend fun savedReplies(token: String) = read(token, "savedReplies", replies)

    override var typesIssues: Boolean = true

    var repoTypes = listOf(IssueType("Task", "YELLOW"), IssueType("Bug", "RED"), IssueType("Feature", "BLUE"))

    override suspend fun issueTypes(token: String, repo: RepoId) = read(token, "types:${repo.fullName}", repoTypes)

    override suspend fun setIssueType(token: String, ref: IssueRef, name: String?) = manage(token, "type ${ref.label}: $name") {
        issues[ref]?.let { issue -> issues[ref] = issue.copy(type = repoTypes.firstOrNull { it.name == name }) }
        Unit
    }

    override var tracksSubIssues: Boolean = true

    val subs = mutableMapOf<IssueRef, SubIssues>()

    override suspend fun subIssues(token: String?, ref: IssueRef): ForgeResult<SubIssues> {
        calls += "subIssues:${ref.label}"
        return ForgeResult.Success(subs[ref] ?: SubIssues(null, emptyList()))
    }

    override suspend fun addSubIssue(token: String, ref: IssueRef, sub: IssueRef) = manage(token, "sub-issue ${ref.label} + ${sub.label}") {
        val now = subs[ref] ?: SubIssues(null, emptyList())
        subs[ref] = now.copy(children = now.children + LinkedIssue(sub, issues[sub]?.title.orEmpty(), IssueState.OPEN))
    }

    override suspend fun removeSubIssue(token: String, ref: IssueRef, sub: IssueRef) = manage(token, "sub-issue ${ref.label} - ${sub.label}") {
        subs[ref]?.let { now -> subs[ref] = now.copy(children = now.children.filterNot { it.ref.number == sub.number && it.ref.repo == sub.repo }) }
        Unit
    }

    override var tracksProjects: Boolean = true

    val projects = mutableMapOf<IssueRef, List<ProjectItem>>()

    override suspend fun projects(token: String, ref: IssueRef): ForgeResult<List<ProjectItem>> {
        calls += "projects:${ref.label}"
        return ForgeResult.Success(projects[ref].orEmpty())
    }

    override suspend fun setProjectStatus(token: String, item: ProjectItem, status: ProjectStatus?) = manage(token, "project ${item.title} -> ${status?.name}") {
        projects.replaceAll { _, items -> items.map { if (it.id == item.id) it.copy(status = status?.name) else it } }
    }

    val closers = mutableMapOf<IssueRef, List<LinkedIssue>>()

    override suspend fun closingPulls(token: String?, ref: IssueRef): ForgeResult<List<LinkedIssue>> {
        calls += "closingPulls:${ref.label}"
        return ForgeResult.Success(closers[ref].orEmpty())
    }

    override var hidesComments: Boolean = true

    override var editsComments: Boolean = true

    override var reacts: Boolean = true

    val repliedByEmail = mutableSetOf<IssueRef>()

    override fun repliesByEmail(ref: IssueRef): Boolean = ref in repliedByEmail

    override suspend fun setCommentHidden(token: String, ref: IssueRef, comment: TimelineItem.Comment, reason: HideReason?) =
        manage(token, "hide ${ref.label} comment ${comment.id}: $reason") {
            pages.replaceAll { key, page ->
                if (key.first != ref) page else page.copy(items = page.items.map { if (it is TimelineItem.Comment && it.id == comment.id) it.copy(hidden = reason) else it })
            }
        }

    override suspend fun createLabel(token: String, repo: RepoId, name: String, color: String) = manage(token, "label made in ${repo.fullName}: $name") {
        Label(name, color.removePrefix("#")).also { repoLabels = repoLabels + it }
    }

    override suspend fun setLabels(token: String, ref: IssueRef, names: List<String>) = manage(token, "labels ${ref.label}: ${names.joinToString()}") {
        issues[ref]?.let { issue -> issues[ref] = issue.copy(labels = names.map { name -> repoLabels.firstOrNull { it.name == name } ?: Label(name, null) }) }
        Unit
    }

    override suspend fun assignable(token: String, repo: RepoId) = read(token, "assignable:${repo.fullName}", assignableUsers)

    override suspend fun setAssignees(token: String, ref: IssueRef, logins: List<String>) = manage(token, "assignees ${ref.label}: ${logins.joinToString()}") {
        issues[ref]?.let { issues[ref] = it.copy(assignees = logins.map { login -> ForgeUser(login, null, null) }) }
        Unit
    }

    override suspend fun setReviewers(token: String, ref: IssueRef, logins: List<String>) = manage(token, "reviewers ${ref.label}: ${logins.joinToString()}") {
        issues[ref]?.let { issue -> issues[ref] = issue.copy(pullRequest = issue.pullRequest?.copy(reviewers = logins.map { login -> ForgeUser(login, null, null) })) }
        Unit
    }

    override suspend fun setDraft(token: String, ref: IssueRef, draft: Boolean) = manage(token, "draft ${ref.label}: $draft") {
        issues[ref]?.let { issue -> issues[ref] = issue.copy(pullRequest = issue.pullRequest?.copy(isDraft = draft)) }
        Unit
    }

    override suspend fun milestones(token: String, repo: RepoId) = read(token, "milestones:${repo.fullName}", repoMilestones)

    override suspend fun setMilestone(token: String, ref: IssueRef, milestone: Milestone?) = manage(token, "milestone ${ref.label}: ${milestone?.title}") {
        issues[ref]?.let { issues[ref] = it.copy(milestone = milestone) }
        Unit
    }

    override suspend fun setLocked(token: String, ref: IssueRef, locked: Boolean) = manage(token, "${if (locked) "lock" else "unlock"} ${ref.label}") {
        issues[ref]?.let { issues[ref] = it.copy(isLocked = locked) }
        Unit
    }

    override suspend fun isPinned(token: String, ref: IssueRef) = read(token, "isPinned:${ref.label}", ref in pinned)

    override suspend fun setPinned(token: String, ref: IssueRef, pinned: Boolean) = manage(token, "${if (pinned) "pin" else "unpin"} ${ref.label}") {
        if (pinned) this.pinned += ref else this.pinned -= ref
        Unit
    }

    override suspend fun setBase(token: String, ref: IssueRef, branch: String) = manage(token, "base ${ref.label}: $branch") {
        issues[ref]?.let { issue -> issues[ref] = issue.copy(pullRequest = issue.pullRequest?.copy(baseRef = branch)) }
        Unit
    }

    var subscribed: MutableSet<IssueRef>? = mutableSetOf()

    override suspend fun isSubscribed(token: String, login: String, ref: IssueRef): ForgeResult<Boolean> {
        val subscribed = subscribed ?: return ForgeResult.Failure(ForgeError.Unsupported)
        return read(token, "isSubscribed:$login:${ref.label}", ref in subscribed)
    }

    override suspend fun setSubscribed(token: String, login: String, ref: IssueRef, subscribed: Boolean): ForgeResult<Unit> {
        val set = this.subscribed ?: return ForgeResult.Failure(ForgeError.Unsupported)
        return manage(token, "${if (subscribed) "subscribe" else "unsubscribe"} $login ${ref.label}") {
            if (subscribed) set += ref else set -= ref
        }
    }

    override suspend fun transfer(token: String, ref: IssueRef, to: RepoId) = manage(token, "transfer ${ref.label} to ${to.fullName}") {
        val moved = IssueRef(to, transferredNumber ?: ref.number)
        issues.remove(ref)?.let { issues[moved] = it.copy(ref = moved) }
        pages.remove(ref to 1)?.let { pages[moved to 1] = it }
        moved
    }

    override suspend fun delete(token: String, ref: IssueRef) = manage(token, "delete ${ref.label}") {
        issues.remove(ref)
        Unit
    }

    override suspend fun setDueDate(token: String, ref: IssueRef, date: java.time.LocalDate?) = manage(token, "due ${ref.label}: $date") {
        issues[ref]?.let { issues[ref] = it.copy(dueDate = date) }
        Unit
    }

    val spent = mutableMapOf<IssueRef, Long>()
    val timers = mutableMapOf<IssueRef, Instant>()

    var timerSeconds = 600L

    override suspend fun timeTracking(token: String, ref: IssueRef) = read(token, "tracking:${ref.label}", TimeTracking(spent[ref] ?: 0, timers[ref]))

    override suspend fun setTimerRunning(token: String, ref: IssueRef, running: Boolean) = manage(token, "${if (running) "start" else "stop"} timer ${ref.label}") {
        if (running) {
            timers[ref] = Instant.parse("2026-10-02T08:00:00Z")
        } else if (timers.remove(ref) != null) {
            spent[ref] = (spent[ref] ?: 0) + timerSeconds
        }
        Unit
    }

    override suspend fun addTime(token: String, ref: IssueRef, seconds: Long) = manage(token, "time ${ref.label}: $seconds") {
        spent[ref] = (spent[ref] ?: 0) + seconds
        Unit
    }

    val dependsOn = mutableMapOf<IssueRef, List<LinkedIssue>>()

    override suspend fun dependencies(token: String, ref: IssueRef) = read(token, "dependencies:${ref.label}", dependsOn[ref].orEmpty())

    override suspend fun addDependency(token: String, ref: IssueRef, on: IssueRef) = manage(token, "depend ${ref.label} on ${on.label}") {
        dependsOn[ref] = dependsOn[ref].orEmpty() + LinkedIssue(on, issues[on]?.title ?: "Issue ${on.number}", issues[on]?.state ?: IssueState.OPEN)
    }

    override suspend fun removeDependency(token: String, ref: IssueRef, on: IssueRef) = manage(token, "undepend ${ref.label} on ${on.label}") {
        dependsOn[ref] = dependsOn[ref].orEmpty().filterNot { it.ref == on }
    }

    val access = mutableMapOf<RepoId, RepoAccess>()

    var accessFailure: ForgeError? = null

    val switchedOff = mutableMapOf<RepoId, Set<ConversationAction>>()

    override suspend fun access(token: String, repo: RepoId): ForgeResult<RepoRights> {
        calls += "access:${repo.fullName}"
        accessFailure?.let { return ForgeResult.Failure(it) }
        return ForgeResult.Success(RepoRights(access[repo] ?: RepoAccess.NONE, switchedOff[repo].orEmpty()))
    }
}

class FakeUserApi : UserApi {
    val users = mutableMapOf<String, UserProfile>()
    val repos = mutableMapOf<String, List<RepoSummary>>()
    val starred = mutableMapOf<String, List<RepoSummary>>()
    val following = mutableSetOf<String>()
    var failure: ForgeError? = null
    val tokens = mutableListOf<String?>()

    private fun <T> answer(token: String?, value: () -> T?): ForgeResult<T> {
        tokens += token
        failure?.let { return ForgeResult.Failure(it) }
        return value()?.let { ForgeResult.Success(it) } ?: ForgeResult.Failure(ForgeError.Http(404, "Not Found"))
    }

    override suspend fun user(token: String?, login: String) = answer(token) { users[login] }

    val reposAsked: MutableList<String> = java.util.concurrent.CopyOnWriteArrayList()

    override suspend fun repos(token: String?, login: String, mine: Boolean, organization: Boolean) = answer(token) {
        reposAsked += login + (if (mine) " mine" else "") + (if (organization) " organization" else "")
        repos[login] ?: emptyList()
    }

    override suspend fun starred(token: String?, login: String) = answer(token) { starred[login] ?: emptyList() }

    var orders: List<fr.arthurbrugiere.forgeline.core.model.RepoOrder> = fr.arthurbrugiere.forgeline.core.model.RepoOrder.withoutStars

    override val repoOrders get() = orders

    val repoPages = mutableMapOf<Pair<String, Int>, ForgeResult<fr.arthurbrugiere.forgeline.core.model.RepoPage>>()

    val repoPagesAsked: MutableList<String> = java.util.concurrent.CopyOnWriteArrayList()

    override suspend fun repoPage(
        token: String?,
        login: String,
        mine: Boolean,
        organization: Boolean,
        order: fr.arthurbrugiere.forgeline.core.model.RepoOrder,
        page: Int,
    ): ForgeResult<fr.arthurbrugiere.forgeline.core.model.RepoPage> {
        repoPagesAsked += "$login $order $page"
        return repoPages["$login $order" to page] ?: super.repoPage(token, login, mine, organization, order, page)
    }

    val starredPages = mutableMapOf<Pair<String, Int>, ForgeResult<fr.arthurbrugiere.forgeline.core.model.RepoPage>>()

    override suspend fun starredPage(token: String?, login: String, page: Int): ForgeResult<fr.arthurbrugiere.forgeline.core.model.RepoPage> =
        starredPages[login to page] ?: super.starredPage(token, login, page)

    val pinned = mutableMapOf<String, List<RepoSummary>>()

    override suspend fun pinnedRepos(token: String?, login: String) = answer(token) { pinned[login] ?: emptyList() }

    var lists: List<fr.arthurbrugiere.forgeline.core.model.StarList> = emptyList()

    override suspend fun starLists(token: String) = answer(token) { lists }

    val contributions = mutableMapOf<String, fr.arthurbrugiere.forgeline.core.model.Contributions>()

    override suspend fun contributions(token: String?, login: String) =
        contributions[login]?.let { found -> answer(token) { found } } ?: ForgeResult.Failure(ForgeError.Unsupported)

    var reachable: List<RepoSummary> = emptyList()
    var organizations: List<fr.arthurbrugiere.forgeline.core.model.UserSummary> = emptyList()
    val reachableAsked = java.util.concurrent.atomic.AtomicInteger()

    override suspend fun reachableRepos(token: String) = answer(token) { reachable.also { reachableAsked.incrementAndGet() } }

    override suspend fun organizations(token: String) = answer(token) { organizations }

    override suspend fun isFollowing(token: String, login: String) = answer(token) { login in following }

    override suspend fun setFollowing(token: String, login: String, follow: Boolean) = answer(token) {
        if (follow) following += login else following -= login
    }

    val people = mutableMapOf<Pair<String, fr.arthurbrugiere.forgeline.core.model.Relation>, List<List<fr.arthurbrugiere.forgeline.core.model.UserSummary>>>()
    val peopleAsked: MutableList<String> = java.util.concurrent.CopyOnWriteArrayList()

    override suspend fun people(token: String?, login: String, relation: fr.arthurbrugiere.forgeline.core.model.Relation, page: Int): ForgeResult<fr.arthurbrugiere.forgeline.core.model.PeoplePage> {
        peopleAsked += "$login $relation $page"
        val pages = people[login to relation] ?: return ForgeResult.Failure(ForgeError.Unsupported)
        return answer(token) { fr.arthurbrugiere.forgeline.core.model.PeoplePage(pages.getOrElse(page - 1) { emptyList() }, (page + 1).takeIf { it <= pages.size }) }
    }

    val gistPages = mutableMapOf<String, List<List<fr.arthurbrugiere.forgeline.core.model.GistSummary>>>()
    val gists = mutableMapOf<String, fr.arthurbrugiere.forgeline.core.model.Gist>()
    val gistsAsked: MutableList<String> = java.util.concurrent.CopyOnWriteArrayList()

    override suspend fun gists(token: String?, login: String, page: Int): ForgeResult<fr.arthurbrugiere.forgeline.core.model.GistPage> {
        gistsAsked += "$login $page"
        val pages = gistPages[login] ?: return ForgeResult.Failure(ForgeError.Unsupported)
        return answer(token) { fr.arthurbrugiere.forgeline.core.model.GistPage(pages.getOrElse(page - 1) { emptyList() }, (page + 1).takeIf { it <= pages.size }) }
    }

    override suspend fun gist(token: String?, id: String): ForgeResult<fr.arthurbrugiere.forgeline.core.model.Gist> {
        gistsAsked += "gist $id"
        val gist = gists[id] ?: return ForgeResult.Failure(ForgeError.Http(404, "Not Found"))
        return answer(token) { gist }
    }

    val repoPeople = mutableMapOf<Pair<RepoId, fr.arthurbrugiere.forgeline.core.model.Relation>, List<List<fr.arthurbrugiere.forgeline.core.model.UserSummary>>>()

    override suspend fun repoPeople(token: String?, repo: RepoId, relation: fr.arthurbrugiere.forgeline.core.model.Relation, page: Int): ForgeResult<fr.arthurbrugiere.forgeline.core.model.PeoplePage> {
        peopleAsked += "${repo.fullName} $relation $page"
        val pages = repoPeople[repo to relation] ?: return ForgeResult.Failure(ForgeError.Unsupported)
        return answer(token) { fr.arthurbrugiere.forgeline.core.model.PeoplePage(pages.getOrElse(page - 1) { emptyList() }, (page + 1).takeIf { it <= pages.size }) }
    }
}

fun gistSummary(id: String, owner: String = "octocat", description: String? = "A gist", files: List<String> = listOf("hello.kt")) =
    fr.arthurbrugiere.forgeline.core.model.GistSummary(id, owner, description, files, "Kotlin", isPublic = true, comments = 0, updatedAt = Instant.parse("2026-11-30T08:00:00Z"))

fun issueDetails(ref: IssueRef, title: String = "An issue", state: IssueState = IssueState.OPEN) = IssueDetails(
    ref = ref, title = title, body = "Body of #${ref.number}", state = state, stateReason = null,
    author = ForgeUser("octocat", null, null), labels = emptyList(), createdAt = Instant.parse("2026-09-26T08:00:00Z"),
    closedAt = null, comments = 1, reactions = emptyMap(), pullRequest = null,
)

fun comment(id: Long, body: String, login: String = "octocat") = TimelineItem.Comment(
    id = id, author = ForgeUser(login, null, null), body = body, createdAt = Instant.parse("2026-09-26T09:00:00Z"), reactions = emptyMap(),
)

fun userProfile(login: String, name: String? = null) = UserProfile(
    login = login, name = name, avatarUrl = null, bio = "Bio of $login", company = null, location = null, website = null,
    followers = 10, following = 2, publicRepos = 3, isOrganization = false, createdAt = null,
)
