package fr.arthurbrugiere.forgeline.signin

import fr.arthurbrugiere.forgeline.core.model.ForgeType
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

fun interface ForgeProbe {
    suspend fun typeOf(host: String): ForgeType?
}

class HttpForgeProbe(private val http: HttpClient) : ForgeProbe {
    override suspend fun typeOf(host: String): ForgeType? = coroutineScope {
        val forgejo = async {
            var version: String? = null
            val answered = answers("https://$host/api/v1/version") { status, body ->
                version = VERSION.find(body)?.groupValues?.get(1)
                status.isSuccess() && "\"version\"" in body
            }
            if (answered) forgejoOrGitea(version) else null
        }
        val gitlab = async {
            answers("https://$host/api/v4/version") { status, body ->
                (status.isSuccess() && "\"version\"" in body) || (status == HttpStatusCode.Unauthorized && "\"message\"" in body)
            }
        }
        forgejo.await()?.also { gitlab.cancel() } ?: ForgeType.GITLAB.takeIf { gitlab.await() }
    }

    private suspend fun answers(url: String, isIt: (HttpStatusCode, String) -> Boolean): Boolean = try {
        val response = http.get(url)
        isIt(response.status, response.bodyAsText().take(2_000))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        false
    }
}

private val VERSION = Regex(""""version"\s*:\s*"([^"]*)"""")

internal fun forgejoOrGitea(version: String?): ForgeType {
    val v = version.orEmpty()
    val gitea = "+gitea-" !in v && Regex("""^\d+\.\d+\.\d+(\+.*)?$""").matches(v)
    return if (gitea) ForgeType.GITEA else ForgeType.FORGEJO
}
