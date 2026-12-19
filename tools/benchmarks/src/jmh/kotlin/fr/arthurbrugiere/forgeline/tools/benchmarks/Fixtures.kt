package fr.arthurbrugiere.forgeline.tools.benchmarks

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf

internal object Fixtures {
    fun read(path: String): String = requireNotNull(Fixtures::class.java.getResource("/$path")) { path }.readText()
}

internal fun MockRequestHandleScope.json(body: String) =
    respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))

internal fun answering(handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData) = MockEngine { handler(it) }
