package fr.arthurbrugiere.forgeline.forge.sourcehut

import com.apollographql.apollo.api.Optional
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.Commit
import fr.arthurbrugiere.forgeline.core.model.CommitDetails
import fr.arthurbrugiere.forgeline.core.model.CommitPage
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.parseUnifiedDiff
import fr.arthurbrugiere.forgeline.forge.common.UnsupportedPullRequestApi
import fr.arthurbrugiere.forgeline.forge.common.forgeCall
import fr.arthurbrugiere.forgeline.forge.sourcehut.graphql.CommitDiffQuery
import fr.arthurbrugiere.forgeline.forge.sourcehut.graphql.LogQuery
import fr.arthurbrugiere.forgeline.forge.sourcehut.graphql.fragment.LoggedCommit
import io.ktor.client.HttpClient
import java.util.concurrent.ConcurrentHashMap

class SourceHutPullRequestApi(private val httpClient: HttpClient) : UnsupportedPullRequestApi() {
    override val supportsHistory: Boolean get() = true

    override val historiesPaths: Boolean get() = false

    private val cursors = ConcurrentHashMap<String, String>()

    override suspend fun history(token: String?, repo: RepoId, ref: String?, path: String?, page: Int): ForgeResult<CommitPage> = forgeCall {
        if (!path.isNullOrEmpty()) return@forgeCall ForgeResult.Failure(ForgeError.Unsupported)
        val from = ref ?: "HEAD"
        val key = "${repo.fullName} $from"
        val cursor = if (page > 1) cursors["$key ${page - 1}"] ?: return@forgeCall ForgeResult.Success(CommitPage(emptyList(), null)) else null
        httpClient.srht(token, LogQuery(repo.owner.username, repo.name, Optional.present(from), Optional.presentIfNotNull(cursor))).then { data ->
            val log = data.user?.repository?.log ?: return@then notFound(if (data.user == null) "No user ${repo.owner}" else "No repository ${repo.fullName}")
            val next = log.cursor?.takeIf { it.isNotBlank() && log.results.isNotEmpty() }
            next?.let { cursors["$key $page"] = it }
            ForgeResult.Success(CommitPage(log.results.map { it.loggedCommit.toModel() }, next?.let { page + 1 }))
        }
    }

    override suspend fun commit(token: String?, repo: RepoId, sha: String): ForgeResult<CommitDetails> = forgeCall {
        httpClient.srht(token, CommitDiffQuery(repo.owner.username, repo.name, sha)).then { data ->
            val commit = data.user?.repository?.revparse_single ?: return@then notFound("No commit $sha in ${repo.fullName}")
            ForgeResult.Success(CommitDetails(commit.loggedCommit.toModel(), parseUnifiedDiff(commit.diff)))
        }
    }

    private fun LoggedCommit.toModel() = Commit(id, message.trimEnd(), author.name, null, instant(author.time))
}
