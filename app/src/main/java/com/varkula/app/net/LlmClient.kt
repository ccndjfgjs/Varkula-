package com.varkula.app.net

import android.content.Context
import com.varkula.app.R
import com.varkula.app.i18n.AppLocale
import com.varkula.app.model.Attachment
import com.varkula.app.model.ChatMessage
import com.varkula.app.model.Protocol
import com.varkula.app.model.ProviderConfig
import com.varkula.app.model.ReasoningLevel
import com.varkula.app.model.Role
import com.varkula.app.model.ToolCall
import com.varkula.app.model.newId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.TreeMap
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class LlmException(message: String) : Exception(message)

/** Описание инструмента, которое получает модель. */
data class ToolSpec(val name: String, val description: String, val parameters: JsonObject)

data class LlmReply(
    val text: String,
    val toolCalls: List<ToolCall>,
    val thinking: String? = null,
    val thinkingSignature: String? = null,
)

fun parseJsonObject(s: String): JsonObject =
    try {
        Json.parseToJsonElement(s.ifBlank { "{}" }).jsonObject
    } catch (e: Exception) {
        JsonObject(emptyMap())
    }

/**
 * Клиент к API нейросетей. Один интерфейс для двух протоколов:
 * OpenAI-совместимого (OpenAI, Gemini, OpenRouter, DeepSeek и любые свои шлюзы) и Anthropic (Claude).
 *
 * [encodeImage] возвращает base64 JPEG для изображения вложения.
 */
/** Сколько последних картинок отправляем в одном запросе: полная история с фото и кадрами экрана превышает лимиты API (HTTP 400). */
internal const val MAX_IMAGES_PER_REQUEST = 6

/** Пути картинок, которые войдут в запрос: самые свежие [MAX_IMAGES_PER_REQUEST] из истории. */
internal fun imagesToSend(msgs: List<ChatMessage>): Set<String> =
    msgs.flatMap { m -> m.attachments.filter { it.mime.startsWith("image/") }.map { it.path } }
        .takeLast(MAX_IMAGES_PER_REQUEST).toSet()

class LlmClient(private val encodeImage: (Attachment) -> String, context: Context) {

    /** Локализованный контекст для сообщений об ошибках, которые показываются в чате. */
    private val l10n by lazy { AppLocale.localizedContext(context) }

    private val http = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .build()

    private val jsonType = "application/json; charset=utf-8".toMediaType()

    suspend fun complete(
        p: ProviderConfig,
        system: String,
        messages: List<ChatMessage>,
        tools: List<ToolSpec>,
        reasoning: ReasoningLevel,
        onDelta: (String) -> Unit = {},
        onThinking: (String) -> Unit = {},
    ): LlmReply = withContext(Dispatchers.IO) {
        when (p.protocol) {
            Protocol.OPENAI_COMPATIBLE -> openAi(p, system, messages, tools, reasoning, onDelta, onThinking)
            Protocol.ANTHROPIC -> anthropic(p, system, messages, tools, reasoning, onDelta, onThinking)
        }
    }

