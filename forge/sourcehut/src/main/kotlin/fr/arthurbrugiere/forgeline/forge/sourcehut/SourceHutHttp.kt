package fr.arthurbrugiere.forgeline.forge.sourcehut

import com.apollographql.apollo.api.Error
import com.apollographql.apollo.api.Operation
import com.apollographql.apollo.api.composeJsonRequest
import com.apollographql.apollo.api.json.buildJsonString
import com.apollographql.apollo.api.json.jsonReader
import com.apollographql.apollo.api.parseResponse
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.forge.common.forgeHttpClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import okio.Buffer
import java.time.Instant
import java.time.OffsetDateTime

fun sourceHutHttpClient(engine: HttpClientEngine): HttpClient = forgeHttpClient(engine)

internal const val GIT_SRHT_QUERY = "https://git.sr.ht/query"

internal suspend fun <D : Operation.Data> HttpClient.srht(token: String?, operation: Operation<D>, endpoint: String = GIT_SRHT_QUERY): ForgeResult<D> {
    if (token.isNullOrBlank()) return ForgeResult.Failure(ForgeError.Unauthorized)
    val response = post(endpoint) {
        header(HttpHeaders.Authorization, "Bearer $token")
        header(HttpHeaders.Accept, "application/json")
        contentType(ContentType.Application.Json)
        setBody(buildJsonString { operation.composeJsonRequest(this) })
    }
    val answer = operation.parseResponse(Buffer().writeUtf8(response.bodyAsText()).jsonReader())
    val error = answer.errors?.firstOrNull()
    return when {
        response.status == HttpStatusCode.Unauthorized || error?.code == "ERR_UNAUTHORIZED" -> ForgeResult.Failure(ForgeError.Unauthorized)
        response.status == HttpStatusCode.TooManyRequests -> ForgeResult.Failure(ForgeError.RateLimited(response.headers["Retry-After"]?.toLongOrNull()?.let { Instant.now().epochSecond + it }))
        error != null -> ForgeResult.Failure(error.toForgeError(response.status))
        !response.status.isSuccess() -> ForgeResult.Failure(ForgeError.Http(response.status.value, null))
        else -> answer.data?.let { ForgeResult.Success(it) } ?: ForgeResult.Failure(ForgeError.Unreadable)
    }
}

internal suspend fun HttpClient.srhtContent(token: String?, url: String): ForgeResult<String> {
    if (token.isNullOrBlank()) return ForgeResult.Failure(ForgeError.Unauthorized)
    val response = get(url) { header(HttpHeaders.Authorization, "Bearer $token") }
    return when {
        response.status.isSuccess() -> ForgeResult.Success(response.bodyAsText())
        response.status == HttpStatusCode.Unauthorized -> ForgeResult.Failure(ForgeError.Unauthorized)
        else -> ForgeResult.Failure(ForgeError.Http(response.status.value, null))
    }
}

private val Error.code: String? get() = extensions?.get("code") as? String

private fun Error.toForgeError(status: HttpStatusCode): ForgeError = when {
    code == "ERR_NOT_FOUND" || message.contains("not found", ignoreCase = true) || message == "no such object" ->
        ForgeError.Http(HttpStatusCode.NotFound.value, message)
    code == "ERR_ACCESS_DENIED" -> ForgeError.Http(HttpStatusCode.Forbidden.value, message)
    code == "ERR_REDIRECT" -> ForgeError.Http(HttpStatusCode.NotFound.value, message)
    else -> ForgeError.Http(if (status.isSuccess()) HttpStatusCode.BadRequest.value else status.value, message)
}

internal fun instant(value: String?): Instant? = value?.let { runCatching { OffsetDateTime.parse(it).toInstant() }.getOrNull() }

internal fun notFound(what: String): ForgeResult.Failure = ForgeResult.Failure(ForgeError.Http(HttpStatusCode.NotFound.value, what))

internal val String.username: String get() = removePrefix("~")

internal val String.canonical: String get() = if (startsWith("~")) this else "~$this"

internal inline fun <A, B> ForgeResult<A>.then(next: (A) -> ForgeResult<B>): ForgeResult<B> = when (this) {
    is ForgeResult.Failure -> this
    is ForgeResult.Success -> next(value)
}
