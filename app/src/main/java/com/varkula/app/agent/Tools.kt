package com.varkula.app.agent

import com.varkula.app.browser.BrowserController
import com.varkula.app.data.Store
import com.varkula.app.data.activeBaseFor
import com.varkula.app.data.addFactToActiveBase
import com.varkula.app.data.createSkillInActiveBase
import com.varkula.app.data.memoryQueryWords
import com.varkula.app.data.memorySearchReply
import com.varkula.app.files.WorkspaceFs
import com.varkula.app.model.CustomTheme
import com.varkula.app.model.MemoryBase
import com.varkula.app.model.MemoryFact
import com.varkula.app.model.MemoryType
import com.varkula.app.model.PresetError
import com.varkula.app.model.Project
import com.varkula.app.model.Protocol
import com.varkula.app.model.Skill
import com.varkula.app.model.ThemeKind
import com.varkula.app.model.ThemeProposal
import com.varkula.app.model.UserPreset
import com.varkula.app.model.Settings
import com.varkula.app.model.addThemeProposal
import com.varkula.app.model.buildUserPreset
import com.varkula.app.model.contrastRatio
import com.varkula.app.model.mixHex
import com.varkula.app.model.newId
import com.varkula.app.model.normalizeHexColor
import com.varkula.app.model.providerPresetNames
import com.varkula.app.model.removeUserPreset
import com.varkula.app.model.validateUserPreset
import com.varkula.app.net.ToolSpec
import com.varkula.app.net.TermuxMcp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File

/**
 * READ — безопасное чтение, WRITE — изменение данных, DANGEROUS — удаление и внешние действия.
 * Уровень определяет, нужно ли подтверждение пользователя в текущем режиме автономии.
 */
enum class Risk { READ, WRITE, DANGEROUS }

class ToolContext(
    val store: Store,
    val http: OkHttpClient,
    /** Приватная рабочая папка проекта (или общая папка для чатов без проекта). */
    val fs: WorkspaceFs,
    val project: Project?,
    val openUrl: (String) -> Unit,
    val browser: BrowserController,
    /** Активная база памяти чата (снимок начала хода; свежее состояние берётся из чата по [chatId]). */
    val activeBaseId: String? = null,
    /** Чат, в котором выполняется инструмент. */
    val chatId: String? = null,
    val context: android.content.Context,
    val settings: Settings = Settings(),
    /** id текущего вызова инструмента (нужен предложению темы, чтобы карточка нашлась в ленте). */
    val toolCallId: String? = null,
)

class Tool(
    val spec: ToolSpec,
    val risk: Risk,
    val exec: suspend (JsonObject, ToolContext) -> String,
)

private fun tool(
    name: String,
    description: String,
    risk: Risk,
    params: JsonObject,
    exec: suspend (JsonObject, ToolContext) -> String,
) = Tool(ToolSpec(name, description, params), risk, exec)

private fun schema(vararg fields: Triple<String, String, String>, required: List<String>): JsonObject =
    buildJsonObject {
        put("type", "object")
        putJsonObject("properties") {
            for ((name, type, desc) in fields) {
                putJsonObject(name) {
                    put("type", type)
                    put("description", desc)
                }
            }
        }
        putJsonArray("required") {
            required.forEach { add(JsonPrimitive(it)) }
        }
    }

private fun JsonObject.str(key: String): String =
    this[key]?.jsonPrimitive?.contentOrNull ?: throw IllegalArgumentException("Не указан параметр «$key»")

private fun JsonObject.strOrNull(key: String): String? = this[key]?.jsonPrimitive?.contentOrNull

/** Защита от выхода за пределы рабочей папки (../ и симлинки). */
fun safeFile(root: File, rel: String): File {
    val r = root.canonicalFile
    val f = File(r, rel.trimStart('/')).canonicalFile
    require(f == r || f.path.startsWith(r.path + File.separator)) { "Путь выходит за пределы рабочей папки" }
    return f
}

