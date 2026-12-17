package fr.arthurbrugiere.forgeline.core.model

import java.time.Instant

enum class Reaction { THUMBS_UP, THUMBS_DOWN, LAUGH, HOORAY, CONFUSED, HEART, ROCKET, EYES }

data class IssueRef(val repo: RepoId, val number: Int, val isPullRequest: Boolean? = null) {
    private val kind: Boolean? get() = if (repo.forge.type.numbersMergeRequestsApart) isPullRequest == true else null

    override fun equals(other: Any?): Boolean =
        this === other || (other is IssueRef && repo == other.repo && number == other.number && kind == other.kind)

    override fun hashCode(): Int = 31 * (31 * repo.hashCode() + number) + kind.hashCode()
}

data class PullRequestInfo(
    val isDraft: Boolean,
    val isMerged: Boolean,
    val baseRef: String,
    val headRef: String,
    val additions: Int,
    val deletions: Int,
    val changedFiles: Int,
    val commits: Int,
    val reviewers: List<ForgeUser> = emptyList(),
)

data class IssueDetails(
    val ref: IssueRef,
    val title: String,
    val body: String?,
    val state: IssueState,
    val stateReason: String?,
    val author: ForgeUser?,
    val labels: List<Label>,
    val createdAt: Instant,
    val closedAt: Instant?,
    val comments: Int,
    val reactions: Map<Reaction, Int>,
    val pullRequest: PullRequestInfo?,
    val isLocked: Boolean = false,
    val assignees: List<ForgeUser> = emptyList(),
    val milestone: Milestone? = null,
    val dueDate: java.time.LocalDate? = null,
    val type: IssueType? = null,
)

data class IssueType(val name: String, val color: String? = null, val description: String? = null)

enum class RepoAccess { NONE, TRIAGE, WRITE, ADMIN }

enum class AttachmentRule {
    NOBODY,

    AUTHOR_OR_WRITER,

    WRITER,

    ANYONE,
}

enum class ConversationAction {
    LABELS, ASSIGNEES, MILESTONE, CLOSE_REASON, LOCK, PIN, TRANSFER, DELETE, DUE_DATE, TIME_TRACKING, DEPENDENCIES,

    TYPE,

    REVIEWERS,

    DRAFT,
}

data class RepoRights(val access: RepoAccess, val switchedOff: Set<ConversationAction> = emptySet())

data class TimeTracking(val totalSeconds: Long, val runningSince: Instant?)

data class LinkedIssue(val ref: IssueRef, val title: String, val state: IssueState)

data class SubIssues(val parent: LinkedIssue?, val children: List<LinkedIssue>) {
    val done: Int get() = children.count { it.state != IssueState.OPEN }
}

data class IssueTemplate(
    val key: String,
    val name: String,
    val about: String? = null,
    val title: String = "",
    val body: String? = null,
    val labels: List<String> = emptyList(),
    val fields: List<FormField> = emptyList(),
)

data class FormField(
    val type: String,
    val label: String? = null,
    val description: String? = null,
    val value: String? = null,
    val options: List<String> = emptyList(),
    val inIssue: Boolean = type != "markdown",
    val id: String? = null,
    val placeholder: String? = null,
    val required: Boolean = false,
    val multiple: Boolean = false,
    val render: String? = null,
    val default: Int? = null,
    val requiredOptions: Set<Int> = emptySet(),
    val inForm: Boolean = true,
)

data class FormAnswer(val text: String = "", val picked: Set<Int> = emptySet())

data class IssueChooser(val blankIssues: Boolean = true, val links: List<ContactLink> = emptyList())

data class ContactLink(val name: String, val url: String, val about: String? = null)

enum class CloseReason { COMPLETED, NOT_PLANNED, DUPLICATE }

data class Milestone(val id: Long, val title: String)

enum class ConversationEvent {
    LOCKED, UNLOCKED, PINNED, UNPINNED, ASSIGNED, UNASSIGNED, MILESTONED, DEMILESTONED, TRANSFERRED,
    DEADLINE_SET, DEADLINE_REMOVED, TRACKING_STARTED, TRACKING_STOPPED, TIME_ADDED, DEPENDENCY_ADDED, DEPENDENCY_REMOVED,

    CONVERTED_TO_DISCUSSION,

    BRANCH_DELETED,
    BRANCH_RESTORED,

    REVIEW_REQUESTED,
    REVIEW_REQUEST_REMOVED,

    REVIEW_DISMISSED,

    PUSHED,
    FORCE_PUSHED,

    READY_FOR_REVIEW,
    CONVERTED_TO_DRAFT,

    MARKED_DUPLICATE,
    UNMARKED_DUPLICATE,

    DUPLICATE_ADDED,
    DUPLICATE_REMOVED,

    ADDED_TO_PROJECT,
    REMOVED_FROM_PROJECT,
    PROJECT_STATUS_CHANGED,

