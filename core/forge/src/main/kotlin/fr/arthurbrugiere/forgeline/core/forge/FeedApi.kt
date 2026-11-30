package fr.arthurbrugiere.forgeline.core.forge

import fr.arthurbrugiere.forgeline.core.model.ConversationPreview
import fr.arthurbrugiere.forgeline.core.model.FeedEvent
import fr.arthurbrugiere.forgeline.core.model.IssueRef
import fr.arthurbrugiere.forgeline.core.model.ReleasePreview
import fr.arthurbrugiere.forgeline.core.model.ReleaseRef
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.RepoPreview
import java.time.Instant

sealed interface FeedDetailKey {
    data class Repo(val id: RepoId) : FeedDetailKey

    data class Release(val ref: ReleaseRef) : FeedDetailKey

    data class Conversation(val ref: IssueRef) : FeedDetailKey
}

sealed interface FeedDetail {
    data class Repo(val preview: RepoPreview) : FeedDetail

    data class Release(val preview: ReleasePreview) : FeedDetail

    data class Conversation(val preview: ConversationPreview) : FeedDetail
}

data class FeedPage(
    val events: List<FeedEvent>?,
    val nextPage: Int?,
    val lastModified: String? = null,
    val pollIntervalSeconds: Int? = null,
)

interface FeedApi {
    suspend fun receivedEvents(token: String?, login: String, page: Int = 1, ifModifiedSince: String? = null): ForgeResult<FeedPage>

    suspend fun starredActivity(token: String, since: Instant): ForgeResult<List<FeedEvent>> = ForgeResult.Success(emptyList())

    suspend fun details(token: String, keys: List<FeedDetailKey>): ForgeResult<Map<FeedDetailKey, FeedDetail>>? = null
}
