package fr.arthurbrugiere.forgeline.forge.forgejo

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpRequestRetry
import java.util.concurrent.TimeUnit

internal val codebergToken: String? = System.getenv("CODEBERG_LIVE_TOKEN")?.takeIf { it.isNotBlank() }

internal fun liveForgejoClient(): HttpClient = forgejoHttpClient(
    OkHttp.create {
        config {
            connectTimeout(30, TimeUnit.SECONDS)
            readTimeout(30, TimeUnit.SECONDS)
        }
    },
).config { retrySlowAnswers() }

internal fun io.ktor.client.HttpClientConfig<*>.retrySlowAnswers() = install(HttpRequestRetry) {
    retryOnExceptionOrServerErrors(maxRetries = 3)
    exponentialDelay()
}