    STATUS_CHANGED,

    COMMENT_DELETED,

    COMMENT_PINNED,
    COMMENT_UNPINNED,

    DEPLOYED,

    AUTO_MERGE_ENABLED,
    AUTO_MERGE_DISABLED,

    ADDED_TO_MERGE_QUEUE,
    REMOVED_FROM_MERGE_QUEUE,

    BASE_CHANGED,

    LINKED,
    UNLINKED,

    USER_BLOCKED,

    TYPE_SET,
    TYPE_REMOVED,

    SUB_ISSUE_ADDED,
    SUB_ISSUE_REMOVED,
    PARENT_ADDED,
    PARENT_REMOVED,

    BLOCKING_ADDED,
    BLOCKING_REMOVED,

    TIME_REMOVED,
    TRACKING_CANCELLED,

    ESTIMATE_SET,
    ESTIMATE_REMOVED,

    RELATED_ADDED,
    RELATED_REMOVED,

    DESCRIPTION_CHANGED,

    CONFIDENTIAL,
    NOT_CONFIDENTIAL,

    WEIGHT_SET,
    WEIGHT_REMOVED,

    ITERATION_SET,
    ITERATION_REMOVED,

    MOVED_AWAY,
    CLONED,

    APPROVAL_REVOKED,

    THREADS_RESOLVED,
}

enum class ReviewState { APPROVED, CHANGES_REQUESTED, COMMENTED, DISMISSED }

enum class StateChange { CLOSED, REOPENED, MERGED }

sealed interface TimelineItem {
    val createdAt: Instant?

    data class Comment(
        val id: Long,
        val author: ForgeUser?,
        val body: String,
        override val createdAt: Instant,
        val reactions: Map<Reaction, Int>,
        val nodeId: String? = null,
        val hidden: HideReason? = null,
        val canHide: Boolean = false,
    ) : TimelineItem

    data class Review(
        val id: Long,
        val author: ForgeUser?,
        val state: ReviewState,
        val body: String?,
        override val createdAt: Instant?,
    ) : TimelineItem

    data class StateChanged(
        val change: StateChange,
        val actor: ForgeUser?,
        val stateReason: String?,
        override val createdAt: Instant,
        val commit: ClosingCommit? = null,
    ) : TimelineItem

    data class Labeled(val added: Boolean, val label: Label, val actor: ForgeUser?, override val createdAt: Instant) : TimelineItem

    data class Renamed(val from: String, val to: String, val actor: ForgeUser?, override val createdAt: Instant) : TimelineItem

    data class CrossReferenced(
        val source: IssueRef,
        val sourceTitle: String,
        val sourceIsPullRequest: Boolean,
        val actor: ForgeUser?,
        override val createdAt: Instant,
    ) : TimelineItem

    data class Event(
        val event: ConversationEvent,
        val actor: ForgeUser?,
        val subject: String?,
        override val createdAt: Instant,
        val target: IssueRef? = null,
        val place: String? = null,
    ) : TimelineItem

    data class CommitReferenced(val commit: ClosingCommit, val actor: ForgeUser?, override val createdAt: Instant) : TimelineItem

    data class Committed(val sha: String, val message: String, val authorName: String?, override val createdAt: Instant?) : TimelineItem
}

data class ProjectItem(
    val id: String,
    val projectId: String,
    val title: String,
    val status: String?,
    val statusFieldId: String?,
    val statuses: List<ProjectStatus>,
    val canChange: Boolean,
    val url: String? = null,
)

data class ProjectStatus(val id: String, val name: String)

data class SavedReply(val title: String, val body: String)

enum class HideReason { OFF_TOPIC, OUTDATED, RESOLVED, DUPLICATE, SPAM, ABUSE }

data class ClosingCommit(val sha: String, val message: String?, val webUrl: String)

data class TimelinePage(val items: List<TimelineItem>, val nextPage: Int?, val lastPage: Int? = null)

data class UserProfile(
    val login: String,
    val name: String?,
    val avatarUrl: String?,
    val bio: String?,
    val company: String?,
    val location: String?,
    val website: String?,
    val followers: Int,
    val following: Int,
    val publicRepos: Int,
    val isOrganization: Boolean,
    val createdAt: Instant?,
    val links: List<ProfileLink> = emptyList(),
    val publicGists: Int = 0,
    val sponsorsUrl: String? = null,
    val pronouns: String? = null,
    val status: OwnerStatus? = null,
)

data class RepoSummary(
    val id: RepoId,
    val description: String?,
    val language: String?,
    val stars: Int,
    val forks: Int,
    val isFork: Boolean,
    val updatedAt: Instant?,
    val ownerAvatarUrl: String? = null,
    val isPrivate: Boolean = false,
    val pushedAt: Instant? = null,
    val ownerIsOrganization: Boolean? = null,
    val starsKnown: Boolean = true,
)
