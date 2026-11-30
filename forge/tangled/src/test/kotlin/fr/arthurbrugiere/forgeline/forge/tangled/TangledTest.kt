package fr.arthurbrugiere.forgeline.forge.tangled

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf

internal class FakeTangled(
    private val answers: Map<String, (HttpRequestData) -> String?>,
    private val status: (String) -> Int? = { null },
    private val failure: (String) -> String = { """{"error":"AuthenticationRequired","message":"Invalid identifier or password"}""" },
) {
    val requests = java.util.concurrent.CopyOnWriteArrayList<HttpRequestData>()

    val client = tangledHttpClient(
        MockEngine { request ->
            requests += request
            val method = request.key
            status(method)?.let { code -> return@MockEngine json(failure(method), HttpStatusCode.fromValue(code)) }
            val answer = answers[method]?.invoke(request)
            if (answer == null) json("""{"error":"RepoNotFound","message":"repository not found"}""", HttpStatusCode.BadRequest) else respondFor(answer)
        },
    )

    val xrpc by lazy { TangledXrpc(client) }

    val asked: List<String>
        get() = requests.map { r -> r.key + "?" + r.url.parameters.entries().sortedBy { it.key }.joinToString("&") { (k, v) -> "$k=${v.joinToString(",")}" } }

    fun to(method: String): List<HttpRequestData> = requests.filter { it.key == method }

    private fun MockRequestHandleScope.respondFor(answer: String): HttpResponseData =
        if (answer.trimStart().startsWith("{")) json(answer) else respond(answer, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/octet-stream"))

    private fun MockRequestHandleScope.json(body: String, status: HttpStatusCode = HttpStatusCode.OK) =
        respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))
}

private val HttpRequestData.key: String
    get() = if ("/xrpc/" in url.encodedPath) url.encodedPath.substringAfter("/xrpc/") else url.host + url.encodedPath

internal val HttpRequestData.text: String
    get() = (body as? io.ktor.http.content.TextContent)?.text ?: (body as? io.ktor.http.content.ByteArrayContent)?.bytes()?.decodeToString().orEmpty()

internal const val OWNER_DID = "did:plc:wshs7t2adsemcrrd4snkeqli"
internal const val REPO_DID = "did:plc:j5hmlfdrwkvtxm7cjmu7j2is"

internal const val SIGNATURE = """{"name":"Akshay","email":"akshay@example.com","when":"2026-10-30T09:00:00Z"}"""

internal val resolved: (HttpRequestData) -> String? = { """{"did":"$OWNER_DID"}""" }

internal val coreRepo: (HttpRequestData) -> String? = {
    """
    {"uri":"at://$OWNER_DID/sh.tangled.repo/3lmrm7gu5ky22","cid":"bafyrei","knot":"knot1.tangled.sh",
     "value":{"${'$'}type":"sh.tangled.repo","name":"core","knot":"knot1.tangled.sh","description":"Monorepo for Tangled",
              "website":"https://tangled.org","topics":["atproto","git"],"repoDid":"$REPO_DID","createdAt":"2025-03-01T10:00:00.000Z"},
     "git":{"defaultBranch":"master","isEmpty":false,"languages":[{"name":"Go","size":900000},{"name":"HTML","size":100000}]}}
    """.trimIndent()
}

internal val coreManifest: (HttpRequestData) -> String? = {
    """
    {"uri":"at://$REPO_DID/org.tangled.repo.manifest/self","cid":"bafyrei","knot":"knot1.tangled.sh",
     "value":{"${'$'}type":"org.tangled.repo.manifest","contributionPolicy":"anyone","createdAt":"2025-02-23T18:43:18.000000Z",
              "declaration":{"name":"core","owner":"$OWNER_DID"},"description":"Monorepo for Tangled",
              "spindle":"did:web:spindle.tangled.network","website":"https://tangled.org","x-tngl-editor":"$OWNER_DID"},
     "git":{"defaultBranch":"master","isEmpty":false,"languages":[{"name":"Go","size":900000}]}}
    """.trimIndent()
}
