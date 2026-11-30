package fr.arthurbrugiere.forgeline.core.forge

import fr.arthurbrugiere.forgeline.core.model.IssueRef
import fr.arthurbrugiere.forgeline.core.model.NotificationThread
import fr.arthurbrugiere.forgeline.core.model.SubjectState

data class NotificationsSync(
    val threads: List<NotificationThread>?,
    val lastModified: String?,
    val pollIntervalSeconds: Int?,
)

interface NotificationsApi {
    suspend fun threads(token: String, ifModifiedSince: String?, maxPages: Int = 3): ForgeResult<NotificationsSync>

    suspend fun markRead(token: String, threadId: String): ForgeResult<Unit>

    val marksRead: Boolean get() = true

    suspend fun markUnread(token: String, threadId: String): ForgeResult<Unit> = ForgeResult.Success(Unit)

    val supportsDone: Boolean get() = true

    suspend fun markDone(token: String, threadId: String): ForgeResult<Unit>

    suspend fun unsubscribe(token: String, threadId: String): ForgeResult<Unit>

    suspend fun subjectStates(token: String, subjects: List<IssueRef>): ForgeResult<Map<IssueRef, SubjectState>>

    suspend fun discussionStates(token: String, discussions: List<IssueRef>): ForgeResult<Map<IssueRef, SubjectState>> = ForgeResult.Success(emptyMap())
}
