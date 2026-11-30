package fr.arthurbrugiere.forgeline.forge.tangled

import com.atproto.repo.CreateRecordRequest
import com.atproto.repo.DeleteRecordRequest
import com.atproto.repo.GetRecordQueryParams
import com.atproto.repo.PutRecordRequest
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.forge.common.forgeCall
import fr.arthurbrugiere.forgeline.forge.tangled.xrpc.Atproto
import fr.arthurbrugiere.forgeline.forge.tangled.xrpc.TangledIndex
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import sh.christian.ozone.api.AtUri
import sh.christian.ozone.api.Cid
import sh.christian.ozone.api.Did
import sh.christian.ozone.api.Nsid
import sh.christian.ozone.api.RKey
import sh.christian.ozone.api.model.JsonContent.Companion.encodeAsJsonContent
import sh.christian.ozone.api.response.AtpResponse
import java.time.Clock
import java.time.temporal.ChronoUnit

internal data class StrongRef(val uri: String, val cid: String)

internal data class StoredRecord(val ref: StrongRef, val value: JsonObject)

internal class TangledKnot(
    private val xrpc: TangledXrpc,
    private val account: TangledAccount,
    private val identity: TangledIdentity,
    private val clock: Clock = Clock.systemUTC(),
) {
    fun base(host: String): String = "https://" + host.removePrefix("did:web:").replace("%3A", ":").removePrefix("https://").trimEnd('/')

    fun reader(host: String): Atproto = xrpc.server(base(host))

    fun git(host: String): TangledIndex = xrpc.service(base(host))

    suspend fun create(token: String, host: String, repoDid: String, collection: String, record: JsonObject, rkey: String? = null): ForgeResult<StrongRef> = forgeCall {
        val repo = when (val did = asDid(repoDid)) {
            is ForgeResult.Failure -> return@forgeCall did
            is ForgeResult.Success -> did.value
        }
        val written = when (val knot = signed(token, host, repoDid, CREATE)) {
            is ForgeResult.Failure -> return@forgeCall knot
            is ForgeResult.Success -> knot.value.createRecord(
                CreateRecordRequest(repo, Nsid(collection), rkey?.let(::RKey), record = record.content()),
            ).toResult { StrongRef(it.uri.atUri, it.cid.cid) }
        }
        written.also { if (it is ForgeResult.Success) attest(token, it.value) }
    }

    suspend fun read(host: String, uri: String): ForgeResult<StoredRecord> = forgeCall {
        val (repo, collection, rkey) = when (val parts = partsOf(uri)) {
            is ForgeResult.Failure -> return@forgeCall parts
            is ForgeResult.Success -> parts.value
        }
        reader(host).getRecord(GetRecordQueryParams(repo, Nsid(collection), RKey(rkey))).toResult {
            StoredRecord(StrongRef(it.uri.atUri, it.cid?.cid.orEmpty()), it.value.decodeAs<JsonObject>())
        }
    }

    suspend fun update(token: String, host: String, uri: String, change: (JsonObject) -> JsonObject): ForgeResult<StrongRef> = forgeCall {
        val current = when (val read = read(host, uri)) {
            is ForgeResult.Failure -> return@forgeCall read
            is ForgeResult.Success -> read.value
        }
        val (repo, collection, rkey) = when (val parts = partsOf(uri)) {
            is ForgeResult.Failure -> return@forgeCall parts
            is ForgeResult.Success -> parts.value
        }
        val record = change(JsonObject(current.value - EDITOR))
        val written = when (val knot = signed(token, host, repo.did, PUT)) {
            is ForgeResult.Failure -> return@forgeCall knot
            is ForgeResult.Success -> knot.value.putRecord(
                PutRecordRequest(
                    repo,
                    Nsid(collection),
                    RKey(rkey),
                    record = record.content(),
                    swapRecord = current.ref.cid.takeIf { it.isNotEmpty() }?.let(::Cid),
                ),
            ).let { answer ->
                if (answer is AtpResponse.Failure && (answer.error?.error == "InvalidSwap" || answer.statusCode.code == 409)) {
                    ForgeResult.Failure(ForgeError.Conflict)
                } else {
                    answer.toResult { StrongRef(it.uri.atUri, it.cid.cid) }
                }
            }
        }
        written.also { if (it is ForgeResult.Success) attest(token, it.value) }
    }

    suspend fun delete(token: String, host: String, uri: String): ForgeResult<Unit> = forgeCall {
        val (repo, collection, rkey) = when (val parts = partsOf(uri)) {
            is ForgeResult.Failure -> return@forgeCall parts
            is ForgeResult.Success -> parts.value
        }
        when (val knot = signed(token, host, repo.did, DELETE)) {
            is ForgeResult.Failure -> knot
            is ForgeResult.Success -> knot.value.deleteRecord(DeleteRecordRequest(repo, Nsid(collection), RKey(rkey))).toResult { }
        }
    }

    suspend fun signed(token: String, host: String, repoDid: String, lxm: String): ForgeResult<Atproto> =
        serviceToken(token, repoDid, lxm).then { ForgeResult.Success(xrpc.server(base(host), it)) }

    suspend fun signedService(token: String, host: String, repoDid: String, lxm: String): ForgeResult<TangledIndex> =
        serviceToken(token, repoDid, lxm).then { ForgeResult.Success(xrpc.service(base(host), it)) }

    private suspend fun serviceToken(token: String, repoDid: String, lxm: String): ForgeResult<String> = account.serviceToken(token, repoDid, lxm)

    private suspend fun attest(token: String, written: StrongRef) {
        forgeCall {
            account.createRecord(
                token,
                ATTESTATION,
                buildJsonObject {
                    put("\$type", ATTESTATION)
                    putJsonObject("subject") {
                        put("uri", written.uri)
                        put("cid", written.cid)
                    }
                    put("createdAt", clock.instant().truncatedTo(ChronoUnit.MILLIS).toString())
                },
            )
        }
    }

    private fun partsOf(uri: String): ForgeResult<Triple<Did, String, String>> {
        val parts = uri.removePrefix("at://").split('/')
        if (parts.size != 3) return ForgeResult.Failure(ForgeError.Unreadable)
        return asDid(parts[0]).then { ForgeResult.Success(Triple(it, parts[1], parts[2])) }
    }

    private fun JsonObject.content() = XRPC_JSON.run { encodeAsJsonContent(this@content) }

    companion object {
        const val CREATE = "com.atproto.repo.createRecord"
        const val PUT = "com.atproto.repo.putRecord"
        const val DELETE = "com.atproto.repo.deleteRecord"
        const val ATTESTATION = "org.tangled.graph.attestation"

        const val EDITOR = "x-tngl-editor"
    }
}

private val XRPC_JSON = sh.christian.ozone.api.runtime.buildXrpcJsonConfiguration()
