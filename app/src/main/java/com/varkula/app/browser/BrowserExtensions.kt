package com.varkula.app.browser

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder

/**
 * Запросы к каталогу расширений Mozilla (addons.mozilla.org, API v5).
 * Чистый HTTP-слой: без GeckoView, разбор JSON — в [parseAmoSearch]/[parseAmoAddon].
 */
class BrowserExtensions(
    private val http: OkHttpClient,
    private val lang: String = "ru",
) {

    /** Поиск расширений по запросу. Пусто при ошибке сети/разбора. */
    suspend fun search(query: String): List<AmoAddon> = withContext(Dispatchers.IO) {
        if (query.trim().isEmpty()) emptyList()
        else requestJson(
            "https://addons.mozilla.org/api/v5/addons/search/?q=" +
                URLEncoder.encode(query.trim(), "UTF-8") +
                "&app=firefox&type=extension&page_size=20&lang=$lang"
        )?.let { parseAmoSearch(it) } ?: emptyList()
    }

    /** Расширение по slug (или по ссылке) из каталога; null при ошибке. */
    suspend fun addonBySlug(slug: String): AmoAddon? = withContext(Dispatchers.IO) {
        val s = parseAddonSlug(slug)
        requestJson(
            "https://addons.mozilla.org/api/v5/addons/addon/" +
                URLEncoder.encode(s, "UTF-8") +
                "/?app=firefox&lang=$lang"
        )?.let { parseAmoAddon(it) }
    }

    private fun requestJson(url: String): String? = runCatching {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "Varkula/0.2")
            .build()
        val resp = http.newCall(req).execute()
        try {
            if (!resp.isSuccessful) return@runCatching null
            resp.body?.string()
        } finally {
            resp.close()
        }
    }.getOrNull()
}
