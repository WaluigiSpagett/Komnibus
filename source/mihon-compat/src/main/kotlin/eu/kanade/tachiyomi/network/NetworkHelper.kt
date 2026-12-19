package eu.kanade.tachiyomi.network

import okhttp3.CookieJar
import okhttp3.OkHttpClient

class NetworkHelper(
    val client: OkHttpClient,
    val defaultUserAgent: String = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36",
) {
    val cloudflareClient: OkHttpClient get() = client
    val cookieJar: CookieJar get() = client.cookieJar
    fun defaultUserAgentProvider(): String = defaultUserAgent
}

interface ProgressListener {
    fun update(bytesRead: Long, contentLength: Long, done: Boolean)
}

class JavaScriptEngine {
    fun <T> evaluate(script: String): T {
        throw UnsupportedOperationException("JavaScriptEngine evaluation is not enabled in Komibus clean-room Mihon bridge")
    }
}
