package fr.arthurbrugiere.forgeline.forge.forgejo

import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.forge.common.ForgeJson
import fr.arthurbrugiere.forgeline.forge.common.forgeHttpClient
import fr.arthurbrugiere.forgeline.forge.common.nextLinkedPage
import fr.arthurbrugiere.forgeline.forge.common.orNull
import fr.arthurbrugiere.forgeline.forge.common.textUpTo
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.timeout
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.header
import io.ktor.client.request.prepareRequest
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.HttpStatement
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.appendPathSegments
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.http.takeFrom
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import java.time.Instant
import java.time.OffsetDateTime

fun forgejoHttpClient(engine: HttpClientEngine): HttpClient = forgeHttpClient(engine)

internal suspend fun HttpClient.forgejoApi(
    forge: ForgeInstance,
    token: String?,
    vararg segments: String,
    method: HttpMethod = HttpMethod.Get,
    query: Map<String, String> = emptyMap(),
    body: JsonObject? = null,
    patienceMillis: Long? = null,
): HttpResponse = request { forgejo(forge, token, segments, method, query, body, patienceMillis) }

internal suspend fun HttpClient.forgejoText(
    forge: ForgeInstance,
    token: String?,
    vararg segments: String,
    maxBytes: Int,
    query: Map<String, String> = emptyMap(),
    patienceMillis: Long? = null,
): ForgeResult<String> = prepareRequest { forgejo(forge, token, segments, HttpMethod.Get, query, null, patienceMillis) }
    .execute { response -> response.toResult { textUpTo(maxBytes) } }

internal suspend fun HttpClient.forgejoStatement(
    forge: ForgeInstance,
    token: String?,
    vararg segments: String,
    more: HttpRequestBuilder.() -> Unit = {},
): HttpStatement = prepareRequest {
    forgejo(forge, token, segments, HttpMethod.Get, emptyMap(), null, null)
    header(HttpHeaders.CacheControl, "no-store")
    more()
}

private fun HttpRequestBuilder.forgejo(
    forge: ForgeInstance,
    token: String?,
    segments: Array<out String>,
    method: HttpMethod,
    query: Map<String, String>,
    body: JsonObject?,
    patienceMillis: Long?,
) {
    this.method = method
    if (patienceMillis != null) timeout { socketTimeoutMillis = patienceMillis }
    url {
        takeFrom("${forge.webUrl}/api/v1")
        appendPathSegments(segments.toList(), encodeSlash = true)
        query.forEach { (key, value) -> parameters.append(key, value) }
    }
    header(HttpHeaders.Accept, "application/json")
    if (token != null) header(HttpHeaders.Authorization, "token $token")
    if (body != null) {
        contentType(ContentType.Application.Json)
        setBody(body)
    }
}

internal suspend inline fun <T> HttpResponse.toResult(parse: HttpResponse.() -> T): ForgeResult<T> =
    if (status.isSuccess()) ForgeResult.Success(parse()) else failure()

internal suspend fun HttpResponse.failure(): ForgeResult.Failure {
    val quota = quota()
    val tooMany = status == HttpStatusCode.TooManyRequests
    val signedOut = call.request.headers[HttpHeaders.Authorization] == null
    val error = when {
        status == HttpStatusCode.Unauthorized -> ForgeError.Unauthorized
        tooMany && signedOut && quota.remaining != null && quota.remaining > 0 -> ForgeError.Unauthorized
        tooMany || quota.remaining == 0L -> ForgeError.RateLimited(quota.resetInSeconds?.let { Instant.now().epochSecond + it })
        else -> ForgeError.Http(status.value, orNull { ForgeJson.decodeFromString<ErrorResponse>(bodyAsText()).message })
    }
    return ForgeResult.Failure(error)
}

internal data class Quota(val remaining: Long?, val resetInSeconds: Long?)

internal fun HttpResponse.quota(): Quota {
    val policies = headers["RateLimit"]?.split(',')?.map { policy ->
        val params = policy.split(';').drop(1).associate { it.substringBefore('=').trim() to it.substringAfter('=', "").trim() }
        params["r"]?.toLongOrNull() to params["t"]?.toLongOrNull()
    }.orEmpty().filter { it.first != null }
    val tightest = policies.minByOrNull { it.first!! }
    return Quota(
        remaining = tightest?.first ?: headers["RateLimit-Remaining"]?.toLongOrNull(),
        resetInSeconds = tightest?.second ?: headers["RateLimit-Reset"]?.toLongOrNull(),
    )
}

@Serializable
private data class ErrorResponse(val message: String? = null)

internal fun instant(value: String?): Instant? = value?.let { runCatching { OffsetDateTime.parse(it).toInstant() }.getOrNull() }

internal fun HttpResponse.nextPage(): Int? = nextLinkedPage()

internal fun HttpResponse.totalCount(): Int? = headers["X-Total-Count"]?.toIntOrNull()

internal fun HttpResponse.pageAfter(page: Int, size: Int, perPage: Int): Int? =
    nextPage()?.takeIf { it > page } ?: (page + 1).takeIf { totalCount()?.let { page * perPage < it } ?: (size == perPage) }
