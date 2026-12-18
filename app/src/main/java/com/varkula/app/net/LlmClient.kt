package com.varkula.app.net

import com.varkula.app.model.Attachment
import com.varkula.app.model.ChatMessage
import com.varkula.app.model.Protocol
import com.varkula.app.model.ProviderConfig
import com.varkula.app.model.ReasoningLevel
import com.varkula.app.model.Role
import com.varkula.app.model.ToolCall
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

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
class LlmClient(private val encodeImage: (Attachment) -> String) {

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
    ): LlmReply = withContext(Dispatchers.IO) {
        when (p.protocol) {
            Protocol.OPENAI_COMPATIBLE -> openAi(p, system, messages, tools, reasoning)
            Protocol.ANTHROPIC -> anthropic(p, system, messages, tools, reasoning)
        }
    }

    private fun post(url: String, headers: Map<String, String>, body: JsonObject): JsonObject {
        val req = Request.Builder().url(url).post(body.toString().toRequestBody(jsonType))
        headers.forEach { (k, v) -> req.header(k, v) }
        http.newCall(req.build()).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw LlmException("Ошибка API (HTTP ${resp.code}): ${text.take(600)}")
            return Json.parseToJsonElement(text).jsonObject
        }
    }

    // ---------- OpenAI-совместимый протокол ----------

    private fun openAi(
        p: ProviderConfig,
        system: String,
        msgs: List<ChatMessage>,
        tools: List<ToolSpec>,
        reasoning: ReasoningLevel,
    ): LlmReply {
        val messages = buildJsonArray {
            add(buildJsonObject {
                put("role", "system")
                put("content", system)
            })
            for (m in msgs) {
                when (m.role) {
                    Role.USER -> add(buildJsonObject {
                        put("role", "user")
                        val images = m.attachments.filter { it.mime.startsWith("image/") }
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

        val res = post(
            "${p.baseUrl.trimEnd('/')}/chat/completions",
            mapOf("Authorization" to "Bearer ${p.apiKey}"),
            body,
        )
        val msg = res["choices"]!!.jsonArray[0].jsonObject["message"]!!.jsonObject
        val text = (msg["content"]?.jsonPrimitive?.content).orEmpty()
        val calls = (msg["tool_calls"]?.jsonArray?.map { el ->
            val o = el.jsonObject
            val f = o["function"]!!.jsonObject
            ToolCall(
                id = o["id"]!!.jsonPrimitive.content,
                name = f["name"]!!.jsonPrimitive.content,
                arguments = (f["arguments"]?.jsonPrimitive?.content).orEmpty(),
            )
        }).orEmpty()
        return LlmReply(text, calls)
    }

    // ---------- Anthropic (Claude) ----------

    private fun anthropic(
        p: ProviderConfig,
        system: String,
        msgs: List<ChatMessage>,
        tools: List<ToolSpec>,
        reasoning: ReasoningLevel,
    ): LlmReply {
        val budget = when (reasoning) {
            ReasoningLevel.OFF -> 0
            ReasoningLevel.LOW -> 1024
            ReasoningLevel.MEDIUM -> 4000
            ReasoningLevel.HIGH -> 12000
        }

        // Anthropic ожидает чередование ролей; результаты инструментов группируем в одно сообщение user.
        val turns = mutableListOf<Pair<String, MutableList<JsonElement>>>()
        for (m in msgs) {
            val blocks = mutableListOf<JsonElement>()
            when (m.role) {
                Role.USER -> {
                    for (img in m.attachments.filter { it.mime.startsWith("image/") }) {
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

        val res = post(
            "${p.baseUrl.trimEnd('/')}/messages",
            mapOf("x-api-key" to p.apiKey, "anthropic-version" to "2023-06-01"),
            body,
        )

        val text = StringBuilder()
        val calls = mutableListOf<ToolCall>()
        var thinking: String? = null
        var signature: String? = null
        for (b in res["content"]!!.jsonArray) {
            val o = b.jsonObject
            when (o["type"]?.jsonPrimitive?.content) {
                "text" -> text.append(o["text"]!!.jsonPrimitive.content)
                "thinking" -> {
                    thinking = o["thinking"]?.jsonPrimitive?.content
                    signature = o["signature"]?.jsonPrimitive?.content
                }
                "tool_use" -> calls += ToolCall(
                    id = o["id"]!!.jsonPrimitive.content,
                    name = o["name"]!!.jsonPrimitive.content,
                    arguments = (o["input"] ?: JsonObject(emptyMap())).toString(),
                )
            }
        }
        return LlmReply(text.toString(), calls, thinking, signature)
    }
}
