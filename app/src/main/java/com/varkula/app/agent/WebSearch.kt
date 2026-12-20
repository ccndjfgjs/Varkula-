package com.varkula.app.agent

import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLDecoder
import java.net.URLEncoder

data class SearchHit(val title: String, val url: String, val snippet: String)

private val TITLE_RE = Regex("""class="result__a"[^>]*href="([^"]+)"[^>]*>(.*?)</a>""", RegexOption.DOT_MATCHES_ALL)
private val SNIPPET_RE = Regex("""class="result__snippet"[^>]*>(.*?)</a>""", RegexOption.DOT_MATCHES_ALL)
private val UDDG_RE = Regex("""[?&]uddg=([^&]+)""")

/** Разбирает HTML-выдачу DuckDuckGo: заголовки, адреса и выдержки в порядке появления. */
internal fun parseSearchResults(html: String, limit: Int = 8): List<SearchHit> {
    val snippets = SNIPPET_RE.findAll(html).map { htmlToText(it.groupValues[1]) }.toList()
    return TITLE_RE.findAll(html).mapIndexedNotNull { i, m ->
        val url = resolveHref(m.groupValues[1]) ?: return@mapIndexedNotNull null
        SearchHit(htmlToText(m.groupValues[2]), url, snippets.getOrElse(i) { "" })
    }.take(limit).toList()
}

/** Ссылки в выдаче DuckDuckGo ведут через перенаправление с параметром uddg. */
internal fun resolveHref(raw: String): String? {
    val href = raw.replace("&amp;", "&")
    val target = UDDG_RE.find(href)?.groupValues?.get(1)?.let { URLDecoder.decode(it, "UTF-8") }
        ?: if (href.startsWith("//")) "https:$href" else href
    return target.takeIf { it.startsWith("http://") || it.startsWith("https://") }
}

internal fun htmlToText(s: String): String =
    s.replace(Regex("<[^>]+>"), "")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#x27;", "'")
        .replace("&#39;", "'")
        .replace("&nbsp;", " ")
        .replace(Regex("\\s+"), " ")
        .trim()

/** Поиск в интернете без API-ключа: запрос к HTML-версии DuckDuckGo. */
fun searchWeb(http: OkHttpClient, query: String): String {
    val url = "https://html.duckduckgo.com/html/?q=" + URLEncoder.encode(query, "UTF-8")
    val request = Request.Builder().url(url).header("User-Agent", "Mozilla/5.0 (Android) Varkula/0.1").build()
    http.newCall(request).execute().use { resp ->
        val hits = parseSearchResults(resp.body?.string().orEmpty())
        if (hits.isEmpty()) return "Ничего не найдено"
        return hits.mapIndexed { i, h -> "${i + 1}. ${h.title}\n   ${h.url}\n   ${h.snippet}" }.joinToString("\n\n")
    }
}
