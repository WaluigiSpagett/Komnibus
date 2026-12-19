package eu.kanade.tachiyomi.network.interceptor

import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException

/**
 * Standard clean-room interceptors expected by Mihon / Keiyoushi extension-lib 1.6
 * in `NetworkHelper.client.interceptors` (verified by class simpleName).
 */
class UncaughtExceptionInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response = try {
        chain.proceed(chain.request())
    } catch (e: IOException) {
        throw e
    } catch (e: OutOfMemoryError) {
        throw e
    } catch (e: Throwable) {
        throw IOException(e.message ?: e.javaClass.simpleName, e)
    }
}

class UserAgentInterceptor(
    private val defaultUserAgentProvider: () -> String,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        return if (original.header("User-Agent").isNullOrBlank()) {
            chain.proceed(
                original.newBuilder()
                    .header("User-Agent", defaultUserAgentProvider())
                    .build(),
            )
        } else {
            chain.proceed(original)
        }
    }
}

/**
 * Clean-room Cloudflare interceptor placeholder. Never attempts automated anti-bot bypasses;
 * passes requests through normally and lets users authenticate manually via WebView session if needed.
 */
class CloudflareInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response = chain.proceed(chain.request())
}
