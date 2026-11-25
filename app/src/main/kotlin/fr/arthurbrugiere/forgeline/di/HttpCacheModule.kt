package fr.arthurbrugiere.forgeline.di

import android.content.Context
import coil3.ImageLoader
import coil3.SingletonImageLoader
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import fr.arthurbrugiere.forgeline.core.data.account.ResponseCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Cache
import java.io.File
import javax.inject.Singleton

/** The forges' answers kept on the phone, one cache for every forge's client: a folder can hold only one. */
@Module
@InstallIn(SingletonComponent::class)
object HttpCacheModule {
    @Provides
    @Singleton
    fun provideHttpCache(@ApplicationContext context: Context): Cache = Cache(File(context.cacheDir, "forge-http"), HTTP_CACHE_BYTES)

    /**
     * What goes at sign-out: the forges' answers, and the pictures. Some of each were read with the account's token (a
     * private repository's pictures, kept under their address), and would still show once it was gone. Regression:
     * the pictures stayed.
     */
    @Provides
    fun provideResponseCache(cache: Cache, @ApplicationContext context: Context): ResponseCache = ResponseCache {
        withContext(Dispatchers.IO) {
            cache.evictAll()
            SingletonImageLoader.get(context).forgetPictures()
        }
    }
}

/** Forgets every picture this loader kept, in memory and on disk. */
internal fun ImageLoader.forgetPictures() {
    memoryCache?.clear()
    diskCache?.clear()
}
