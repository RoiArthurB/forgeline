package fr.arthurbrugiere.forgeline.di

import coil3.intercept.Interceptor
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.CachePolicy
import coil3.request.ErrorResult
import coil3.request.ImageResult
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.ForgeType
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder

data class PictureAccess(val forge: ForgeInstance, val token: String)

fun pictureAccessOrder(accounts: List<fr.arthurbrugiere.forgeline.core.model.Account>, active: fr.arthurbrugiere.forgeline.core.model.Account?, acting: Set<String>) =
    accounts.sortedByDescending { fr.arthurbrugiere.forgeline.core.data.account.actingOn(it.forge, accounts, active, acting) == it }

data class AuthenticatedPicture(val url: String, val header: String, val value: String)

fun authenticatedPicture(url: String, access: List<PictureAccess>): AuthenticatedPicture? {
    val uri = runCatching { URI(url) }.getOrNull()?.takeIf { it.scheme == "https" } ?: return null
    val host = uri.host?.lowercase() ?: return null
    val path = uri.rawPath.orEmpty()
    for ((forge, token) in access) {
        when (forge.type) {
            ForgeType.GITHUB -> if (host == GITHUB_RAW_HOST) return AuthenticatedPicture(url, AUTHORIZATION, "token $token")
            ForgeType.FORGEJO, ForgeType.GITEA -> if (forge.pathOf(host, path)?.split('/')?.getOrNull(3) in setOf("raw", "media")) {
                return AuthenticatedPicture(url, AUTHORIZATION, "token $token")
            }
            ForgeType.GITLAB -> forge.pathOf(host, path)?.let { gitLabApiFile(forge, it) }?.let { return AuthenticatedPicture(it, AUTHORIZATION, "Bearer $token") }
            ForgeType.TANGLED -> Unit
            ForgeType.SOURCEHUT -> Unit
        }
    }
    return null
}

private fun gitLabApiFile(forge: ForgeInstance, path: String): String? {
    val (project, rest) = path.removePrefix("/").split("/-/raw/", limit = 2).takeIf { it.size == 2 } ?: return null
    val ref = rest.substringBefore('/').takeIf { it.isNotEmpty() } ?: return null
    val file = rest.substringAfter('/', "").takeIf { it.isNotEmpty() } ?: return null
    fun encoded(raw: String) = URLEncoder.encode(URLDecoder.decode(raw, "UTF-8"), "UTF-8").replace("+", "%20")
    return "${forge.webUrl}/api/v4/projects/${encoded(project)}/repository/files/${encoded(file)}/raw?ref=${encoded(ref)}"
}

class PrivatePictureInterceptor(private val access: suspend () -> List<PictureAccess>) : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val result = chain.proceed()
        if (result !is ErrorResult) return result
        val url = when (val data = chain.request.data) {
            is String -> data
            is coil3.Uri -> data.toString()
            else -> return result
        }
        val private = authenticatedPicture(url, access()) ?: return result
        val retry = chain.request.newBuilder()
            .data(private.url)
            .httpHeaders(NetworkHeaders.Builder().set(private.header, private.value).build())
            .memoryCacheKey(url)
            .diskCacheKey(url)
            .diskCachePolicy(if (chain.request.diskCachePolicy.writeEnabled) CachePolicy.WRITE_ONLY else CachePolicy.DISABLED)
            .build()
        return chain.withRequest(retry).proceed()
    }
}

private const val GITHUB_RAW_HOST = "raw.githubusercontent.com"
private const val AUTHORIZATION = "Authorization"