    /**
     * Отправляет запрос в режиме потока (SSE) и разбирает ответ по мере поступления.
     * Отмена корутины (кнопка «Остановить») сразу обрывает и HTTP-запрос.
     */
    private suspend fun <T> stream(url: String, headers: Map<String, String>, body: JsonObject, parse: (Sequence<String>) -> T): T {
        val req = Request.Builder().url(url).post(body.toString().toRequestBody(jsonType))
            .header("Accept", "text/event-stream")
        headers.forEach { (k, v) -> req.header(k, v) }
        val call = http.newCall(req.build())
        return suspendCancellableCoroutine { cont ->
            // Кнопка «Остановить» отменяет корутину — OkHttp-запрос обрывается сразу, а не по таймауту.
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (!cont.isActive) return
                    if (call.isCanceled()) {
                        cont.cancel(CancellationException("Запрос остановлен пользователем"))
                    } else {
                        cont.resumeWithException(e)
                    }
                }

                override fun onResponse(call: Call, response: Response) {
                    val result = try {
                        response.use { resp ->
                            if (!resp.isSuccessful) {
                                val text = resp.body?.string().orEmpty()
                                throw LlmException(l10n.getString(R.string.api_error_http, resp.code, shortApiError(text)))
                            }
                            val source = resp.body ?: throw LlmException(l10n.getString(R.string.api_empty_response))
                            source.charStream().buffered().useLines { lines -> parse(lines) }
                        }
                    } catch (e: Exception) {
                        if (cont.isActive) cont.resumeWithException(e)
                        return
                    }
                    if (cont.isActive) cont.resume(result)
                }
            })
        }
    }

    // ---------- OpenAI-совместимый протокол ----------

    private suspend fun openAi(
        p: ProviderConfig,
        system: String,
        msgs: List<ChatMessage>,
        tools: List<ToolSpec>,
        reasoning: ReasoningLevel,
        onDelta: (String) -> Unit,
        onThinking: (String) -> Unit,
    ): LlmReply {
        val sendImages = imagesToSend(msgs)
        val messages = buildJsonArray {
            add(buildJsonObject {
                put("role", "system")
                put("content", system)
            })
            for (m in msgs) {
                when (m.role) {
                    Role.USER -> add(buildJsonObject {
                        put("role", "user")
                        val images = m.attachments.filter { it.mime.startsWith("image/") && it.path in sendImages }
                        if (images.isEmpty()) {
                            put("content", m.text)
                        } else {
                            putJsonArray("content") {
                                add(buildJsonObject {
                                    put("type", "text")
                                    put("text", m.text)
                                })
                                for (img in images) {
                                    add(buildJsonObject {
                                        put("type", "image_url")
                                        putJsonObject("image_url") {
                                            put("url", "data:image/jpeg;base64,${encodeImage(img)}")
                                        }
                                    })
                                }
                            }
                        }
                    })
                    Role.ASSISTANT -> add(buildJsonObject {
                        put("role", "assistant")
                        put("content", m.text)
                        if (m.toolCalls.isNotEmpty()) {
                            putJsonArray("tool_calls") {
                                for (c in m.toolCalls) {
                                    add(buildJsonObject {
                                        put("id", c.id)
                                        put("type", "function")
                                        putJsonObject("function") {
                                            put("name", c.name)
                                            put("arguments", c.arguments)
                                        }
                                    })
                                }
                            }
                        }
                    })
                    Role.TOOL -> add(buildJsonObject {
                        put("role", "tool")
                        put("tool_call_id", m.toolCallId ?: "")
                        put("content", m.text)
                    })
                }
            }
        }

        val body = buildJsonObject {
            put("model", p.model)
            put("stream", true)
            put("messages", messages)
            if (tools.isNotEmpty()) {
                putJsonArray("tools") {
                    for (t in tools) {
                        add(buildJsonObject {
                            put("type", "function")
                            putJsonObject("function") {
                                put("name", t.name)
                                put("description", t.description)
                                put("parameters", t.parameters)
                            }
                        })
                    }
                }
            }
            if (reasoning != ReasoningLevel.OFF) put("reasoning_effort", reasoning.name.lowercase())
        }

        return stream(
            "${p.baseUrl.trimEnd('/')}/chat/completions",
            mapOf("Authorization" to "Bearer ${p.apiKey}"),
            body,
        ) { lines -> accumulateOpenAi(lines, onThinking = onThinking, onDelta = onDelta) }
    }

    // ---------- Anthropic (Claude) ----------

    private suspend fun anthropic(
        p: ProviderConfig,
        system: String,
        msgs: List<ChatMessage>,
        tools: List<ToolSpec>,
        reasoning: ReasoningLevel,
        onDelta: (String) -> Unit,
        onThinking: (String) -> Unit,
    ): LlmReply {
        val budget = when (reasoning) {
            ReasoningLevel.OFF -> 0
            ReasoningLevel.LOW -> 1024
            ReasoningLevel.MEDIUM -> 4000
            ReasoningLevel.HIGH -> 12000
        }

        val sendImages = imagesToSend(msgs)
        // Anthropic ожидает чередование ролей; результаты инструментов группируем в одно сообщение user.
        val turns = mutableListOf<Pair<String, MutableList<JsonElement>>>()
        for (m in msgs) {
            val blocks = mutableListOf<JsonElement>()
            when (m.role) {
                Role.USER -> {
                    for (img in m.attachments.filter { it.mime.startsWith("image/") && it.path in sendImages }) {
                        blocks += buildJsonObject {
                            put("type", "image")
                            putJsonObject("source") {
                                put("type", "base64")
                                put("media_type", "image/jpeg")
                                put("data", encodeImage(img))
                            }
                        }
                    }
                    if (m.text.isNotBlank()) blocks += buildJsonObject {
                        put("type", "text")
                        put("text", m.text)
                    }
                    if (blocks.isNotEmpty()) turns += ("user" to blocks)
                }
                Role.ASSISTANT -> {
                    val th = m.thinking
                    val sig = m.thinkingSignature
                    if (th != null && sig != null) blocks += buildJsonObject {
                        put("type", "thinking")
                        put("thinking", th)
                        put("signature", sig)
                    }
                    if (m.text.isNotBlank()) blocks += buildJsonObject {
                        put("type", "text")
                        put("text", m.text)
                    }
                    for (c in m.toolCalls) {
                        blocks += buildJsonObject {
                            put("type", "tool_use")
                            put("id", c.id)
                            put("name", c.name)
                            put("input", parseJsonObject(c.arguments))
                        }
                    }
                    if (blocks.isNotEmpty()) turns += ("assistant" to blocks)
                }
                Role.TOOL -> {
                    val result = buildJsonObject {
                        put("type", "tool_result")
                        put("tool_use_id", m.toolCallId ?: "")
                        put("content", m.text)
                        put("is_error", m.isError)
                    }
                    val last = turns.lastOrNull()
                    if (last != null && last.first == "user" &&
                        last.second.all { it.jsonObject["type"]?.jsonPrimitive?.content == "tool_result" }
                    ) {
                        last.second += result
                    } else {
                        turns += ("user" to mutableListOf(result))
                    }
                }
            }
        }

        val messages = buildJsonArray {
            for ((role, content) in turns) {
                add(buildJsonObject {
                    put("role", role)
                    put("content", JsonArray(content))
                })
            }
        }

        val body = buildJsonObject {
            put("model", p.model)
            put("stream", true)
            put("max_tokens", if (budget > 0) budget + 4096 else 4096)
            if (budget > 0) {
                putJsonObject("thinking") {
                    put("type", "enabled")
                    put("budget_tokens", budget)
                }
            }
            put("system", system)
            put("messages", messages)
            if (tools.isNotEmpty()) {
                putJsonArray("tools") {
                    for (t in tools) {
                        add(buildJsonObject {
                            put("name", t.name)
                            put("description", t.description)
                            put("input_schema", t.parameters)
                        })
                    }
                }
            }
        }

        return stream(
            "${p.baseUrl.trimEnd('/')}/messages",
            mapOf("x-api-key" to p.apiKey, "anthropic-version" to "2023-06-01"),
            body,
        ) { lines ->
            accumulateAnthropic(
                lines,
                streamError = { l10n.getString(R.string.api_stream_error_anthropic, it) },
                onDelta = onDelta,
                onThinking = onThinking,
            )
        }
    }
}

