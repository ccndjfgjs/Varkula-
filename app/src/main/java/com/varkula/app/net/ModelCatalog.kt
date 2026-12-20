package com.varkula.app.net

import com.varkula.app.model.Protocol
import com.varkula.app.model.ProviderConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

private val catalogHttp = OkHttpClient.Builder()
    .connectTimeout(15, TimeUnit.SECONDS)
    .readTimeout(30, TimeUnit.SECONDS)
    .build()

/**
 * Список моделей, доступных по ключу провайдера: GET {baseUrl}/models.
 * Для OpenAI-совместимых API (включая Gemini и OpenRouter) и для Anthropic формат ответа одинаковый: { "data": [ { "id": ... } ] }.
 */
suspend fun fetchModels(p: ProviderConfig): List<String> = withContext(Dispatchers.IO) {
    val base = p.baseUrl.trim().trimEnd('/')
    val req = Request.Builder().url("$base/models").get().header("Accept", "application/json")
    when (p.protocol) {
        Protocol.OPENAI_COMPATIBLE -> req.header("Authorization", "Bearer ${p.apiKey.trim()}")
        Protocol.ANTHROPIC -> req.header("x-api-key", p.apiKey.trim()).header("anthropic-version", "2023-06-01")
    }
    catalogHttp.newCall(req.build()).execute().use { resp ->
        val text = resp.body?.string().orEmpty()
        if (!resp.isSuccessful) throw LlmException("Не удалось загрузить модели (HTTP ${resp.code}): ${text.take(300)}")
        parseModelIds(text)
    }
}

/** Достаёт id моделей из ответа вида { "data": [ { "id": "..." } ] }; префикс «models/» (Gemini) убирается. */
internal fun parseModelIds(json: String): List<String> {
    val root = Json.parseToJsonElement(json).jsonObject
    val data = root["data"]?.jsonArray ?: throw LlmException("Неожиданный ответ сервера со списком моделей")
    return data.mapNotNull { el ->
        el.jsonObject["id"]?.jsonPrimitive?.contentOrNull?.removePrefix("models/")?.takeIf { it.isNotBlank() }
    }.distinct().sorted()
}