private fun stripHtml(s: String): String =
    s.replace(Regex("<script[\\s\\S]*?</script>|<style[\\s\\S]*?</style>|<[^>]+>"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()

fun buildTools(): List<Tool> = listOf(
    // ----- Файлы -----
    tool(
        "list_files", "Показать файлы в рабочей папке проекта.", Risk.READ,
        schema(Triple("path", "string", "Папка относительно рабочей папки; пусто — корень"), required = emptyList()),
    ) { a, c ->
        val files = c.fs.list(a.strOrNull("path").orEmpty())
        if (files.isEmpty()) "Файлов нет" else files.joinToString("\n")
    },

    tool(
        "read_file", "Прочитать текстовый файл из рабочей папки.", Risk.READ,
        schema(Triple("path", "string", "Путь к файлу"), required = listOf("path")),
    ) { a, c ->
        val text = c.fs.read(a.str("path"))
        require(text != null) { "Файл не найден" }
        text.take(50_000)
    },

    tool(
        "write_file", "Создать или перезаписать текстовый файл в рабочей папке.", Risk.WRITE,
        schema(
            Triple("path", "string", "Путь к файлу"),
            Triple("content", "string", "Полное содержимое файла"),
            required = listOf("path", "content"),
        ),
    ) { a, c ->
        val path = a.str("path")
        val content = a.str("content")
        c.fs.write(path, content)
        "Записано: $path (${content.length} симв.)"
    },

    tool(
        "delete_file", "Удалить файл из рабочей папки.", Risk.DANGEROUS,
        schema(Triple("path", "string", "Путь к файлу"), required = listOf("path")),
    ) { a, c ->
        if (c.fs.delete(a.str("path"))) "Удалено" else "Файл не найден"
    },

    // ----- Память -----
    tool(
        "memory_search", "Найти факты в активной базе памяти чата. Ищет по словам запроса: факт подходит, если содержит хотя бы одно слово, сначала идут факты с большим числом совпадений.", Risk.READ,
        schema(Triple("query", "string", "Слова для поиска"), required = listOf("query")),
    ) { a, c ->
        val words = memoryQueryWords(a.str("query"))
        require(words.isNotEmpty()) { "Запрос пустой: укажите хотя бы одно слово" }
        val base = activeBaseFor(c.store.state.value, c.chatId, c.activeBaseId)
        if (base == null) return@tool memorySearchReply(null, words)
        // Для баз SQLITE кандидатов даёт FTS-индекс; null — индекс недоступен, ищем перебором.
        val indexed = if (base.type == MemoryType.SQLITE) {
            c.store.searchIndexedFactIds(setOf(base.id), words)
        } else {
            null
        }
        memorySearchReply(base, words, indexed)
    },

    tool(
        "memory_add",
        "Записать устойчивый факт (о пользователе, проекте или предпочтениях) в активную базу памяти чата. Если база не выбрана, берётся личная база «Мои навыки» (или создаётся) и становится активной для чата.",
        Risk.WRITE,
        schema(
            Triple("fact", "string", "Факт одной короткой фразой"),
            required = listOf("fact"),
        ),
    ) { a, c ->
        val factText = a.str("fact").trim()
        require(factText.isNotEmpty()) { "Пустой факт" }
        val fact = MemoryFact(text = factText, fromAgent = true)
        var baseName = ""
        c.store.update { s ->
            val (next, base) = addFactToActiveBase(s, c.chatId, c.activeBaseId, fact)
            baseName = base.name
            next
        }
        "Факт сохранён в базу «$baseName»"
    },

    // ----- Навыки -----
    tool(
        "skill_create",
        "Создать навык — повторяемую процедуру, которую агент будет учитывать в будущих ответах. Навык сохраняется в активную базу памяти чата (если база не выбрана — в личную «Мои навыки»).",
        Risk.WRITE,
        schema(
            Triple("name", "string", "Короткое название навыка"),
            Triple("description", "string", "Когда применять навык"),
            Triple("instructions", "string", "Пошаговые инструкции"),
            required = listOf("name", "description", "instructions"),
        ),
    ) { a, c ->
        val draft = Skill(
            name = a.str("name"),
            description = a.str("description"),
            instructions = a.str("instructions"),
            createdByAgent = true,
        )
        var created: Skill = draft
        c.store.update { s ->
            val (next, skill) = createSkillInActiveBase(s, c.chatId, c.activeBaseId, draft)
            created = skill
            next
        }
        "Навык «${created.name}» создан"
    },

    // ----- Темы -----
    tool(
        "theme_propose",
        "Предложить пользователю тему оформления: показывает в чате карточку с превью и кнопками «Применить» / «Отклонить». " +
            "Тема НЕ применяется и не сохраняется, пока пользователь сам не нажмёт «Применить». " +
            "Пять цветов в формате #RRGGBB: background (фон), card (карточки), accent (акцент), text (основной текст), muted (приглушённый текст). " +
            "Текст на фоне должен иметь контраст не ниже 4.5:1.",
        Risk.READ,
        schema(
            Triple("name", "string", "Название темы, одно-два слова"),
            Triple("description", "string", "Короткое описание темы (необязательно)"),
            Triple("type", "string", "auto, dark или light; по умолчанию auto — по яркости фона"),
            Triple("background", "string", "Цвет фона #RRGGBB"),
            Triple("card", "string", "Цвет карточек #RRGGBB"),
            Triple("accent", "string", "Цвет акцента #RRGGBB"),
            Triple("text", "string", "Цвет основного текста #RRGGBB"),
            Triple("muted", "string", "Цвет приглушённого текста #RRGGBB (необязательно)"),
            required = listOf("name", "background", "card", "accent", "text"),
        ),
    ) { a, c ->
        val name = a.str("name").trim()
        require(name.isNotEmpty()) { "Пустое название темы" }
        require(name.length <= 32) { "Название слишком длинное (до 32 символов)" }
        fun color(key: String): String =
            normalizeHexColor(a.str(key)) ?: throw IllegalArgumentException("Цвет «$key» должен быть в формате #RRGGBB")
        val bg = color("background")
        val card = color("card")
        val accent = color("accent")
        val text = color("text")
        val muted = a.strOrNull("muted")?.takeIf { it.isNotBlank() }?.let { raw ->
            normalizeHexColor(raw) ?: throw IllegalArgumentException("Цвет «muted» должен быть в формате #RRGGBB")
        } ?: mixHex(text, bg, 0.38f)
        val kind = when (a.strOrNull("type")?.trim()?.lowercase().orEmpty()) {
            "", "auto" -> ThemeKind.AUTO
            "dark" -> ThemeKind.DARK
            "light" -> ThemeKind.LIGHT
            else -> throw IllegalArgumentException("type должен быть auto, dark или light")
        }
        val chatId = c.chatId ?: throw IllegalStateException("Нет активного чата")
        val callId = c.toolCallId ?: newId()
        val theme = CustomTheme(
            name = name,
            description = a.strOrNull("description")?.trim().orEmpty(),
            kind = kind,
            background = bg,
            card = card,
            accent = accent,
            text = text,
            muted = muted,
        )
        val proposal = ThemeProposal(chatId = chatId, callId = callId, theme = theme)
        c.store.update { s -> s.copy(settings = addThemeProposal(s.settings, proposal)) }
        val cr = String.format(java.util.Locale.US, "%.1f", contrastRatio(text, bg))
        "Предложение темы «$name» показано пользователю в чате (контраст текста $cr:1). " +
            "Тема пока НЕ применена: пользователь сам нажмёт «Применить» или «Отклонить». Не вызывай инструмент повторно."
    },

    // ----- Браузер -----
    tool(
        "web_fetch", "Загрузить веб-страницу и вернуть её текст.", Risk.READ,
        schema(Triple("url", "string", "Адрес http или https"), required = listOf("url")),
    ) { a, c ->
        val url = a.str("url")
        require(url.startsWith("http://") || url.startsWith("https://")) { "Нужен адрес http(s)" }
        withContext(Dispatchers.IO) {
            c.http.newCall(Request.Builder().url(url).header("User-Agent", "Varkula/0.1").build()).execute().use { r ->
                stripHtml(r.body?.string().orEmpty()).take(20_000)
            }
        }
    },

    tool(
        "web_search",
        "Поиск в интернете: вернуть найденные страницы с адресами и выдержками. " +
            "Если в чате включена кнопка поиска через браузер — выполняется во встроенном браузере Firefox.",
        Risk.READ,
        schema(Triple("query", "string", "Поисковый запрос"), required = listOf("query")),
    ) { a, c ->
        val q = a.str("query").trim()
        require(q.isNotEmpty()) { "Пустой поисковый запрос" }
        if (c.store.state.value.settings.searchViaBrowser) {
            c.browser.agentSearch(q)
        } else {
            withContext(Dispatchers.IO) { searchWeb(c.http, q) }
        }
    },

    tool(
        "open_url", "Открыть ссылку в браузере устройства.", Risk.WRITE,
        schema(Triple("url", "string", "Адрес http или https"), required = listOf("url")),
    ) { a, c ->
        val url = a.str("url")
        require(url.startsWith("http://") || url.startsWith("https://")) { "Нужен адрес http(s)" }
        c.openUrl(url)
        "Открыто в браузере"
    },

    // ----- Встроенный браузер (Firefox) -----
    tool(
        "browser_open", "Открыть адрес во встроенном браузере Firefox. Вкладки, доступные агенту; чужие — нельзя.", Risk.WRITE,
        schema(
            Triple("url", "string", "Адрес http или https"),
            Triple("new_tab", "boolean", "true — открыть в новой агентской вкладке (по умолчанию открывает в текущей, если она агентская)"),
            Triple("tab", "string", "id вкладки из browser_tabs (по умолчанию активная)"),
            required = listOf("url"),
        ),
    ) { a, c ->
        val url = a.str("url")
        require(url.startsWith("http://") || url.startsWith("https://")) { "Нужен адрес http(s)" }
        c.browser.agentOpen(url, newTab = a.strOrNull("new_tab") == "true", tabId = a.strOrNull("tab"))
    },

    tool(
        "browser_read", "Прочитать текст открытой во встроенном браузере страницы.", Risk.READ,
        schema(Triple("tab", "string", "id вкладки из browser_tabs (по умолчанию активная)"), required = emptyList()),
    ) { a, c ->
        c.browser.read(a.strOrNull("tab"))
    },

    tool(
        "browser_click", "Нажать элемент на открытой странице по CSS-селектору.", Risk.WRITE,
        schema(
            Triple("selector", "string", "CSS-селектор элемента, например button.submit"),
            Triple("tab", "string", "id вкладки из browser_tabs (по умолчанию активная)"),
            required = listOf("selector"),
        ),
    ) { a, c ->
        c.browser.click(a.str("selector"), a.strOrNull("tab"))
    },

    tool(
        "browser_type", "Ввести текст в поле на открытой странице по CSS-селектору.", Risk.DANGEROUS,
        schema(
            Triple("selector", "string", "CSS-селектор поля ввода"),
            Triple("text", "string", "Текст для ввода"),
            Triple("tab", "string", "id вкладки из browser_tabs (по умолчанию активная)"),
            required = listOf("selector", "text"),
        ),
    ) { a, c ->
        c.browser.type(a.str("selector"), a.str("text"), a.strOrNull("tab"))
    },

    tool(
        "browser_tabs", "Список вкладок, доступных агенту: id, заголовок, адрес.", Risk.READ,
        schema(required = emptyList()),
    ) { _, c ->
        c.browser.agentTabs()
    },

    tool(
        "browser_new_tab", "Открыть новую агентскую вкладку (пустую или с адресом).", Risk.WRITE,
        schema(Triple("url", "string", "Адрес для новой вкладки (необязательно)"), required = emptyList()),
    ) { a, c ->
        c.browser.agentNewTab(a.strOrNull("url"))
    },

    tool(
        "browser_switch_tab", "Сделать вкладку активной (только доступную агенту).", Risk.WRITE,
        schema(Triple("tab", "string", "id вкладки из browser_tabs"), required = listOf("tab")),
    ) { a, c ->
        c.browser.agentSwitchTab(a.str("tab"))
    },

    tool(
        "browser_close_tab", "Закрыть вкладку (только доступную агенту).", Risk.WRITE,
        schema(Triple("tab", "string", "id вкладки из browser_tabs"), required = listOf("tab")),
    ) { a, c ->
        c.browser.agentCloseTab(a.str("tab"))
    },

    tool(
        "browser_back", "Назад по истории вкладки.", Risk.WRITE,
        schema(Triple("tab", "string", "id вкладки из browser_tabs (по умолчанию активная)"), required = emptyList()),
    ) { a, c ->
        c.browser.agentBack(a.strOrNull("tab"))
    },

    tool(
        "browser_forward", "Вперёд по истории вкладки.", Risk.WRITE,
        schema(Triple("tab", "string", "id вкладки из browser_tabs (по умолчанию активная)"), required = emptyList()),
    ) { a, c ->
        c.browser.agentForward(a.strOrNull("tab"))
    },

    tool(
        "browser_bookmarks", "Список закладок: id и заголовок.", Risk.READ,
        schema(required = emptyList()),
    ) { _, c ->
        c.browser.agentBookmarks()
    },

    tool(
        "browser_bookmark_add", "Добавить закладку. Без url — страница указанной вкладки.", Risk.WRITE,
        schema(
            Triple("url", "string", "Адрес (необязательно, если есть tab или активная вкладка)"),
            Triple("title", "string", "Заголовок (необязательно)"),
            Triple("tab", "string", "id вкладки, чью страницу добавить (по умолчанию активная)"),
            required = emptyList(),
        ),
    ) { a, c ->
        c.browser.agentAddBookmark(a.strOrNull("url"), a.strOrNull("title"), a.strOrNull("tab"))
    },

    tool(
        "browser_bookmark_remove", "Удалить закладку по id из browser_bookmarks.", Risk.WRITE,
        schema(Triple("id", "string", "id закладки"), required = listOf("id")),
    ) { a, c ->
        c.browser.userRemoveBookmark(a.str("id"))
    },

    tool(
        "browser_search_extensions", "Поиск расширений Firefox в каталоге Mozilla.", Risk.READ,
        schema(Triple("query", "string", "Поисковый запрос, например блокировщик рекламы"), required = listOf("query")),
    ) { a, c ->
        c.browser.searchExtensions(a.str("query")).let { found ->
            if (found.isEmpty()) "Ничего не найдено"
            else found.joinToString("\n") { "slug=${it.slug} — ${it.name} — by ${it.author} — ${it.summary}" }
        }
    },

    tool(
        "browser_install_extension", "Установить расширение Firefox из каталога Mozilla. Всплывёт окно подтверждения прав.", Risk.WRITE,
        schema(
            Triple("addon", "string", "slug из browser_search_extensions или ссылка addons.mozilla.org/.../addon/<slug>/"),
            required = listOf("addon"),
        ),
    ) { a, c ->
        c.browser.installExtension(a.str("addon"), byAgent = true)
    },

    // ----- Пресеты провайдеров -----
    tool(
        "provider_preset_add",
        "Добавить пресет провайдера в окно «Добавить провайдера» (название, адрес API, модель). Ключ API не нужен — его вводят вручную.",
        Risk.DANGEROUS,
        schema(
            Triple("name", "string", "Название пресета, например Sybil"),
            Triple("baseUrl", "string", "Адрес API (http:// или https://), например https://api.hub.sybil.com/v1"),
            Triple("model", "string", "Модель по умолчанию, например deepseek-v4.1-flash"),
            Triple("protocol", "string", "openai (по умолчанию) или anthropic"),
            required = listOf("name", "baseUrl", "model"),
        ),
    ) { a, c ->
        val name = a.str("name")
        val baseUrl = a.str("baseUrl")
        val model = a.str("model")
        val protocol = when (a.strOrNull("protocol")?.trim()?.lowercase()) {
            null, "", "openai", "openai_compatible", "openai-compatible" -> Protocol.OPENAI_COMPATIBLE
            "anthropic", "claude" -> Protocol.ANTHROPIC
            else -> throw IllegalArgumentException("Неизвестный протокол: нужен openai или anthropic")
        }
        var error: PresetError? = null
        var created: UserPreset? = null
        c.store.update { st ->
            error = validateUserPreset(name, baseUrl, model, providerPresetNames(), st.settings.userPresets)
            if (error != null) st else {
                val p = buildUserPreset(name, baseUrl, model, protocol)
                created = p
                st.copy(settings = st.settings.copy(userPresets = st.settings.userPresets + p))
            }
        }
        when (error) {
            PresetError.EMPTY_NAME -> throw IllegalArgumentException("Пустое название пресета")
            PresetError.BAD_URL -> throw IllegalArgumentException("Адрес API должен начинаться с http:// или https://")
            PresetError.EMPTY_MODEL -> throw IllegalArgumentException("Пустая модель пресета")
            PresetError.DUPLICATE_NAME -> throw IllegalArgumentException("Пресет с названием «${name.trim()}» уже есть")
            null -> {}
        }
        "Пресет добавлен: ${created?.name} — ${created?.baseUrl} (${created?.model})"
    },

    tool(
        "provider_preset_remove",
        "Удалить пользовательский пресет провайдера по названию (встроенные не удаляются).",
        Risk.DANGEROUS,
        schema(Triple("name", "string", "Название пользовательского пресета"), required = listOf("name")),
    ) { a, c ->
        val key = a.str("name").trim()
        var removed = false
        c.store.update { st ->
            val rest = removeUserPreset(st.settings.userPresets, key)
            removed = rest.size != st.settings.userPresets.size
            if (removed) st.copy(settings = st.settings.copy(userPresets = rest)) else st
        }
        if (!removed) throw IllegalArgumentException("Пользовательский пресет «$key» не найден")
        "Пресет удалён: $key"
    },

    tool(
        "termux_mcp_tools",
        "Показать список инструментов Termux MCP. Требует включённого моста в Настройках и запущенного termux-native-mcp в Termux (без root).",
        Risk.READ,
        schema(required = emptyList()),
    ) { _, c ->
        val list = TermuxMcp.listTools(c.settings.termuxMcp, c.context)
        if (list.isEmpty()) "Termux MCP: инструментов нет" else "Termux MCP (${list.size}): ${list.joinToString(", ")}"
    },

    tool(
        "termux_mcp_call",
        "Вызвать инструмент Termux MCP по имени с аргументами (например, shell-команда, файлы, датчики). Сначала вызовите termux_mcp_tools, чтобы узнать точные имена и параметры.",
        Risk.DANGEROUS,
        schema(
            Triple("name", "string", "Имя инструмента из termux_mcp_tools"),
            Triple("arguments", "object", "Аргументы инструмента в виде JSON-объекта; если не нужны — пустой объект"),
            required = listOf("name"),
        ),
    ) { a, c ->
        val name = a.str("name").trim()
        val args = a["arguments"]?.jsonObject ?: JsonObject(emptyMap())
        TermuxMcp.callTool(c.settings.termuxMcp, c.context, name, args)
    },
)