/** Одно событие Server-Sent Events: имя (если указано) и данные. */
data class SseEvent(val event: String?, val data: String)

/** Разбирает поток SSE: события разделяются пустой строкой. */
internal fun parseSse(lines: Sequence<String>): Sequence<SseEvent> = sequence {
    var event: String? = null
    val data = StringBuilder()
    for (line in lines) {
        when {
            line.isEmpty() -> {
                if (data.isNotEmpty()) {
                    yield(SseEvent(event, data.toString()))
                    data.setLength(0)
                }
                event = null
            }
            line.startsWith("event:") -> event = line.removePrefix("event:").trim()
            line.startsWith("data:") -> {
                if (data.isNotEmpty()) data.append('\n')
                data.append(line.removePrefix("data:").trimStart())
            }
        }
    }
    if (data.isNotEmpty()) yield(SseEvent(event, data.toString()))
}

private class PartialCall {
    var id: String = ""
    var name: String = ""
    val args = StringBuilder()
}

/** Строковое значение JSON-поля или null (не падает, если поле — объект или массив). */
private fun JsonElement?.textOrNull(): String? = (this as? JsonPrimitive)?.contentOrNull

/**
 * Собирает ответ OpenAI-совместимого потока: видимый текст отдаётся через onDelta,
 * рассуждения (reasoning_content / reasoning / thinking и текст внутри ...) — через onThinking,
 * вызовы инструментов — по частям.
 */
