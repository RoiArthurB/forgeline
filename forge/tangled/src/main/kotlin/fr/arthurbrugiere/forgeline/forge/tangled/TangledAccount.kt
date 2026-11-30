package fr.arthurbrugiere.forgeline.forge.tangled

import com.atproto.repo.CreateRecordRequest
import com.atproto.repo.DeleteRecordRequest
import com.atproto.repo.GetRecordQueryParams
import com.atproto.repo.ListRecordsQueryParams
import com.atproto.repo.PutRecordRequest
import com.atproto.server.CreateSessionRequest
import com.atproto.server.GetServiceAuthQueryParams
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.forge.OAuthTokens
import fr.arthurbrugiere.forgeline.core.model.ForgeUser
import fr.arthurbrugiere.forgeline.forge.common.ForgeJson
import fr.arthurbrugiere.forgeline.forge.common.forgeCall
import fr.arthurbrugiere.forgeline.forge.tangled.xrpc.Atproto
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import sh.christian.ozone.api.Did
import sh.christian.ozone.api.Nsid
import sh.christian.ozone.api.RKey
import sh.christian.ozone.api.model.JsonContent
import sh.christian.ozone.api.model.JsonContent.Companion.encodeAsJsonContent
import java.time.Clock
import java.util.Base64

class TangledAccount(
    private val xrpc: TangledXrpc,
    private val identity: TangledIdentity,
    private val clock: Clock = Clock.systemUTC(),
) {
    suspend fun createSession(identifier: String, password: String): ForgeResult<OAuthTokens> = forgeCall {
        val name = identifier.trim().removePrefix("@")
        val server = if ('@' in name) ForgeResult.Success(ENTRYWAY) else authServerOf(name)
        val base = when (server) {
            is ForgeResult.Failure -> return@forgeCall server
            is ForgeResult.Success -> server.value
        }
        xrpc.server(base).createSession(CreateSessionRequest(name, password))
            .toResult { tokens(it.handle.handle, it.did.did, it.accessJwt, it.refreshJwt) }
    }

    suspend fun refreshSession(refreshToken: String): ForgeResult<OAuthTokens> = forgeCall {
        val did = subjectOf(refreshToken) ?: return@forgeCall ForgeResult.Failure(ForgeError.Unauthorized)
        val base = when (val server = authServerOf(did)) {
            is ForgeResult.Failure -> return@forgeCall server
            is ForgeResult.Success -> server.value
        }
        xrpc.server(base, refreshToken).refreshSession()
            .toResult { tokens(it.handle.handle, it.did.did, it.accessJwt, it.refreshJwt) }
    }

    suspend fun user(token: String): ForgeResult<ForgeUser> = forgeCall {
        val did = subjectOf(token) ?: return@forgeCall ForgeResult.Failure(ForgeError.Unauthorized)
        val pds = when (val server = identity.pds(did)) {
            is ForgeResult.Failure -> return@forgeCall server
            is ForgeResult.Success -> server.value
        }
        when (val session = xrpc.server(pds, token).getSession().toResult { it.handle.handle to it.did.did }) {
            is ForgeResult.Failure -> session
            is ForgeResult.Success -> {
                val (handle, sessionDid) = session.value
                identity.remember(handle, sessionDid)
                ForgeResult.Success(ForgeUser(handle, null, identity.avatar(sessionDid)))
            }
        }
    }

    internal suspend fun serviceToken(token: String, audience: String, lxm: String): ForgeResult<String> = forgeCall {
        val me = subjectOf(token) ?: return@forgeCall ForgeResult.Failure(ForgeError.Unauthorized)
        val pds = when (val server = identity.pds(me)) {
            is ForgeResult.Failure -> return@forgeCall server
            is ForgeResult.Success -> server.value
        }
        val exp = clock.instant().epochSecond + SERVICE_TOKEN_SECONDS
        xrpc.server(pds, token).getServiceAuth(GetServiceAuthQueryParams(audience, exp, Nsid(lxm))).toResult { it.token }
    }

    fun did(token: String): ForgeResult<String> = subjectOf(token)?.let { ForgeResult.Success(it) } ?: ForgeResult.Failure(ForgeError.Unauthorized)

    suspend fun createRecord(token: String, collection: String, record: JsonObject): ForgeResult<String> = write(token) { server, did ->
        server.createRecord(CreateRecordRequest(did, Nsid(collection), record = record.content())).toResult { it.uri.atUri }
    }

    suspend fun putRecord(token: String, collection: String, rkey: String, record: JsonObject): ForgeResult<String> = write(token) { server, did ->
        server.putRecord(PutRecordRequest(did, Nsid(collection), RKey(rkey), record = record.content())).toResult { it.uri.atUri }
    }

    suspend fun deleteRecord(token: String, uri: String): ForgeResult<Unit> {
        val parts = uri.removePrefix("at://").split('/')
        if (parts.size != 3) return ForgeResult.Failure(ForgeError.Unreadable)
        val (_, collection, rkey) = parts
        return write(token) { server, did -> server.deleteRecord(DeleteRecordRequest(did, Nsid(collection), RKey(rkey))).toResult { } }
    }

    internal suspend fun getRecord(did: String, collection: String, rkey: String): ForgeResult<JsonObject?> = forgeCall {
        val pds = when (val server = identity.pds(did)) {
            is ForgeResult.Failure -> return@forgeCall server
            is ForgeResult.Success -> server.value
        }
        val repo = when (val valid = asDid(did)) {
            is ForgeResult.Failure -> return@forgeCall valid
            is ForgeResult.Success -> valid.value
        }
        when (val read = xrpc.server(pds).getRecord(GetRecordQueryParams(repo, Nsid(collection), RKey(rkey))).toResult { it.value.decodeAs<JsonObject>() }) {
            is ForgeResult.Success -> read
            is ForgeResult.Failure -> if ((read.error as? ForgeError.Http)?.status == 404) ForgeResult.Success(null) else read
        }
    }

    internal suspend fun uploadBlob(token: String, bytes: ByteArray, mimeType: String): ForgeResult<JsonObject> = forgeCall {
        val me = subjectOf(token) ?: return@forgeCall ForgeResult.Failure(ForgeError.Unauthorized)
        val pds = when (val server = identity.pds(me)) {
            is ForgeResult.Failure -> return@forgeCall server
            is ForgeResult.Success -> server.value
        }
        val response = xrpc.http.post(pds.trimEnd('/') + "/xrpc/com.atproto.repo.uploadBlob") {
            header(HttpHeaders.Authorization, "Bearer $token")
            contentType(ContentType.parse(mimeType))
            setBody(bytes)
        }
        when {
            response.status.isSuccess() -> (ForgeJson.parseToJsonElement(response.bodyAsText()) as? JsonObject)?.get("blob")?.let { it as? JsonObject }
                ?.let { ForgeResult.Success(it) } ?: ForgeResult.Failure(ForgeError.Unreadable)
            response.status == HttpStatusCode.Unauthorized -> ForgeResult.Failure(ForgeError.Unauthorized)
            else -> ForgeResult.Failure(ForgeError.Http(response.status.value, null))
        }
    }

    internal suspend fun listRecords(did: String, collection: String, cursor: String?): ForgeResult<RecordPage> = forgeCall {
        val pds = when (val server = identity.pds(did)) {
            is ForgeResult.Failure -> return@forgeCall server
            is ForgeResult.Success -> server.value
        }
        val repo = when (val valid = asDid(did)) {
            is ForgeResult.Failure -> return@forgeCall valid
            is ForgeResult.Success -> valid.value
        }
        xrpc.server(pds).listRecords(ListRecordsQueryParams(repo, Nsid(collection), limit = 100, cursor = cursor))
            .toResult { page -> RecordPage(page.records.map { it.uri.atUri to it.value.decodeAs<JsonObject>() }, page.cursor) }
    }

    private suspend fun <T> write(token: String, call: suspend (server: Atproto, did: Did) -> ForgeResult<T>): ForgeResult<T> = forgeCall {
        val me = subjectOf(token) ?: return@forgeCall ForgeResult.Failure(ForgeError.Unauthorized)
        val did = when (val valid = asDid(me)) {
            is ForgeResult.Failure -> return@forgeCall valid
            is ForgeResult.Success -> valid.value
        }
        val pds = when (val server = identity.pds(me)) {
            is ForgeResult.Failure -> return@forgeCall server
            is ForgeResult.Success -> server.value
        }
        call(xrpc.server(pds, token), did)
    }

    private fun JsonObject.content(): JsonContent = XRPC_JSON.run { encodeAsJsonContent(this@content) }

    private suspend fun authServerOf(actor: String): ForgeResult<String> {
        val did = when (val result = identity.did(actor)) {
            is ForgeResult.Failure -> return result
            is ForgeResult.Success -> result.value
        }
        return when (val pds = identity.pds(did)) {
            is ForgeResult.Failure -> pds
            is ForgeResult.Success -> ForgeResult.Success(if (pds.value.removeSuffix("/").endsWith(".host.bsky.network")) ENTRYWAY else pds.value)
        }
    }

    private fun tokens(handle: String, did: String, access: String, refresh: String): OAuthTokens {
        identity.remember(handle, did)
        val expiresAt = claims(access)?.get("exp")?.jsonPrimitive?.longOrNull
        return OAuthTokens(access, refresh, expiresAt?.let { (it - clock.instant().epochSecond).coerceAtLeast(0) })
    }

    internal companion object {
        const val ENTRYWAY = "https://bsky.social"

        const val SERVICE_TOKEN_SECONDS = 60L

        fun subjectOf(jwt: String): String? = claims(jwt)?.get("sub")?.jsonPrimitive?.content?.takeIf { it.startsWith("did:") }

        private fun claims(jwt: String): JsonObject? = runCatching {
            val payload = jwt.split('.')[1]
            ForgeJson.parseToJsonElement(String(Base64.getUrlDecoder().decode(payload.trimEnd('=')))).jsonObject
        }.getOrNull()
    }
}

internal data class RecordPage(val records: List<Pair<String, JsonObject>>, val cursor: String?)

private val XRPC_JSON = sh.christian.ozone.api.runtime.buildXrpcJsonConfiguration()
