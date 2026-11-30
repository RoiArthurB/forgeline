package fr.arthurbrugiere.forgeline.forge.github

import com.apollographql.apollo.api.Error
import com.apollographql.apollo.api.Operation
import com.apollographql.apollo.api.composeJsonRequest
import com.apollographql.apollo.api.json.buildJsonString
import com.apollographql.apollo.api.json.jsonReader
import com.apollographql.apollo.api.parseResponse
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.forge.common.ForgeJson
import fr.arthurbrugiere.forgeline.forge.common.lastLinkedPage
import fr.arthurbrugiere.forgeline.forge.common.nextLinkedPage
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.appendPathSegments
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.http.takeFrom
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okio.Buffer

internal suspend fun HttpClient.gitHubApi(
    apiBaseUrl: String,
    token: String?,
    vararg segments: String,
    method: HttpMethod = HttpMethod.Get,
    query: Map<String, String> = emptyMap(),
    body: JsonObject? = null,
): HttpResponse = request {
    this.method = method
    url {
        takeFrom(apiBaseUrl)
        appendPathSegments(*segments)
        query.forEach { (key, value) -> parameters.append(key, value) }
    }
    gitHubHeaders(token)
    if (body != null) {
        contentType(ContentType.Application.Json)
        setBody(body)
    }
}

internal suspend fun HttpClient.gitHubGraphQl(
    apiBaseUrl: String,
    token: String,
    query: String,
    variables: JsonObject = JsonObject(emptyMap()),
    partial: Boolean = false,
): ForgeResult<JsonObject> {
    val response = gitHubApi(
        apiBaseUrl, token, "graphql", method = HttpMethod.Post,
        body = buildJsonObject {
            put("query", query)
            put("variables", variables)
        },
    )
    if (!response.status.isSuccess()) return response.failure()
    val answer = response.body<GraphQlAnswer>()
    val error = answer.errors.firstOrNull { it.type == "RATE_LIMITED" } ?: answer.errors.firstOrNull()
    return when {
        error == null -> ForgeResult.Success(answer.data ?: JsonObject(emptyMap()))
        partial && answer.data != null && error.type != "RATE_LIMITED" -> ForgeResult.Success(answer.data)
        else -> ForgeResult.Failure(
            when (error.type) {
                "RATE_LIMITED" -> ForgeError.RateLimited(response.headers["x-ratelimit-reset"]?.toLongOrNull())
                "FORBIDDEN" -> ForgeError.Http(403, error.message)
                "NOT_FOUND" -> ForgeError.Http(404, error.message)
                else -> ForgeError.Http(422, error.message)
            },
        )
    }
}

internal suspend fun <D : Operation.Data> HttpClient.gitHubOperation(
    apiBaseUrl: String,
    token: String,
    operation: Operation<D>,
    partial: Boolean = false,
): ForgeResult<D> {
    val request = ForgeJson.parseToJsonElement(buildJsonString { operation.composeJsonRequest(this) }).jsonObject
    val response = gitHubApi(apiBaseUrl, token, "graphql", method = HttpMethod.Post, body = request)
    if (!response.status.isSuccess()) return response.failure()
    val answer = operation.parseResponse(Buffer().writeUtf8(response.bodyAsText()).jsonReader())
    val errors = answer.errors.orEmpty()
    val error = errors.firstOrNull { it.type == "RATE_LIMITED" } ?: errors.firstOrNull()
    val data = answer.data
    return when {
        error == null -> data?.let { ForgeResult.Success(it) } ?: ForgeResult.Failure(ForgeError.Unreadable)
        partial && data != null && error.type != "RATE_LIMITED" -> ForgeResult.Success(data)
        else -> ForgeResult.Failure(
            when (error.type) {
                "RATE_LIMITED" -> ForgeError.RateLimited(response.headers["x-ratelimit-reset"]?.toLongOrNull())
                "FORBIDDEN" -> ForgeError.Http(403, error.message)
                "NOT_FOUND" -> ForgeError.Http(404, error.message)
                else -> ForgeError.Http(422, error.message)
            },
        )
    }
}

private val Error.type: String? get() = nonStandardFields?.get("type") as? String

@Serializable
private data class GraphQlErrorJson(val type: String? = null, val message: String? = null)

@Serializable
private data class GraphQlAnswer(val data: JsonObject? = null, val errors: List<GraphQlErrorJson> = emptyList())

internal fun HttpRequestBuilder.gitHubHeaders(token: String?) {
    if (token != null) bearerAuth(token)
    header("Accept", "application/vnd.github+json")
    header("X-GitHub-Api-Version", GitHubAuthApi.API_VERSION)
}

internal fun HttpResponse.nextPage(): Int? = nextLinkedPage()

internal fun HttpResponse.lastPage(): Int? = lastLinkedPage()
