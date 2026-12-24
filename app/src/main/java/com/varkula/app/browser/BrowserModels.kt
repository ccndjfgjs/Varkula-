package com.varkula.app.browser

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.net.URLEncoder

private val brandJson = Json { ignoreUnknownKeys = true; isLenient = true; encodeDefaults = true }

// ── Data classes ──────────────────────────────────────────────────────────

@Serializable
data class BrowserTabInfo(
    val id: String,
    val title: String = "",
    val url: String = "",
    val owner: String = "AGENT",
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val loading: Boolean = false,
)

@Serializable
data class Bookmark(
    val id: String,
    val title: String = "",
    val url: String = "",
)

@Serializable
data class AmoAddon(
    val name: String = "",
    val slug: String = "",
    val author: String = "",
    val summary: String = "",
    val fileUrl: String = "",
)

@Serializable
data class InstalledExtension(
    val id: String = "",
    val name: String = "",
    val version: String = "",
    val enabled: Boolean = true,
)

data class InstallPrompt(
    val id: String,
    val addonName: String,
    val permissions: List<String>,
    val origins: List<String>,
    val byAgent: Boolean,
    val isUpdate: Boolean = false,
)

/** Как владельцы представляются в BrowserTabInfo.owner. */
object BrowserOwnerStr {
    const val AGENT = "AGENT"
    const val USER = "USER"
}

// ── Разбор адреса ─────────────────────────────────────────────────────────

/**
 * Нормализует ручной ввод адреса/поиска.
 * @return null если строка пустая; адрес для открытия или поисковый URL.
 */
fun normalizeAddressInput(input: String): String? {
    val s = input.trim()
    if (s.isEmpty()) return null
    if (s.startsWith("http://") || s.startsWith("https://")) return s
    // Похож на домен: нет пробелов и есть точка / localhost / IPv4
    val noSpaces = ' '.let { c -> s.none { it == c } }
    if (noSpaces) {
        val hasDot = s.contains('.') && !s.startsWith('.') && !s.endsWith('.')
        if (hasDot || s.equals("localhost", ignoreCase = true) || s.matches(Regex("\\d{1,3}(\\.\\d{1,3}){3}"))) {
            return "https://$s"
        }
    }
    return resolveSearchUrl(s)
}

/** URL поиска DuckDuckGo. */
fun resolveSearchUrl(query: String): String =
    "https://html.duckduckgo.com/html/?q=" + URLEncoder.encode(query, "UTF-8")

// ── Какая вкладка активна после закрытия ──────────────────────────────────

/**
 * Возвращает id следующей активной вкладки и владельца для новой вкладки,
 * если закрывается последняя.
 * @param tabs все вкладки (BrowserTabInfo)
 * @param activeId id активной (может быть null если последняя закрыта)
 * @param defaultOwner владелец для новой «последней» вкладки
 */
/**
 * Вызывается ПОСЛЕ удаления закрытой вкладки из списка.
 * @param tabs оставшиеся вкладки (без закрытой)
 * @param oldActiveId id активной вкладки до закрытия (может быть удалена)
 * @param defaultOwner владелец для новой вкладки если все закрыты
 * @return (id новой активной, владелец для новой вкладки если последняя)
 */
fun activeAfterClose(
    tabs: List<BrowserTabInfo>,
    oldActiveId: String?,
    defaultOwner: String,
): Pair<String?, String> {
    if (tabs.isEmpty()) return Pair(null, defaultOwner)
    // Активная не была закрыта
    if (oldActiveId != null && tabs.any { it.id == oldActiveId }) {
        return Pair(oldActiveId, defaultOwner)
    }
    // Активная закрыта — выбираем первую
    return Pair(tabs[0].id, defaultOwner)
}

// ── Сериализация вкладок ──────────────────────────────────────────────────

private val prefsJson = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = false }

@Serializable
private data class TabsFile(
    val newTabsToAgent: Boolean = false,
    val activeIndex: Int = 0,
    val tabs: List<BrowserTabInfo> = emptyList(),
)

fun encodeTabsFile(tabs: List<BrowserTabInfo>, activeIndex: Int, newTabsToAgent: Boolean): String =
    prefsJson.encodeToString(TabsFile(newTabsToAgent, activeIndex, tabs))

fun decodeTabsFile(json: String): Triple<List<BrowserTabInfo>, Int, Boolean>? = try {
    val f = prefsJson.decodeFromString<TabsFile>(json)
    Triple(f.tabs, f.activeIndex, f.newTabsToAgent)
} catch (_: Exception) { null }

