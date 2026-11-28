package fr.arthurbrugiere.forgeline.forge.forgejo

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpRequestRetry
import okhttp3.Interceptor
import okhttp3.Response
import org.junit.AssumptionViolatedException
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * The account the live job has on Codeberg, when it has one (CODEBERG_LIVE_TOKEN). Codeberg refuses repository
 * search to anyone signed out, with a 429 saying search "is seeing a high influx of requests" while its quota
 * headers show most of it left (checked 2026-11-12); signed in, the same search answers. Null without one.
 */
internal val codebergToken: String? = System.getenv("CODEBERG_LIVE_TOKEN")?.takeIf { it.isNotBlank() }

/**
 * Forgeline's own Forgejo client, with the patience and the second tries a slow network needs. From GitHub's runners,
 * Codeberg now and then takes longer than the app's 10 seconds to answer, and the live job read that as the API
 * having changed (2026-11-09 to 2026-11-11, a different handful of checks each night). What is checked is still the
 * answer's shape; a call that only came slowly is asked again.
 */
internal fun liveForgejoClient(): HttpClient = forgejoHttpClient(
    OkHttp.create {
        config {
            connectTimeout(30, TimeUnit.SECONDS)
            readTimeout(30, TimeUnit.SECONDS)
        }
        addInterceptor(Unavailable)
    },
).config { retrySlowAnswers() }

/** Up to three more tries, further apart each time, when a call broke off or the server failed. */
internal fun io.ktor.client.HttpClientConfig<*>.retrySlowAnswers() = install(HttpRequestRetry) {
    retryOnExceptionOrServerErrors(maxRetries = 3)
    exponentialDelay()
}

/**
 * The calls whose last try found the forge not there to ask: a 5xx, a 429, or a connection that broke off. From
 * GitHub's runners, around midday UTC, Codeberg's front answered every call "503 No server is available to handle
 * this request" for minutes on end, the retries included (each night from 2026-11-23 to 2026-11-27, while the same
 * checks passed from a desk and from a runner at 10:52 UTC), and gitea.com now and then answers 429: the job read
 * that as the API having changed. A later try that answers takes its call off the list.
 */
internal object Unavailable : Interceptor {
    private val calls = ConcurrentHashMap<String, String>()

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        // Host and path only: a query may carry what a log shouldn't.
        val call = "${request.method} ${request.url.host}${request.url.encodedPath}"
        val response = try {
            chain.proceed(request)
        } catch (e: IOException) {
            calls[call] = "$call broke off (${e.javaClass.simpleName})"
            throw e
        }
        if (response.code >= 500 || response.code == 429) calls[call] = "$call answered ${response.code}" else calls.remove(call)
        return response
    }

    fun clear() = calls.clear()

    /** What found the forge away, or null when everything asked was answered. */
    fun reason(): String? = calls.values.sorted().takeIf { it.isNotEmpty() }?.joinToString("; ")
}

/**
 * Reports a check that failed while its forge was away as skipped, with why, instead of as a changed API: only a
 * forge that answers can say its API moved. The live workflow lists these skips as warnings. A check that fails with
 * every call answered still fails.
 */
class SkipWhenUnavailable : TestRule {
    override fun apply(base: Statement, description: Description): Statement = object : Statement() {
        override fun evaluate() {
            Unavailable.clear()
            try {
                base.evaluate()
            } catch (e: AssumptionViolatedException) {
                throw e
            } catch (e: Throwable) {
                val reason = Unavailable.reason() ?: throw e
                throw AssumptionViolatedException("$UNAVAILABLE$reason", e)
            }
        }
    }

    companion object {
        /** How the skip's message starts: what the workflow looks for. */
        const val UNAVAILABLE = "Forge unavailable, not checked: "
    }
}
