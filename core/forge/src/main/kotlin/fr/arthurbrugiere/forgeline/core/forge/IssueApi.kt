package fr.arthurbrugiere.forgeline.core.forge

import fr.arthurbrugiere.forgeline.core.model.AttachmentRule
import fr.arthurbrugiere.forgeline.core.model.CloseReason
import fr.arthurbrugiere.forgeline.core.model.ConversationAction
import fr.arthurbrugiere.forgeline.core.model.ForgeUser
import fr.arthurbrugiere.forgeline.core.model.Gist
import fr.arthurbrugiere.forgeline.core.model.GistPage
import fr.arthurbrugiere.forgeline.core.model.HideReason
import fr.arthurbrugiere.forgeline.core.model.IssueChooser
import fr.arthurbrugiere.forgeline.core.model.IssueDetails
import fr.arthurbrugiere.forgeline.core.model.IssueRef
import fr.arthurbrugiere.forgeline.core.model.IssueTemplate
import fr.arthurbrugiere.forgeline.core.model.IssueType
import fr.arthurbrugiere.forgeline.core.model.Label
import fr.arthurbrugiere.forgeline.core.model.LabelDraft
import fr.arthurbrugiere.forgeline.core.model.LinkedIssue
import fr.arthurbrugiere.forgeline.core.model.Milestone
import fr.arthurbrugiere.forgeline.core.model.MilestoneDetails
import fr.arthurbrugiere.forgeline.core.model.MilestoneDraft
import fr.arthurbrugiere.forgeline.core.model.MilestoneState
import fr.arthurbrugiere.forgeline.core.model.ProjectItem
import fr.arthurbrugiere.forgeline.core.model.ProjectStatus
import fr.arthurbrugiere.forgeline.core.model.Reaction
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.RepoLabel
import fr.arthurbrugiere.forgeline.core.model.RepoOrder
import fr.arthurbrugiere.forgeline.core.model.RepoPage
import fr.arthurbrugiere.forgeline.core.model.RepoRights
import fr.arthurbrugiere.forgeline.core.model.RepoSummary
import fr.arthurbrugiere.forgeline.core.model.SavedReply
import fr.arthurbrugiere.forgeline.core.model.SubIssues
import fr.arthurbrugiere.forgeline.core.model.TimeTracking
import fr.arthurbrugiere.forgeline.core.model.TimelineItem
import fr.arthurbrugiere.forgeline.core.model.TimelinePage
import fr.arthurbrugiere.forgeline.core.model.UserProfile
import fr.arthurbrugiere.forgeline.core.model.UserSummary
import fr.arthurbrugiere.forgeline.core.model.ordered
import java.time.LocalDate

interface IssueApi {
    suspend fun issue(token: String?, ref: IssueRef): ForgeResult<IssueDetails>

    suspend fun title(token: String?, ref: IssueRef): ForgeResult<String> = when (val result = issue(token, ref)) {
        is ForgeResult.Failure -> result
        is ForgeResult.Success -> ForgeResult.Success(result.value.title)
    }

    suspend fun timeline(token: String?, ref: IssueRef, page: Int): ForgeResult<TimelinePage>

    suspend fun comment(token: String, ref: IssueRef, body: String): ForgeResult<TimelineItem.Comment>

    suspend fun editComment(token: String, ref: IssueRef, commentId: Long, body: String): ForgeResult<Unit> = unsupported

    suspend fun deleteComment(token: String, ref: IssueRef, commentId: Long): ForgeResult<Unit> = unsupported

    suspend fun edit(token: String, ref: IssueRef, title: String, body: String): ForgeResult<Unit> = unsupported

    suspend fun toggleReaction(token: String, login: String, ref: IssueRef, commentId: Long?, reaction: Reaction): ForgeResult<Map<Reaction, Int>> = unsupported

    val attachments: AttachmentRule get() = AttachmentRule.NOBODY

    suspend fun attach(token: String, ref: IssueRef, name: String, mimeType: String, bytes: ByteArray): ForgeResult<String> = unsupported

    val attachesToRepository: Boolean get() = false

    suspend fun attachToRepository(token: String, repo: RepoId, name: String, mimeType: String, bytes: ByteArray): ForgeResult<String> = unsupported

    suspend fun create(token: String, repo: RepoId, title: String, body: String, labels: List<String> = emptyList()): ForgeResult<IssueDetails>

    suspend fun issueTemplates(token: String, repo: RepoId): ForgeResult<List<IssueTemplate>> = ForgeResult.Success(emptyList())

    suspend fun issueTemplate(token: String, repo: RepoId, template: IssueTemplate): ForgeResult<IssueTemplate> = ForgeResult.Success(template)