fun encodeBookmarks(bookmarks: List<Bookmark>): String =
    prefsJson.encodeToString(bookmarks)

fun decodeBookmarks(json: String): List<Bookmark> = try {
    prefsJson.decodeFromString<List<Bookmark>>(json)
} catch (_: Exception) { emptyList() }

// ── AMO api v5 ───────────────────────────────────────────────────────────

/** Извлекает slug из ссылки типа …/addon/ublock-origin/ или возвращает как есть. */
fun parseAddonSlug(input: String): String {
    val trimmed = input.trim().trimEnd('/')
    val afterSlash = trimmed.substringAfterLast('/')
    if (afterSlash.isNotBlank() && afterSlash.length > 1) return afterSlash
    return trimmed
}

/** Разбирает одиночный addon-объект API v5 (ответ addon-by-slug). */
fun parseAmoAddon(jsonText: String): AmoAddon? = try {
    val obj = brandJson.parseToJsonElement(jsonText).jsonObject
    val slug = obj["slug"]?.jsonPrimitive?.contentOrNull ?: return null
    AmoAddon(
        name = extractAmoString(obj["name"]),
        slug = slug,
        author = obj["authors"]?.jsonArray?.firstOrNull()
            ?.jsonObject?.get("name")?.jsonPrimitive?.contentOrNull ?: "",
        summary = extractAmoString(obj["summary"]),
        fileUrl = extractAmoFileUrl(obj),
    )
} catch (_: Exception) { null }

/** Разбирает JSON-ответ AMO API v5 search. */
fun parseAmoSearch(jsonText: String): List<AmoAddon> = try {
    val root = brandJson.parseToJsonElement(jsonText).jsonObject
    val results = root["results"]?.jsonArray ?: return emptyList()
    results.mapNotNull { elem ->
        val obj = elem.jsonObject
        val slug = obj["slug"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
        val name = extractAmoString(obj["name"])
        val summary = extractAmoString(obj["summary"])
        val author = obj["authors"]?.jsonArray?.firstOrNull()
            ?.jsonObject?.get("name")?.jsonPrimitive?.contentOrNull ?: ""
        val fileUrl = extractAmoFileUrl(obj)
        AmoAddon(name = name, slug = slug, author = author, summary = summary, fileUrl = fileUrl)
    }
} catch (_: Exception) { emptyList() }

/** Адрес установки .xpi из current_version.file.url; относительный дополняем каталогом. */
private fun extractAmoFileUrl(obj: JsonObject): String {
    val raw = (obj["current_version"]?.jsonObject
        ?.get("file")?.jsonObject
        ?.get("url")?.jsonPrimitive?.contentOrNull) ?: return ""
    return if (raw.startsWith("http://") || raw.startsWith("https://")) raw
    else "https://addons.mozilla.org" + (if (raw.startsWith("/")) "" else "/") + raw
}

private fun extractAmoString(elem: kotlinx.serialization.json.JsonElement?): String {
    if (elem == null) return ""
    if (elem is JsonPrimitive) return elem.contentOrNull ?: ""
    // Словарь локалей: может быть "{ "ru": "..., "en": ... }" — берём любой
    val obj = elem.jsonObject
    for (lang in listOf("ru", "en", "de")) {
        val v = obj[lang]?.jsonPrimitive?.contentOrNull
        if (v != null) return v
    }
    return obj.values.firstOrNull()?.jsonPrimitive?.contentOrNull ?: ""
}

/**
 * Хеш-сет известных прав GeckoView для перевода.
 * Вернёт null для неизвестного права.
 */
fun permissionKey(perm: String): String? = when {
    // host permissions: "*://*/*" etc — генерируются из origins, не тут
    perm == "tabs" -> "ext_perm_tabs"
    perm == "storage" -> "ext_perm_storage"
    perm == "bookmarks" -> "ext_perm_bookmarks"
    perm == "notifications" -> "ext_perm_notifications"
    perm == "clipboardWrite" -> "ext_perm_clipboard"
    perm == "downloads" -> "ext_perm_downloads"
    perm == "webRequest" -> "ext_perm_webrequest"
    perm == "webRequestBlocking" -> "ext_perm_webrequest"
    perm == "alarms" -> "ext_perm_alarms"
    perm == "cookies" -> "ext_perm_cookies"
    perm == "management" -> "ext_perm_management"
    perm == "privacy" -> "ext_perm_privacy"
    perm == "contextMenus" -> "ext_perm_contextmenus"
    perm == "menus" -> "ext_perm_contextmenus"
    else -> null
}
