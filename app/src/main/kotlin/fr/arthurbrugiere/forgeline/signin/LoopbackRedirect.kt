package fr.arthurbrugiere.forgeline.signin

import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.Closeable
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.net.URLDecoder
import javax.inject.Inject
import kotlin.concurrent.thread
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

interface BrowserRedirect : Closeable {
    val redirectUri: String

    suspend fun await(page: String): Map<String, String>
}

fun interface BrowserRedirects {
    fun open(path: String): BrowserRedirect
}

class LoopbackRedirects @Inject constructor() : BrowserRedirects {
    override fun open(path: String): BrowserRedirect = LoopbackRedirect(path)

    companion object {
        const val PATH = "/oauth/codeberg"

        const val GITLAB_PATH = "/oauth/gitlab"

        const val GITEA_PATH = "/oauth/gitea"

        fun pathFor(type: fr.arthurbrugiere.forgeline.core.model.ForgeType): String = when (type) {
            fr.arthurbrugiere.forgeline.core.model.ForgeType.GITLAB -> GITLAB_PATH
            fr.arthurbrugiere.forgeline.core.model.ForgeType.GITEA -> GITEA_PATH
            else -> PATH
        }
    }
}

class LoopbackRedirect(
    private val path: String,
    private val readTimeoutMillis: Int = 5_000,
) : BrowserRedirect {
    private val server = ServerSocket(0, 1, InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)))

    override val redirectUri: String = "http://127.0.0.1:${server.localPort}$path"

    internal val isListening: Boolean get() = !server.isClosed

    override suspend fun await(page: String): Map<String, String> = suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { close() }
        thread(name = "loopback-redirect", isDaemon = true) {
            try {
                while (true) {
                    server.accept().use { socket ->
                        socket.soTimeout = readTimeoutMillis
                        val target = try {
                            socket.getInputStream().bufferedReader().readLine()?.split(' ')?.getOrNull(1).orEmpty()
                        } catch (e: SocketTimeoutException) {
                            return@use
                        }
                        val output = socket.getOutputStream()
                        if (!target.startsWith(path)) {
                            output.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                            return@use
                        }
                        val body = page.toByteArray()
                        output.write(
                            "HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n"
                                .toByteArray(),
                        )
                        output.write(body)
                        output.flush()
                        continuation.resume(query(target.substringAfter('?', "")))
                        return@thread
                    }
                }
            } catch (e: Exception) {
                if (continuation.isActive) continuation.resumeWithException(e)
            }
        }
    }

    override fun close() = server.close()

    private fun query(query: String): Map<String, String> = query.split('&').filter { '=' in it }.associate { pair ->
        val (key, value) = pair.split('=', limit = 2)
        URLDecoder.decode(key, "UTF-8") to URLDecoder.decode(value, "UTF-8")
    }
}
