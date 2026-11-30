@file:OptIn(coil3.annotation.ExperimentalCoilApi::class)

package fr.arthurbrugiere.forgeline.di

import android.content.Context
import coil3.ImageLoader
import coil3.gif.AnimatedImageDecoder
import coil3.network.ktor3.KtorNetworkFetcherFactory
import coil3.svg.Svg
import coil3.svg.SvgDecoder
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp
import okhttp3.Cache
import okhttp3.CacheControl
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.Interceptor
import okhttp3.Response
import java.util.concurrent.TimeUnit

const val REQUESTS_PER_FORGE = 16

const val REQUESTS_IN_FLIGHT = 64

fun forgeDispatcher(): Dispatcher = Dispatcher().apply {
    maxRequestsPerHost = REQUESTS_PER_FORGE
    maxRequests = REQUESTS_IN_FLIGHT
}

fun forgeEngine(cache: Cache? = null): HttpClientEngine = OkHttp.create {
    config {
        dispatcher(sharedDispatcher)
        connectionPool(sharedConnections)
        if (cache != null) {
            cache(cache)
            addInterceptor(AskAgainWithWhatIsKnown)
        }
    }
}

const val HTTP_CACHE_BYTES = 20L * 1024 * 1024

internal object AskAgainWithWhatIsKnown : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val own = request.method != "GET" || request.header("Cache-Control") != null ||
            request.header("If-None-Match") != null || request.header("If-Modified-Since") != null
        val asked = when {
            own -> request
            request.header("Range") != null -> request.newBuilder().cacheControl(CacheControl.Builder().noStore().build()).build()
            else -> request.newBuilder().cacheControl(CacheControl.Builder().maxAge(0, TimeUnit.SECONDS).build()).build()
        }
        return chain.proceed(asked)
    }
}

private val sharedDispatcher by lazy { forgeDispatcher() }

private val sharedConnections by lazy { ConnectionPool(IDLE_CONNECTIONS, 5, TimeUnit.MINUTES) }

private const val IDLE_CONNECTIONS = 16

fun forgeImageLoader(
    context: Context,
    engine: HttpClientEngine = forgeEngine(),
    access: suspend () -> List<PictureAccess> = { emptyList() },
): ImageLoader {
    val client = lazy { HttpClient(engine) }
    return ImageLoader.Builder(context)
        .components {
            add(PrivatePictureInterceptor(access))
            add(KtorNetworkFetcherFactory(httpClient = { client.value }))
            add(AnimatedImageDecoder.Factory())
            add(SvgDecoder.Factory(parser = SizedSvgParser, density = SvgDecoder.PLATFORM_DENSITY, useViewBoundsAsIntrinsicSize = false))
        }
        .build()
}

internal val SizedSvgParser = Svg.Parser { source ->
    Svg.Parser.DEFAULT.parse(source).apply {
        val box = viewBox
        val boxWidth = box?.let { it.right - it.left } ?: 0f
        val boxHeight = box?.let { it.bottom - it.top } ?: 0f
        when {
            width > 0f && height > 0f -> if (box == null) viewBox = Svg.ViewBox(0f, 0f, width, height)
            boxWidth > 0f && boxHeight > 0f -> {
                width(boxWidth.toString())
                if (height > 0f) width((height * boxWidth / boxHeight).toString()) else height(boxHeight.toString())
            }
        }
    }
}