    suspend fun issueChooser(token: String, repo: RepoId): ForgeResult<IssueChooser> = ForgeResult.Success(IssueChooser())

    suspend fun setOpen(token: String, ref: IssueRef, open: Boolean, reason: CloseReason? = null): ForgeResult<Unit>

    suspend fun access(token: String, repo: RepoId): ForgeResult<RepoRights>

    val actions: Set<ConversationAction> get() = emptySet()

    val issueOnly: Set<ConversationAction> get() = emptySet()

    fun repliesByEmail(ref: IssueRef): Boolean = false

    suspend fun labels(token: String, repo: RepoId): ForgeResult<List<Label>> = unsupported

    suspend fun createLabel(token: String, repo: RepoId, name: String, color: String): ForgeResult<Label> = unsupported

    val keepsSavedReplies: Boolean get() = false

    suspend fun savedReplies(token: String): ForgeResult<List<SavedReply>> = ForgeResult.Success(emptyList())

    val typesIssues: Boolean get() = false

    suspend fun issueTypes(token: String, repo: RepoId): ForgeResult<List<IssueType>> = ForgeResult.Success(emptyList())

    suspend fun setIssueType(token: String, ref: IssueRef, name: String?): ForgeResult<Unit> = unsupported

    val tracksSubIssues: Boolean get() = false

    suspend fun subIssues(token: String?, ref: IssueRef): ForgeResult<SubIssues> = ForgeResult.Success(SubIssues(null, emptyList()))

    suspend fun addSubIssue(token: String, ref: IssueRef, sub: IssueRef): ForgeResult<Unit> = unsupported

    suspend fun removeSubIssue(token: String, ref: IssueRef, sub: IssueRef): ForgeResult<Unit> = unsupported

    suspend fun closingPulls(token: String?, ref: IssueRef): ForgeResult<List<LinkedIssue>> = ForgeResult.Success(emptyList())

    val tracksProjects: Boolean get() = false

    suspend fun projects(token: String, ref: IssueRef): ForgeResult<List<ProjectItem>> = ForgeResult.Success(emptyList())

    suspend fun setProjectStatus(token: String, item: ProjectItem, status: ProjectStatus?): ForgeResult<Unit> = unsupported

    val hidesComments: Boolean get() = false

    val editsComments: Boolean get() = false

    val reacts: Boolean get() = false

    suspend fun setCommentHidden(token: String, ref: IssueRef, comment: TimelineItem.Comment, reason: HideReason?): ForgeResult<Unit> = unsupported

    suspend fun setLabels(token: String, ref: IssueRef, names: List<String>): ForgeResult<Unit> = unsupported

    suspend fun assignable(token: String, repo: RepoId): ForgeResult<List<ForgeUser>> = unsupported

    suspend fun setAssignees(token: String, ref: IssueRef, logins: List<String>): ForgeResult<Unit> = unsupported

    suspend fun setReviewers(token: String, ref: IssueRef, logins: List<String>): ForgeResult<Unit> = unsupported

    suspend fun setDraft(token: String, ref: IssueRef, draft: Boolean): ForgeResult<Unit> = unsupported

    suspend fun setBase(token: String, ref: IssueRef, branch: String): ForgeResult<Unit> = unsupported

    suspend fun milestones(token: String, repo: RepoId): ForgeResult<List<Milestone>> = unsupported

    suspend fun setMilestone(token: String, ref: IssueRef, milestone: Milestone?): ForgeResult<Unit> = unsupported

    suspend fun setLocked(token: String, ref: IssueRef, locked: Boolean): ForgeResult<Unit> = unsupported

    val managesLabels: Boolean get() = false

    val describesLabels: Boolean get() = true

    suspend fun repoLabels(token: String, repo: RepoId): ForgeResult<List<RepoLabel>> = unsupported

    suspend fun createLabel(token: String, repo: RepoId, draft: LabelDraft): ForgeResult<RepoLabel> = unsupported

    suspend fun updateLabel(token: String, repo: RepoId, label: RepoLabel, draft: LabelDraft): ForgeResult<RepoLabel> = unsupported

    suspend fun deleteLabel(token: String, repo: RepoId, label: RepoLabel): ForgeResult<Unit> = unsupported

    val managesMilestones: Boolean get() = false

    suspend fun milestoneDetails(token: String?, repo: RepoId, state: MilestoneState): ForgeResult<List<MilestoneDetails>> = unsupported

    suspend fun createMilestone(token: String, repo: RepoId, draft: MilestoneDraft): ForgeResult<MilestoneDetails> = unsupported

