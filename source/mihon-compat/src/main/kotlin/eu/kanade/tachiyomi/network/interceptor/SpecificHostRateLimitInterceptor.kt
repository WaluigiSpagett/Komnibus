@file:JvmName("SpecificHostRateLimitInterceptorKt")

package eu.kanade.tachiyomi.network.interceptor

import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

class SpecificHostRateLimitInterceptor(
    httpUrl: HttpUrl,
    permits: Int,
    periodMillis: Long,
) : okhttp3.Interceptor by RateLimitInterceptor(permits, periodMillis, httpUrl.host)

@JvmOverloads
fun OkHttpClient.Builder.rateLimitHostLegacy(
    url: HttpUrl,
    permits: Int,
    period: Long = 1,
    unit: TimeUnit = TimeUnit.SECONDS,
): OkHttpClient.Builder = addInterceptor(SpecificHostRateLimitInterceptor(url, permits, unit.toMillis(period)))
