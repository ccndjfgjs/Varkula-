package com.varkula.app.ui

import com.varkula.app.net.parseJsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** Вид понятного значения действия — ключ для подписи на языке интерфейса. */
enum class ArgKey { FILE, FILE_SIZE, FOLDER, QUERY, URL, ELEMENT, FIELD, TEXT, NAME, BASE, FACT, DESCRIPTION }

/** Одно понятное значение действия: без сырого JSON и имён полей. */
data class ActionArg(val key: ArgKey, val value: String, val extra: String? = null)

/** Общий статус группы действий: идёт работа — «выполняется», иначе ошибка, если была, иначе готово. */
fun groupState(calls: List<ActionEntry>): ActionState = when {
    calls.any { it.state == ActionState.RUNNING } -> ActionState.RUNNING
    calls.any { it.state == ActionState.ERROR } -> ActionState.ERROR
    else -> ActionState.DONE
}

private const val MAX_ARG_TEXT = 80

/**
 * Понятное описание действия для раскрытого блока: что именно делается или сделано.
 * Сырые аргументы (JSON) не возвращаются — только осмысленные значения:
 * адрес, путь, запрос, элемент страницы и т.п. Для неизвестного инструмента — пусто.
 */
fun actionArgs(name: String, arguments: String): List<ActionArg> {
    val o = parseJsonObject(arguments)
    fun str(key: String): String? = (o[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
    fun cut(s: String): String = if (s.length > MAX_ARG_TEXT) s.take(MAX_ARG_TEXT).trimEnd() + "…" else s

    return when (name) {
        "list_files" -> listOfNotNull(str("path")?.let { ActionArg(ArgKey.FOLDER, it) })
        "read_file", "delete_file" -> listOfNotNull(str("path")?.let { ActionArg(ArgKey.FILE, it) })
        "write_file" -> listOfNotNull(
            str("path")?.let { path ->
                val size = (o["content"] as? JsonPrimitive)?.contentOrNull?.length?.toString()
                ActionArg(ArgKey.FILE_SIZE, path, size)
            },
        )

        "memory_search", "web_search" -> listOfNotNull(str("query")?.let { ActionArg(ArgKey.QUERY, it) })
        "memory_add" -> listOfNotNull(
            str("fact")?.let { ActionArg(ArgKey.FACT, cut(it)) },
        )

        "skill_create" -> listOfNotNull(
            str("name")?.let { ActionArg(ArgKey.NAME, cut(it)) },
            str("description")?.let { ActionArg(ArgKey.DESCRIPTION, cut(it)) },
        )

        "theme_propose" -> listOfNotNull(
            str("name")?.let { ActionArg(ArgKey.NAME, cut(it)) },
            str("description")?.let { ActionArg(ArgKey.DESCRIPTION, cut(it)) },
        )

        "web_fetch", "open_url", "browser_open" -> listOfNotNull(str("url")?.let { ActionArg(ArgKey.URL, it) })
        "browser_click" -> listOfNotNull(str("selector")?.let { ActionArg(ArgKey.ELEMENT, it) })
        "browser_type" -> listOfNotNull(
            str("selector")?.let { ActionArg(ArgKey.FIELD, it) },
            str("text")?.let { ActionArg(ArgKey.TEXT, cut(it)) },
        )

        // browser_read и всё остальное — без описания, но и без сырых аргументов.
        else -> emptyList()
    }
}
