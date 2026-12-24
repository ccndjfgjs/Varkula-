package com.varkula.app.ui

import com.varkula.app.model.ChatMessage
import com.varkula.app.model.Role
import com.varkula.app.model.ToolCall

/** Статус одного действия в блоке: идёт прямо сейчас, завершилось успешно или с ошибкой. */
enum class ActionState { RUNNING, DONE, ERROR }

/** Вызов инструмента и его результат (если уже есть). */
data class ActionEntry(val call: ToolCall, val result: ChatMessage?) {
    val state: ActionState
        get() = when {
            result == null -> ActionState.RUNNING
            result.isError -> ActionState.ERROR
            else -> ActionState.DONE
        }
}

/** Элемент ленты чата: сообщение пользователя, ответ ассистента или сводка действий. */
sealed interface FeedItem {
    /** Индекс первого исходного сообщения, из которого собран элемент. */
    val firstIndex: Int

    /** Индекс последнего исходного сообщения, из которого собран элемент. */
    val lastIndex: Int

    data class User(val message: ChatMessage, override val firstIndex: Int) : FeedItem {
        override val lastIndex: Int get() = firstIndex
    }

    data class Answer(val message: ChatMessage, override val firstIndex: Int) : FeedItem {
        override val lastIndex: Int get() = firstIndex
    }

    data class Actions(
        val calls: List<ActionEntry>,
        override val firstIndex: Int,
        override val lastIndex: Int,
        /** Размышления модели перед вызовом действий (если были) — показываются свёрнутым блоком. */
        val thinking: String? = null,
    ) : FeedItem
}

/**
 * Собирает ленту чата: ответы показываются отдельно от действий, а вызовы инструментов
 * склеиваются с результатами в один блок. Промежуточный текст шага с вызовами в ответ не попадает,
 * сырые результаты инструментов отдельными элементами не выводятся.
 */
fun buildFeed(messages: List<ChatMessage>): List<FeedItem> {
    val out = mutableListOf<FeedItem>()
    var i = 0
    while (i < messages.size) {
        val m = messages[i]
        when (m.role) {
            Role.USER -> {
                out += FeedItem.User(m, i)
                i++
            }

            Role.ASSISTANT -> {
                if (m.toolCalls.isEmpty()) {
                    out += FeedItem.Answer(m, i)
                    i++
                } else {
                    val ids = m.toolCalls.map { it.id }.toSet()
                    val results = mutableMapOf<String, ChatMessage>()
                    var j = i + 1
                    while (j < messages.size && messages[j].role == Role.TOOL) {
                        val r = messages[j]
                        val cid = r.toolCallId
                        if (cid != null && cid in ids && cid !in results) results[cid] = r
                        j++
                    }
                    out += FeedItem.Actions(
                        calls = m.toolCalls.map { ActionEntry(it, results[it.id]) },
                        firstIndex = i,
                        lastIndex = (j - 1).coerceAtLeast(i),
                        thinking = m.thinking?.takeIf { it.isNotBlank() },
                    )
                    i = j
                }
            }

            // Результат инструмента живёт только внутри блока своего вызова.
            Role.TOOL -> i++
        }
    }
    return out
}
