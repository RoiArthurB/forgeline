package fr.arthurbrugiere.forgeline.forge.common

import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import io.ktor.client.HttpClient
import io.ktor.client.call.NoTransformationFoundException
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.header
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpHeaders
import io.ktor.serialization.ContentConvertException
import io.ktor.serialization.kotlinx.json.json
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import java.io.IOException
import java.io.OutputStream
import java.time.DateTimeException

val ForgeJson = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
}

const val USER_AGENT = "Forgeline (+https://github.com/RoiArthurB/forgeline)"

fun forgeHttpClient(engine: HttpClientEngine): HttpClient = HttpClient(engine) {
    expectSuccess = false
    install(ContentNegotiation) { json(ForgeJson) }
    install(HttpTimeout)
    defaultRequest {
        header(HttpHeaders.UserAgent, USER_AGENT)
    }
}

suspend inline fun <T> forgeCall(block: () -> ForgeResult<T>): ForgeResult<T> = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (e: IOException) {
    ForgeResult.Failure(ForgeError.Network)
} catch (e: Exception) {
    if (e.isUnreadableAnswer()) ForgeResult.Failure(ForgeError.Unreadable) else throw e
}

fun Exception.isUnreadableAnswer(): Boolean =
    this is ContentConvertException || this is NoTransformationFoundException ||
        this is IllegalArgumentException || this is DateTimeException || this is NoSuchElementException

private val nextLink = Regex("""<[^>]*[?&]page=(\d+)[^>]*>;\s*rel="next"""")

private val lastLink = Regex("""<[^>]*[?&]page=(\d+)[^>]*>;\s*rel="last"""")

fun HttpResponse.nextLinkedPage(): Int? = headers[HttpHeaders.Link]?.let { nextLink.find(it)?.groupValues?.get(1)?.toIntOrNull() }

fun HttpResponse.lastLinkedPage(): Int? = headers[HttpHeaders.Link]?.let { lastLink.find(it)?.groupValues?.get(1)?.toIntOrNull() }

suspend fun ByteReadChannel.writeTo(into: OutputStream) {
    val buffer = ByteArray(64 * 1024)
    while (true) {
        val read = readAvailable(buffer, 0, buffer.size)
        if (read == -1) break
        into.write(buffer, 0, read)
    }
}
