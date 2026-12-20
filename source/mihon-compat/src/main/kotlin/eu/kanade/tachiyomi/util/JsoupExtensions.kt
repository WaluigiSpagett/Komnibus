@file:JvmName("JsoupExtensionsKt")

package eu.kanade.tachiyomi.util

import okhttp3.Response
import org.jsoup.Jsoup
import org.jsoup.nodes.Document

@JvmOverloads
fun Response.asJsoup(html: String? = null): Document = use { resp ->
    Jsoup.parse(html ?: resp.body?.string().orEmpty(), resp.request.url.toString())
}
