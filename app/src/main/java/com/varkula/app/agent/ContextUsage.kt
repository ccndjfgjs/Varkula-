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

/** Лимит по умолчанию, если ни провайдер, ни справочник модель не узнали. */
const val FALLBACK_CONTEXT_LIMIT = 128_000

private data class ModelLimitRule(val pattern: Regex, val limit: Int)

private fun rule(pattern: String, limit: Int) = ModelLimitRule(Regex(pattern), limit)

/**
 * Справочник лимитов контекстного окна по названию модели. Правила идут от частного к общему:
 * первое совпадение побеждает. Значения — типовые для семейства; лимит, который сообщил
 * провайдер в /models, и ручная правка в настройках всегда важнее справочника.
 */
private val MODEL_LIMIT_RULES = listOf(
    // Явная пометка окна в имени: «...-1m», «...[1m]», «..._1m».
    rule("""(?:^|[-_/\[(])1m(?:$|[-_/\]])""", 1_000_000),
    // Anthropic Claude.
    rule("""claude-(?:2|instant)""", 100_000),
    rule("""claude""", 200_000),
    // Google Gemini.
    rule("""gemini-1\.5-pro""", 2_000_000),
    rule("""gemini""", 1_000_000),
    // OpenAI.
    rule("""gpt-4\.1""", 1_000_000),
    rule("""gpt-[5-9]""", 400_000),
    rule("""gpt-4o|gpt-4-turbo|gpt-4-vision""", 128_000),
    rule("""gpt-4(?:-|$)""", 8_192),
    rule("""gpt-3\.5""", 16_384),
    rule("""(?:^|/)o[134](?:-|$|pro|mini|high|low)""", 200_000),
    // DeepSeek.
    rule("""deepseek-v4""", 400_000),
    rule("""deepseek""", 128_000),
    // Qwen.
    rule("""qwen|qwq""", 131_072),
    // xAI Grok.
    rule("""grok""", 131_072),
    // Moonshot Kimi.
    rule("""kimi|moonshot""", 256_000),
    // Zhipu GLM: старшие версии шире, старые — 128k.
    rule("""glm-(?:4\.[6-9]|[5-9])""", 200_000),
    rule("""glm""", 128_000),
    // MiniMax.
    rule("""minimax""", 200_000),
    // Meta Llama.
    rule("""llama-?2""", 4_096),
    rule("""llama""", 131_072),
    // Mistral.
    rule("""mixtral""", 32_768),
    rule("""mistral|magistral|devstral|ministral|codestral""", 128_000),
    // Google Gemma.
    rule("""gemma-?2""", 8_192),
    rule("""gemma""", 128_000),
    // Microsoft Phi.
    rule("""phi""", 128_000),
    // Cohere Command.
    rule("""command-a""", 256_000),
    rule("""command-r|command""", 128_000),
    // NVIDIA Nemotron.
    rule("""nemotron-3""", 1_000_000),
    rule("""nemotron""", 128_000),
    // Inception Mercury.
    rule("""mercury""", 128_000),
)

/** Приводит id модели к виду для сравнения: регистр, префикс «models/», служебные суффиксы вроде «:free». */
internal fun normalizeModelId(model: String): String {
    var s = model.trim().lowercase().removePrefix("models/")
    val colon = s.lastIndexOf(':')
    if (colon > 0) {
        val suffix = s.substring(colon + 1)
        if (suffix == "free" || suffix == "nitro" || suffix == "beta" || suffix == "latest" || suffix == "extended") {
            s = s.substring(0, colon)
        }
    }
    return s
}

/** Лимит из встроенного справочника; null — модель незнакома. */
fun knownModelLimit(model: String): Int? {
    val clean = normalizeModelId(model)
    if (clean.isEmpty()) return null
    return MODEL_LIMIT_RULES.firstOrNull { it.pattern.containsMatchIn(clean) }?.limit
}

/**
 * Лимит, который провайдер сообщил в /models: точное совпадение id, затем без учёта регистра
 * и служебных суффиксов, затем по имени после «/» (например, «openai/gpt-4o» ↔ «gpt-4o»).
 */
fun lookupLearnedLimit(model: String, learned: Map<String, Int>): Int? {
    if (model.isBlank() || learned.isEmpty()) return null
    val raw = model.trim()
    learned[raw]?.takeIf { it > 0 }?.let { return it }
    learned.entries.firstOrNull { it.key.equals(raw, ignoreCase = true) && it.value > 0 }?.let { return it.value }
    val norm = normalizeModelId(raw)
    learned.entries.firstOrNull { normalizeModelId(it.key) == norm && it.value > 0 }?.let { return it.value }
    val tail = norm.substringAfterLast('/')
    if (tail.isNotEmpty() && tail != norm) {
        learned.entries.firstOrNull { normalizeModelId(it.key).substringAfterLast('/') == tail && it.value > 0 }
            ?.let { return it.value }
    }
    return null
}

/** Справочный лимит по названию модели (для незнакомых — [FALLBACK_CONTEXT_LIMIT]). */
fun defaultContextLimit(model: String): Int = knownModelLimit(model) ?: FALLBACK_CONTEXT_LIMIT

/**
 * Лимит контекстного окна. Порядок старшинства:
 * 1) ручная правка в настройках ([override] > 0);
 * 2) лимит, который сообщил провайдер ([learned]);
 * 3) встроенный справочник по названию модели;
 * 4) для Anthropic без опознанной модели — 200k, иначе 128k.
 */
fun resolveContextLimit(
    model: String?,
    override: Int,
    learned: Map<String, Int> = emptyMap(),
    protocol: Protocol? = null,
): Int {
    if (override > 0) return override
    lookupLearnedLimit(model.orEmpty(), learned)?.let { return it }
    knownModelLimit(model.orEmpty())?.let { return it }
    if (protocol == Protocol.ANTHROPIC) return 200_000
    return FALLBACK_CONTEXT_LIMIT
}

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
        limit = resolveContextLimit(
            model = provider?.model,
            override = s.settings.contextLimitOverride,
            learned = provider?.modelLimits.orEmpty(),
            protocol = protocol,
        ),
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
