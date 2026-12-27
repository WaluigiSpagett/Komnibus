@file:JvmName("RateLimitInterceptorKt")

package eu.kanade.tachiyomi.network.interceptor

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import java.util.concurrent.TimeUnit
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

class RateLimitInterceptor(
    private val permits: Int,
    private val periodMillis: Long,
    private val hostFilter: String? = null,
) : Interceptor {
    private val lock = Any()
    private val timestamps = ArrayDeque<Long>()

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (hostFilter != null && !request.url.host.equals(hostFilter, ignoreCase = true)) {
            return chain.proceed(request)
        }
        val waitMs = synchronized(lock) {
            val now = System.currentTimeMillis()
            while (timestamps.isNotEmpty() && now - timestamps.first() >= periodMillis) {
                timestamps.removeFirst()
            }
            if (timestamps.size >= permits.coerceAtLeast(1)) {
                val earliest = timestamps.removeFirst()
                val sleep = (periodMillis - (now - earliest)).coerceAtLeast(0L)
                timestamps.addLast(now + sleep)
                sleep
            } else {
                timestamps.addLast(now)
                0L
            }
        }
        if (waitMs > 0L) {
            runCatching { Thread.sleep(waitMs) }
        }
        return chain.proceed(request)
    }
}

@JvmOverloads
fun OkHttpClient.Builder.rateLimit(
    permits: Int,
    period: Long = 1,
    unit: TimeUnit = TimeUnit.SECONDS,
): OkHttpClient.Builder = addInterceptor(RateLimitInterceptor(permits, unit.toMillis(period)))

fun OkHttpClient.Builder.rateLimit(
    permits: Int,
    period: Duration = 1.seconds,
): OkHttpClient.Builder = addInterceptor(RateLimitInterceptor(permits, period.inWholeMilliseconds))

@JvmOverloads
fun OkHttpClient.Builder.rateLimitHost(
    url: HttpUrl,
    permits: Int,
    period: Long = 1,
    unit: TimeUnit = TimeUnit.SECONDS,
): OkHttpClient.Builder = addInterceptor(RateLimitInterceptor(permits, unit.toMillis(period), url.host))

fun OkHttpClient.Builder.rateLimitHost(
    url: HttpUrl,
    permits: Int,
    period: Duration = 1.seconds,
): OkHttpClient.Builder = addInterceptor(RateLimitInterceptor(permits, period.inWholeMilliseconds, url.host))

@JvmOverloads
fun OkHttpClient.Builder.rateLimitHost(
    url: String,
    permits: Int,
    period: Long = 1,
    unit: TimeUnit = TimeUnit.SECONDS,
): OkHttpClient.Builder = rateLimitHost(url.toHttpUrl(), permits, period, unit)

fun OkHttpClient.Builder.rateLimitHost(
    url: String,
    permits: Int,
    period: Duration = 1.seconds,
): OkHttpClient.Builder = rateLimitHost(url.toHttpUrl(), permits, period)
