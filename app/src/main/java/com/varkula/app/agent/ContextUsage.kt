package com.varkula.app.agent

import com.varkula.app.model.AppState
import com.varkula.app.model.Chat
import com.varkula.app.model.Protocol
import com.varkula.app.model.Role
import com.varkula.app.net.ToolSpec
import com.varkula.app.net.imagesToSend
import kotlin.math.ceil

/** Из чего состоит контекст запроса к модели — для плиток и списка «Сессия». */
enum class ContextKind { SYSTEM, TOOLS, USER, ASSISTANT, TOOL_RESULTS, THINKING, ATTACHMENTS }

/** Размер одной части контекста в токенах (оценка). */
data class ContextSlice(val kind: ContextKind, val tokens: Int)

/** Снимок занятого контекста: части, итог и лимит контекстного окна модели. */
data class ContextSnapshot(
    val slices: List<ContextSlice>,
    val total: Int,
    val limit: Int,
) {
    /** Сколько процентов лимита занято (может быть больше 100, если контекст переполнен). */
    val percent: Int get() = if (limit > 0) (total * 100.0 / limit).toInt() else 0
}

/** Сколько токенов примерно занимает картинка-вложение в запросе (base64-картинка среднего размера). */
internal const val IMAGE_TOKENS = 1_000

/** Сколько последних запросов хранить в истории «Добавлено со временем». */
const val CONTEXT_HISTORY_LIMIT = 100

/**
 * Оценка числа токенов по тексту. Точного токенизатора под каждую модель в приложении нет,
 * поэтому берём осторожный запас: латиница/цифры/пробелы ≈ 4 символа на токен,
 * кириллица и прочие не-ASCII ≈ 2 символа на токен. Оценка намеренно чуть завышена.
 */
fun estimateTokens(text: String): Int {
    if (text.isEmpty()) return 0
    var ascii = 0
    var nonAscii = 0
    for (c in text) {
        if (c.code < 128) ascii++ else nonAscii++
    }
    return ceil(ascii / 4.0 + nonAscii / 2.0).toInt()
}

/** Оценка токенов описаний всех инструментов (то, что уходит в поле tools запроса). */
fun estimateToolsTokens(tools: List<ToolSpec>): Int =
    tools.sumOf { t ->
        estimateTokens(t.name) + estimateTokens(t.description) + estimateTokens(t.parameters.toString())
    }

/**
 * Справочник лимитов контекстного окна по названию модели. Значения приблизительные:
 * для незнакомых моделей — 128k; точное значение человек всегда может задать вручную в настройках.
 */
fun defaultContextLimit(model: String): Int {
    val m = model.lowercase()
    return when {
        m.contains("gemini") -> 1_000_000
        m.contains("claude") -> 200_000
        m.contains("deepseek-v4") -> 400_000
        m.contains("deepseek") -> 128_000
        m.contains("qwen") -> 131_072
        m.contains("gpt-4.1") || m.contains("gpt-5") -> 400_000
        m.contains("gpt-4o") -> 128_000
        m.contains("grok") -> 131_072
        m.contains("1m") -> 1_000_000
        else -> 128_000
    }
}

/** Лимит для кольца: ручная правка важнее справочника; 0 или пусто — автоматически. */
fun resolveContextLimit(model: String?, override: Int): Int =
    if (override > 0) override else defaultContextLimit(model.orEmpty())

/**
 * Считает, из чего складывается следующий запрос к модели для этого чата:
 * системный промпт, описания инструментов, сообщения пользователя, ответы, результаты действий,
 * размышления (только у Anthropic — у OpenAI-совместимых они в историю не отправляются) и картинки.
 */
fun buildContextSnapshot(s: AppState, chat: Chat?, tools: List<ToolSpec>): ContextSnapshot {
    val c = chat ?: Chat()
    val project = c.projectId?.let { id -> s.projects.firstOrNull { it.id == id } }
    val provider = s.providers.firstOrNull { it.id == s.settings.activeProviderId } ?: s.providers.firstOrNull()
    val protocol = provider?.protocol ?: Protocol.OPENAI_COMPATIBLE
    val system = buildSystemPrompt(s, project, c)
    val msgs = c.messages.drop(c.contextFromIndex.coerceAtMost(c.messages.size))
    val sendImages = imagesToSend(msgs)
    var user = 0
    var assistant = 0
    var toolResults = 0
    var thinking = 0
    var attachments = 0
    for (m in msgs) {
        when (m.role) {
            Role.USER -> {
                user += estimateTokens(m.text)
                for (a in m.attachments) {
                    if (a.mime.startsWith("image/") && a.path in sendImages) attachments += IMAGE_TOKENS
                }
            }
            Role.ASSISTANT -> {
                assistant += estimateTokens(m.text)
                m.toolCalls.forEach { tc ->
                    assistant += estimateTokens(tc.name) + estimateTokens(tc.arguments)
                }
                val th = m.thinking
                if (protocol == Protocol.ANTHROPIC && !th.isNullOrBlank()) thinking += estimateTokens(th)
            }
            Role.TOOL -> toolResults += estimateTokens(m.text)
        }
    }
    val slices = listOf(
        ContextSlice(ContextKind.SYSTEM, estimateTokens(system)),
        ContextSlice(ContextKind.TOOLS, estimateToolsTokens(tools)),
        ContextSlice(ContextKind.USER, user),
        ContextSlice(ContextKind.ASSISTANT, assistant),
        ContextSlice(ContextKind.TOOL_RESULTS, toolResults),
        ContextSlice(ContextKind.THINKING, thinking),
        ContextSlice(ContextKind.ATTACHMENTS, attachments),
    )
    val total = slices.sumOf { it.tokens }
    return ContextSnapshot(
        slices = slices,
        total = total,
        limit = resolveContextLimit(provider?.model, s.settings.contextLimitOverride),
    )
}

/** Точки графика «Добавлено со временем»: последние запросы и максимальный прирост между соседними. */
data class ContextGrowth(val points: List<Int>, val peakDelta: Int)

fun contextGrowth(history: List<Int>, limit: Int = 40): ContextGrowth {
    val points = history.takeLast(limit)
    var peak = 0
    points.forEachIndexed { i, v ->
        val prev = if (i == 0) 0 else points[i - 1]
        val delta = v - prev
        if (delta > peak) peak = delta
    }
    return ContextGrowth(points, peak)
}

/** Короткая запись токенов для кольца и подписей: 950 → «950», 189400 → «189k», 1200000 → «1.2M». */
fun formatTokenCount(tokens: Int): String {
    if (tokens < 1000) return tokens.toString()
    if (tokens < 1_000_000) {
        val k = Math.round(tokens / 1000.0).toInt()
        if (k < 1000) return "${k}k"
    }
    val m = tokens / 1_000_000.0
    val rounded = Math.round(m * 10) / 10.0
    val s = if (rounded % 1.0 == 0.0) rounded.toInt().toString() else rounded.toString()
    return "${s}M"
}

/** Полная запись токенов с пробелами между разрядами: 189400 → «189 400». */
fun formatExactTokens(tokens: Int): String =
    tokens.toString().reversed().chunked(3).joinToString(" ").reversed()
