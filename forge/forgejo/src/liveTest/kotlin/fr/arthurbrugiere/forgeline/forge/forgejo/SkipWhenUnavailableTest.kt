package fr.arthurbrugiere.forgeline.forge.forgejo

import com.google.common.truth.Truth.assertThat
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertThrows
import org.junit.AssumptionViolatedException
import org.junit.Test
import org.junit.runner.Description
import org.junit.runners.model.Statement
import java.io.IOException

/** What tells a forge that wasn't there apart from one whose API changed. Nothing here goes on the network. */
class SkipWhenUnavailableTest {
    /** Answers each call with the next of [answers]: a status, or a connection that breaks off. */
    private fun forge(vararg answers: Int?): OkHttpClient {
        val next = answers.iterator()
        return OkHttpClient.Builder()
            .addInterceptor(Unavailable)
            .addInterceptor(
                Interceptor { chain ->
                    val code = next.next() ?: throw IOException("connection reset")
                    Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("")
                        .body("".toResponseBody()).build()
                },
            )
            .build()
    }

    private fun OkHttpClient.ask(path: String) = runCatching { newCall(Request.Builder().url("https://codeberg.org$path?token=secret").build()).execute().close() }

    private fun check(body: () -> Unit) = SkipWhenUnavailable().apply(
        object : Statement() {
            override fun evaluate() = body()
        },
        Description.EMPTY,
    ).evaluate()

    @Test
    fun a_check_that_failed_while_the_forge_answered_503_is_skipped_and_says_why() {
        val skipped = assertThrows(AssumptionViolatedException::class.java) {
            check {
                forge(503).ask("/api/v1/repos/forgejo/forgejo")
                error("expected: 200 but was: 503")
            }
        }

        assertThat(skipped).hasMessageThat().startsWith(SkipWhenUnavailable.UNAVAILABLE)
        assertThat(skipped).hasMessageThat().contains("GET codeberg.org/api/v1/repos/forgejo/forgejo answered 503")
        // The query stays out of what the workflow prints.
        assertThat(skipped).hasMessageThat().doesNotContain("secret")
    }

    @Test
    fun a_rate_limit_and_a_broken_connection_are_the_forge_away_too() {
        for (answer in listOf(429, null)) {
            assertThrows(AssumptionViolatedException::class.java) {
                check {
                    forge(answer).ask("/api/v1/repos/search")
                    error("no answer")
                }
            }
        }
    }

    @Test
    fun a_check_that_failed_with_every_call_answered_still_fails() {
        assertThrows(IllegalStateException::class.java) {
            check {
                forge(200, 404).run {
                    ask("/api/v1/version")
                    ask("/api/v1/repos/gone/gone")
                }
                error("the shape changed")
            }
        }
    }

    @Test
    fun a_call_a_later_try_answered_no_longer_counts() {
        assertThrows(IllegalStateException::class.java) {
            check {
                forge(503, 200).run {
                    ask("/api/v1/version")
                    ask("/api/v1/version")
                }
                error("the shape changed")
            }
        }
    }

    @Test
    fun what_the_last_check_saw_is_forgotten_by_the_next() {
        runCatching { check { forge(503).ask("/api/v1/version") } }

        assertThrows(IllegalStateException::class.java) { check { error("the shape changed") } }
    }

    @Test
    fun a_check_that_passed_passes_whatever_was_away() {
        check { forge(503).ask("/api/v1/version") }
    }
}
