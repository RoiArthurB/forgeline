package fr.arthurbrugiere.forgeline.forge.github

import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.forge.RepoViewer
import fr.arthurbrugiere.forgeline.core.forge.StarApi
import fr.arthurbrugiere.forgeline.core.forge.map
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.NewRepo
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.WatchLevel
import fr.arthurbrugiere.forgeline.core.model.RepoLicense
import fr.arthurbrugiere.forgeline.forge.common.forgeCall
import fr.arthurbrugiere.forgeline.forge.github.graphql.ViewerQuery
import fr.arthurbrugiere.forgeline.forge.github.graphql.type.SubscriptionState
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

class GitHubStarApi(
    private val httpClient: HttpClient,
    private val apiBaseUrl: String = "https://api.github.com",
) : StarApi {
    override suspend fun setStarred(token: String, repo: RepoId, starred: Boolean): ForgeResult<Unit> = forgeCall {
        httpClient.gitHubApi(apiBaseUrl, token, "user", "starred", repo.owner, repo.name, method = if (starred) HttpMethod.Put else HttpMethod.Delete)
            .toResult { }
    }

    override suspend fun isWatching(token: String, repo: RepoId): ForgeResult<Boolean> = forgeCall {
        val response = httpClient.gitHubApi(apiBaseUrl, token, "repos", repo.owner, repo.name, "subscription")
        if (response.status == HttpStatusCode.NotFound) ForgeResult.Success(false) else response.toResult { body<SubscriptionJson>().subscribed }
    }

    override suspend fun setWatching(token: String, repo: RepoId, watching: Boolean): ForgeResult<Unit> = forgeCall {
        val response = if (watching) {
            httpClient.gitHubApi(apiBaseUrl, token, "repos", repo.owner, repo.name, "subscription", method = HttpMethod.Put, body = buildJsonObject { put("subscribed", true) })
        } else {
            httpClient.gitHubApi(apiBaseUrl, token, "repos", repo.owner, repo.name, "subscription", method = HttpMethod.Delete)
        }
        response.toResult { }
    }

    override val watchLevels: List<WatchLevel> = listOf(WatchLevel.PARTICIPATING, WatchLevel.WATCHING, WatchLevel.IGNORING)

    override suspend fun watchLevel(token: String, repo: RepoId): ForgeResult<WatchLevel> = forgeCall {
        val response = httpClient.gitHubApi(apiBaseUrl, token, "repos", repo.owner, repo.name, "subscription")
        if (response.status == HttpStatusCode.NotFound) {
            ForgeResult.Success(WatchLevel.PARTICIPATING)
        } else {
            response.toResult {
                body<SubscriptionJson>().let { if (it.ignored) WatchLevel.IGNORING else if (it.subscribed) WatchLevel.WATCHING else WatchLevel.PARTICIPATING }
            }
        }
    }

    override suspend fun setWatchLevel(token: String, repo: RepoId, level: WatchLevel): ForgeResult<Unit> = forgeCall {
        val segments = arrayOf("repos", repo.owner, repo.name, "subscription")
        val response = when (level) {
            WatchLevel.WATCHING -> httpClient.gitHubApi(apiBaseUrl, token, *segments, method = HttpMethod.Put, body = buildJsonObject { put("subscribed", true) })
            WatchLevel.IGNORING -> httpClient.gitHubApi(apiBaseUrl, token, *segments, method = HttpMethod.Put, body = buildJsonObject { put("ignored", true) })
            WatchLevel.PARTICIPATING -> httpClient.gitHubApi(apiBaseUrl, token, *segments, method = HttpMethod.Delete)
            else -> return@forgeCall ForgeResult.Failure(ForgeError.Unsupported)
        }
        response.toResult { }
    }

    override suspend fun viewer(token: String, repo: RepoId): RepoViewer {
        val answer = forgeCall { httpClient.gitHubOperation(apiBaseUrl, token, ViewerQuery(repo.owner, repo.name)) }
        val node = (answer as? ForgeResult.Success)?.value?.repository ?: return RepoViewer(starred = null, watching = null)
        return RepoViewer(
            starred = node.viewerHasStarred,
            watching = node.viewerSubscription?.let { it == SubscriptionState.SUBSCRIBED },
            watchLevel = when (node.viewerSubscription) {
                SubscriptionState.SUBSCRIBED -> WatchLevel.WATCHING
                SubscriptionState.IGNORED -> WatchLevel.IGNORING
                SubscriptionState.UNSUBSCRIBED -> WatchLevel.PARTICIPATING
                else -> null
            },
        )
    }

    override suspend fun createRepo(token: String, forge: ForgeInstance, repo: NewRepo): ForgeResult<RepoId> = forgeCall {
        val payload = buildJsonObject {
            put("name", repo.name)
            if (repo.description.isNotBlank()) put("description", repo.description.trim())
            put("private", repo.isPrivate)
            put("auto_init", repo.withReadme || repo.license != null)
            repo.license?.let {
                put(
                    "license_template",
                    when (it) {
                        RepoLicense.MIT -> "mit"
                        RepoLicense.APACHE_2 -> "apache-2.0"
                        RepoLicense.GPL_3 -> "gpl-3.0"
                    },
                )
            }
        }
        httpClient.gitHubApi(apiBaseUrl, token, "user", "repos", method = HttpMethod.Post, body = payload)
            .toResult { body<ForkJson>().let { RepoId(it.owner.login, it.name, forge) } }
    }

    override suspend fun fork(token: String, repo: RepoId): ForgeResult<RepoId> = forgeCall {
        httpClient.gitHubApi(apiBaseUrl, token, "repos", repo.owner, repo.name, "forks", method = HttpMethod.Post)
            .toResult { body<ForkJson>().let { RepoId(it.owner.login, it.name, repo.forge) } }
    }

    override suspend fun starredStatus(token: String, repos: List<RepoId>): ForgeResult<Map<RepoId, Boolean>> {
        if (repos.isEmpty()) return ForgeResult.Success(emptyMap())
        val params = repos.indices.joinToString(", ") { "\$o$it: String!, \$n$it: String!" }
        val fields = repos.indices.joinToString(" ") { "r$it: repository(owner: \$o$it, name: \$n$it) { viewerHasStarred }" }
        val variables = buildJsonObject {
            repos.forEachIndexed { i, repo ->
                put("o$i", repo.owner)
                put("n$i", repo.name)
            }
        }
        return forgeCall {
            httpClient.gitHubGraphQl(apiBaseUrl, token, "query StarredStatus($params) { $fields }", variables, partial = true).map { data ->
                repos.withIndex().mapNotNull { (index, repo) ->
                    val node = data["r$index"]?.takeUnless { it is JsonNull } ?: return@mapNotNull null
                    repo to node.jsonObject.getValue("viewerHasStarred").jsonPrimitive.boolean
                }.toMap()
            }
        }
    }
}

@Serializable
private data class SubscriptionJson(val subscribed: Boolean = false, val ignored: Boolean = false)

@Serializable
private data class ForkJson(val name: String, val owner: ForkOwnerJson)

@Serializable
private data class ForkOwnerJson(val login: String)