internal fun accumulateOpenAi(
    lines: Sequence<String>,
    onThinking: (String) -> Unit = {},
    onDelta: (String) -> Unit,
): LlmReply {
    val text = StringBuilder()
    val reasoning = StringBuilder()
    val splitter = ThinkSplitter(
        onAnswer = { piece ->
            if (piece.isNotEmpty()) {
                text.append(piece)
                onDelta(piece)
            }
        },
        onThinking = { piece ->
            if (piece.isNotEmpty()) {
                reasoning.append(piece)
                onThinking(piece)
            }
        },
    )
    val partial = TreeMap<Int, PartialCall>()
    for (ev in parseSse(lines)) {
        if (ev.data == "[DONE]") break
        val chunk = runCatching { Json.parseToJsonElement(ev.data).jsonObject }.getOrNull() ?: continue
        val delta = chunk["choices"]?.jsonArray?.firstOrNull()?.jsonObject?.get("delta")?.jsonObject ?: continue
        val reasoningPiece = delta["reasoning_content"].textOrNull()
            ?: delta["reasoning"].textOrNull()
            ?: delta["thinking"].textOrNull()
        if (!reasoningPiece.isNullOrEmpty()) {
            reasoning.append(reasoningPiece)
            onThinking(reasoningPiece)
        }
        val piece = delta["content"].textOrNull()
        if (!piece.isNullOrEmpty()) splitter.feed(piece)
        delta["tool_calls"]?.jsonArray?.forEach { el ->
            val o = el.jsonObject
            val p = partial.getOrPut(o["index"]?.jsonPrimitive?.intOrNull ?: 0) { PartialCall() }
            o["id"]?.jsonPrimitive?.contentOrNull?.let { p.id = it }
            o["function"]?.jsonObject?.let { f ->
                f["name"]?.jsonPrimitive?.contentOrNull?.let { p.name = it }
                f["arguments"]?.jsonPrimitive?.contentOrNull?.let { p.args.append(it) }
            }
        }
    }
    splitter.finish()
    val calls = partial.values.map { ToolCall(it.id.ifBlank { newId() }, it.name, it.args.toString().ifBlank { "{}" }) }
    return LlmReply(text.toString(), calls, reasoning.toString().takeIf { it.isNotBlank() })
}

private class AnthropicBlock(val type: String, val id: String, val name: String) {
    val text = StringBuilder()
    val json = StringBuilder()
    val thinking = StringBuilder()
    var signature: String? = null
}

/** Собирает ответ Anthropic-потока: текст отдаётся через onDelta, блоки инструментов и размышления — целиком. */
internal fun accumulateAnthropic(
    lines: Sequence<String>,
    streamError: (String) -> String = { "Ошибка потока Anthropic: $it" },
    onThinking: (String) -> Unit = {},
    onDelta: (String) -> Unit,
): LlmReply {
    val blocks = TreeMap<Int, AnthropicBlock>()
    val text = StringBuilder()
    for (ev in parseSse(lines)) {
        val o = runCatching { Json.parseToJsonElement(ev.data).jsonObject }.getOrNull() ?: continue
        val index = o["index"]?.jsonPrimitive?.intOrNull ?: 0
        when (o["type"]?.jsonPrimitive?.contentOrNull) {
            "content_block_start" -> {
                val cb = o["content_block"]?.jsonObject ?: continue
                blocks[index] = AnthropicBlock(
                    type = cb["type"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    id = cb["id"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    name = cb["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                )
            }
            "content_block_delta" -> {
                val d = o["delta"]?.jsonObject ?: continue
                val b = blocks.getOrPut(index) { AnthropicBlock("", "", "") }
                when (d["type"]?.jsonPrimitive?.contentOrNull) {
                    "text_delta" -> d["text"]?.jsonPrimitive?.contentOrNull?.let {
                        b.text.append(it)
                        text.append(it)
                        onDelta(it)
                    }
                    "input_json_delta" -> d["partial_json"]?.jsonPrimitive?.contentOrNull?.let { b.json.append(it) }
                    "thinking_delta" -> d["thinking"]?.jsonPrimitive?.contentOrNull?.let {
                        b.thinking.append(it)
                        onThinking(it)
                    }
                    "signature_delta" -> d["signature"]?.jsonPrimitive?.contentOrNull?.let { b.signature = it }
                }
            }
            "error" -> throw LlmException(streamError(ev.data.take(600)))
        }
    }
    var thinking: String? = null
    var signature: String? = null
    val calls = mutableListOf<ToolCall>()
    for (b in blocks.values) {
        when (b.type) {
            "thinking" -> {
                thinking = b.thinking.toString()
                signature = b.signature
            }
            "tool_use" -> calls += ToolCall(b.id, b.name, b.json.toString().ifBlank { "{}" })
        }
    }
    return LlmReply(text.toString(), calls, thinking, signature)
}
