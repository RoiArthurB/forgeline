package fr.arthurbrugiere.forgeline.forge.github

import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.TrendingPeriod
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException

class GitHubTrendingApiTest {
    private val requests = java.util.concurrent.CopyOnWriteArrayList<HttpRequestData>()
    private val page = requireNotNull(javaClass.getResource("/github/trending_daily.html")).readText()

    private fun kotlinx.coroutines.test.TestScope.api(respond: suspend io.ktor.client.engine.mock.MockRequestHandleScope.() -> io.ktor.client.request.HttpResponseData) =
        GitHubTrendingApi(
            gitHubHttpClient(MockEngine { requests += it; respond() }),
            parseDispatcher = StandardTestDispatcher(testScheduler),
        )

    @Test
    fun requests_each_period_and_parses_the_page() = runTest {
        val api = api { respond(page, headers = headersOf(HttpHeaders.ContentType, "text/html")) }

        val daily = api.trending(TrendingPeriod.DAILY)
        api.trending(TrendingPeriod.WEEKLY)
        api.trending(TrendingPeriod.MONTHLY)

        assertThat((daily as ForgeResult.Success).value).hasSize(15)
        assertThat(requests.map { it.url.toString() }).containsExactly(
            "https://github.com/trending?since=daily",
            "https://github.com/trending?since=weekly",
            "https://github.com/trending?since=monthly",
        ).inOrder()
    }

    @Test
    fun a_language_asks_for_github_s_page_of_that_language() = runTest {
        val api = api { respond(page, headers = headersOf(HttpHeaders.ContentType, "text/html")) }

        val rust = api.trending(TrendingPeriod.WEEKLY, "Rust")
        api.trending(TrendingPeriod.DAILY, "C++")
        api.trending(TrendingPeriod.DAILY, "C#")
        api.trending(TrendingPeriod.MONTHLY, "Jupyter Notebook")

        assertThat((rust as ForgeResult.Success).value).hasSize(15)
        assertThat(api.ranksByLanguage).isTrue()
        assertThat(requests.map { it.url.encodedPathAndQuery }).containsExactly(
            "/trending/rust?since=weekly",
            "/trending/c++?since=daily",
            "/trending/c%23?since=daily",
            "/trending/jupyter-notebook?since=monthly",
        ).inOrder()
    }

    @Test
    fun identifies_as_a_browser_compatible_agent() = runTest {
        api { respond(page) }.trending(TrendingPeriod.DAILY)

        val userAgent = requests.single().headers[HttpHeaders.UserAgent]!!
        assertThat(userAgent).startsWith("Mozilla/5.0 (compatible; Forgeline")
        assertThat(userAgent).contains("+https://github.com/RoiArthurB/forgeline")
    }

    @Test
    fun http_errors_and_throttling_are_reported() = runTest {
        assertThat(api { respond("", HttpStatusCode.ServiceUnavailable) }.trending(TrendingPeriod.DAILY))
            .isEqualTo(ForgeResult.Failure(ForgeError.Http(503, null)))
        assertThat(api { respond("", HttpStatusCode.TooManyRequests, headersOf("retry-after", "60")) }.trending(TrendingPeriod.DAILY))
            .isEqualTo(ForgeResult.Failure(ForgeError.RateLimited(60)))
    }

    @Test
    fun io_failures_are_network_errors() = runTest {
        assertThat(api { throw IOException("offline") }.trending(TrendingPeriod.DAILY))
            .isEqualTo(ForgeResult.Failure(ForgeError.Network))
    }
}
