package fr.arthurbrugiere.forgeline.di

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import coil3.SingletonImageLoader
import coil3.memory.MemoryCache
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import okhttp3.Cache
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** A private repository's picture, read with the account's token, doesn't outlive the account on the phone. */
@RunWith(RobolectricTestRunner::class)
class SignedOutPicturesTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val folder = kotlin.io.path.createTempDirectory("http-cache").toFile()

    @After
    fun reset() {
        SingletonImageLoader.reset()
        folder.deleteRecursively()
    }

    @Test
    fun signing_out_forgets_the_private_pictures_read_with_the_token() = runBlocking<Unit> {
        val url = "https://raw.githubusercontent.com/me/secret/main/plan.svg"
        val picture = """<svg xmlns="http://www.w3.org/2000/svg" width="4" height="4"><rect width="4" height="4"/></svg>"""
        // GitHub's raw host: a private file is refused without the token, and served with it.
        val engine = MockEngine { request ->
            if (request.headers[HttpHeaders.Authorization] == null) {
                respond("", HttpStatusCode.NotFound)
            } else {
                respond(picture, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "image/svg+xml"))
            }
        }
        val loader = forgeImageLoader(context, engine) { listOf(PictureAccess(ForgeInstance.GitHub, "token")) }
        SingletonImageLoader.setUnsafe(loader)
        // The disk cache outlives a test run: start from none of this picture.
        loader.diskCache!!.remove(url)
        assertThat(loader.execute(ImageRequest.Builder(context).data(url).build())).isInstanceOf(SuccessResult::class.java)
        loader.diskCache!!.openSnapshot(url).use { assertThat(it).isNotNull() }
        assertThat(loader.memoryCache!!.keys.map(MemoryCache.Key::key)).contains(url)

        HttpCacheModule.provideResponseCache(Cache(folder, 1_000_000), context).clear()

        loader.diskCache!!.openSnapshot(url).use { assertThat(it).isNull() }
        assertThat(loader.memoryCache!!.keys).isEmpty()
    }
}