    suspend fun updateMilestone(token: String, repo: RepoId, milestone: MilestoneDetails, draft: MilestoneDraft): ForgeResult<MilestoneDetails> = unsupported

    suspend fun setMilestoneState(token: String, repo: RepoId, milestone: MilestoneDetails, state: MilestoneState): ForgeResult<MilestoneDetails> = unsupported

    suspend fun deleteMilestone(token: String, repo: RepoId, milestone: MilestoneDetails): ForgeResult<Unit> = unsupported

    suspend fun isPinned(token: String, ref: IssueRef): ForgeResult<Boolean> = unsupported

    suspend fun isSubscribed(token: String, login: String, ref: IssueRef): ForgeResult<Boolean> = unsupported

    suspend fun setSubscribed(token: String, login: String, ref: IssueRef, subscribed: Boolean): ForgeResult<Unit> = unsupported

    suspend fun setPinned(token: String, ref: IssueRef, pinned: Boolean): ForgeResult<Unit> = unsupported

    suspend fun transfer(token: String, ref: IssueRef, to: RepoId): ForgeResult<IssueRef> = unsupported

    suspend fun delete(token: String, ref: IssueRef): ForgeResult<Unit> = unsupported

    suspend fun setDueDate(token: String, ref: IssueRef, date: LocalDate?): ForgeResult<Unit> = unsupported

    suspend fun timeTracking(token: String, ref: IssueRef): ForgeResult<TimeTracking> = unsupported

    suspend fun setTimerRunning(token: String, ref: IssueRef, running: Boolean): ForgeResult<Unit> = unsupported

    suspend fun addTime(token: String, ref: IssueRef, seconds: Long): ForgeResult<Unit> = unsupported

    suspend fun dependencies(token: String, ref: IssueRef): ForgeResult<List<LinkedIssue>> = unsupported

    suspend fun addDependency(token: String, ref: IssueRef, on: IssueRef): ForgeResult<Unit> = unsupported

    suspend fun removeDependency(token: String, ref: IssueRef, on: IssueRef): ForgeResult<Unit> = unsupported
}

private val unsupported = ForgeResult.Failure(ForgeError.Unsupported)

interface UserApi {
    suspend fun user(token: String?, login: String): ForgeResult<UserProfile>

    suspend fun repos(token: String?, login: String, mine: Boolean = false, organization: Boolean = false): ForgeResult<List<RepoSummary>>

    suspend fun starred(token: String?, login: String): ForgeResult<List<RepoSummary>>

    val repoOrders: List<RepoOrder> get() = RepoOrder.withoutStars

    suspend fun repoPage(token: String?, login: String, mine: Boolean, organization: Boolean, order: RepoOrder, page: Int): ForgeResult<RepoPage> =
        if (page == 1) repos(token, login, mine, organization).map { RepoPage(it.ordered(order), nextPage = null) } else ForgeResult.Success(RepoPage(emptyList(), nextPage = null))

    suspend fun starredPage(token: String?, login: String, page: Int): ForgeResult<RepoPage> =
        if (page == 1) starred(token, login).map { RepoPage(it, nextPage = null) } else ForgeResult.Success(RepoPage(emptyList(), nextPage = null))

    suspend fun pinnedRepos(token: String?, login: String): ForgeResult<List<RepoSummary>> = ForgeResult.Success(emptyList())

    suspend fun starLists(token: String): ForgeResult<List<fr.arthurbrugiere.forgeline.core.model.StarList>> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun contributions(token: String?, login: String): ForgeResult<fr.arthurbrugiere.forgeline.core.model.Contributions> =
        ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun reachableRepos(token: String): ForgeResult<List<RepoSummary>> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun organizations(token: String): ForgeResult<List<UserSummary>> = ForgeResult.Success(emptyList())

    suspend fun isFollowing(token: String, login: String): ForgeResult<Boolean>

    suspend fun setFollowing(token: String, login: String, follow: Boolean): ForgeResult<Unit>

    suspend fun people(token: String?, login: String, relation: fr.arthurbrugiere.forgeline.core.model.Relation, page: Int): ForgeResult<fr.arthurbrugiere.forgeline.core.model.PeoplePage> =
        ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun gists(token: String?, login: String, page: Int): ForgeResult<GistPage> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun gist(token: String?, id: String): ForgeResult<Gist> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun repoPeople(token: String?, repo: RepoId, relation: fr.arthurbrugiere.forgeline.core.model.Relation, page: Int): ForgeResult<fr.arthurbrugiere.forgeline.core.model.PeoplePage> =
        ForgeResult.Failure(ForgeError.Unsupported)
}
