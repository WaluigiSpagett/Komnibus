package eu.kanade.tachiyomi.network

import eu.kanade.tachiyomi.network.interceptor.CloudflareInterceptor
import eu.kanade.tachiyomi.network.interceptor.UncaughtExceptionInterceptor
import eu.kanade.tachiyomi.network.interceptor.UserAgentInterceptor
import okhttp3.CookieJar
import okhttp3.OkHttpClient

class NetworkHelper(
    baseClient: OkHttpClient,
    val defaultUserAgent: String = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36",
) {
    val client: OkHttpClient = baseClient.newBuilder()
        .apply {
            val existing = interceptors().map { it.javaClass.simpleName }.toSet()
            if ("UncaughtExceptionInterceptor" !in existing) addInterceptor(UncaughtExceptionInterceptor())
            if ("UserAgentInterceptor" !in existing) addInterceptor(UserAgentInterceptor(::defaultUserAgentProvider))
            if ("CloudflareInterceptor" !in existing) addInterceptor(CloudflareInterceptor())
        }
        .build()

    val cloudflareClient: OkHttpClient get() = client
    val cookieJar: CookieJar get() = client.cookieJar
    fun defaultUserAgentProvider(): String = defaultUserAgent
}

interface ProgressListener {
    fun update(bytesRead: Long, contentLength: Long, done: Boolean)
}

class JavaScriptEngine {
    fun <T> evaluate(script: String): T {
        throw UnsupportedOperationException("JavaScriptEngine evaluation is not enabled in Komnibus clean-room Mihon bridge")
    }
}
