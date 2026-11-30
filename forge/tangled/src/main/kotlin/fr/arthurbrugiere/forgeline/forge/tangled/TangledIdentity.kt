package fr.arthurbrugiere.forgeline.forge.tangled

import com.atproto.identity.ResolveHandleQueryParams
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.forge.common.forgeCall
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.serialization.Serializable
import org.tangled.actor.GetProfileQueryParams
import sh.christian.ozone.api.AtUri
import java.util.concurrent.ConcurrentHashMap

class TangledIdentity(private val httpClient: HttpClient, private val xrpc: TangledXrpc = TangledXrpc(httpClient)) {
    private val dids = ConcurrentHashMap<String, String>()
    private val documents = ConcurrentHashMap<String, DidDocument>()

    private val avatars = ConcurrentHashMap<String, String>()

    suspend fun did(handle: String): ForgeResult<String> {
        val name = handle.removePrefix("@").lowercase()
        if (name.startsWith("did:")) return ForgeResult.Success(name)
        dids[name]?.let { return ForgeResult.Success(it) }
        val valid = when (val result = asHandle(name)) {
            is ForgeResult.Failure -> return result
            is ForgeResult.Success -> result.value
        }
        return forgeCall {
            xrpc.handles.resolveHandle(ResolveHandleQueryParams(valid)).toResult { it.did.did.also { did -> dids[name] = did } }
        }
    }

    fun remember(handle: String, did: String) {
        dids[handle.removePrefix("@").lowercase()] = did
    }

    suspend fun handle(did: String): ForgeResult<String> = when (val document = document(did)) {
        is ForgeResult.Failure -> document
        is ForgeResult.Success -> ForgeResult.Success(
            document.value.alsoKnownAs.firstOrNull { it.startsWith("at://") }?.removePrefix("at://")?.also { remember(it, did) } ?: did,
        )
    }

    suspend fun pds(did: String): ForgeResult<String> = when (val document = document(did)) {
        is ForgeResult.Failure -> document
        is ForgeResult.Success ->
            document.value.service
                .firstOrNull { it.id.endsWith("#atproto_pds") || it.type == "AtprotoPersonalDataServer" }
                ?.serviceEndpoint?.removeSuffix("/")
                ?.let { ForgeResult.Success(it) }
                ?: notFound("$did names no server")
    }

    internal suspend fun profile(did: String): ForgeResult<ProfileRecordJson> = forgeCall {
        xrpc.index.getProfile(GetProfileQueryParams(AtUri("at://$did/$PROFILE/self"))).toResult { it.value.decodeAs<ProfileRecordJson>() }
    }

    suspend fun avatar(did: String): String? {
        avatars[did]?.let { return it.ifEmpty { null } }
        return avatarOf(did, (profile(did) as? ForgeResult.Success)?.value?.avatar?.link)
    }

    suspend fun avatarOf(did: String, cid: String?): String? {
        avatars[did]?.let { return it.ifEmpty { null } }
        val blob = cid?.let { (pds(did) as? ForgeResult.Success)?.value?.let { server -> "$server/xrpc/com.atproto.sync.getBlob?did=$did&cid=$cid" } }
        if (blob != null) return blob.also { avatars[did] = it }
        return when (val bluesky = blueskyAvatar(did)) {
            is ForgeResult.Success -> bluesky.value.also { avatars[did] = it.orEmpty() }
            is ForgeResult.Failure -> null.also { if ((bluesky.error as? ForgeError.Http)?.status == HttpStatusCode.BadRequest.value) avatars[did] = "" }
        }
    }

    private suspend fun blueskyAvatar(did: String): ForgeResult<String?> = forgeCall {
        httpClient.get("$HANDLE_RESOLVER/xrpc/app.bsky.actor.getProfile") {
            parameter("actor", did)
            header(HttpHeaders.Accept, "application/json")
        }.toResult { body<BlueskyProfileJson>().avatar?.takeIf { it.isNotBlank() } }
    }

    private suspend fun document(did: String): ForgeResult<DidDocument> {
        documents[did]?.let { return ForgeResult.Success(it) }
        val url = when {
            did.startsWith("did:plc:") -> "$PLC_DIRECTORY/$did"
            did.startsWith("did:web:") -> "https://${did.removePrefix("did:web:").replace("%3A", ":")}/.well-known/did.json"
            else -> return notFound("unknown DID method: $did")
        }
        return forgeCall {
            httpClient.get(url) { header(HttpHeaders.Accept, "application/json") }
                .toResult { body<DidDocument>().also { documents[did] = it } }
        }
    }
}

internal const val PROFILE = "org.tangled.actor.profile"

internal const val PLC_DIRECTORY = "https://plc.directory"

@Serializable
internal data class DidDocument(val alsoKnownAs: List<String> = emptyList(), val service: List<DidService> = emptyList())

@Serializable
internal data class DidService(val id: String = "", val type: String = "", val serviceEndpoint: String? = null)
