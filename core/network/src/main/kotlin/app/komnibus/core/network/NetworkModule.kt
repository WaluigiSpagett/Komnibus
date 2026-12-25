package app.komnibus.core.network

import android.content.Context
import coil3.ImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import okhttp3.Cache
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

private const val DEFAULT_USER_AGENT = "Komnibus/1.0 (Android; Apache-2.0)"

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    @Provides
    @Singleton
    fun provideOkHttpClient(
        @ApplicationContext context: Context,
        hostAuthRegistry: HostAuthRegistry,
    ): OkHttpClient {
        val cacheDir = File(context.cacheDir, "komnibus_http_cache")
        val userAgentInterceptor = Interceptor { chain ->
            val request = chain.request()
            val originAuth = hostAuthRegistry.headersFor(request.url)
            val needsUa = request.header("User-Agent") == null
            val missingAuth = originAuth.filterKeys { key -> request.header(key) == null }
            if (!needsUa && missingAuth.isEmpty()) {
                chain.proceed(request)
            } else {
                val builder = request.newBuilder()
                if (needsUa) builder.header("User-Agent", DEFAULT_USER_AGENT)
                missingAuth.forEach { (k, v) -> builder.header(k, v) }
                chain.proceed(builder.build())
            }
        }

        return OkHttpClient.Builder()
            .cache(Cache(cacheDir, 64L * 1024L * 1024L))
            .cookieJar(WebViewCookieJar())
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .addInterceptor(userAgentInterceptor)
            .build()
    }

    @Provides
    @Singleton
    fun provideImageLoader(
        @ApplicationContext context: Context,
        okHttpClient: OkHttpClient,
    ): ImageLoader = ImageLoader.Builder(context)
        .components {
            add(OkHttpNetworkFetcherFactory(callFactory = { okHttpClient }))
        }
        .crossfade(90)
        .build()
}
