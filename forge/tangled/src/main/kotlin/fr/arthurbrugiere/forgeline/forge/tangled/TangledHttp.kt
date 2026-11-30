package fr.arthurbrugiere.forgeline.forge.tangled

import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.forge.common.USER_AGENT
import fr.arthurbrugiere.forgeline.forge.common.forgeHttpClient
import fr.arthurbrugiere.forgeline.forge.tangled.xrpc.Atproto
import fr.arthurbrugiere.forgeline.forge.tangled.xrpc.TangledIndex
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.header
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import io.ktor.http.takeFrom
import sh.christian.ozone.api.Did
import sh.christian.ozone.api.Handle
import sh.christian.ozone.api.response.AtpResponse
import java.time.Instant
import java.time.OffsetDateTime

fun tangledHttpClient(engine: HttpClientEngine): HttpClient = forgeHttpClient(engine)

internal const val TANGLED_API = "https://api.tangled.org"

internal const val TANGLED_API_DID = "did:web:api.tangled.org"

internal const val HANDLE_RESOLVER = "https://public.api.bsky.app"

class TangledXrpc(internal val http: HttpClient) {
    private val engine = http.engine

    internal val index = TangledIndex(on(TANGLED_API))

    internal val handles = Atproto(on(HANDLE_RESOLVER))

    internal fun server(base: String, token: String? = null): Atproto = Atproto(on(base, token))

    internal fun service(base: String, token: String? = null): TangledIndex = TangledIndex(on(base, token))

    internal val plain: HttpClient = on(TANGLED_API)

    private fun on(base: String, token: String? = null): HttpClient = HttpClient(engine) {
        expectSuccess = false
        install(HttpTimeout)
        defaultRequest {
            url.takeFrom(base)
            header(HttpHeaders.UserAgent, USER_AGENT)
            header(HttpHeaders.Accept, "application/json")
            if (token != null) header(HttpHeaders.Authorization, "Bearer $token")
        }
    }
}

internal inline fun <T : Any, R> AtpResponse<T>.toResult(read: (T) -> R): ForgeResult<R> = when (this) {
    is AtpResponse.Success -> ForgeResult.Success(read(response))
    is AtpResponse.Failure -> failure()
}

internal fun AtpResponse.Failure<*>.failure(): ForgeResult.Failure {
    val code = statusCode.code
    val name = error?.error
    val message = error?.message?.takeIf { it.isNotBlank() }
    return ForgeResult.Failure(
        when {
            code == HttpStatusCode.Unauthorized.value -> ForgeError.Unauthorized
            code == HttpStatusCode.TooManyRequests.value -> ForgeError.RateLimited(header("RateLimit-Reset")?.toLongOrNull())
            name?.endsWith("NotFound") == true -> ForgeError.Http(HttpStatusCode.NotFound.value, message ?: name)
            else -> ForgeError.Http(code, message ?: name)
        },
    )
}

private fun AtpResponse.Failure<*>.header(name: String): String? = headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value

internal suspend inline fun <T> HttpResponse.toResult(parse: HttpResponse.() -> T): ForgeResult<T> = when {
    status.isSuccess() -> ForgeResult.Success(parse())
    status == HttpStatusCode.Unauthorized -> ForgeResult.Failure(ForgeError.Unauthorized)
    else -> ForgeResult.Failure(ForgeError.Http(status.value, null))
}

internal fun asDid(value: String): ForgeResult<Did> =
    runCatching { Did(value) }.fold({ ForgeResult.Success(it) }, { notFound("Not a DID: $value") })

internal fun asHandle(value: String): ForgeResult<Handle> =
    runCatching { Handle(value) }.fold({ ForgeResult.Success(it) }, { notFound("Not a handle: $value") })

internal inline fun <A, B> ForgeResult<A>.then(next: (A) -> ForgeResult<B>): ForgeResult<B> = when (this) {
    is ForgeResult.Failure -> this
    is ForgeResult.Success -> next(value)
}

internal fun instant(value: String?): Instant? = value?.let { runCatching { OffsetDateTime.parse(it).toInstant() }.getOrNull() }

internal fun notFound(what: String): ForgeResult.Failure = ForgeResult.Failure(ForgeError.Http(HttpStatusCode.NotFound.value, what))
