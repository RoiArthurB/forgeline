package fr.arthurbrugiere.forgeline.core.model

import java.time.Instant

enum class NotificationReason {
    MENTION, TEAM_MENTION, REVIEW_REQUESTED, ASSIGN, AUTHOR, COMMENT, STATE_CHANGE,
    SUBSCRIBED, MANUAL, CI_ACTIVITY, SECURITY_ALERT, OTHER,
}

enum class SubjectType { ISSUE, PULL_REQUEST, RELEASE, DISCUSSION, CHECK_SUITE, COMMIT, OTHER }

enum class SubjectState { OPEN, DRAFT, MERGED, CLOSED, NOT_PLANNED, ANSWERED }

data class NotificationThread(
    val id: String,
    val repo: RepoId,
    val title: String,
    val type: SubjectType,
    val number: Int?,
    val reason: NotificationReason,
    val unread: Boolean,
    val updatedAt: Instant,
    val ownerAvatarUrl: String? = null,
    val state: SubjectState? = null,
    val accountId: String = "",
    val lastReadAt: Instant? = null,
) {
    val key: String get() = "$accountId|$id"

    val subject: IssueRef?
        get() = number?.takeIf { type == SubjectType.ISSUE || type == SubjectType.PULL_REQUEST }?.let {
            IssueRef(repo, it, isPullRequest = (type == SubjectType.PULL_REQUEST))
        }

    val stateRef: IssueRef?
        get() = subject ?: number?.takeIf { type == SubjectType.DISCUSSION }?.let { IssueRef(repo, it, isPullRequest = false) }

    val isParticipating: Boolean
        get() = reason in PARTICIPATING

    val needsYou: Boolean
        get() = reason in NEEDS_YOU
}

private val PARTICIPATING = setOf(
    NotificationReason.MENTION, NotificationReason.TEAM_MENTION, NotificationReason.REVIEW_REQUESTED,
    NotificationReason.ASSIGN, NotificationReason.AUTHOR, NotificationReason.COMMENT, NotificationReason.STATE_CHANGE,
)

private val NEEDS_YOU = setOf(
    NotificationReason.REVIEW_REQUESTED, NotificationReason.MENTION, NotificationReason.TEAM_MENTION,
    NotificationReason.ASSIGN, NotificationReason.SECURITY_ALERT,
)

enum class InboxAction { READ, UNREAD, DONE, UNSUBSCRIBE }
