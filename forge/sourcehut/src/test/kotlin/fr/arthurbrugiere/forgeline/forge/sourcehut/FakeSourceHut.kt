package fr.arthurbrugiere.forgeline.forge.sourcehut

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

internal class FakeSourceHut(
    private val answers: List<Pair<String, (Request) -> String>>,
    private val blobs: Map<String, String> = emptyMap(),
) {
    data class Request(val query: String, val variables: JsonObject, val host: String = "git.sr.ht") {
        fun string(name: String): String? = variables[name]?.takeIf { it !is kotlinx.serialization.json.JsonNull }?.jsonPrimitive?.content
    }

    val requests = java.util.concurrent.CopyOnWriteArrayList<Request>()

    val tickets = java.util.concurrent.CopyOnWriteArrayList<Request>()
    val tokens = java.util.concurrent.CopyOnWriteArrayList<String?>()

    val client = sourceHutHttpClient(
        MockEngine { request ->
            tokens += request.headers[HttpHeaders.Authorization]
            if (request.url.encodedPath.startsWith("/query/blob/")) {
                return@MockEngine respond(blobs[request.url.toString()] ?: "", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/octet-stream"))
            }
            if (request.method == io.ktor.http.HttpMethod.Get) {
                val text = blobs[request.url.toString()]
                return@MockEngine respond(text.orEmpty(), if (text == null) HttpStatusCode.NotFound else HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "text/plain"))
            }
            val body = Json.parseToJsonElement(request.body.toByteArray().decodeToString()).jsonObject
            val asked = Request(body["query"]!!.jsonPrimitive.content, body["variables"]?.jsonObject ?: JsonObject(emptyMap()), request.url.host)
            requests += asked
            if (asked.host == "todo.sr.ht") tickets += asked
            val answer = answers.firstOrNull { (key, _) -> key in asked.query }?.second?.invoke(asked)
                ?: """{"errors":[{"message":"Resource not found","extensions":{"code":"ERR_NOT_FOUND"}}],"data":null}"""
            respond(answer, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
        },
    )
}

internal const val TOKEN = "srht-token"

internal fun inRepository(repository: String) = """{"data":{"user":{"repository":$repository}}}"""
