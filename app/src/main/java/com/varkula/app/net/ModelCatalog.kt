package com.varkula.app.net

import android.content.Context
import com.varkula.app.R
import com.varkula.app.i18n.AppLocale
import com.varkula.app.model.Protocol
import com.varkula.app.model.ProviderConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

private val catalogHttp = OkHttpClient.Builder()
    .connectTimeout(15, TimeUnit.SECONDS)
    .readTimeout(30, TimeUnit.SECONDS)
    .build()

/** Каталог моделей провайдера: id и лимиты контекста, которые он сообщил (если сообщил). */
data class ModelCatalog(
    val models: List<String>,
    /** id модели → лимит контекста в токенах; только модели, для которых провайдер дал число. */
    val limits: Map<String, Int> = emptyMap(),
)

/**
 * Список моделей, доступных по ключу провайдера: GET {baseUrl}/models.
 * Для OpenAI-совместимых API (включая Gemini и OpenRouter) и для Anthropic формат ответа одинаковый:
 * { "data": [ { "id": ..., ... } ] }. Вместе с id разбираются лимиты контекста, если они есть.
 */
suspend fun fetchModelCatalog(p: ProviderConfig, context: Context): ModelCatalog = withContext(Dispatchers.IO) {
    val l10n = AppLocale.localizedContext(context)
    val base = p.baseUrl.trim().trimEnd('/')
    val req = Request.Builder().url("$base/models").get().header("Accept", "application/json")
    when (p.protocol) {
        Protocol.OPENAI_COMPATIBLE -> req.header("Authorization", "Bearer ${p.apiKey.trim()}")
        Protocol.ANTHROPIC -> req.header("x-api-key", p.apiKey.trim()).header("anthropic-version", "2023-06-01")
    }
    catalogHttp.newCall(req.build()).execute().use { resp ->
        val text = resp.body?.string().orEmpty()
        if (!resp.isSuccessful) throw LlmException(l10n.getString(R.string.models_load_http, resp.code, shortApiError(text, p.apiKey.trim())))
        parseModelCatalog(text, l10n.getString(R.string.models_bad_response))
    }
}

/** Короткое сообщение из JSON-ошибки API вместо сырого многострочного ответа; ключ маскируется. */
internal fun shortApiError(text: String, apiKey: String = ""): String {
    val flat = text.replace(Regex("\\s+"), " ").trim()
    val msg = Regex("\"(?:message|detail|error_message|msg)\"\\s*:\\s*\"([^\"]{1,240})\"")
        .find(flat)?.groupValues?.get(1) ?: flat
    val masked = if (apiKey.length >= 4) msg.replace(apiKey, "***") else msg
    return masked.take(180)
}

/** Только список id (совместимость со старыми вызовами). */
suspend fun fetchModels(p: ProviderConfig, context: Context): List<String> = fetchModelCatalog(p, context).models

/**
 * Поля ответа /models, в которых провайдеры и шлюзы сообщают размер контекстного окна.
 * Поля вывода (`max_tokens`, `max_completion_tokens`, `max_output_tokens`, ...) сюда не входят:
 * их нельзя путать с лимитом контекста.
 */
private val CONTEXT_LIMIT_KEYS = listOf(
    "context_length",
    "context_window",
    "max_context_length",
    "max_context_tokens",
    "max_context_window",
    "context_tokens",
    "context_size",
    "model_max_length",
    "max_sequence_length",
    "max_model_len",
    "max_model_length",
    "max_input_tokens",
    "max_input",
    "input_token_limit",
    "inputtokenlimit",
    "max_prompt_tokens",
    "prompt_token_limit",
    "max_total_tokens",
    "total_tokens_limit",
    "ctx_size",
    "ctx_len",
    "n_ctx",
    "context",
)

/** Разумные границы: от 1 тыс. токенов до 100 млн — что вне их, считаем ошибкой/мусором. */
private const val MIN_CONTEXT_LIMIT = 1_024L
private const val MAX_CONTEXT_LIMIT = 100_000_000L

/** Достаёт id и лимиты контекста из ответа вида { "data": [ { "id": "..." } ] }; префикс «models/» (Gemini) убирается. */
internal fun parseModelCatalog(
    json: String,
    badResponse: String = "Неожиданный ответ сервера со списком моделей",
): ModelCatalog {
    val root = Json.parseToJsonElement(json).jsonObject
    val data = root["data"]?.jsonArray ?: throw LlmException(badResponse)
    val ids = linkedSetOf<String>()
    val limits = linkedMapOf<String, Int>()
    for (el in data) {
        val obj = runCatching { el.jsonObject }.getOrNull() ?: continue
        val id = (obj["id"] as? JsonPrimitive)?.contentOrNull?.removePrefix("models/")?.takeIf { it.isNotBlank() }
            ?: continue
        ids += id
        if (id !in limits) findContextLimit(obj)?.let { limits[id] = it }
    }
    return ModelCatalog(ids.sorted(), limits)
}

/** Достаёт только id моделей (прежняя функция). */
internal fun parseModelIds(json: String, badResponse: String = "Неожиданный ответ сервера со списком моделей"): List<String> =
    parseModelCatalog(json, badResponse).models

/**
 * Ищет лимит контекста в объекте модели: сначала известные поля на верхнем уровне в порядке
 * [CONTEXT_LIMIT_KEYS], затем вложенные объекты (например, `top_provider.context_length`
 * или `limits.context`) на глубину до 3 уровней.
 */
private fun findContextLimit(obj: JsonObject, depth: Int = 0): Int? {
    for (key in CONTEXT_LIMIT_KEYS) {
        val value = obj.entries.firstOrNull { it.key.equals(key, ignoreCase = true) }?.value ?: continue
        limitFromJson(value)?.let { return it }
    }
    if (depth >= 3) return null
    for ((key, value) in obj) {
        if (key.equals("data", ignoreCase = true)) continue
        when (value) {
            is JsonObject -> findContextLimit(value, depth + 1)?.let { return it }
            is JsonArray -> for (item in value) {
                if (item is JsonObject) findContextLimit(item, depth + 1)?.let { return it }
            }
            else -> Unit
        }
    }
    return null
}

/** Число токенов из JSON-значения (число или строка с числом) в разумных границах; иначе null. */
private fun limitFromJson(el: JsonElement): Int? {
    val p = el as? JsonPrimitive ?: return null
    val n = p.longOrNull
        ?: p.doubleOrNull?.toLong()
        ?: p.contentOrNull?.trim()?.toLongOrNull()
        ?: return null
    if (n < MIN_CONTEXT_LIMIT || n > MAX_CONTEXT_LIMIT) return null
    return n.toInt()
}
