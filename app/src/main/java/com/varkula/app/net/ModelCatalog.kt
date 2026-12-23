package com.varkula.app.net

import android.content.Context
import com.varkula.app.R
import com.varkula.app.i18n.AppLocale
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
suspend fun fetchModels(p: ProviderConfig, context: Context): List<String> = withContext(Dispatchers.IO) {
    val l10n = AppLocale.localizedContext(context)
    val base = p.baseUrl.trim().trimEnd('/')
    val req = Request.Builder().url("$base/models").get().header("Accept", "application/json")
    when (p.protocol) {
        Protocol.OPENAI_COMPATIBLE -> req.header("Authorization", "Bearer ${p.apiKey.trim()}")
        Protocol.ANTHROPIC -> req.header("x-api-key", p.apiKey.trim()).header("anthropic-version", "2023-06-01")
    }
    catalogHttp.newCall(req.build()).execute().use { resp ->
        val text = resp.body?.string().orEmpty()
        if (!resp.isSuccessful) throw LlmException(l10n.getString(R.string.models_load_http, resp.code, text.take(300)))
        parseModelIds(text, l10n.getString(R.string.models_bad_response))
    }
}

/** Достаёт id моделей из ответа вида { "data": [ { "id": "..." } ] }; префикс «models/» (Gemini) убирается. */
internal fun parseModelIds(json: String, badResponse: String = "Неожиданный ответ сервера со списком моделей"): List<String> {
    val root = Json.parseToJsonElement(json).jsonObject
    val data = root["data"]?.jsonArray ?: throw LlmException(badResponse)
    return data.mapNotNull { el ->
        el.jsonObject["id"]?.jsonPrimitive?.contentOrNull?.removePrefix("models/")?.takeIf { it.isNotBlank() }
    }.distinct().sorted()
}
