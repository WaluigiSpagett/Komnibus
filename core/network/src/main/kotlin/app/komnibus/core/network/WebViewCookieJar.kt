package app.komnibus.core.network

import android.webkit.CookieManager
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl

/**
 * Bridges Android's native [CookieManager] directly into [okhttp3.OkHttpClient].
 * When a user signs into a source or passes a human check inside Komnibus's in-app WebView,
 * session cookies are immediately available to OkHttp requests for Mihon & QuickJS sources.
 */
class WebViewCookieJar : CookieJar {

    private val cookieManager: CookieManager?
        get() = runCatching { CookieManager.getInstance() }.getOrNull()

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        val manager = cookieManager ?: return
        val urlString = url.toString()
        cookies.forEach { cookie ->
            manager.setCookie(urlString, cookie.toString())
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val manager = cookieManager ?: return emptyList()
        val rawHeader = manager.getCookie(url.toString()) ?: return emptyList()
        return rawHeader.split(';')
            .mapNotNull { pair ->
                val trimmed = pair.trim()
                if (trimmed.isEmpty()) return@mapNotNull null
                Cookie.parse(url, trimmed)
            }
    }
}
