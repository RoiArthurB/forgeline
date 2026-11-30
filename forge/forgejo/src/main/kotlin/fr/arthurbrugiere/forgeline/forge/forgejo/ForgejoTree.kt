package fr.arthurbrugiere.forgeline.forge.forgejo

import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.forge.forgejo.api.GitEntry
import fr.arthurbrugiere.forgeline.forge.forgejo.api.GitTreeResponse
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.http.HttpStatusCode

internal suspend fun HttpClient.forgejoTree(forge: ForgeInstance, token: String?, id: RepoId, ref: String, path: String): ForgeResult<List<GitEntry>?> {
    val folder = path.trim('/')
    val treeish = if (folder.isEmpty()) ref else "$ref:$folder"
    val entries = mutableListOf<GitEntry>()
    for (page in 1..MAX_TREE_PAGES) {
        val response = forgejoApi(forge, token, "repos", id.owner, id.name, "git", "trees", treeish, query = mapOf("per_page" to "$TREE_PAGE_SIZE", "page" to "$page"))
        when (response.status) {
            HttpStatusCode.OK -> Unit
            HttpStatusCode.BadRequest, HttpStatusCode.NotFound -> return ForgeResult.Success(null)
            else -> return response.failure()
        }
        val tree = response.body<GitTreeResponse>()
        val level = tree.tree.orEmpty()
        entries += level
        if (level.isEmpty() || entries.size >= (tree.totalCount ?: 0)) break
    }
    return ForgeResult.Success(entries)
}

private const val TREE_PAGE_SIZE = 1000

private const val MAX_TREE_PAGES = 10
